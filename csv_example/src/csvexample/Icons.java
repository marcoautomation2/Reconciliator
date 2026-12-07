package csvexample;

import java.awt.Component;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.function.IntFunction;

import javax.imageio.ImageIO;

import com.github.weisj.jsvg.SVGDocument;
import com.github.weisj.jsvg.parser.SVGLoader;
import com.github.weisj.jsvg.view.ViewBox;

public final class Icons{
  public static Optional<byte[]> svgToPng(Path svg, int size){ return rendered(url(svg), size).map(Icons::png); }
  public static Optional<byte[]> svgToIco(Path svg, List<Integer> sizes){ return rendered(url(svg), sizes.getFirst()).map(_ -> ico(sizes, s -> rendered(url(svg), s).orElseThrow())); }
  public static Optional<byte[]> pngToIco(Path png, List<Integer> sizes){
    try (var in= Files.newInputStream(png)){ return Optional.ofNullable(ImageIO.read(in)).map(image -> ico(sizes, s -> scaled(image, s))); }
    catch (IOException _){ return Optional.empty(); }
  }
  static Optional<BufferedImage> rendered(URL svg, int size){ return Optional.ofNullable(new SVGLoader().load(svg)).map(d -> drawn(d, size)); }
  private static BufferedImage drawn(SVGDocument document, int size){
    var image= new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
    var g= image.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    document.render((Component)null, g, new ViewBox(0, 0, size, size));
    g.dispose();
    return image;
  }
  private static URL url(Path file){
    try{ return file.toUri().toURL(); }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  private static BufferedImage scaled(BufferedImage img, int size){
    var res= new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
    var g= res.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    g.drawImage(img, 0, 0, size, size, null);
    g.dispose();
    return res;
  }
  private static byte[] ico(List<Integer> sizes, IntFunction<BufferedImage> image){
    var frames= sizes.stream().map(s -> frame(image.apply(s))).toList();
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
    try{ ImageIO.write(img, "png", out); }
    catch (IOException e){ throw new UncheckedIOException(e); }
    return out.toByteArray();
  }
}
