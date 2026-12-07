import java.awt.Component;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

import com.github.weisj.jsvg.parser.SVGLoader;
import com.github.weisj.jsvg.view.ViewBox;

import fileassociations.Images;

final class IconFiles{
  public static void main(String[] args) throws IOException{
    var svg= Path.of(args[0]);
    var out= Files.createDirectories(Path.of(args[1]));
    Files.write(out.resolve("icon.png"), Images.png(svg, IconFiles::rendered));
    Files.write(out.resolve("icon.ico"), Images.ico(svg, IconFiles::rendered));
    Files.write(out.resolve("icon.icns"), Images.icns(svg, IconFiles::rendered));
  }
  static BufferedImage rendered(Path file, int size){
    try{
      var document= new SVGLoader().load(file.toUri().toURL());
      var image= new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
      var g= image.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      document.render((Component)null, g, new ViewBox(0, 0, size, size));
      g.dispose();
      return image;
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
}
