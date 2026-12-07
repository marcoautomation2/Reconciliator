import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import csvexample.Icons;
import fileassociations.FileAssociations;

final class IconFiles{
  public static void main(String[] args) throws IOException{
    var svg= Path.of(args[0]);
    var out= Files.createDirectories(Path.of(args[1]));
    var png= Icons.svgToPng(svg, 256).orElseThrow();
    Files.write(out.resolve("icon.png"), png);
    Files.write(out.resolve("icon.ico"), Icons.svgToIco(svg, FileAssociations.windowsIconSizes).orElseThrow());
    Files.write(out.resolve("icon.icns"), ByteBuffer.allocate(16 + png.length).put("icns".getBytes(StandardCharsets.US_ASCII)).putInt(16 + png.length).put("ic08".getBytes(StandardCharsets.US_ASCII)).putInt(8 + png.length).put(png).array());
  }
}
