import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.spi.ToolProvider;
import java.util.stream.Stream;

final class Build{
  static final Path out= Path.of("out");
  static final Path libraryJar= Path.of("fileassociations.jar");
  static final Path svgJar= Path.of("csv_example", "jars", "jsvg-2.2.0.jar");
  static final Path testJar= Path.of("test_jars", "junit-platform-console-standalone-6.1.3.jar");
  static void tool(String name, List<String> args){
    var code= ToolProvider.findFirst(name).orElseThrow().run(System.out, System.err, args.toArray(String[]::new));
    if (code != 0){ throw new Error(name+" "+String.join(" ", args)+" ended with "+code); }
  }
  static List<String> sources(Path... dirs){ return Stream.of(dirs).flatMap(d -> tree(d).stream()).map(Path::toString).filter(f -> f.endsWith(".java")).toList(); }
  static List<Path> tree(Path dir){
    if (!Files.exists(dir)){ return List.of(); }
    try (var s= Files.walk(dir)){ return s.sorted().toList(); }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  static void fresh(Path dir){
    gone(dir);
    try{ Files.createDirectories(dir); }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  static void gone(Path p){
    tree(p).stream().sorted(Comparator.reverseOrder()).forEach(Build::deleted);
  }
  static void deleted(Path f){
    try{ Files.delete(f); }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  static final String os= System.getProperty("os.name").toLowerCase(Locale.ROOT);
  static List<String> with(List<String> options, List<String> files){ return Stream.concat(options.stream(), files.stream()).toList(); }
  static void library(){
    if (!Files.isDirectory(Path.of("fileassociations", "src"))){ throw new Error("Run this program from the top folder of the repository."); }
    var classes= out.resolve("library");
    fresh(classes);
    tool("javac", with(List.of("--release", "22", "-d", classes.toString()), sources(Path.of("fileassociations", "src"))));
    gone(libraryJar);
    tool("jar", List.of("--create", "--date", "2000-01-01T00:00:02Z", "--file", libraryJar.toString(), "-C", classes.toString(), "."));
  }
  static int java(List<String> args){
    var java= Path.of(System.getProperty("java.home"), "bin", "java").toString();
    try{ return new ProcessBuilder(with(List.of(java), args)).inheritIO().start().waitFor(); }
    catch (IOException e){ throw new UncheckedIOException(e); }
    catch (InterruptedException e){ throw new Error(e); }
  }
}
