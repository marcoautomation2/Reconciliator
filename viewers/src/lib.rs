use fltk::{app, enums::{Color, Font, FrameType}, frame::Frame, group::Flex, output::MultilineOutput, prelude::*, window::Window};
use std::{env, fs, path::PathBuf};

pub fn show(body: fn(Vec<u8>)) {
  let app = app::App::default().with_scheme(app::Scheme::Gtk);
  let name = env::current_exe().unwrap().file_stem().unwrap().to_string_lossy().into_owned();
  let files: Vec<PathBuf> = env::args_os().skip(1).map(PathBuf::from).collect();
  let mut window = Window::default().with_size(820, 600).with_label(&name).center_screen();
  let mut column = Flex::default_fill().column();
  let mut band = Frame::default().with_label(&name);
  band.set_frame(FrameType::FlatBox);
  band.set_color(Color::from_hex(match name.as_bytes().last() { Some(b'1') => 0x1f6fd0, Some(b'2') => 0x2a8a3e, _ => 0xc2560a }));
  band.set_label_color(Color::White);
  band.set_label_font(Font::HelveticaBold);
  band.set_label_size(24);
  column.fixed(&band, 48);
  let mut arguments = MultilineOutput::default();
  arguments.set_value(&files.iter().map(|f| f.to_string_lossy()).collect::<Vec<_>>().join("\n"));
  column.fixed(&arguments, 10 + 18 * files.len().clamp(1, 8) as i32);
  body(files.first().map(|f| fs::read(f).unwrap_or_else(|e| e.to_string().into_bytes())).unwrap_or_default());
  column.end();
  window.end();
  window.make_resizable(true);
  window.show();
  app.run().unwrap();
}
