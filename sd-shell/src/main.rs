mod ui;
mod x;
use ui::{mix, wall};
use std::process::Command;
use x::*;
const MB: i32 = 32; // bilah menu
const TH: i32 = 36;
const G: i32 = 14;
const DH: i32 = 72; // dock
const LIGHT: u32 = 0xececf0;
const INK: u32 = 0x1d1d1f;
const PAD: u32 = 0x2b2d42;

#[derive(Clone)]
struct Win { id: u32, frame: u32, title: String, class: String, x: i32, y: i32, w: i32, h: i32, old: Option<(i32, i32, i32, i32)>, hidden: bool }

struct Wm { x: X, shape: u8, wins: Vec<Win>, apps: Vec<(String, String)>, pins: Vec<(String, String)>, page: i32, bar: u32, dock: u32, dock_at: (i32, i32), pad: Option<u32>, active: u32 }

fn apps() -> Vec<(String, String)> {
    let mut v: Vec<(String, String)> = std::fs::read_dir("/usr/share/applications").into_iter().flatten().flatten().filter_map(|f| {
        let t = std::fs::read_to_string(f.path()).ok()?;
        if t.contains("NoDisplay=true") { return None; }
        let get = |k: &str| t.lines().find_map(|l| l.strip_prefix(k));
        let mut exec = get("Exec=")?.split_whitespace().filter(|a| !a.starts_with('%')).collect::<Vec<_>>().join(" ");
        if get("Terminal=") == Some("true") { exec = format!("/usr/local/bin/sd-term {exec}"); }
        Some((get("Name=")?.to_string(), exec))
    }).collect();
    v.push(("Terminal".into(), "/usr/local/bin/sd-term".into()));
    v.sort();
    v
}
fn run(cmd: &str) { let _ = Command::new("sh").arg("-c").arg(format!("{cmd} &")).status(); }

