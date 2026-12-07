package fileassociations;

import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import javax.imageio.ImageIO;

final class Images{
  static final List<Integer> icoSizes= List.of(16, 20, 24, 32, 40, 48, 64, 256);
  static final List<Map.Entry<String,Integer>> icnsTypes= List.of(Map.entry("icp4", 16), Map.entry("icp5", 32), Map.entry("icp6", 64), Map.entry("ic07", 128), Map.entry("ic08", 256),
    Map.entry("ic09", 512), Map.entry("ic10", 1024), Map.entry("ic11", 32), Map.entry("ic12", 64), Map.entry("ic13", 256), Map.entry("ic14", 512));
  static Optional<String> wrong(Path picture){
    if (!Files.isRegularFile(picture)){ return Optional.of("is not a file"); }
    if (isSvg(picture)){ return Optional.empty(); }
    if (!picture.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png")){ return Optional.of("is neither an SVG file nor a PNG file"); }
    var image= read(picture);
    if (image == null){ return Optional.of("is a PNG file that can not be read"); }
    if (image.getWidth() != image.getHeight()){ return Optional.of("is a PNG image of "+image.getWidth()+"x"+image.getHeight()+" pixels, and a picture must be square"); }
    return Optional.empty();
  }
  static byte[] png(FileAssociations fa, Path picture, int size){
    if (isSvg(picture)){ return fa.svgToPng().apply(picture, size); }
    return png(scaled(read(picture), size));
  }
  static byte[] ico(FileAssociations fa, Path picture){ return (isSvg(picture) ? fa.svgToIco() : fa.pngToIco()).apply(picture, icoSizes); }
  static byte[] icns(FileAssociations fa, Path picture){
    var out= new ByteArrayOutputStream();
    for (var t : icnsTypes){
      var png= png(fa, picture, t.getValue());
      out.writeBytes(ByteBuffer.allocate(8).put(t.getKey().getBytes(StandardCharsets.US_ASCII)).putInt(8 + png.length).array());
      out.writeBytes(png);
    }
    var body= out.toByteArray();
    return ByteBuffer.allocate(8 + body.length).put("icns".getBytes(StandardCharsets.US_ASCII)).putInt(8 + body.length).put(body).array();
  }
  private static boolean isSvg(Path picture){ return picture.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".svg"); }
  private static BufferedImage read(Path picture){
    return Util.of(() -> { try (var in= Files.newInputStream(picture)){ return ImageIO.read(in); } });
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
  private static byte[] png(BufferedImage img){
    var out= new ByteArrayOutputStream();
    var written= Util.of(() -> ImageIO.write(img, "png", out));
    assert written;
    return out.toByteArray();
  }
}
