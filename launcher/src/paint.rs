use ab_glyph::{Font, FontRef, PxScale, ScaleFont};
use std::collections::HashMap;

static MONO: &[u8] = include_bytes!("../assets/monocraft.ttf");

#[derive(Clone, Copy, PartialEq, Default)]
pub struct Rect(pub f32, pub f32, pub f32, pub f32);
impl Rect {
    pub fn has(&self, p: (f32, f32)) -> bool {
        p.0 >= self.0 && p.1 >= self.1 && p.0 < self.0 + self.2 && p.1 < self.1 + self.3
    }
    pub fn grow(self, n: f32) -> Rect {
        Rect(self.0 - n, self.1 - n, self.2 + 2.0 * n, self.3 + 2.0 * n)
    }
}
pub struct Image {
    pub w: usize,
    pub h: usize,
    /// 0xAARRGGBB
    pub px: Vec<u32>,
}
impl Image {
    pub fn load(b: &[u8]) -> Image {
        Image::of(image::load_from_memory(b).expect("imagine din program"))
    }
    /// PNG venit din afara programului; None daca este stricat sau mai mare de max.
    pub fn read(b: &[u8], max: u32) -> Option<Image> {
        let mut r = image::ImageReader::with_format(std::io::Cursor::new(b), image::ImageFormat::Png);
        let mut limits = image::Limits::default();
        (limits.max_image_width, limits.max_image_height) = (Some(max), Some(max));
        r.limits(limits);
        r.decode().ok().map(Image::of)
    }
    /// O bucata din imagine.
    pub fn cut(&self, x: usize, y: usize, w: usize, h: usize) -> Option<Image> {
        (x + w <= self.w && y + h <= self.h).then(|| Image { w, h, px: (y..y + h).flat_map(|y| &self.px[y * self.w + x..y * self.w + x + w]).copied().collect() })
    }
    fn of(i: image::DynamicImage) -> Image {
        let i = i.into_rgba8();
        let px = i.pixels().map(|p| u32::from_be_bytes([p[3], p[0], p[1], p[2]])).collect();
        Image { w: i.width() as usize, h: i.height() as usize, px }
    }
    /// Culoarea medie a zonei care ajunge intr-un pixel, ca micsorarea sa nu lase zimti.
    pub fn area(&self, x0: f32, y0: f32, x1: f32, y1: f32) -> u32 {
        let (xa, ya) = ((x0.max(0.0) as usize).min(self.w - 1), (y0.max(0.0) as usize).min(self.h - 1));
        let (xb, yb) = ((x1.ceil() as usize).clamp(xa + 1, self.w), (y1.ceil() as usize).clamp(ya + 1, self.h));
        let (mut s, mut n) = ([0u32; 4], 0);
        for y in ya..yb {
            for p in &self.px[y * self.w + xa..y * self.w + xb] {
                let a = p >> 24;
                s[0] += a;
                (1..4).for_each(|i| s[i] += (p >> (24 - 8 * i) & 255) * a);
                n += 1;
            }
        }
        if s[0] == 0 { 0 } else { (s[0] / n) << 24 | (s[1] / s[0]) << 16 | (s[2] / s[0]) << 8 | s[3] / s[0] }
    }
}

pub fn mix(under: u32, over: u32, a: u32) -> u32 {
    let c = |s: u32| ((under >> s & 255) * (255 - a) + (over >> s & 255) * a + 127) / 255 << s;
    c(16) | c(8) | c(0)
}

struct Glyph {
    x: i32,
    y: i32,
    w: usize,
    a: Vec<u8>,
}
pub struct Fonts {
    font: FontRef<'static>,
    glyphs: HashMap<(char, u32), Glyph>,
}
impl Fonts {
    pub fn new() -> Fonts {
        Fonts { font: FontRef::try_from_slice(MONO).expect("fontul din program"), glyphs: HashMap::new() }
    }
    #[cfg(test)]
    pub fn has(&self, c: char) -> bool {
        self.font.glyph_id(c).0 != 0
    }
}

