#![windows_subsystem = "windows"]
use fltk::{enums::Font, prelude::*, text::{TextBuffer, TextDisplay, WrapMode}};

fn main() {
  viewers::show(|bytes| {
    let mut text = TextBuffer::default();
    text.set_text(&String::from_utf8_lossy(&bytes).replace('\0', "\u{fffd}"));
    let mut display = TextDisplay::default();
    display.set_buffer(text);
    display.set_text_font(Font::Courier);
    display.set_text_size(16);
    display.wrap_mode(WrapMode::AtBounds, 0);
  });
}
