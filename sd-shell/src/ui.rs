use crate::x::*;
use std::sync::atomic::{AtomicUsize, Ordering::Relaxed};
pub static THEME: AtomicUsize = AtomicUsize::new(0);
pub static DARK: AtomicUsize = AtomicUsize::new(0);
pub static H12: AtomicUsize = AtomicUsize::new(0);
pub const THEMES: [(&str, u32, u32, u32); 4] = [("Senja", 0x14225c, 0x6a48b8, 0xf2946b), ("Laut", 0x041c32, 0x0a6fb5, 0x7fe0e8), ("Hutan", 0x0b2618, 0x2f7d4f, 0xd8e08a), ("Grafit", 0x0e0e10, 0x3a3a40, 0x8e8e96)];
static ICONS: std::sync::Mutex<std::collections::BTreeMap<String, Vec<u8>>> = std::sync::Mutex::new(std::collections::BTreeMap::new());
/// Ubah ikon asli aplikasi jadi RGBA 52x52 lewat ImageMagick; hasilnya disimpan di memori.
pub fn load_icon(name: &str, icon: &str) {
    if ICONS.lock().unwrap().contains_key(name) { return; }
    let path = if icon.starts_with('/') { Some(icon.to_string()) } else {
        let (svg, png) = (format!("{icon}.svg"), format!("{icon}.png"));
        let out = std::process::Command::new("find").args(["/usr/share/icons", "/usr/share/pixmaps", "-name", &svg, "-o", "-name", &png]).output();
        let found = out.map(|o| String::from_utf8_lossy(&o.stdout).into_owned()).unwrap_or_default();
        ["scalable", "256", "128", "96", "64", "48", ""].iter().find_map(|k| found.lines().find(|l| l.contains(k))).map(String::from)
    };
    let raw = path.and_then(|p| std::process::Command::new("magick")
        .args(["-background", "none", "-density", "192", &p, "-resize", "52x52", "-gravity", "center", "-extent", "52x52", "-depth", "8", "rgba:-"])
        .output().ok()).map(|o| o.stdout).unwrap_or_default();
    ICONS.lock().unwrap().insert(name.to_string(), raw);
}
pub fn fit(s: &str, max: i32) -> String {
    if width(s) <= max { return s.to_string(); }
    let mut t = s.to_string();
    while !t.is_empty() && width(&t) + width("..") > max { t.pop(); }
    t + ".."
}
type Art = Option<(u32, u32, &'static [(u8, u8, u8, u8)])>;
fn art(name: &str) -> Art {
    match name {
        "File" => Some((0x6fd3ff, 0x0a7aff, &[(20,32,40,32),(40,32,48,40),(48,40,80,40),(80,40,80,74),(80,74,20,74),(20,74,20,32)])),
        "Catatan" => Some((0xffe27a, 0xf0a500, &[(28,34,72,34),(28,50,72,50),(28,66,56,66)])),
        "Kalkulator" => Some((0x6b6b72, 0x2c2c2e, &[(24,34,42,34),(33,25,33,43),(58,34,76,34),(26,58,40,72),(40,58,26,72),(58,60,76,60),(58,72,76,72)])),
        "Arsip" => Some((0xd9b38c, 0x8a5a2b, &[(22,26,78,26),(78,26,78,38),(78,38,22,38),(22,38,22,26),(28,38,28,76),(28,76,72,76),(72,76,72,38),(42,52,58,52)])),
        "Dokumen" => Some((0xff8a80, 0xd93025, &[(30,20,58,20),(58,20,72,34),(72,34,72,80),(72,80,30,80),(30,80,30,20),(40,48,62,48),(40,62,62,62)])),
        "Foto" => Some((0x9be7a0, 0x1f9d45, &[(18,72,40,44),(40,44,54,62),(54,62,64,52),(64,52,82,72),(82,72,18,72),(64,29,68,29)])),
        "Setting" => Some((0xb8b8c0, 0x5c5c64, &[(50,20,50,33),(50,67,50,80),(20,50,33,50),(67,50,80,50),(29,29,38,38),(62,62,71,71),(71,29,62,38),(38,62,29,71),(42,34,58,34),(58,34,66,42),(66,42,66,58),(66,58,58,66),(58,66,42,66),(42,66,34,58),(34,58,34,42),(34,42,42,34)])),
        _ => None,
    }
}
pub fn mix(a: u32, b: u32, t: u32) -> u32 {
    (0..3).fold(0, |o, k| { let s = k * 8; o | ((((a >> s) & 255) * (255 - t) + ((b >> s) & 255) * t) / 255) << s })
}
fn aa(d: f32) -> u32 { (d.clamp(0.0, 1.0) * 255.0) as u32 }
/// Wallpaper gradasi dengan gelombang; dipakai juga sebagai "kaca buram" menu bar dan dock.
pub fn wall(x: i32, y: i32, sw: i32, sh: i32) -> u32 {
    let (u, v) = (x as f32 / sw as f32, y as f32 / sh as f32);
    let t = u * 0.35 + v * 0.65;
    let (_, c0, c1, c2) = THEMES[THEME.load(Relaxed) % 4];
    let mut c = if t < 0.5 { mix(c0, c1, aa(t * 2.0)) } else { mix(c1, c2, aa(t * 2.0 - 1.0)) };
    for (base, phase, color, alpha) in [(0.48, 0.4, c1, 90), (0.64, 2.3, c2, 70), (0.82, 4.1, c0, 150)] {
        let line = (base + 0.12 * (u * 5.0 + phase).sin()) * sh as f32;
        c = mix(c, color, aa((y as f32 - line) / 1.5) * alpha / 255);
    }
    c
}
/// Jarak ke ruas garis, untuk gambar ikon.
fn seg(u: f32, v: f32, a: (f32, f32), b: (f32, f32)) -> f32 {
    let (dx, dy) = (b.0 - a.0, b.1 - a.1);
    let t = (((u - a.0) * dx + (v - a.1) * dy) / (dx * dx + dy * dy)).clamp(0.0, 1.0);
    (u - a.0 - t * dx).hypot(v - a.1 - t * dy)
}
impl X {
    pub fn image(&mut self, d: u32, x: i32, y: i32, w: i32, h: i32, f: impl Fn(i32, i32) -> u32) {
        let step = (200_000 / (w * 4)).max(1); // batas ukuran permintaan X11
        for top in (0..h).step_by(step as usize) {
            let n = step.min(h - top);
            let mut img = Vec::with_capacity((w * n * 4) as usize);
            for r in top..top + n { for c in 0..w { img.extend(f(c, r).to_le_bytes()); } }
            let gc = self.gc;
            self.req(72, 2, &[d, gc, xy(w, n), xy(x, y + top), 0x1800], &img);
        }
    }
    /// Teks di atas latar apa pun; `bg` memakai koordinat jendela.
    pub fn text(&mut self, win: u32, x: i32, y: i32, max: i32, s: &str, bg: &dyn Fn(i32, i32) -> u32, fg: u32) {
        let w = width(s).min(max);
        if w <= 0 { return; }
        let mut a = vec![0u8; (w * 22) as usize];
        let mut at = 0;
        for g in s.chars().map(glyph) {
            for row in 0..22 { for col in 0..(g[0] as i32).min(w - at) { a[(row * w + at + col) as usize] = g[1 + (row * 20 + col) as usize]; } }
            at += g[0] as i32;
            if at >= w { break; }
        }
        self.image(win, x, y, w, 22, |c, r| mix(bg(x + c, y + r), fg, a[(r * w + c) as usize] as u32));
    }
    pub fn disc(&mut self, win: u32, x: i32, y: i32, d: i32, color: u32, bg: &dyn Fn(i32, i32) -> u32) {
        let h = d as f32 / 2.0;
        self.image(win, x, y, d, d, |c, r| mix(bg(x + c, y + r), color, aa(h - (c as f32 + 0.5 - h).hypot(r as f32 + 0.5 - h) + 0.5)));
    }
    /// Ikon "squircle" 52px: Launchpad, Terminal, Browser digambar; aplikasi lain huruf awal.
    pub fn icon(&mut self, win: u32, x: i32, y: i32, name: &str, bg: &dyn Fn(i32, i32) -> u32) {
        let g = glyph(name.chars().next().unwrap_or('?').to_ascii_uppercase());
        let real = ICONS.lock().unwrap().get(name).filter(|p| p.len() == 52 * 52 * 4).cloned();
        if let Some(p) = real {
            self.image(win, x, y, 52, 52, |c, r| {
                let i = ((r * 52 + c) * 4) as usize;
                mix(bg(x + c, y + r), u32::from_le_bytes([p[i + 2], p[i + 1], p[i], 0]), p[i + 3] as u32)
            });
            return;
        }
        let a = art(name);
        let (top, bottom) = match name {
            "#" => (0xf4f4f7, 0xc9c9d1),
            "Terminal" => (0x46464c, 0x121214),
            "Browser" => (0x3fc1ff, 0x0a5fe0),
            _ if a.is_some() => a.map_or((0, 0), |a| (a.0, a.1)),
            _ => [(0x6fd3ff, 0x0a7aff), (0x7ee08a, 0x1f9d45), (0xffc55c, 0xf07800), (0xd99bff, 0x8b3fd1), (0xff8a80, 0xe0342b)][name.bytes().map(|b| b as usize).sum::<usize>() % 5],
        };
        let ox = (52 - g[0] as i32 * 2) / 2;
        self.image(win, x, y, 52, 52, |c, r| {
            let (u, v) = ((c as f32 + 0.5) / 52.0, (r as f32 + 0.5) / 52.0);
            let mut p = mix(top, bottom, aa(v));
            let line = |d: f32, t: f32| aa((t - d) * 52.0 + 0.5);
            match name {
                "#" => for (k, color) in [0xff453a, 0xff9f0a, 0xffd60a, 0x30d158, 0x64d2ff, 0x0a84ff, 0x5e5ce6, 0xbf5af2, 0xff375f].into_iter().enumerate() {
                    let (cx, cy) = (0.25 + (k % 3) as f32 * 0.25, 0.25 + (k / 3) as f32 * 0.25);
                    p = mix(p, color, line((u - cx).hypot(v - cy), 0.09));
                },
                "Terminal" => {
                    let d = seg(u, v, (0.2, 0.26), (0.37, 0.4)).min(seg(u, v, (0.37, 0.4), (0.2, 0.54))).min(seg(u, v, (0.45, 0.56), (0.68, 0.56)));
                    p = mix(p, 0xffffff, line(d, 0.038));
                }
                "Browser" => {
                    let (dx, dy) = (u - 0.5, v - 0.5);
                    let ring = (dx.hypot(dy) - 0.32).abs();
                    let meridian = ((dx / 0.45).hypot(dy) - 0.32).abs() * 0.7;
                    let equator = seg(u, v, (0.18, 0.5), (0.82, 0.5));
                    p = mix(p, 0xffffff, line(ring.min(meridian).min(equator), 0.026));
                }
                _ if a.is_some() => {
                    let pt = |x: u8, y: u8| (x as f32 / 100.0, y as f32 / 100.0);
                    let d = a.map_or(&[][..], |a| a.2).iter().fold(9.0f32, |m, &(x1, y1, x2, y2)| m.min(seg(u, v, pt(x1, y1), pt(x2, y2))));
                    p = mix(p, 0xffffff, line(d, 0.034));
                }
                _ => {
                    let (gx, gy) = ((c - ox) / 2, (r - 6) / 2);
                    if c >= ox && gx < g[0] as i32 && r >= 6 && gy < 22 { p = mix(p, 0xffffff, g[1 + (gy * 20 + gx) as usize] as u32); }
                }
            }
            let d = ((u * 2.0 - 1.0).abs().powi(5) + (v * 2.0 - 1.0).abs().powi(5)).powf(0.2);
            mix(bg(x + c, y + r), p, aa((1.0 - d) * 26.0 + 0.5))
        });
    }
    pub fn wallpaper(&mut self, files: &[(String, bool, i32, i32)]) {
        let (pm, root, sw, sh) = (self.id(), self.root, self.sw, self.sh);
        self.req(53, 24, &[pm, root, xy(sw, sh)], &[]);
        self.image(pm, 0, 0, sw, sh, |x, y| wall(x, y, sw, sh));
        for (name, dir, x, y) in files {
            let (x, y) = (*x, *y);
            let bg = move |x: i32, y: i32| wall(x, y, sw, sh);
            self.icon(pm, x + 22, y, if *dir { "File" } else { "Dokumen" }, &bg);
            let name = fit(name, 92);
            self.text(pm, x + (96 - width(&name)) / 2, y + 56, 92, &name, &bg, 0xffffff);
        }
        self.req(2, 0, &[root, 1, pm], &[]);
        self.req(61, 0, &[root, 0, 0], &[]);
        self.req(54, 0, &[pm], &[]);
    }
    pub fn shape_op(&mut self) -> u8 {
        self.req(98, 0, &[5], b"SHAPE");
        self.reply().map_or(0, |p| if p[8] == 1 { p[9] } else { 0 })
    }
    /// Sudut membulat lewat ekstensi SHAPE
    pub fn round(&mut self, op: u8, win: u32, w: i32, h: i32, r: i32) {
        if op == 0 { return; }
        let mut v = vec![0, win, 0, xy(0, r), xy(w, h - 2 * r)];
        for i in 0..r {
            let n = r - ((r * r - (r - i) * (r - i)) as f32).sqrt() as i32;
            for y in [i, h - 1 - i] { v.extend([xy(n, y), xy(w - 2 * n, 1)]); }
        }
        self.req(op, 1, &v, &[]);
    }
    pub fn size(&mut self, win: u32) -> (i32, i32) {
        self.req(14, 0, &[win], &[]);
        self.reply().map_or((0, 0), |p| (u16at(&p, 16), u16at(&p, 18)))
    }
    /// ICCCM: beri tahu aplikasi posisinya di layar, supaya menunya muncul di tempat yang benar
    pub fn notify(&mut self, id: u32, x: i32, y: i32, w: i32, h: i32) {
        let mut ev = vec![22, 0, 0, 0];
        for n in [id, id, 0, xy(x, y), xy(w, h), 0, 0] { ev.extend(n.to_le_bytes()); }
        self.req(25, 0, &[id, 0x20000], &ev);
    }
}