pub struct Canvas<'a> {
    pub px: &'a mut [u32],
    pub w: usize,
    pub h: usize,
    /// Pixeli pe punct.
    pub s: f32,
    pub fonts: &'a mut Fonts,
    pub clip: Rect,
}
impl Canvas<'_> {
    fn bounds(&self, r: Rect) -> (usize, usize, usize, usize) {
        let e = |v: f32, m: usize| ((v * self.s).round().max(0.0) as usize).min(m);
        let c = self.clip;
        (e(r.0.max(c.0), self.w), e(r.1.max(c.1), self.h), e((r.0 + r.2).min(c.0 + c.2), self.w), e((r.1 + r.3).min(c.1 + c.3), self.h))
    }
    pub fn fill(&mut self, r: Rect, color: u32) {
        self.blend(r, color, 255);
    }
    pub fn blend(&mut self, r: Rect, color: u32, a: u32) {
        let (x0, y0, x1, y1) = self.bounds(r);
        for y in y0..y1 {
            for p in self.px[y * self.w..].get_mut(x0..x1.max(x0)).into_iter().flatten() {
                *p = if a == 255 { color } else { mix(*p, color, a) };
            }
        }
    }
    /// Buton in relief, ca in Minecraft.
    pub fn block(&mut self, r: Rect, color: u32, hover: bool) {
        let c = if hover { mix(color, 0xFFFFFF, 34) } else { color };
        let edge = if r.3 > 50.0 { 5.0 } else { 3.0 };
        self.fill(r, 0x05070D);
        let i = r.grow(-2.0);
        self.fill(i, c);
        self.fill(Rect(i.0, i.1, i.2, edge - 1.0), mix(c, 0xFFFFFF, 70));
        self.fill(Rect(i.0, i.1 + i.3 - edge, i.2, edge), mix(c, 0, 90));
    }
    pub fn image(&mut self, i: &Image, r: Rect, a: u32) {
        let (x0, y0) = ((r.0 * self.s).round(), (r.1 * self.s).round());
        let (w, h) = ((r.2 * self.s).round().max(1.0), (r.3 * self.s).round().max(1.0));
        let (cx0, cy0, cx1, cy1) = self.bounds(r);
        let (kx, ky) = (i.w as f32 / w, i.h as f32 / h);
        for y in cy0..cy1 {
            for x in cx0..cx1 {
                let (u, v) = ((x as f32 - x0) * kx, (y as f32 - y0) * ky);
                let p = i.area(u, v, u + kx.min(1.0) * 0.01 + (kx - 1.0).max(0.0), v + ky.min(1.0) * 0.01 + (ky - 1.0).max(0.0));
                let d = &mut self.px[y * self.w + x];
                *d = mix(*d, p, (p >> 24) * a / 255);
            }
        }
    }
    pub fn width(&self, size: f32, t: &str) -> f32 {
        let f = self.fonts.font.as_scaled(PxScale::from((size * self.s).round()));
        t.chars().map(|c| f.h_advance(f.glyph_id(c))).sum::<f32>() / self.s
    }
    /// Scrie un rand; y este marginea de sus.
    pub fn text(&mut self, size: f32, x: f32, y: f32, color: u32, t: &str) {
        let px = (size * self.s).round();
        let f = self.fonts.font.as_scaled(PxScale::from(px));
        let (mut at, base) = (x * self.s, (y * self.s + f.ascent()).round() as i32);
        let (x0, y0, x1, y1) = self.bounds(self.clip);
        for c in t.chars() {
            let g = self.fonts.glyphs.entry((c, px as u32)).or_insert_with(|| {
                let Some(o) = self.fonts.font.outline_glyph(f.glyph_id(c).with_scale(PxScale::from(px))) else { return Glyph { x: 0, y: 0, w: 1, a: Vec::new() } };
                let b = o.px_bounds();
                let w = b.width() as usize;
                let mut a = vec![0; w * b.height() as usize];
                o.draw(|x, y, v| if let Some(p) = a.get_mut(y as usize * w + x as usize) { *p = (v * 255.0) as u8 });
                Glyph { x: b.min.x as i32, y: b.min.y as i32, w: w.max(1), a }
            });
            for (i, a) in g.a.iter().enumerate().filter(|(_, a)| **a > 0) {
                let (px, py) = (at.round() as i32 + g.x + (i % g.w) as i32, base + g.y + (i / g.w) as i32);
                if px >= x0 as i32 && py >= y0 as i32 && px < x1 as i32 && py < y1 as i32 {
                    let d = &mut self.px[py as usize * self.w + px as usize];
                    *d = mix(*d, color, *a as u32);
                }
            }
            at += f.h_advance(f.glyph_id(c));
        }
    }
    pub fn center(&mut self, size: f32, r: Rect, color: u32, t: &str) {
        let w = self.width(size, t);
        self.text(size, r.0 + (r.2 - w) / 2.0, r.1 + (r.3 - size) / 2.0 - size * 0.06, color, t);
    }
    pub fn cut(&self, size: f32, max: f32, t: &str) -> String {
        if self.width(size, t) <= max {
            return t.into();
        }
        let mut s = String::new();
        for c in t.chars() {
            if self.width(size, &s) + self.width(size, "M...") > max {
                break;
            }
            s.push(c);
        }
        s + "..."
    }
    pub fn wrap(&self, size: f32, max: f32, t: &str) -> Vec<String> {
        let mut out = vec![String::new()];
        for w in t.split(' ') {
            let l = out.last_mut().unwrap();
            let next = if l.is_empty() { w.to_string() } else { format!("{l} {w}") };
            if l.is_empty() || self.width(size, &next) <= max { *l = next } else { out.push(w.into()) }
        }
        out
    }
    /// Scrie pe mai multe randuri si intoarce unde s-a terminat.
    pub fn para(&mut self, size: f32, x: f32, mut y: f32, max: f32, color: u32, t: &str) -> f32 {
        for l in self.wrap(size, max, t) {
            self.text(size, x, y, color, &l);
            y += size * 1.5;
        }
        y
    }
}
