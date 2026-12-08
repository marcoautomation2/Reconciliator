package csvexample;

import java.awt.Desktop;
import java.awt.EventQueue;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import javax.swing.JOptionPane;

import fileassociations.Extension;
import fileassociations.FamilyId;
import fileassociations.FileAssociations;
import fileassociations.Objective;

public final class Main{
  static final FamilyId familyId= new FamilyId("csvexample");
  @SuppressWarnings("serial") static final class CanNotOpen extends RuntimeException{ CanNotOpen(String text){ super(text); } }
  private static final Path fonts= Path.of(System.getProperty("user.home"), ".java", "fonts");
  private static final Path before= fonts.resolve("csv_example.before");
  static{
    try{
      if (System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("linux") && !Files.exists(before)){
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
    catch (CanNotOpen e){ JOptionPane.showMessageDialog(null, e.getMessage(), "CSV Example", JOptionPane.WARNING_MESSAGE); }
    if (args.length == 1 && args[0].equals(FileAssociations.openedByDesk)){
      var arrived= new CountDownLatch(1);
      Desktop.getDesktop().setOpenFileHandler(e -> opened(e.getFiles(), arrived));
      try{ arrived.await(10, TimeUnit.SECONDS); }
      catch (InterruptedException e){ throw new AssertionError(e); }
      return;
    }
    var file= Optional.of(args).filter(a -> a.length == 1).map(a -> Path.of(a[0]).toAbsolutePath());
    EventQueue.invokeLater(() -> new Editor(file));
  }
  private static void opened(List<File> files, CountDownLatch arrived){
    files.forEach(f -> EventQueue.invokeLater(() -> new Editor(Optional.of(f.toPath()))));
    arrived.countDown();
  }
  static FileAssociations fileAssociations(){
    return new FileAssociations(
      (_, objectives) -> new CanNotOpen("CSV Example does not open "+described(objectives)+": the permission was refused."),
      (_, objectives, notWritable, blocked) -> new CanNotOpen(notAble(objectives, notWritable, blocked)),
      (_, o) -> new CanNotOpen("CSV Example can not open "+described(List.of(o))+": the extension "+o.extension().name()+" is reserved."),
      (_, o) -> new CanNotOpen("CSV Example can not open "+described(List.of(o))+": there is no program at "+o.program()),
      (_, o, wrong) -> new CanNotOpen("CSV Example can not open "+described(List.of(o))+": the picture "+o.picture()+" "+wrong+"."),
      Icons::svgToPng, Icons::svgToIco, Icons::pngToIco, Main::allowed);
  }
  private static String notAble(List<Objective> objectives, List<Path> notWritable, List<Extension> blocked){
    var places= notWritable.stream().map(p -> "\n"+p+" can not be written.").collect(Collectors.joining());
    var settings= blocked.stream().map(e -> "\nThe desk does not let CSV Example change the setting for the files ending with ."+e.name()+".").collect(Collectors.joining());
    return "The desk does not let CSV Example open "+described(objectives)+"."+places+settings;
  }
  private static String described(List<Objective> objectives){ return objectives.stream().map(o -> "the files ending with ."+o.extension().name()).collect(Collectors.joining(" and ")); }
  static boolean allowed(List<Objective> objectives){
    var question= "Do you allow CSV Example to open "+described(objectives)+" when you double click them, and to show them with its icon?";
    return JOptionPane.showConfirmDialog(null, question, "CSV Example", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION;
  }
  static void register(){
    var launcher= Path.of(System.getProperty("jpackage.app-path"));
    var picture= Path.of(System.getProperty("csvexample.pictures"), "database.svg");
    fileAssociations().setExtensions(familyId, List.of(), List.of(new Objective(new Extension("csv"), launcher, picture)));
  }
  static void unregister(){ fileAssociations().eradicateAll(familyId); }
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
}
