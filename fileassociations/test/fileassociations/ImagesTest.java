package fileassociations;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class ImagesTest{
  @TempDir Path tmp;
  Rig rig;
  @BeforeEach void desk(){ rig = new Rig(tmp); }
  @AfterEach void restored(){ rig.close(); }
  @Test void aPngPictureIsScaledToEachSize(){
    var picture= rig.picture(0xff0000);
    for (var size : List.of(16, 256)){
      var png= Util.of(() -> ImageIO.read(new ByteArrayInputStream(Images.pngs(rig.fa(true), picture, List.of(size)).map(List::getFirst).orElseThrow())));
      assertEquals(List.of(size, size, Color.red.getRGB()), List.of(png.getWidth(), png.getHeight(), png.getRGB(size / 2, size / 2)));
    }
  }
  @Test void makingAnIconTwiceGivesTheSameBytes(){
    var picture= rig.picture(0x00ff00);
    assertArrayEquals(Images.pngs(rig.fa(true), picture, List.of(48)).map(List::getFirst).orElseThrow(), Images.pngs(rig.fa(true), picture, List.of(48)).map(List::getFirst).orElseThrow());
    assertArrayEquals(Images.icns(rig.fa(true), picture).orElseThrow(), Images.icns(rig.fa(true), picture).orElseThrow());
  }
  @Test void anSvgPictureAndAnIcoAreMadeByTheLambdasOfTheCaller(){
    var svg= rig.svg(0x0000ff);
    var png= rig.picture(0x0000ff);
    var asked= new ArrayList<String>();
    var fa= new FileAssociations((_, _) -> null, (_, _, _, _) -> null, (_, _) -> null, (_, _) -> null, (_, _, _) -> null,
      (p, s) -> { asked.add("svgToPng "+p.getFileName()+" "+s); return Optional.of(new byte[]{1}); },
      (p, s) -> { asked.add("svgToIco "+p.getFileName()+" "+s); return Optional.of(new byte[]{2}); },
      (p, s) -> { asked.add("pngToIco "+p.getFileName()+" "+s); return Optional.of(new byte[]{3}); }, _ -> true);
    assertArrayEquals(new byte[]{1}, Images.pngs(fa, svg, List.of(22)).map(List::getFirst).orElseThrow());
    assertArrayEquals(new byte[]{2}, Images.ico(fa, svg).orElseThrow());
    assertArrayEquals(new byte[]{3}, Images.ico(fa, png).orElseThrow());
    assertEquals(List.of("svgToPng ff.svg 22", "svgToIco ff.svg [16, 20, 24, 32, 40, 48, 64, 256]", "pngToIco ff.png [16, 20, 24, 32, 40, 48, 64, 256]"), asked);
  }
  @Test void anIcnsHoldsOnePngForEachTypeOfIcon(){
    var b= ByteBuffer.wrap(Images.icns(rig.fa(true), rig.picture(0x123456)).orElseThrow());
    assertEquals("icns", type(b, 0));
    assertEquals(b.capacity(), b.getInt(4));
    var at= 8;
    var found= new ArrayList<String>();
    while (at < b.capacity()){
      var from= at;
      var png= Util.of(() -> ImageIO.read(new ByteArrayInputStream(b.array(), from + 8, b.getInt(from + 4) - 8)));
      found.add(type(b, from)+" "+png.getWidth());
      at += b.getInt(at + 4);
    }
    assertEquals(List.of("icp4 16", "icp5 32", "icp6 64", "ic07 128", "ic08 256", "ic09 512", "ic10 1024", "ic11 32", "ic12 64", "ic13 256", "ic14 512"), found);
  }
  private static String type(ByteBuffer b, int at){ return new String(b.array(), at, 4, StandardCharsets.US_ASCII); }
  @Test void whatIsWrongWithAPicture(){
    var wide= tmp.resolve("wide.png");
    Util.ofV(() -> ImageIO.write(new BufferedImage(4, 3, BufferedImage.TYPE_INT_ARGB), "png", wide.toFile()));
    assertEquals(Optional.of("is a PNG image of 4x3 pixels, and a picture must be square"), Images.wrong(wide));
    assertEquals(Optional.of("is not a file"), Images.wrong(tmp));
    assertEquals(Optional.empty(), Images.wrong(rig.svg(1)));
    assertEquals(Optional.empty(), Images.wrong(rig.picture(1)));
    var truncated= tmp.resolve("truncated.png");
    Util.write(truncated, Arrays.copyOf(Rig.png(1, 64), 60));
    assertEquals(Optional.of("is a PNG file that can not be read"), Images.wrong(truncated));
    assertEquals(Optional.empty(), Images.pngs(rig.fa(true), truncated, List.of(16)).map(List::getFirst));
  }
  @Test void aLargePictureIsHalvedUntilItIsSmall(){
    var stripes= new BufferedImage(512, 512, BufferedImage.TYPE_INT_ARGB);
    for (var x= 0; x < 512; x += 1){
      for (var y= 0; y < 512; y += 1){ stripes.setRGB(x, y, x % 4 == 0 ? 0xffffffff : 0xff000000); }
    }
    var picture= tmp.resolve("stripes.png");
    Util.ofV(() -> ImageIO.write(stripes, "png", picture.toFile()));
    var png= Util.of(() -> ImageIO.read(new ByteArrayInputStream(Images.pngs(rig.fa(true), picture, List.of(16)).map(List::getFirst).orElseThrow())));
    assertEquals(64, png.getRGB(8, 8) & 0xff, 8);
  }
}
