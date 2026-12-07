package fileassociations;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.NoSuchFileException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.awt.image.BufferedImage;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;


public final class FileAssociations{
  public static final String openedByDesk= "OpenedByDesk";
  static Path lockFolder= Util.isWindows() ? Path.of(System.getenv("LOCALAPPDATA")) : Util.isLinux() ? LinuxAssociations.dataHome() : MacAssociations.home.getParent();
  public static void reconcile(String identity, String name, Predicate<String> belongsToFamily, Path command, Path programIcon,
      Map<String,Path> icons, List<String> taken, BiFunction<Path,Integer,BufferedImage> svg, Consumer<Path> replaced,
      Function<String,RuntimeException> ambiguous,
      Function<Map<String,String>,RuntimeException> notOurs,
      Function<Map<String,String>,RuntimeException> notTaken,
      Function<String,RuntimeException> notWritable,
      Function<String,RuntimeException> halfDone){
    var images= new HashMap<Path,byte[]>();
    var extensions= icons.entrySet().stream().map(e -> new Icon(e.getKey(), images.computeIfAbsent(e.getValue(), p -> Images.png(p, svg)))).toList();
    var programPng= extensions.isEmpty() ? new byte[0] : Images.png(programIcon, svg);
    locked(() -> _reconcile(identity, name, belongsToFamily, command, extensions, taken, programPng, replaced, ambiguous, notOurs, notTaken, notWritable, halfDone), notWritable);
  }
  static void _reconcile(String identity, String name, Predicate<String> belongsToFamily, Path command,
      List<Icon> extensions, List<String> taken, byte[] programPng, Consumer<Path> replaced,
      Function<String,RuntimeException> ambiguous,
      Function<Map<String,String>,RuntimeException> notOurs,
      Function<Map<String,String>,RuntimeException> notTaken,
      Function<String,RuntimeException> notWritable,
      Function<String,RuntimeException> halfDone){
    var names= extensions.stream().map(Icon::extension).toList();
    assert names.containsAll(taken);
    assert names.stream().allMatch(e -> e.matches("\\.[a-z0-9][a-z0-9+._-]*"));
    assert identity.matches("[A-Za-z][A-Za-z0-9_]*") && belongsToFamily.test(identity);
    assert !name.contains("\n");
    var existing= identities(belongsToFamily);
    if (existing.size() > 1){ throw ambiguous.apply(Util.join(existing, "", "\n", "")); }
    var holders= holders(names);
    var foreign= new LinkedHashMap<>(holders);
    foreign.keySet().removeAll(taken);
    foreign.values().removeIf(belongsToFamily);
    if (!foreign.isEmpty()){ throw notOurs.apply(Collections.unmodifiableMap(foreign)); }
    var takenOver= names.stream().filter(e -> taken.contains(e) || !holders.getOrDefault(e, identity).equals(identity)).toList();
    if (Util.isWindows()){ WindowsAssociations.reconcile(identity, name, belongsToFamily, command, extensions, existing, takenOver, programPng, replaced, notTaken, notWritable, halfDone); return; }
    if (Util.isLinux()){ LinuxAssociations.reconcile(identity, name, belongsToFamily, command, extensions, existing, takenOver, programPng, replaced, notTaken, notWritable, halfDone); return; }
    MacAssociations.reconcile(identity, name, command, extensions, existing, takenOver, programPng, replaced, notTaken, notWritable, halfDone);
  }
  public static List<String> identities(Predicate<String> belongsToFamily){
    if (Util.isWindows()){ return WindowsAssociations.existingIdentities(belongsToFamily); }
    if (Util.isLinux()){ return LinuxAssociations.existingIdentities(belongsToFamily); }
    if (Util.isMac()){ return MacAssociations.existingIdentities(belongsToFamily); }
    throw new AssertionError();
  }
  public static void eradicateAll(Predicate<String> belongsToFamily, Function<String,RuntimeException> notWritable, Function<String,RuntimeException> halfDone){
    locked(() -> {
      if (Util.isWindows()){ WindowsAssociations.eradicateAll(belongsToFamily, halfDone); return; }
      if (Util.isLinux()){ LinuxAssociations.eradicateAll(belongsToFamily, notWritable, halfDone); return; }
      MacAssociations.eradicateAll(belongsToFamily, notWritable, halfDone);
    }, notWritable);
  }
  public static List<String> declared(String identity){
    if (Util.isWindows()){ return WindowsAssociations.declared(identity); }
    if (Util.isLinux()){ return LinuxAssociations.declared(identity); }
    return MacAssociations.declared(identity);
  }
  public static Map<String,String> holders(List<String> extensions){
    if (Util.isWindows()){ return WindowsAssociations.holders(extensions); }
    if (Util.isLinux()){ return LinuxAssociations.holders(extensions); }
    return MacAssociations.holders(extensions);
  }
  public static Optional<Path> commandOf(String identity){
    if (Util.isWindows()){ return WindowsAssociations.commandOf(identity); }
    if (Util.isLinux()){ return LinuxAssociations.commandOf(identity); }
    return MacAssociations.commandOf(identity);
  }
  static void locked(Runnable body, Function<String,RuntimeException> notWritable){
    var missing= Stream.iterate(lockFolder, Objects::nonNull, Path::getParent).takeWhile(d -> !Files.exists(d)).toList();
    try{ Files.createDirectories(lockFolder); }
    catch (IOException _){ throw notWritable.apply(lockFolder.toString()); }
    try{ while (!lockedOnce(body, notWritable)){} }
    finally{ missing.stream().takeWhile(d -> Util.entries(d).isEmpty()).forEach(d -> d.toFile().delete()); }
  }
  private static boolean lockedOnce(Runnable body, Function<String,RuntimeException> notWritable){
    var file= lockFolder.resolve("fileassociations.lock");
    var mine= String.valueOf(ProcessHandle.current().pid()).getBytes(StandardCharsets.UTF_8);
    try (var ch= FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE)){
      ch.lock(Long.MAX_VALUE - 1, 1, false);
      ch.truncate(0);
      ch.write(ByteBuffer.wrap(mine), 0);
      try (var named= FileChannel.open(file, StandardOpenOption.READ)){
        var content= ByteBuffer.allocate(mine.length + 1);
        named.read(content, 0);
        if (!Arrays.equals(Arrays.copyOf(content.array(), content.position()), mine)){ return false; }
        try{ body.run(); }
        finally{ Files.delete(file); }
        return true;
      }
    }
    catch (NoSuchFileException _){ return false; }
    catch (AccessDeniedException e){
      if (!Files.isWritable(lockFolder) || Files.exists(file) && !Files.isWritable(file)){ throw notWritable.apply(lockFolder.toString()); }
      return false;
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  static void refuseUntaken(Map<String,List<String>> locations, Function<Map<String,String>,RuntimeException> notTaken){
    var res= new LinkedHashMap<String,String>();
    locations.forEach((e, ls) -> { if (!ls.isEmpty()){ res.put(e, Util.join(ls, "", "\n", "")); } });
    if (!res.isEmpty()){ throw notTaken.apply(Collections.unmodifiableMap(res)); }
  }
  static boolean same(List<String> existing, String identity, List<Path> files, Map<Path,byte[]> wanted){
    var exactlyWanted= existing.stream().allMatch(identity::equals) && Set.copyOf(files).equals(wanted.keySet());
    if (!exactlyWanted){ return false; }
    return wanted.entrySet().stream().allMatch(e -> Arrays.equals(Util.of(() -> Files.readAllBytes(e.getKey())), e.getValue()));
  }
  static String baseName(Path file){
    var name= file.getFileName().toString();
    return name.substring(0, name.lastIndexOf('.'));
  }
}
