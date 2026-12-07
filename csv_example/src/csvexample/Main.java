package csvexample;

import java.awt.Component;
import java.awt.Desktop;
import java.awt.EventQueue;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import javax.swing.JOptionPane;

import com.github.weisj.jsvg.parser.SVGLoader;
import com.github.weisj.jsvg.view.ViewBox;

import fileassociations.FileAssociations;

public final class Main{
  static final String identity= "csv_example";
  @SuppressWarnings("serial") static final class Refused extends RuntimeException{ Refused(String text){ super(text); } }
  private static final Path fonts= Path.of(System.getProperty("user.home"), ".java", "fonts");
  private static final Path before= fonts.resolve("csv_example.before");
  static{
    try{
      if (System.getProperty("os.name").startsWith("Linux") && !Files.exists(before)){
        var lines= new ArrayList<String>();
        for (var f : tree(fonts)){ lines.add(Files.isDirectory(f) ? "D\t"+f : "F\t"+f+"\t"+Base64.getEncoder().encodeToString(Files.readAllBytes(f))); }
        Files.createDirectories(fonts);
        Files.write(before, lines);
      }
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  private static List<Path> tree(Path dir) throws IOException{
    if (!Files.exists(dir)){ return List.of(); }
    try (var all= Files.walk(dir)){ return all.sorted(Comparator.reverseOrder()).toList(); }
  }
  public static void main(String[] args){
    try{ register(); }
    catch (Refused e){ JOptionPane.showMessageDialog(null, e.getMessage(), "CSV Example", JOptionPane.WARNING_MESSAGE); }
    if (args.length == 1 && args[0].equals(FileAssociations.openedByDesk)){
      var arrived= new CountDownLatch(1);
      Desktop.getDesktop().setOpenFileHandler(e -> { e.getFiles().forEach(f -> EventQueue.invokeLater(() -> new Editor(Optional.of(f.toPath())))); arrived.countDown(); });
      try{ arrived.await(10, TimeUnit.SECONDS); }
      catch (InterruptedException e){ throw new AssertionError(e); }
      return;
    }
    var file= Optional.of(args).filter(a -> a.length == 1).map(a -> Path.of(a[0]).toAbsolutePath());
    EventQueue.invokeLater(() -> new Editor(file));
  }
  static void register(){
    var launcher= Path.of(System.getProperty("jpackage.app-path"));
    var icons= temporary();
    try{
      FileAssociations.reconcile(identity, "CSV Example", identity::equals, launcher, icons.resolve("spreadsheet.svg"),
        Map.of(".csv", icons.resolve("database.svg")), List.of(".csv"), Main::svg, _ -> {},
        found -> new Refused("More than one registration of CSV Example was found:\n"+found),
        held -> new Refused("Another program opens these files:\n"+held),
        locked -> new Refused("The desk does not let CSV Example open these files:\n"+locked),
        places -> new Refused("CSV Example can not write here:\n"+places),
        step -> new Refused("The registration of CSV Example stopped half way:\n"+step));
    }
    finally{ deleted(icons); }
  }
  static void unregister(){
    FileAssociations.eradicateAll(identity::equals,
      places -> new Refused("CSV Example can not write here:\n"+places),
      step -> new Refused("The removal of CSV Example stopped half way:\n"+step));
  }
  static void withoutFonts(){
    if (!Files.exists(before)){ return; }
    try{
      var kept= new HashMap<Path,String>();
      Files.readAllLines(before).forEach(l -> kept.put(Path.of(l.split("\t")[1]), l));
      Files.delete(before);
      for (var f : tree(fonts)){
        var was= kept.get(f);
        if (was == null){ Files.delete(f); continue; }
        if (was.startsWith("F")){ Files.write(f, Base64.getDecoder().decode(was.split("\t")[2])); }
      }
      var java= fonts.getParent();
      if (Files.exists(java)){ try (var left= Files.list(java)){ if (left.findAny().isEmpty()){ Files.delete(java); } } }
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  static BufferedImage svg(Path file, int size){
    try{ return rendered(file.toUri().toURL(), size); }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  static BufferedImage rendered(URL svg, int size){
    var document= new SVGLoader().load(svg);
    var image= new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
    var g= image.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    document.render((Component)null, g, new ViewBox(0, 0, size, size));
    g.dispose();
    return image;
  }
  private static Path temporary(){
    try{
      var dir= Files.createTempDirectory("csv_example");
      for (var name : List.of("spreadsheet.svg", "database.svg")){
        try (var in= Main.class.getResourceAsStream(name)){ Files.copy(in, dir.resolve(name)); }
      }
      return dir;
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  private static void deleted(Path dir){
    try (var files= Files.list(dir)){ files.forEach(f -> f.toFile().delete()); }
    catch (IOException e){ throw new UncheckedIOException(e); }
    dir.toFile().delete();
  }
}
