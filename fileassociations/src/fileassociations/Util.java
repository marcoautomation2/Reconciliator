package fileassociations;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;

final class Util{
  interface Run<T>{ T run() throws IOException; }
  interface RunVoid{ void run() throws IOException; }
  static <T> T of(Run<T> f){
    try{ return f.run(); }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  static void ofV(RunVoid f){
    try{ f.run(); }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  private static final String os= System.getProperty("os.name").toLowerCase(Locale.ROOT);
  static boolean isWindows(){ return os.contains("win"); }
  static boolean isMac(){ return os.contains("mac"); }
  static boolean isLinux(){ return os.contains("linux"); }
  static String hash(byte[] bytes){
    var h= 0xcbf29ce484222325L;
    for (var b : bytes){ h = (h ^ (b & 0xff)) * 0x100000001b3L; }
    return "%16s".formatted(Long.toHexString(h)).replace(' ', '0');
  }
  static byte[] bytes(Path p){
    var raw= p.toAbsolutePath().toUri().getRawPath();
    var out= new java.io.ByteArrayOutputStream();
    for (var i= 0; i < raw.length(); i += 1){
      if (raw.charAt(i) != '%'){ out.write(raw.charAt(i)); continue; }
      out.write(Integer.parseInt(raw.substring(i + 1, i + 3), 16));
      i += 2;
    }
    return out.toByteArray();
  }
  static Path path(byte[] bytes){
    var raw= java.util.stream.IntStream.range(0, bytes.length).mapToObj(i -> bytes[i] == '/' ? "/" : "%%%02X".formatted(bytes[i] & 0xff));
    return Path.of(java.net.URI.create("file://"+join(raw, "", "", "")));
  }
  static void check(boolean ok, String msg){ if (!ok){ throw new IllegalArgumentException(msg); } }
  static String join(Stream<?> parts, String start, String sep, String end){ return parts.map(String::valueOf).collect(Collectors.joining(sep, start, end)); }
  static String join(List<?> parts, String start, String sep, String end){ return join(parts.stream(), start, sep, end); }
  static void cleanDir(Path dir){
    tree(dir).stream().filter(f -> !f.equals(dir)).sorted(Comparator.reverseOrder()).forEach(f -> ofV(() -> Files.delete(f)));
    ofV(() -> Files.createDirectories(dir));
  }
  static <T> List<T> push(List<T> a, List<T> b){ return Stream.concat(a.stream(), b.stream()).toList(); }
  static <T> List<T> push(List<T> a, T b){ return Util.<T>push(a, List.of(b)); }
  static <T> List<T> push(T a, List<T> b){ return Util.<T>push(List.of(a), b); }
  static List<Path> entries(Path dir){
    if (!Files.isDirectory(dir)){ return List.of(); }
    return of(() -> { try (var s= Files.list(dir)){ return s.sorted().toList(); } });
  }
  static List<Path> tree(Path root){
    if (!Files.exists(root)){ return List.of(); }
    return of(() -> { try (var s= Files.walk(root)){ return s.toList(); } });
  }
  static void rmTree(Path root){ tree(root).stream().sorted(Comparator.reverseOrder()).forEach(f -> ofV(() -> Files.delete(f))); }
  static void dirs(Path dir){ ofV(() -> Files.createDirectories(dir)); }
  static void write(Path file, String content){ write(file, content.getBytes(StandardCharsets.UTF_8)); }
  static void write(Path file, byte[] content){
    ofV(() -> Files.createDirectories(file.toAbsolutePath().getParent()));
    ofV(() -> Files.write(file, content));
  }
  private static final class OwnScope{
    static final List<String> prefix= isLinux() && Files.isDirectory(Path.of("/run/systemd/system")) ? of() : List.of();
    private static List<String> of(){
      var version= new String(Util.of(() -> new ProcessBuilder("systemd-run", "--version").start().getInputStream().readAllBytes()), StandardCharsets.UTF_8);
      var literal= Integer.parseInt(version.split("[^0-9]+")[1]) < 254 ? List.of("--") : List.of("--expand-environment=no", "--");
      return Util.<String>push(List.of("systemd-run", "--user", "--scope", "--quiet", "--collect"), literal);
    }
  }
  static ProcessBuilder processBuilder(List<String> cmd){
    var pb= new ProcessBuilder(new ArrayList<>(Util.<String>push(OwnScope.prefix, cmd)));
    pb.environment().keySet().removeIf(k -> k.startsWith("_JPACKAGE_"));
    return pb;
  }
}
