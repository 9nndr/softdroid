#[allow(dead_code)]
#[path = "../x.rs"]
mod x;
use std::ffi::{c_char, c_int, CStr};
use std::{fs::OpenOptions, io::{Read, Write}, os::fd::AsRawFd, process::Command};
use vt100::{Color, Parser};
use x::*;

extern "C" {
    fn unlockpt(fd: c_int) -> c_int;
    fn ptsname(fd: c_int) -> *const c_char;
    fn ioctl(fd: c_int, req: c_int, ...) -> c_int;
}
const FG: u32 = 0xe6e6e6;
const BG: u32 = 0x1e1e1e;
const CW: i32 = 10;
const CH: i32 = 20;

fn rgb(c: Color, default: u32) -> u32 {
    const BASE: [u32; 16] = [0x000000, 0xcc4444, 0x4eb35a, 0xc9a227, 0x4a86e8, 0xb45cc9, 0x2fa8b5, 0xcccccc,
        0x777777, 0xff6b6b, 0x7ddc87, 0xffd866, 0x78a9ff, 0xd98ae8, 0x66d9e8, 0xffffff];
    match c {
        Color::Default => default,
        Color::Rgb(r, g, b) => u32::from_be_bytes([0, r, g, b]),
        Color::Idx(i @ 0..=15) => BASE[i as usize],
        Color::Idx(i @ 16..=231) => {
            let n = i - 16;
            let v = |k: u8| if k == 0 { 0 } else { 55 + 40 * k as u32 };
            v(n / 36) << 16 | v(n / 6 % 6) << 8 | v(n % 6)
        }
        Color::Idx(i) => (8 + 10 * (i as u32 - 232)) * 0x010101,
    }
}
fn flush(x: &mut X, win: u32, col: i32, row: i32, (fg, bg): (u32, u32), run: &mut Vec<u8>) {
    if run.is_empty() { return; }
    let gc = x.gc;
    x.req(56, 0, &[gc, 0xc, fg, bg], &[]);
    x.req(77, (run.len() / 2) as u8, &[win, gc, xy(col * CW, row * CH + 16)], run);
    run.clear();
}
fn draw(x: &mut X, win: u32, p: &Parser) {
    let s = p.screen();
    let (rows, cols) = s.size();
    let show = !s.hide_cursor() && s.scrollback() == 0;
    for r in 0..rows {
        let (mut run, mut start, mut colors) = (Vec::new(), 0, (FG, BG));
        for c in 0..cols {
            let (mut fg, mut bg, ch, inverse) = match s.cell(r, c) {
                Some(k) => (rgb(k.fgcolor(), FG), rgb(k.bgcolor(), BG), k.contents().chars().next().unwrap_or(' '), k.inverse()),
                None => (FG, BG, ' ', false),
            };
            if inverse != (show && s.cursor_position() == (r, c)) { std::mem::swap(&mut fg, &mut bg); }
            if (fg, bg) != colors || run.len() >= 500 {
                flush(x, win, start, r as i32, colors, &mut run);
                (start, colors) = (c as i32, (fg, bg));
            }
            run.extend((u16::try_from(ch as u32).unwrap_or(63)).to_be_bytes());
        }
        flush(x, win, start, r as i32, colors, &mut run);
    }
}
fn keymap(x: &mut X) -> (usize, Vec<u32>) {
    x.req(101, 0, &[8 | (248 << 8)], &[]);
    x.reply().map_or((1, Vec::new()), |p| (p[1] as usize, p[32..].chunks_exact(4).map(|b| u32at(b, 0)).collect()))
}

