mod ui;
mod x;
use ui::{fit, load_icon, mix, wall, DARK, H12, THEME, THEMES};
use std::sync::atomic::{AtomicUsize, Ordering::Relaxed};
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

struct Wm { x: X, shape: u8, wins: Vec<Win>, apps: Vec<(String, String)>, pins: Vec<(String, String)>, page: i32, bar: u32, dock: u32, dock_at: (i32, i32), pad: Option<u32>, panel: Option<(u32, u8)>, active: u32, query: String, files: Vec<Icon>, target: String, grab: Option<(usize, i32, i32, bool)> }

const CONF: &str = "/root/.config/sdshell";
fn prefs() -> [&'static AtomicUsize; 3] { [&THEME, &DARK, &H12] }
fn dark() -> bool { DARK.load(Relaxed) == 1 }
fn ink() -> u32 { if dark() { 0xf5f5f7 } else { INK } }

fn apps() -> Vec<(String, String)> {
    let mut v: Vec<(String, String)> = std::fs::read_dir("/usr/share/applications").into_iter().flatten().flatten().filter_map(|f| {
        let t = std::fs::read_to_string(f.path()).ok()?;
        if t.contains("NoDisplay=true") { return None; }
        let get = |k: &str| t.lines().find_map(|l| l.strip_prefix(k));
        let mut exec = get("Exec=")?.split_whitespace().filter(|a| !a.starts_with('%')).collect::<Vec<_>>().join(" ");
        if get("Terminal=") == Some("true") { exec = format!("/usr/local/bin/sd-term {exec}"); }
        if exec.contains("--desktop-pref") || exec.contains("--preferences") { return None; }
        let name = match get("Exec=")?.split_whitespace().next()?.rsplit('/').next()? {
            "pcmanfm" => "File", "mousepad" => "Catatan", "galculator" => "Kalkulator",
            "xarchiver" => "Arsip", "evince" => "Dokumen", "ristretto" => "Foto", _ => get("Name=")?,
        };
        if let Some(icon) = get("Icon=") { load_icon(name, icon); }
        Some((name.to_string(), exec))
    }).collect();
    v.push(("Terminal".into(), "/usr/local/bin/sd-term".into()));
    v.push(("Setting".into(), "@set".into()));
    v.sort();
    v.dedup_by(|a, b| a.0 == b.0);
    v
}
fn run(cmd: &str) {
    let mut c = Command::new("sh");
    if dark() { c.env("GTK_THEME", "Adwaita:dark"); }
    let _ = c.arg("-c").arg(format!("{cmd} &")).status();
}
const DESK: &str = "/root/Desktop";
type Icon = (String, bool, i32, i32);
const POS: &str = "/root/.config/sdicons";
fn positions() -> Vec<(String, i32, i32)> {
    std::fs::read_to_string(POS).unwrap_or_default().lines().filter_map(|l| {
        let mut p = l.splitn(3, '\t');
        let (x, y) = (p.next()?.parse().ok()?, p.next()?.parse().ok()?);
        Some((p.next()?.to_string(), x, y))
    }).collect()
}
fn save_pos(name: &str, at: Option<(i32, i32)>) {
    let mut v = positions();
    v.retain(|p| p.0 != name);
    if let Some((x, y)) = at { v.push((name.to_string(), x, y)); }
    let _ = std::fs::create_dir_all("/root/.config");
    let _ = std::fs::write(POS, v.iter().map(|p| format!("{}\t{}\t{}\n", p.1, p.2, p.0)).collect::<String>());
}
fn desk_files(sw: i32, sh: i32) -> Vec<Icon> {
    let _ = std::fs::create_dir_all(DESK);
    let mut v: Vec<(String, bool)> = std::fs::read_dir(DESK).into_iter().flatten().flatten().map(|f| (f.file_name().to_string_lossy().into_owned(), f.path().is_dir())).filter(|f| !f.0.starts_with('.')).collect();
    v.sort();
    if std::path::Path::new("/sdcard/Download").is_dir() { v.insert(0, ("Memori HP".to_string(), true)); }
    v.truncate(40);
    let saved = positions();
    let rows = ((sh - MB - DH - 16) / 84).max(1);
    let mut free = (0..).map(|k: i32| (sw - 96 * (k / rows + 1), 44 + (k % rows) * 84)).filter(|s| !saved.iter().any(|p| (p.1 - s.0).abs() < 60 && (p.2 - s.1).abs() < 60));
    v.into_iter().map(|(n, d)| {
        let at = saved.iter().find(|p| p.0 == n).map(|p| (p.1, p.2)).or_else(|| free.next()).unwrap_or((0, MB));
        (n, d, at.0.clamp(0, sw - 96), at.1.clamp(MB, sh - 84))
    }).collect()
}

impl Wm {
    fn max_h(&self) -> i32 { self.x.sh - MB - DH - 8 - TH - G }
    fn title_bar(&mut self, i: usize) {
        let c = self.wins[i].clone();
        let on = c.id == self.active;
        let paper = if dark() { 0x2c2c2e } else { LIGHT };
        self.x.image(c.frame, 0, 0, c.w, TH - 1, |_, _| paper);
        for (k, color) in [0xff5f57, 0xfebc2e, 0x28c840].into_iter().enumerate() {
            self.x.disc(c.frame, 12 + k as i32 * 28, 11, 14, if on { color } else { 0xc8c8cc }, &|_, _| paper);
        }
        let tx = ((c.w - width(&c.title)) / 2).max(96);
        self.x.text(c.frame, tx, 7, c.w - tx - 8, &c.title, &|_, _| paper, if on { ink() } else { 0x98989d });
        self.x.image(c.frame, 0, TH - 1, c.w, 1, |_, _| 0xd1d1d6);
        // pegangan ubah ukuran
        let l = c.w / 2 - 24;
        self.x.image(c.frame, 0, TH + c.h, c.w, G, |x, y| if (l..l + 48).contains(&x) && (5..9).contains(&y) { 0xb4b4bb } else { paper });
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
        let tint = if dark() { 0x1c1c1e } else { 0xffffff };
        move |x, y| mix(wall(ox + x, oy + y, sw, sh), tint, 185)
    }
    fn menubar(&mut self) {
        let (bar, sw, bg) = (self.bar, self.x.sw, self.glass(0, 0));
        self.x.image(bar, 0, 0, sw, MB, &bg);
        self.x.disc(bar, 16, 9, 14, ink(), &bg);
        if let Some(c) = self.wins.iter().find(|c| c.id == self.active) {
            let t = self.app_name(&c.class).unwrap_or_else(|| c.title.clone());
            self.x.text(bar, 48, 5, sw - 420, &t, &bg, ink());
        } else {
            self.x.text(bar, 48, 5, 120, "Desktop", &bg, ink());
        }
        let out = Command::new("date").arg("+%w %d %m %H.%M").output().map(|o| String::from_utf8_lossy(&o.stdout).into_owned()).unwrap_or_default();
        let p: Vec<&str> = out.split_whitespace().collect();
        if let [w, d, mo, t] = p[..] {
            let day = ["Min", "Sen", "Sel", "Rab", "Kam", "Jum", "Sab"][w.parse::<usize>().unwrap_or(0) % 7];
            let month = ["Jan", "Feb", "Mar", "Apr", "Mei", "Jun", "Jul", "Agu", "Sep", "Okt", "Nov", "Des"][(mo.parse::<usize>().unwrap_or(1) + 11) % 12];
            let t = match t.split_once('.') {
                Some((h, mi)) if H12.load(Relaxed) == 1 => { let h: u32 = h.parse().unwrap_or(0); format!("{}.{mi} {}", (h + 11) % 12 + 1, if h < 12 { "AM" } else { "PM" }) }
                _ => t.to_string(),
            };
            let s = format!("{day} {d} {month}   {t}");
            self.x.text(bar, sw - width(&s) - 16, 5, width(&s), &s, &bg, ink());
            let st = std::fs::read_to_string("/tmp/sd-status").unwrap_or_default();
            let p: Vec<&str> = st.split_whitespace().collect();
            if let [level, charging, net] = p[..] {
                let level: i32 = level.parse().unwrap_or(0).clamp(0, 100);
                let (bx, c, fill) = (sw - width(&s) - 60, ink(), 20 * level / 100);
                let color = if charging == "1" { 0x30d158 } else if level <= 20 { 0xff453a } else { c };
                self.x.image(bar, bx, 10, 26, 12, |x, y| {
                    if (x < 24 && (y == 0 || y == 11)) || x == 0 || x == 23 || (x >= 24 && (4..8).contains(&y)) { c }
                    else if (2..2 + fill).contains(&x) && (2..10).contains(&y) { color }
                    else { bg(bx + x, 10 + y) }
                });
                let label = format!("{net}  {level}%");
                self.x.text(bar, bx - width(&label) - 8, 5, width(&label), &label, &bg, c);
            }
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
            if !used.contains(&i) { v.push((self.app_name(&c.class).unwrap_or_else(|| c.title.clone()), Some(i), None)); }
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
        if self.active != 0 { self.x.req(42, 1, &[self.active, 0], &[]); }
        true
    }
    fn toggle_pad(&mut self) {
        if self.close_pad() { return; }
        (self.apps, self.page) = (apps(), 0); // aplikasi yang baru dipasang langsung muncul
        let p = self.x.window(0, MB, self.x.sw, self.x.sh - MB, PAD, true, 0x8005);
        self.x.req(8, 0, &[p], &[]);
        self.x.req(42, 1, &[p, 0], &[]);
        self.query.clear();
        self.pad = Some(p);
    }
    /// Aplikasi pemilik jendela, dicocokkan dari WM_CLASS.
    fn app_name(&self, class: &str) -> Option<String> {
        self.apps.iter().find(|a| {
            let base = a.1.split_whitespace().next().and_then(|e| e.rsplit('/').next()).unwrap_or("").to_lowercase();
            base.len() > 2 && class.contains(&base)
        }).map(|a| a.0.clone())
    }
    fn found(&self) -> Vec<(String, String)> {
        let q = self.query.to_lowercase();
        self.apps.iter().filter(|a| a.0.to_lowercase().contains(&q) || a.1.to_lowercase().replace("/usr/local/bin/", "").contains(&q)).cloned().collect()
    }
    fn cycle(&mut self, i: usize) {
        let v = prefs()[i];
        v.store((v.load(Relaxed) + 1) % if i == 0 { 4 } else { 2 }, Relaxed);
        let _ = std::fs::create_dir_all("/root/.config");
        let _ = std::fs::write(CONF, prefs().map(|a| a.load(Relaxed).to_string()).join(" "));
        if i == 0 { self.x.wallpaper(&self.files); }
        self.render();
    }
    fn reload(&mut self) {
        self.files = desk_files(self.x.sw, self.x.sh);
        self.x.wallpaper(&self.files);
    }
    fn open_icon(&mut self, name: &str, dir: bool) {
        let path = if name == "Memori HP" { "/sdcard".to_string() } else { format!("{DESK}/{name}") }.replace('\'', "'\\''");
        run(&format!("{} '{path}'", if dir { "pcmanfm" } else { "mousepad" }));
    }
    fn trash(&mut self) {
        let _ = std::fs::create_dir_all("/root/.Trash");
        let to = (0..1000).map(|n| format!("/root/.Trash/{n}-{}", self.target)).find(|p| std::fs::symlink_metadata(p).is_err());
        if let Some(to) = to {
            if std::fs::rename(format!("{DESK}/{}", self.target), to).is_ok() { save_pos(&self.target, None); }
        }
        self.reload();
    }
    fn rename(&mut self) {
        let new = self.query.trim().to_string();
        let to = format!("{DESK}/{new}");
        let valid = !new.is_empty() && !new.contains('/') && !new.starts_with('.') && new != "Memori HP" && std::fs::symlink_metadata(&to).is_err();
        if valid && std::fs::rename(format!("{DESK}/{}", self.target), to).is_ok() {
            let at = self.files.iter().find(|f| f.0 == self.target).map(|f| (f.2, f.3));
            save_pos(&self.target, None);
            save_pos(&new, at);
        }
        self.close_panel();
        self.reload();
    }
    fn rows(&self, k: u8) -> Vec<String> {
        if k == 0 { return ["Pengaturan", "Launchpad", "Mulai ulang", "Matikan"].map(String::from).to_vec(); }
        if k == 2 { return ["Folder baru", "Buka File", "Ganti wallpaper", "Pengaturan"].map(String::from).to_vec(); }
        if k == 3 { return ["Buka", "Ganti nama", "Pindah ke Sampah"].map(String::from).to_vec(); }
        if k == 4 { return vec![format!("Nama: {}", self.query), "Simpan".into(), "Batal".into()]; }
        let on = |b: bool| if b { "Ya" } else { "Tidak" };
        vec!["Pengaturan".into(), format!("Wallpaper: {}", THEMES[THEME.load(Relaxed) % 4].0), format!("Mode gelap: {}", on(dark())),
            format!("Jam 12: {}", on(H12.load(Relaxed) == 1)), "SoftDroid di Alpine Linux".into(), "Selesai".into()]
    }
    fn paint_panel(&mut self, p: u32, k: u8) {
        let (rows, c) = (self.rows(k), if dark() { 0x2c2c2e } else { 0xf2f2f7 });
        let w = if k == 1 || k == 4 { 320 } else { 220 };
        self.x.image(p, 0, 0, w, rows.len() as i32 * 40, |_, y| if y % 40 == 39 { 0x8e8e93 } else { c });
        for (i, s) in rows.iter().enumerate() { self.x.text(p, 16, i as i32 * 40 + 9, w - 24, s, &|_, _| c, ink()); }
    }
    fn close_panel(&mut self) {
        if let Some((p, _)) = self.panel.take() { self.x.req(4, 0, &[p], &[]); }
        if self.active != 0 { self.x.req(42, 1, &[self.active, 0], &[]); }
    }
    fn open_panel(&mut self, k: u8) {
        self.close_panel();
        let (w, h) = (if k == 1 || k == 4 { 320 } else { 220 }, self.rows(k).len() as i32 * 40);
        let (x, y) = if k == 0 { (8, MB + 2) } else { ((self.x.sw - w) / 2, if k == 4 { MB + 40 } else { (self.x.sh - h) / 2 }) };
        let p = self.x.window(x, y, w, h, LIGHT, true, 0x8005);
        self.x.round(self.shape, p, w, h, 12);
        self.x.req(8, 0, &[p], &[]);
        if k == 4 { self.x.req(42, 1, &[p, 0], &[]); }
        self.panel = Some((p, k));
    }
    fn open(&mut self, exec: &str) {
        if exec == "@set" { self.open_panel(1); } else { run(exec); }
    }
    fn click_panel(&mut self, p: u32, k: u8, row: i32) {
        if k == 3 {
            self.close_panel();
            match row {
                0 => { let t = self.target.clone(); let d = std::path::Path::new(DESK).join(&t).is_dir(); self.open_icon(&t, d); }
                1 => { self.query = self.target.clone(); self.open_panel(4); }
                2 => self.trash(),
                _ => {}
            }
            return;
        }
        if k == 4 {
            match row { 1 => self.rename(), 2 => self.close_panel(), _ => {} }
            return;
        }
        if k != 1 {
            self.close_panel();
            match (k, row) {
                (0, 0) | (2, 3) => self.open_panel(1),
                (0, 1) => self.toggle_pad(),
                (0, 2) => { let _ = std::fs::write("/tmp/sd-power", "restart"); }
                (0, 3) => { let _ = std::fs::write("/tmp/sd-power", "off"); }
                (2, 0) => { let _ = (1..100).find(|n| std::fs::create_dir(format!("{DESK}/Folder {n}")).is_ok()); }
                (2, 1) => run("pcmanfm /root/Desktop"),
                (2, 2) => self.cycle(0),
                _ => {}
            }
            return;
        }
        match row {
            1..=3 => { self.cycle((row - 1) as usize); self.paint_panel(p, k); }
            5 => self.close_panel(),
            _ => {}
        }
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
        for (k, (name, _)) in self.found().iter().skip((self.page * per) as usize).take(per as usize).enumerate() {
            let (cx, cy) = (x0 + k as i32 % cols * 112, k as i32 / cols * 100 + 20);
            self.x.icon(p, cx + 30, cy, name, &bg);
            let label = fit(name, 104);
            self.x.text(p, cx + (112 - width(&label)) / 2, cy + 60, 104, &label, &bg, 0xffffff);
        }
        let q = format!("Cari: {}", self.query);
        self.x.text(p, 16, 0, sw - 32, &q, &bg, 0xffffff);
        let pages = (self.found().len() as i32 + per - 1) / per;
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
    x.req(2, 0, &[root, 0x800, 0x18200c], &[]);
    for (a, s) in prefs().iter().zip(std::fs::read_to_string(CONF).unwrap_or_default().split_whitespace()) {
        a.store(s.parse().unwrap_or(0), Relaxed);
    }
    x.wallpaper(&desk_files(sw, sh));
    let bar = x.window(0, 0, sw, MB, LIGHT, true, 0x8004);
    let dock = x.window(0, sh - DH - 6, 76, DH, LIGHT, true, 0x8004);
    for w in [bar, dock] { x.req(8, 0, &[w], &[]); }
    let apps = apps();
    let pins = ["File", "Browser", "Terminal", "Setting"].iter().filter_map(|n| apps.iter().find(|a| a.0 == *n).cloned()).collect();
    let mut m = Wm { x, shape, wins: Vec::new(), apps, pins, page: 0, bar, dock, dock_at: (0, 0), pad: None, panel: None, active: 0, query: String::new(), files: desk_files(sw, sh), target: String::new(), grab: None };
    m.render();
    let mut drag: Option<(u32, bool, i32, i32)> = None;
    loop {
        let Some(e) = m.x.event() else {
            let f = desk_files(sw, sh);
            if f != m.files { m.files = f; m.x.wallpaper(&m.files); }
            m.menubar();
            continue;
        };
        let kind = e[0] & 0x7f;
        match kind {
            2 => {
                m.x.req(101, 0, &[e[1] as u32 | (1 << 8)], &[]);
                let Some(r) = m.x.reply() else { continue };
                let naming = m.panel.filter(|p| p.1 == 4);
                if r[1] == 0 || (naming.is_none() && m.pad.is_none()) { continue; }
                let shift = u16at(&e, 28) & 1 == 1 && r[1] > 1 && u32at(&r, 36) != 0;
                let s = u32at(&r, if shift { 36 } else { 32 });
                match s {
                    0xff08 => { m.query.pop(); }
                    0xff1b => { m.close_panel(); m.close_pad(); continue; }
                    0xff0d => {
                        if naming.is_some() { m.rename(); continue; }
                        let a = m.found().first().cloned();
                        m.close_pad();
                        if let Some(a) = a { m.open(&a.1); }
                        continue;
                    }
                    32..=255 => m.query.push(s as u8 as char),
                    _ => continue,
                }
                if let Some((p, k)) = naming { m.paint_panel(p, k); } else if let Some(p) = m.pad { m.page = 0; m.paint_pad(p); }
            }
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
                if let Some((p, k)) = m.panel { if p == w { m.paint_panel(p, k); } }
                if let Some(i) = m.wins.iter().position(|c| c.frame == w) { m.title_bar(i); }
            }
            4 => {
                let (w, rx, ry, ex, ey) = (u32at(&e, 12), i16at(&e, 20), i16at(&e, 22), i16at(&e, 24), i16at(&e, 26));
                if let Some((p, k)) = m.panel {
                    if w == p { m.click_panel(p, k, ey / 40); continue; }
                    m.close_panel();
                    if w == m.bar { continue; }
                }
                if w == root && u32at(&e, 16) == 0 {
                    let hit = m.files.iter().position(|f| ex >= f.2 && ex < f.2 + 96 && ey >= f.3 && ey < f.3 + 80);
                    match (e[1], hit) {
                        (1, Some(i)) => m.grab = Some((i, ex, ey, false)),
                        (3, Some(i)) if m.files[i].0 != "Memori HP" => { m.target = m.files[i].0.clone(); m.open_panel(3); }
                        (3, _) => m.open_panel(2),
                        _ => {}
                    }
                    continue;
                }
                if m.pad == Some(w) && (e[1] == 4 || e[1] == 5) {
                    let last = (m.found().len() as i32 - 1).max(0) / m.per_page();
                    m.page = (m.page + if e[1] == 5 { 1 } else { -1 }).clamp(0, last);
                    m.paint_pad(w);
                } else if m.pad == Some(w) {
                    let (cols, rows, x0) = m.grid();
                    let (col, row) = ((ex - x0).div_euclid(112), (ey - 20).div_euclid(100));
                    if (0..cols).contains(&col) && (0..rows).contains(&row) {
                        let app = m.found().get((m.page * m.per_page() + row * cols + col) as usize).cloned();
                        m.close_pad();
                        if let Some(a) = app { m.open(&a.1); }
                    } else {
                        m.close_pad();
                    }
                } else if w == m.bar {
                    if ex < 44 { m.close_pad(); m.open_panel(0); }
                } else if w == m.dock {
                    let i = ((ex - 6).max(0) / 64) as usize;
                    if i == 0 { m.toggle_pad(); continue; }
                    m.close_pad();
                    match m.items().get(i) {
                        Some(&(_, Some(k), _)) => if m.wins[k].id == m.active && !m.wins[k].hidden { m.minimize(k); } else { m.focus(k); },
                        Some((_, None, Some(exec))) => m.open(exec),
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
                if let Some((i, sx, sy, moved)) = m.grab {
                    let moved = moved || (rx - sx).abs() + (ry - sy).abs() > 8;
                    if kind == 6 { m.grab = Some((i, sx, sy, moved)); continue; }
                    m.grab = None;
                    let Some(f) = m.files.get(i).cloned() else { continue };
                    if moved { save_pos(&f.0, Some((f.2 + rx - sx, f.3 + ry - sy))); m.reload(); } else { m.open_icon(&f.0, f.1); }
                    continue;
                }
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