impl Wm {
    fn max_h(&self) -> i32 { self.x.sh - MB - DH - 8 - TH - G }
    fn title_bar(&mut self, i: usize) {
        let c = self.wins[i].clone();
        let on = c.id == self.active;
        for (k, color) in [0xff5f57, 0xfebc2e, 0x28c840].into_iter().enumerate() {
            self.x.disc(c.frame, 12 + k as i32 * 28, 11, 14, if on { color } else { 0xc8c8cc }, &|_, _| LIGHT);
        }
        let tx = ((c.w - width(&c.title)) / 2).max(96);
        self.x.text(c.frame, tx, 7, c.w - tx - 8, &c.title, &|_, _| LIGHT, if on { INK } else { 0x98989d });
        self.x.image(c.frame, 0, TH - 1, c.w, 1, |_, _| 0xd1d1d6);
        // pegangan ubah ukuran
        let l = c.w / 2 - 24;
        self.x.image(c.frame, 0, TH + c.h, c.w, G, |x, y| if (l..l + 48).contains(&x) && (5..9).contains(&y) { 0xb4b4bb } else { LIGHT });
    }
    fn place(&mut self, i: usize) {
        let c = self.wins[i].clone();
        let h = c.h + TH + G;
        self.x.req(12, 0, &[c.frame, 15, c.x as u32, c.y as u32, c.w as u32, h as u32], &[]);
        self.x.req(12, 0, &[c.id, 12, c.w as u32, c.h as u32], &[]);
        self.x.round(self.shape, c.frame, c.w, h, 10);
        self.x.req(61, 0, &[c.frame, 0, 0], &[]);
        self.x.notify(c.id, c.x, c.y + TH, c.w, c.h);
        self.title_bar(i);
    }
    fn glass(&self, ox: i32, oy: i32) -> impl Fn(i32, i32) -> u32 {
        let (sw, sh) = (self.x.sw, self.x.sh);
        move |x, y| mix(wall(ox + x, oy + y, sw, sh), 0xffffff, 185)
    }
    fn menubar(&mut self) {
        let (bar, sw, bg) = (self.bar, self.x.sw, self.glass(0, 0));
        self.x.image(bar, 0, 0, sw, MB, &bg);
        self.x.text(bar, 16, 5, 90, "SoftDroid", &bg, INK);
        if let Some(c) = self.wins.iter().find(|c| c.id == self.active) {
            self.x.text(bar, 124, 5, sw - 300, &c.title, &bg, 0x3a3a3c);
        }
        let out = Command::new("date").arg("+%w %d %m %H.%M").output().map(|o| String::from_utf8_lossy(&o.stdout).into_owned()).unwrap_or_default();
        let p: Vec<&str> = out.split_whitespace().collect();
        if let [w, d, mo, t] = p[..] {
            let day = ["Min", "Sen", "Sel", "Rab", "Kam", "Jum", "Sab"][w.parse::<usize>().unwrap_or(0) % 7];
            let month = ["Jan", "Feb", "Mar", "Apr", "Mei", "Jun", "Jul", "Agu", "Sep", "Okt", "Nov", "Des"][(mo.parse::<usize>().unwrap_or(1) + 11) % 12];
            let s = format!("{day} {d} {month}   {t}");
            self.x.text(bar, sw - width(&s) - 16, 5, width(&s), &s, &bg, INK);
        }
    }
    /// Isi dock: (ikon, jendela, perintah). Aplikasi tersemat menyatu dengan jendelanya.
    fn items(&self) -> Vec<(String, Option<usize>, Option<String>)> {
        let mut used = Vec::new();
        let mut v = vec![("#".to_string(), None, None)];
        for (name, exec) in &self.pins {
            let base = exec.split_whitespace().next().and_then(|e| e.rsplit('/').next()).unwrap_or("?");
            let win = self.wins.iter().position(|c| c.class.contains(base));
            used.extend(win);
            v.push((name.clone(), win, Some(exec.clone())));
        }
        for (i, c) in self.wins.iter().enumerate() {
            if !used.contains(&i) { v.push((c.title.clone(), Some(i), None)); }
        }
        v
    }
    fn paint_dock(&mut self) {
        let (dock, items) = (self.dock, self.items());
        let bg = self.glass(self.dock_at.0, self.dock_at.1);
        self.x.image(dock, 0, 0, items.len() as i32 * 64 + 12, DH, &bg);
        for (i, (name, win, _)) in items.iter().enumerate() {
            let left = 12 + i as i32 * 64;
            self.x.icon(dock, left, 8, name, &bg);
            if win.is_some() { self.x.disc(dock, left + 23, 63, 6, 0x3a3a3c, &bg); }
        }
    }
    fn render(&mut self) {
        let (dock, sw, sh) = (self.dock, self.x.sw, self.x.sh);
        let w = self.items().len() as i32 * 64 + 12;
        self.dock_at = ((sw - w) / 2, sh - DH - 6);
        self.x.req(12, 0, &[dock, 0x4f, ((sw - w) / 2) as u32, (sh - DH - 6) as u32, w as u32, DH as u32, 0], &[]);
        self.x.round(self.shape, dock, w, DH, 20);
        // jendela yang diperbesar memakai seluruh tinggi, dock disembunyikan
        let full = self.wins.iter().any(|c| c.id == self.active && !c.hidden && c.old.is_some());
        self.x.req(if full { 10 } else { 8 }, 0, &[dock], &[]);
        self.paint_dock();
        self.menubar();
    }
    fn focus(&mut self, i: usize) {
        self.wins[i].hidden = false;
        let (id, frame) = (self.wins[i].id, self.wins[i].frame);
        self.active = id;
        self.x.req(8, 0, &[frame], &[]);
        self.x.req(12, 0, &[frame, 0x40, 0], &[]);
        self.x.req(42, 1, &[id, 0], &[]);
        for j in 0..self.wins.len() { self.title_bar(j); }
        self.render();
    }
    fn refocus(&mut self) {
        match self.wins.iter().rposition(|c| !c.hidden) {
            Some(i) => self.focus(i),
            None => { self.active = 0; self.render(); }
        }
    }
    fn minimize(&mut self, i: usize) {
        self.wins[i].hidden = true;
        let frame = self.wins[i].frame;
        self.x.req(10, 0, &[frame], &[]);
        self.refocus();
    }
    fn close_pad(&mut self) -> bool {
        let Some(p) = self.pad.take() else { return false };
        self.x.req(4, 0, &[p], &[]);
        true
    }
    fn toggle_pad(&mut self) {
        if self.close_pad() { return; }
        (self.apps, self.page) = (apps(), 0); // aplikasi yang baru dipasang langsung muncul
        let p = self.x.window(0, MB, self.x.sw, self.x.sh - MB, PAD, true, 0x8004);
        self.x.req(8, 0, &[p], &[]);
        self.pad = Some(p);
    }
    /// (kolom, baris, tepi kiri) kisi Launchpad
    fn grid(&self) -> (i32, i32, i32) {
        let cols = (self.x.sw / 112).clamp(1, 7);
        (cols, ((self.x.sh - MB - 36) / 100).max(1), (self.x.sw - cols * 112) / 2)
    }
    fn per_page(&self) -> i32 { self.grid().0 * self.grid().1 }
    fn paint_pad(&mut self, p: u32) {
        let ((cols, _, x0), per, sw, sh) = (self.grid(), self.per_page(), self.x.sw, self.x.sh);
        let bg = move |x: i32, y: i32| mix(wall(x, y + MB, sw, sh), 0x0c0c18, 130);
        self.x.image(p, 0, 0, sw, sh - MB, bg);
        for (k, (name, _)) in self.apps.clone().iter().skip((self.page * per) as usize).take(per as usize).enumerate() {
            let (cx, cy) = (x0 + k as i32 % cols * 112, k as i32 / cols * 100 + 20);
            self.x.icon(p, cx + 30, cy, name, &bg);
            self.x.text(p, cx + (112 - width(name).min(104)) / 2, cy + 60, 104, name, &bg, 0xffffff);
        }
        let pages = (self.apps.len() as i32 + per - 1) / per;
        for i in 0..if pages > 1 { pages } else { 0 } {
            self.x.disc(p, sw / 2 - pages * 8 + i * 16, sh - MB - 16, 8, if i == self.page { 0xffffff } else { 0x8e8e93 }, &bg);
        }
    }
}