fn main() -> std::io::Result<()> {
    let args: Vec<String> = std::env::args().skip(1).collect();
    let mut x = X::open()?;
    let win = x.window(0, 0, 800, 480, BG, false, 1 | 4 | 0x8000 | 0x20000);
    x.req(18, 0, &[win, 39, 31, 8, 8], b"Terminal");
    x.req(18, 0, &[win, 67, 31, 8, 16], b"sd-term\0sd-term\0"); // WM_CLASS, untuk dock
    let mut font = x.id();
    let unicode = "-misc-fixed-medium-r-normal--20-*-*-*-c-100-iso10646-1";
    x.req(45, 0, &[font, unicode.len() as u32], unicode.as_bytes());
    x.req(47, 0, &[font], &[]);
    if x.reply().is_none() {
        font = x.id();
        x.req(45, 0, &[font, 5], b"10x20");
    }
    let gc = x.gc;
    x.req(56, 0, &[gc, 0x4000, font], &[]);
    x.req(8, 0, &[win], &[]);
    let (mut per, mut table) = keymap(&mut x);

    let mut master = OpenOptions::new().read(true).write(true).open("/dev/ptmx")?;
    let fd = master.as_raw_fd();
    let name = unsafe {
        unlockpt(fd);
        CStr::from_ptr(ptsname(fd)).to_string_lossy().into_owned()
    };
    let resize = |rows: u16, cols: u16| unsafe { ioctl(fd, 0x5414, [rows, cols, 0u16, 0].as_ptr()); };
    let (mut rows, mut cols) = (24u16, 80u16);
    resize(rows, cols);
    {
        let slave = OpenOptions::new().read(true).write(true).open(&name)?;
        let mut cmd = Command::new("setsid");
        cmd.args(["-c", "/bin/sh"]);
        if args.is_empty() { cmd.arg("-l"); } else { cmd.args(["-c", &args.join(" ")]); }
        cmd.env("TERM", "xterm").stdin(slave.try_clone()?).stdout(slave.try_clone()?).stderr(slave).spawn()?;
    } // cmd dibuang di sini supaya induk tidak memegang sisi slave
    let tx = x.tx.clone();
    let mut reader = master.try_clone()?;
    std::thread::spawn(move || loop {
        let mut b = [0; 4096];
        let n = reader.read(&mut b).unwrap_or(0);
        let mut v = vec![255];
        v.extend_from_slice(&b[..n]);
        if tx.send(v).is_err() || n == 0 { break; }
    });
    let mut p = Parser::new(rows, cols, 2000);
    loop {
        let Some(e) = x.event() else { continue };
        if e[0] == 255 {
            if e.len() == 1 { return Ok(()); }
            p.process(&e[1..]);
            draw(&mut x, win, &p);
            continue;
        }
        match e[0] & 0x7f {
            2 => {
                let i = (e[1] as usize - 8) * per;
                let Some(&plain) = table.get(i) else { continue };
                let state = u16at(&e, 28);
                let shifted = if per > 1 { table[i + 1] } else { 0 };
                let sym = if state & 1 != 0 && shifted != 0 { shifted } else { plain };
                let arrow = |c: char| format!("\x1b{}{c}", if p.screen().application_cursor() { 'O' } else { '[' });
                let mut out = match sym {
                    0xff08 => "\x7f".into(),
                    0xff09 => "\t".into(),
                    0xff0d => "\r".into(),
                    0xff1b => "\x1b".into(),
                    0xffff => "\x1b[3~".into(),
                    0xff63 => "\x1b[2~".into(),
                    0xffbe..=0xffc1 => format!("\x1bO{}", (b'P' + (sym - 0xffbe) as u8) as char),
                    0xffc2..=0xffc9 => format!("\x1b[{}~", [15, 17, 18, 19, 20, 21, 23, 24][(sym - 0xffc2) as usize]),
                    0xff55 => "\x1b[5~".into(),
                    0xff56 => "\x1b[6~".into(),
                    0xff50 => arrow('H'),
                    0xff51 => arrow('D'),
                    0xff52 => arrow('A'),
                    0xff53 => arrow('C'),
                    0xff54 => arrow('B'),
                    0xff57 => arrow('F'),
                    0x20..=0x7e | 0xa0..=0xff | 0x0100_0000..=0x0110_ffff => char::from_u32(sym & 0xff_ffff).map(String::from).unwrap_or_default(),
                    _ => continue,
                }.into_bytes();
                if state & 4 != 0 && out.len() == 1 && (out[0] == b' ' || out[0] >= b'@') { out[0] &= 0x1f; }
                if state & 8 != 0 { out.insert(0, 0x1b); }
                p.screen_mut().set_scrollback(0);
                master.write_all(&out)?;
            }
            4 if e[1] == 4 || e[1] == 5 => {
                let at = p.screen().scrollback();
                p.screen_mut().set_scrollback(if e[1] == 4 { at + 3 } else { at.saturating_sub(3) });
                draw(&mut x, win, &p);
            }
            12 => draw(&mut x, win, &p),
            22 => {
                let size = ((u16at(&e, 22) / CH).max(2) as u16, (u16at(&e, 20) / CW).max(4) as u16);
                if size != (rows, cols) {
                    (rows, cols) = size;
                    p.screen_mut().set_size(rows, cols);
                    resize(rows, cols);
                    x.req(61, 0, &[win, 0, 0], &[]);
                    draw(&mut x, win, &p);
                }
            }
            33 => return Ok(()),
            34 => (per, table) = keymap(&mut x),
            _ => {}
        }
    }
}
