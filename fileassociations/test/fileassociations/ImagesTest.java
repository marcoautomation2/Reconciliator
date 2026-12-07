package fileassociations;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BiFunction;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class ImagesTest{
  private static Path redLeftHalf(Path dir){ return redLeftHalf(dir, 512, 512); }
  private static Path redLeftHalf(Path dir, int w, int h){
    var img= new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
    var g= img.createGraphics();
    g.setBackground(new Color(0, 255, 0, 0));
    g.clearRect(0, 0, w, h);
    g.setColor(Color.red);
    g.fillRect(0, 0, w/2, h);
    g.dispose();
    var res= dir.resolve("source.png");
    Util.ofV(() -> ImageIO.write(img, "png", res.toFile()));
    return res;
  }
  private static ByteBuffer ico(Path dir){
    var res= dir.resolve("out.ico");
    Util.write(res, Images.ico(redLeftHalf(dir), (_, _) -> null));
    return ByteBuffer.wrap(Util.of(() -> Files.readAllBytes(res))).order(ByteOrder.LITTLE_ENDIAN);
  }
  @Test void headerAndDirectoryDescribeEightContiguous32BitFrames(@TempDir Path dir){
    var b= ico(dir);
    assertEquals(List.of(0, 1, 8), List.of((int)b.getShort(0), (int)b.getShort(2), (int)b.getShort(4)));
    var offset= 6+16*8;
    for (var i= 0; i < Images.sizes.size(); i += 1){
      var e= 6+16*i;
      var side= Images.sizes.get(i) % 256;
      assertEquals(List.of(side, side, 0, 0, 1, 32, offset), List.of(
        b.get(e)&0xff, b.get(e+1)&0xff, (int)b.get(e+2), (int)b.get(e+3), (int)b.getShort(e+4), (int)b.getShort(e+6), b.getInt(e+12)));
      offset += b.getInt(e+8);
    }
    assertEquals(b.capacity(), offset);
  }
  @Test void theLargestFrameIsAnEmbeddedPng(@TempDir Path dir){
    var b= ico(dir);
    var bytes= Arrays.copyOfRange(b.array(), b.getInt(6+16*7+12), b.capacity());
    assertArrayEquals(new byte[]{(byte)0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n'}, Arrays.copyOf(bytes, 8));
    var img= Util.of(() -> ImageIO.read(new ByteArrayInputStream(bytes)));
    assertEquals(List.of(256, 256), List.of(img.getWidth(), img.getHeight()));
    assertEquals(Color.red.getRGB(), img.getRGB(64, 128));
    assertEquals(0, img.getRGB(192, 128)>>>24);
    assertEquals(0, greenPixels(img));
  }
  @Test void smallerFramesAreBottomUp32BitDibsWithAMatchingAndMask(@TempDir Path dir){
    var b= ico(dir);
    for (var i= 0; i < 7; i += 1){
      var s= Images.sizes.get(i);
      var at= b.getInt(6+16*i+12);
      var maskRow= (s+31)/32*4;
      assertEquals(List.of(40, s, 2*s, 1, 32, 0, 40+4*s*s+maskRow*s), List.of(
        b.getInt(at), b.getInt(at+4), b.getInt(at+8), (int)b.getShort(at+12), (int)b.getShort(at+14), b.getInt(at+16), b.getInt(6+16*i+8)));
      var img= new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
      for (var y= 0; y < s; y += 1){
        for (var x= 0; x < s; x += 1){
          var argb= b.getInt(at+40+4*((s-1-y)*s+x));
          img.setRGB(x, y, argb);
          var masked= (b.get(at+40+4*s*s+(s-1-y)*maskRow+x/8)>>(7-x%8)&1) == 1;
          assertEquals(argb>>>24 == 0, masked);
        }
      }
      assertEquals(Color.red.getRGB(), img.getRGB(s/4, s/2));
      assertEquals(0, img.getRGB(3*s/4, s/2)>>>24);
      assertEquals(0, greenPixels(img));
    }
  }
  @Test void aNonSquarePngIsRejected(@TempDir Path dir){
    var png= redLeftHalf(dir, 512, 384);
    var e= assertThrows(IllegalArgumentException.class, () -> Images.ico(png, (_, _) -> null));
    Err.strCmp("""
The icon "[###]source.png" is 512x384 pixels, but an icon must be square: its width and its height must be equal, for example 256x256.
""", e.getMessage()+"\n");
  }
  @Test void anSvgIsReadThroughTheLambdaOfTheCaller(@TempDir Path dir) throws Exception{
    var svg= dir.resolve("Source.SVG");
    Util.write(svg, "<svg/>");
    var asked= new ArrayList<String>();
    BiFunction<Path,Integer,BufferedImage> reader= (file, size) -> { asked.add(file.getFileName()+" "+size); return Util.of(() -> ImageIO.read(redLeftHalf(dir).toFile())); };
    var png= ImageIO.read(new ByteArrayInputStream(Images.png(svg, reader)));
    assertEquals(256, png.getWidth());
    assertEquals(0xffff0000, png.getRGB(64, 128));
    assertEquals(List.of("Source.SVG 256"), asked);
    assertArrayEquals(Images.ico(redLeftHalf(dir), reader), Images.ico(svg, reader));
    var e= assertThrows(IllegalArgumentException.class, () -> Images.png(svg, (_, _) -> null));
    Err.strCmp("The icon \"[###]Source.SVG\" is not an image: an icon must be a square SVG or PNG image.", e.getMessage());
  }
  @Test void aFileThatIsNotAnImageIsRejected(@TempDir Path dir){
    var png= dir.resolve("source.png");
    Util.ofV(() -> Files.writeString(png, "not an image"));
    var e= assertThrows(IllegalArgumentException.class, () -> Images.png(png, (_, _) -> null));
    Err.strCmp("""
The icon "[###]source.png" is not an image: an icon must be a square SVG or PNG image.
""", e.getMessage()+"\n");
  }
  private static long greenPixels(BufferedImage img){
    return Arrays.stream(img.getRGB(0, 0, img.getWidth(), img.getHeight(), null, 0, img.getWidth()))
      .filter(c -> c>>>24 != 0 && (c>>8&0xff) != 0).count();
  }
}
