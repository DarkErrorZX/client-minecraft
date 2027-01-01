//! Launcherul MayaCraft: fereastra nativa desenata direct, fara browser inauntru, ca sa tina putina memorie.
#![cfg_attr(windows, windows_subsystem = "windows")]
mod app;
mod auth;
mod fail;
mod friends;
mod minecraft;
mod net;
mod pack;
mod site;
mod paint;
mod skin;
mod sys;
mod ui;
mod worlds;

use app::{App, Event};
use std::num::NonZeroU32;
use std::rc::Rc;
use std::sync::Arc;
use std::time::{Duration, Instant};
use ui::Ui;
use winit::application::ApplicationHandler;
use winit::dpi::LogicalSize;
use winit::event::{ElementState, MouseButton, MouseScrollDelta, WindowEvent};
use winit::event_loop::{ActiveEventLoop, ControlFlow, EventLoop};
use winit::keyboard::{Key, ModifiersState, NamedKey};
use winit::window::{CursorIcon, Theme, Window, WindowId};

pub const TITLE: &str = "MayaCraft Launcher";
/// Cat de des se misca ninsoarea si personajul; oprite cand fereastra nu este in fata.
const FRAME: Duration = Duration::from_millis(40);

struct Main {
    app: Arc<App>,
    ui: Ui,
    window: Option<(Rc<Window>, softbuffer::Surface<Rc<Window>, Rc<Window>>)>,
    start: Instant,
    next: Instant,
    /// Cand se citeste din nou lista de prieteni.
    poll: Instant,
    front: bool,
    mods: ModifiersState,
}
impl Main {
    fn draw(&mut self) {
        let Some((w, surface)) = &mut self.window else { return };
        let size = w.inner_size();
        let (Some(a), Some(b)) = (NonZeroU32::new(size.width), NonZeroU32::new(size.height)) else { return };
        if surface.resize(a, b).is_err() {
            return;
        }
        if let Ok(mut buf) = surface.buffer_mut() {
            self.ui.draw(&mut buf, size.width as usize, size.height as usize, w.scale_factor() as f32, self.start.elapsed().as_secs_f32());
            let _ = buf.present();
        }
    }
    fn redraw(&self) {
        if let Some((w, _)) = &self.window {
            w.request_redraw();
        }
    }
}
impl ApplicationHandler<Event> for Main {
    fn resumed(&mut self, el: &ActiveEventLoop) {
        if self.window.is_some() {
            return;
        }
        let a = Window::default_attributes().with_title(TITLE).with_inner_size(LogicalSize::new(1060, 640)).with_min_inner_size(LogicalSize::new(900, 560)).with_theme(Some(Theme::Dark));
        #[cfg(windows)]
        let a = {
            use winit::platform::windows::IconExtWindows;
            a.with_window_icon(winit::window::Icon::from_resource(1, None).ok())
        };
        let w = Rc::new(el.create_window(a).expect("fereastra"));
        let surface = softbuffer::Surface::new(&softbuffer::Context::new(w.clone()).expect("ecran"), w.clone()).expect("ecran");
        self.window = Some((w, surface));
        self.redraw();
    }
    fn user_event(&mut self, el: &ActiveEventLoop, e: Event) {
        match e {
            Event::Redraw => self.redraw(),
            Event::Quit => el.exit(),
        }
    }
    fn about_to_wait(&mut self, el: &ActiveEventLoop) {
        if self.front && self.ui.tab == 0 {
            if Instant::now() >= self.next {
                self.next = Instant::now() + FRAME;
                self.redraw();
            }
            el.set_control_flow(ControlFlow::WaitUntil(self.next));
        } else if self.front && self.ui.on_friends() {
            if Instant::now() >= self.poll {
                self.poll = Instant::now() + Duration::from_secs(60);
                self.ui.poll();
            }
            el.set_control_flow(ControlFlow::WaitUntil(self.poll));
        } else {
            el.set_control_flow(ControlFlow::Wait);
        }
    }
    fn window_event(&mut self, el: &ActiveEventLoop, _: WindowId, e: WindowEvent) {
        match e {
            WindowEvent::CloseRequested => {
                self.app.cancel();
                return el.exit();
            }
            WindowEvent::RedrawRequested => return self.draw(),
            WindowEvent::Focused(f) => self.front = f,
            WindowEvent::ModifiersChanged(m) => self.mods = m.state(),
            WindowEvent::CursorMoved { position, .. } => {
                if let Some((w, _)) = &self.window {
                    let p = position.to_logical::<f32>(w.scale_factor());
                    self.ui.moved((p.x, p.y));
                    w.set_cursor(if self.ui.pointer() { CursorIcon::Pointer } else { CursorIcon::Default });
                }
                // Prima fila se deseneaza oricum la cadrul urmator.
                if self.front && self.ui.tab == 0 {
                    return;
                }
            }
            WindowEvent::CursorLeft { .. } => self.ui.moved((-1.0, -1.0)),
            WindowEvent::MouseInput { state, button: MouseButton::Left, .. } => self.ui.button(state == ElementState::Pressed),
            WindowEvent::MouseWheel { delta, .. } => self.ui.wheel(match delta {
                MouseScrollDelta::LineDelta(_, y) => y * 48.0,
                MouseScrollDelta::PixelDelta(p) => p.y as f32,
            }),
            WindowEvent::KeyboardInput { event, .. } if event.state == ElementState::Pressed => match &event.logical_key {
                Key::Named(NamedKey::Backspace) => self.ui.typing(None),
                Key::Character(t) if !self.mods.control_key() && !self.mods.alt_key() => self.ui.typing(Some(t)),
                Key::Named(NamedKey::Tab) => self.ui.next(self.mods.shift_key()),
                Key::Named(NamedKey::Enter | NamedKey::Space) if !event.repeat => self.ui.enter(),
                Key::Named(NamedKey::ArrowLeft) => self.ui.arrow(-1),
                Key::Named(NamedKey::ArrowRight) => self.ui.arrow(1),
                _ => return,
            },
            _ => {}
        }
        self.redraw();
    }
}

