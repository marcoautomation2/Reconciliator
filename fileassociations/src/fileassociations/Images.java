package fileassociations;

import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.function.BiFunction;

import javax.imageio.ImageIO;

public final class Images{
  public static final List<Integer> sizes= List.of(16, 20, 24, 32, 40, 48, 64, 256);
  public static byte[] png(Path image, BiFunction<Path,Integer,BufferedImage> svg){ return png(scaled(read(image, svg), 256)); }
  public static byte[] ico(Path image, BiFunction<Path,Integer,BufferedImage> svg){ return ico(read(image, svg)); }
  public static byte[] icns(Path image, BiFunction<Path,Integer,BufferedImage> svg){ return icns(png(image, svg)); }
  static byte[] icns(byte[] png){
    return ByteBuffer.allocate(16 + png.length).put("icns".getBytes(StandardCharsets.UTF_8)).putInt(16 + png.length).put("ic08".getBytes(StandardCharsets.UTF_8)).putInt(8 + png.length).put(png).array();
  }
  static byte[] ico(byte[] png){ return ico(Util.of(() -> ImageIO.read(new ByteArrayInputStream(png)))); }
  private static byte[] ico(BufferedImage src){
    var frames= sizes.stream().map(s -> frame(scaled(src, s))).toList();
    var header= ByteBuffer.allocate(6 + 16*sizes.size()).order(ByteOrder.LITTLE_ENDIAN);
    header.putShort((short)0).putShort((short)1).putShort((short)sizes.size());
    var offset= header.capacity();
    for (var i= 0; i < sizes.size(); i += 1){
      var s= sizes.get(i);
      header.put((byte)s.intValue()).put((byte)s.intValue()).put((byte)0).put((byte)0)
        .putShort((short)1).putShort((short)32).putInt(frames.get(i).length).putInt(offset);
      offset += frames.get(i).length;
    }
    var out= new ByteArrayOutputStream();
    out.writeBytes(header.array());
    frames.forEach(out::writeBytes);
    return out.toByteArray();
  }
  private static BufferedImage read(Path image, BiFunction<Path,Integer,BufferedImage> svg){
    var isSvg= image.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".svg");
    var src= isSvg ? svg.apply(image, 256) : Util.of(() -> ImageIO.read(image.toFile()));
    Util.check(src != null, "The icon \""+image+"\" is not an image: an icon must be a square SVG or PNG image.");
    Util.check(src.getWidth() == src.getHeight(), "The icon \""+image+"\" is "+src.getWidth()+"x"+src.getHeight()
      +" pixels, but an icon must be square: its width and its height must be equal, for example 256x256.");
    return src;
  }
  private static BufferedImage scaled(BufferedImage img, int size){
    var res= img;
    while (res.getWidth() > 2*size){ res = draw(res, res.getWidth() / 2); }
    return draw(res, size);
  }
  private static BufferedImage draw(BufferedImage img, int size){
    var res= new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
    var g= res.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
    g.drawImage(img, 0, 0, size, size, null);
    g.dispose();
    return res;
  }
  private static byte[] frame(BufferedImage img){
    if (img.getWidth() == 256){ return png(img); }
    var s= img.getWidth();
    var maskRow= (s + 31) / 32 * 4;
    var b= ByteBuffer.allocate(40 + s*s*4 + maskRow*s).order(ByteOrder.LITTLE_ENDIAN);
    b.putInt(40).putInt(s).putInt(2 * s).putShort((short)1).putShort((short)32)
      .putInt(0).putInt(s*s*4 + maskRow*s).putInt(0).putInt(0).putInt(0).putInt(0);
    for (var y= 0; y < s; y += 1){
      for (var x= 0; x < s; x += 1){ b.putInt(img.getRGB(x, s - 1 - y)); }
    }
    for (var y= 0; y < s; y += 1){
      var row= new byte[maskRow];
      for (var x= 0; x < s; x += 1){
        if (img.getRGB(x, s - 1 - y)>>>24 == 0){ row[x / 8] |= (byte)(0x80 >> (x % 8)); }
      }
      b.put(row);
    }
    return b.array();
  }
  private static byte[] png(BufferedImage img){
    var out= new ByteArrayOutputStream();
    var written= Util.of(() -> ImageIO.write(img, "png", out));
    assert written;
    return out.toByteArray();
  }
}