fn main() -> std::io::Result<()> {
    let mut x = X::open()?;
    let (root, sw, sh) = (x.root, x.sw, x.sh);
    let (protocols, delete) = (x.atom("WM_PROTOCOLS"), x.atom("WM_DELETE_WINDOW"));
    let shape = x.shape_op();
    x.req(2, 0, &[root, 0x800, 0x180000], &[]);
    x.wallpaper();
    let bar = x.window(0, 0, sw, MB, LIGHT, true, 0x8004);
    let dock = x.window(0, sh - DH - 6, 76, DH, LIGHT, true, 0x8004);
    for w in [bar, dock] { x.req(8, 0, &[w], &[]); }
    let apps = apps();
    let pins = ["Terminal", "Browser"].iter().filter_map(|n| apps.iter().find(|a| a.0 == *n).cloned()).collect();
    let mut m = Wm { x, shape, wins: Vec::new(), apps, pins, page: 0, bar, dock, dock_at: (0, 0), pad: None, active: 0 };
    m.render();
    let mut drag: Option<(u32, bool, i32, i32)> = None;
    loop {
        let Some(e) = m.x.event() else { m.menubar(); continue };
        let kind = e[0] & 0x7f;
        match kind {
            20 => {
                let id = u32at(&e, 8);
                if let Some(i) = m.wins.iter().position(|c| c.id == id) { m.focus(i); continue; }
                m.close_pad();
                let (gw, gh) = m.x.size(id);
                let w = if gw < 100 { sw * 2 / 3 } else { gw.min(sw) };
                let h = if gh < 80 { m.max_h() * 3 / 4 } else { gh.min(m.max_h()) };
                let n = (m.wins.len() as i32 % 5) * 24;
                // jaga jendela tetap di dalam layar
                let left = ((sw - w) / 2 + n).min(sw - w).max(0);
                let top = (MB + 8 + n).min(sh - DH - 8 - h - TH - G).max(MB);
                let frame = m.x.window(left, top, w, h + TH + G, LIGHT, false, 0x18a00c);
                m.x.req(7, 0, &[id, frame, xy(0, TH)], &[]);
                m.x.req(28, 0, &[id, 4 | (1 << 24), 0, 0, 1 | (0x8000 << 16)], &[]);
                m.x.req(2, 0, &[id, 0x800, 0x400000], &[]); // pantau perubahan judul
                let title = m.x.title(id);
                let class = m.x.prop(id, 67).to_lowercase();
                m.x.req(8, 0, &[id], &[]);
                m.wins.push(Win { id, frame, title, class, x: left, y: top, w, h, old: None, hidden: false });
                let i = m.wins.len() - 1;
                m.place(i);
                m.focus(i);
            }
            23 => {
                let (id, mask) = (u32at(&e, 8), u16at(&e, 26) as u32 & 15);
                if let Some(i) = m.wins.iter().position(|c| c.id == id) {
                    if mask & 4 != 0 { m.wins[i].w = u16at(&e, 20).min(sw); }
                    if mask & 8 != 0 { m.wins[i].h = u16at(&e, 22).min(m.max_h()); }
                    m.place(i);
                } else {
                    let mut v = vec![id, mask];
                    for i in 0..4 { if mask & (1 << i) != 0 { v.push(i16at(&e, 16 + i * 2) as u32); } }
                    m.x.req(12, 0, &v, &[]);
                }
            }
            17 | 18 => {
                let id = u32at(&e, 8);
                if let Some(i) = m.wins.iter().position(|c| c.id == id) {
                    let c = m.wins.remove(i);
                    if kind == 18 { m.x.req(7, 0, &[c.id, root, 0], &[]); }
                    m.x.req(4, 0, &[c.frame], &[]);
                    m.refocus();
                }
            }
            28 => {
                let id = u32at(&e, 4);
                if u32at(&e, 8) == 39 {
                    if let Some(i) = m.wins.iter().position(|c| c.id == id) {
                        m.wins[i].title = m.x.title(id);
                        m.place(i);
                        m.render();
                    }
                }
            }
            12 => {
                let w = u32at(&e, 4);
                if w == m.bar { m.menubar(); }
                if w == m.dock { m.paint_dock(); }
                if m.pad == Some(w) { m.paint_pad(w); }
                if let Some(i) = m.wins.iter().position(|c| c.frame == w) { m.title_bar(i); }
            }
            4 => {
                let (w, rx, ry, ex, ey) = (u32at(&e, 12), i16at(&e, 20), i16at(&e, 22), i16at(&e, 24), i16at(&e, 26));
                if m.pad == Some(w) && (e[1] == 4 || e[1] == 5) {
                    let last = (m.apps.len() as i32 - 1).max(0) / m.per_page();
                    m.page = (m.page + if e[1] == 5 { 1 } else { -1 }).clamp(0, last);
                    m.paint_pad(w);
                } else if m.pad == Some(w) {
                    let (cols, rows, x0) = m.grid();
                    let (col, row) = ((ex - x0).div_euclid(112), (ey - 20).div_euclid(100));
                    if (0..cols).contains(&col) && (0..rows).contains(&row) {
                        if let Some(a) = m.apps.get((m.page * m.per_page() + row * cols + col) as usize) { run(&a.1); }
                    }
                    m.close_pad();
                } else if w == m.bar {
                    if ex < 110 { m.toggle_pad(); }
                } else if w == m.dock {
                    let i = ((ex - 6).max(0) / 64) as usize;
                    if i == 0 { m.toggle_pad(); continue; }
                    m.close_pad();
                    match m.items().get(i) {
                        Some(&(_, Some(k), _)) => if m.wins[k].id == m.active && !m.wins[k].hidden { m.minimize(k); } else { m.focus(k); },
                        Some((_, None, Some(exec))) => run(exec),
                        _ => {}
                    }
                } else if let Some(i) = m.wins.iter().position(|c| c.id == w) {
                    m.x.req(35, 2, &[0], &[]);
                    m.focus(i);
                } else if let Some(i) = m.wins.iter().position(|c| c.frame == w) {
                    m.focus(i);
                    if ey >= TH || ex >= 92 { drag = Some((w, ey >= TH, rx, ry)); continue; }
                    match (ex - 5).max(0) / 28 {
                        0 if !m.x.has_protocol(m.wins[i].id, protocols, delete) => m.x.req(113, 0, &[m.wins[i].id], &[]),
                        0 => {
                            let mut ev = vec![33, 32, 0, 0];
                            for n in [m.wins[i].id, protocols, delete, 0, 0, 0, 0] { ev.extend(n.to_le_bytes()); }
                            m.x.req(25, 0, &[m.wins[i].id, 0], &ev);
                        }
                        1 => m.minimize(i),
                        _ => {
                            let c = &mut m.wins[i];
                            if let Some(o) = c.old.take() { (c.x, c.y, c.w, c.h) = o; }
                            else { c.old = Some((c.x, c.y, c.w, c.h)); (c.x, c.y, c.w, c.h) = (0, MB, sw, sh - MB - TH - G); }
                            m.place(i);
                            m.render();
                        }
                    }
                }
            }
            5 | 6 => {
                let (rx, ry) = (i16at(&e, 20), i16at(&e, 22));
                if let Some((f, resize, lx, ly)) = drag {
                    if let Some(i) = m.wins.iter().position(|c| c.frame == f) {
                        let max_h = m.max_h();
                        let c = &mut m.wins[i];
                        if resize { c.w = (c.w + rx - lx).max(240); c.h = (c.h + ry - ly).max(120); }
                        else { c.old = None; c.x += rx - lx; c.y = (c.y + ry - ly).max(MB); }
                        if kind == 5 && !resize && (rx <= 8 || rx >= sw - 8) {
                            (c.x, c.y, c.w, c.h) = (if rx <= 8 { 0 } else { sw / 2 }, MB, sw / 2, max_h);
                        }
                        if kind == 5 && !resize && ry <= 4 {
                            c.old = Some((c.x, c.y, c.w, c.h));
                            (c.x, c.y, c.w, c.h) = (0, MB, sw, sh - MB - TH - G);
                        }
                        m.place(i);
                        m.render();
                    }
                    drag = if kind == 5 { None } else { Some((f, resize, rx, ry)) };
                }
            }
            _ => {}
        }
    }
}