fn main() {
    sys::harden();
    let dir = sys::data_dir();
    let _ = std::fs::create_dir_all(&dir);
    // Un singur launcher pornit: al doilea il aduce in fata pe primul.
    let Ok(lock) = std::fs::File::create(dir.join("pornit.lock")) else { return };
    if lock.try_lock().is_err() {
        return sys::raise();
    }
    let log = dir.join("erori.txt");
    std::panic::set_hook(Box::new(move |p| drop(std::fs::write(&log, format!("{p}")))));
    let el = EventLoop::<Event>::with_user_event().build().expect("fereastra");
    let app = App::new(el.create_proxy());
    let mut m = Main { ui: Ui::new(app.clone()), app, window: None, start: Instant::now(), next: Instant::now(), poll: Instant::now(), front: true, mods: ModifiersState::empty() };
    let _ = el.run_app(&mut m);
}

#[cfg(test)]
mod tests {
    use crate::paint::Fonts;

    #[test]
    fn every_text_has_both_languages_and_glyphs() {
        let (f, src) = (Fonts::new(), concat!(include_str!("app.rs"), include_str!("ui.rs"), include_str!("minecraft.rs"), include_str!("auth.rs"), include_str!("net.rs"), include_str!("site.rs"), include_str!("friends.rs")));
        let mut keys = Vec::new();
        for l in include_str!("../assets/texte.txt").lines() {
            let p: Vec<&str> = l.split(" | ").collect();
            assert_eq!(p.len(), 3, "{l}");
            if let Some(c) = l.chars().find(|c| !f.has(*c)) {
                panic!("fontul nu are {c:?}: {l}");
            }
            let used = src.contains(&format!("\"{}\"", p[0])) || p[0].starts_with("news.") || p[0].strip_prefix("err.").is_some_and(|c| ["NET", "OTHER", "BROKEN", "DISK", "LOCKED"].contains(&c) || src.contains(&format!("\"{c}\"")));
            assert!(used, "nefolosit: {}", p[0]);
            keys.push(p[0]);
        }
        for k in ["APPROVAL", "CHILD", "PLATFORM", "NOTOWNED"] {
            assert!(keys.contains(&format!("err.{k}").as_str()), "{k}");
        }
    }
}
