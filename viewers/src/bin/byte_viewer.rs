#![windows_subsystem = "windows"]
use fltk::{draw, enums::{Align, Color, Font, FrameType}, prelude::*, table::{Table, TableContext}};

fn main() {
  viewers::show(|bytes| {
    let mut table = Table::default();
    table.set_rows(bytes.len().div_ceil(16) as i32);
    table.set_cols(17);
    table.set_row_header(true);
    table.set_row_header_width(100);
    table.set_col_header(true);
    table.set_col_width_all(32);
    table.set_col_width(16, 170);
    table.end();
    table.draw_cell(move |_, context, row, col, x, y, w, h| {
      let line = || bytes.chunks(16).nth(row as usize).unwrap();
      let (text, frame, color) = match context {
        TableContext::ColHeader => (if col == 16 { "text".to_string() } else { format!("{col:X}") }, FrameType::ThinUpBox, Color::Background),
        TableContext::RowHeader => (format!("{:08X}", row * 16), FrameType::ThinUpBox, Color::Background),
        TableContext::Cell if col == 16 => (line().iter().map(|b| if (32..127).contains(b) { *b as char } else { '.' }).collect(), FrameType::FlatBox, Color::White),
        TableContext::Cell => (line().get(col as usize).map(|b| format!("{b:02X}")).unwrap_or_default(), FrameType::FlatBox, if col % 8 < 4 { Color::White } else { Color::from_hex(0xeef3fa) }),
        _ => return,
      };
      draw::push_clip(x, y, w, h);
      draw::draw_box(frame, x, y, w, h, color);
      draw::set_draw_color(Color::Black);
      draw::set_font(Font::Courier, 15);
      draw::draw_text2(&text, x + 4, y, w - 4, h, if col == 16 { Align::Left } else { Align::Center });
      draw::pop_clip();
    });
  });
}
