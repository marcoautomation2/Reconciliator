package fileassociations;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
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
  private static final String os= lower(System.getProperty("os.name"));
  static boolean isWindows(){ return os.contains("win"); }
  static boolean isMac(){ return os.contains("mac"); }
  static boolean isLinux(){ return os.contains("linux"); }
  static String lower(String s){ return s.toLowerCase(Locale.ROOT); }
  static String hash(byte[] bytes){
    var h= 0xcbf29ce484222325L;
    for (var b : bytes){ h = (h ^ (b & 0xff)) * 0x100000001b3L; }
    return "%016x".formatted(h);
  }
  static byte[] bytes(Path p){
    if (isWindows()){ return windowsBytes(p.toString()); }
    var raw= p.toAbsolutePath().toUri().getRawPath();
    var out= new ByteArrayOutputStream();
    for (var i= 0; i < raw.length(); i += raw.charAt(i) == '%' ? 3 : 1){ out.write(raw.charAt(i) == '%' ? Integer.parseInt(raw.substring(i + 1, i + 3), 16) : raw.charAt(i)); }
    return out.toByteArray();
  }
  static Path path(byte[] bytes){
    if (isWindows()){ return Path.of(windowsString(bytes)); }
    var raw= IntStream.range(0, bytes.length).mapToObj(i -> bytes[i] == '/' ? "/" : "%%%02X".formatted(bytes[i] & 0xff));
    return Path.of(URI.create("file://"+join(raw, "", "", "")));
  }
  private static byte[] windowsBytes(String s){
    var res= new byte[2*s.length()];
    for (var i= 0; i < s.length(); i += 1){ res[2*i] = (byte)s.charAt(i); res[2*i+1] = (byte)(s.charAt(i) >> 8); }
    return res;
  }
  private static String windowsString(byte[] b){
    var res= new StringBuilder();
    for (var i= 0; i + 1 < b.length; i += 2){ res.append((char)((b[i] & 0xff) | (b[i+1] & 0xff) << 8)); }
    return res.toString();
  }
  static String hex(Path p){ return HexFormat.of().formatHex(bytes(p)); }
  static Path unhex(String hex){ return path(HexFormat.of().parseHex(hex)); }
  static byte[] launcher(Path program, String arguments){
    var out= new ByteArrayOutputStream();
    out.writeBytes(utf8("#!/bin/sh\nexec '"));
    for (var b : bytes(program)){ out.writeBytes(b == '\'' ? utf8("'\\''") : new byte[]{b}); }
    out.writeBytes(utf8("' "+arguments+"\n"));
    return out.toByteArray();
  }
  static byte[] utf8(String text){ return text.getBytes(StandardCharsets.UTF_8); }
  static void check(boolean ok, String msg){ if (!ok){ throw new IllegalArgumentException(msg); } }
  static String join(Stream<?> parts, String start, String sep, String end){ return parts.map(String::valueOf).collect(Collectors.joining(sep, start, end)); }
  static String join(List<?> parts, String start, String sep, String end){ return join(parts.stream(), start, sep, end); }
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
  static void write(Path file, String content){ write(file, utf8(content)); }
  static void write(Path file, byte[] content){
    ofV(() -> Files.createDirectories(file.toAbsolutePath().getParent()));
    ofV(() -> Files.write(file, content));
  }
  static boolean writableForCreation(Path p){
    return Stream.iterate(p, Objects::nonNull, Path::getParent).filter(Files::exists).findFirst().filter(Files::isWritable).isPresent();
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
  static void req(List<String> cmd){
    Process p;
    try{ p= processBuilder(cmd).redirectErrorStream(true).start(); }
    catch (IOException _){ throw new Error("Broken Environment"); }
    of(() -> p.getInputStream().readAllBytes());
    if (p.onExit().join().exitValue() != 0){ throw new Error("Broken Environment"); }
  }
}
