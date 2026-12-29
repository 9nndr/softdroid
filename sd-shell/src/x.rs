use std::{collections::VecDeque, io::*, os::unix::net::UnixStream, sync::mpsc::*, time::Duration};
const FONT: &[u8] = include_bytes!("inter.bin");
pub fn u16at(p: &[u8], i: usize) -> i32 { u16::from_le_bytes([p[i], p[i + 1]]) as i32 }
pub fn i16at(p: &[u8], i: usize) -> i32 { u16at(p, i) as u16 as i16 as i32 }
pub fn u32at(p: &[u8], i: usize) -> u32 { u32::from_le_bytes([p[i], p[i + 1], p[i + 2], p[i + 3]]) }
pub fn xy(a: i32, b: i32) -> u32 { (a as u16 as u32) | ((b as u16 as u32) << 16) }

pub struct X { pub tx: Sender<Vec<u8>>, w: UnixStream, rx: Receiver<Vec<u8>>, q: VecDeque<Vec<u8>>, seq: u16, next: u32, pub gc: u32, pub root: u32, pub sw: i32, pub sh: i32 }

impl X {
    pub fn open() -> Result<X> {
        let d = std::env::var("DISPLAY").unwrap_or(":7".into());
        let mut s = UnixStream::connect(format!("/tmp/.X11-unix/X{}", d.trim_start_matches(':')))?;
        s.write_all(&[b'l', 0, 11, 0, 0, 0, 0, 0, 0, 0, 0, 0])?;
        let mut h = [0; 8];
        s.read_exact(&mut h)?;
        let mut b = vec![0; u16at(&h, 6) as usize * 4];
        s.read_exact(&mut b)?;
        if h[0] != 1 { return Err(Error::new(ErrorKind::Other, "server X menolak")); }
        let r = 32 + (u16at(&b, 16) as usize + 3) / 4 * 4 + b[21] as usize * 8;
        let (tx, rx) = channel();
        let mut rd = s.try_clone()?;
        let own = tx.clone();
        std::thread::spawn(move || loop {
            let mut p = vec![0; 32];
            if rd.read_exact(&mut p).is_err() { std::process::exit(0); }
            if p[0] == 1 {
                p.resize(32 + u32at(&p, 4) as usize * 4, 0);
                if rd.read_exact(&mut p[32..]).is_err() { break; }
            }
            if tx.send(p).is_err() { break; }
        });
        let base = u32at(&b, 4);
        let mut x = X { tx: own, w: s, rx, q: VecDeque::new(), seq: 0, next: base + 1, gc: base, root: u32at(&b, r), sw: u16at(&b, r + 20), sh: u16at(&b, r + 22) };
        x.req(55, 0, &[x.gc, x.root, 0], &[]);
        Ok(x)
    }
    pub fn req(&mut self, op: u8, d: u8, words: &[u32], tail: &[u8]) {
        let len = 1 + words.len() + (tail.len() + 3) / 4;
        let mut v = vec![op, d];
        v.extend((len as u16).to_le_bytes());
        for n in words { v.extend(n.to_le_bytes()); }
        v.extend(tail);
        v.resize(len * 4, 0);
        self.seq = self.seq.wrapping_add(1);
        if self.w.write_all(&v).is_err() { std::process::exit(1); }
    }
    pub fn reply(&mut self) -> Option<Vec<u8>> {
        while let Ok(p) = self.rx.recv_timeout(Duration::from_secs(2)) {
            if p[0] > 1 { self.q.push_back(p); } else if u16at(&p, 2) == self.seq as i32 { return (p[0] == 1).then_some(p); }
        }
        None
    }
    pub fn event(&mut self) -> Option<Vec<u8>> {
        if let Some(e) = self.q.pop_front() { return Some(e); }
        match self.rx.recv_timeout(Duration::from_secs(10)) {
            Ok(p) => Some(p),
            Err(RecvTimeoutError::Timeout) => None,
            Err(_) => std::process::exit(0),
        }
    }
    pub fn id(&mut self) -> u32 { self.next += 1; self.next - 1 }
    pub fn atom(&mut self, n: &str) -> u32 {
        self.req(16, 0, &[n.len() as u32], n.as_bytes());
        self.reply().map_or(0, |p| u32at(&p, 8))
    }
    pub fn prop(&mut self, win: u32, atom: u32) -> String {
        self.req(20, 0, &[win, atom, 0, 0, 64], &[]);
        self.reply().map(|p| String::from_utf8_lossy(&p[32..32 + u32at(&p, 16) as usize]).into_owned()).unwrap_or_default()
    }
    pub fn title(&mut self, win: u32) -> String { self.prop(win, 39) }
    pub fn has_protocol(&mut self, win: u32, protocols: u32, atom: u32) -> bool {
        self.req(20, 0, &[win, protocols, 0, 0, 32], &[]);
        self.reply().is_some_and(|p| p[32..].chunks_exact(4).take(u32at(&p, 16) as usize).any(|a| u32at(a, 0) == atom))
    }
    pub fn window(&mut self, x: i32, y: i32, w: i32, h: i32, bg: u32, popup: bool, events: u32) -> u32 {
        let id = self.next;
        self.next += 1;
        self.req(1, 0, &[id, self.root, xy(x, y), xy(w, h), 0, 0, 0xa02, bg, popup as u32, events], &[]);
        id
    }
}
pub fn glyph(c: char) -> &'static [u8] {
    let i = if (' '..='~').contains(&c) { c as usize - 32 } else { 31 };
    &FONT[i * 441..(i + 1) * 441]
}
pub fn width(s: &str) -> i32 { s.chars().map(|c| glyph(c)[0] as i32).sum() }
