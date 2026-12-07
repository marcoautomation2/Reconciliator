package fileassociations;

import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.List;
import java.util.Comparator;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import java.util.stream.Stream;

public record FileAssociations(
    Refused refused,
    NotAble notAble,
    ReservedExtension reservedExtension,
    NoProgram noProgram,
    NoPicture noPicture,
    BiFunction<Path,Integer,Optional<byte[]>> svgToPng,
    BiFunction<Path,List<Integer>,Optional<byte[]>> svgToIco,
    BiFunction<Path,List<Integer>,Optional<byte[]>> pngToIco,
    Predicate<List<Objective>> ask){
  public interface Refused{ RuntimeException of(FamilyId familyId, List<Objective> asked); }
  public interface NotAble{ RuntimeException of(FamilyId familyId, List<Objective> objectives, List<Path> notWritable, List<Extension> blocked); }
  public interface ReservedExtension{ RuntimeException of(FamilyId familyId, Objective objective); }
  public interface NoProgram{ RuntimeException of(FamilyId familyId, Objective objective); }
  public interface NoPicture{ RuntimeException of(FamilyId familyId, Objective objective, String wrong); }
  public static final String openedByDesk= "OpenedByDesk";
  public static final List<Extension> reservedExtensions= Stream.of("http", "https", "htm", "html", "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "app", "pkg", "mpkg").map(Extension::new).toList();
  static Path lockFolder= Util.isWindows() ? Path.of(System.getenv("LOCALAPPDATA"), "fileassociations") : Util.isLinux() ? LinuxAssociations.own() : MacAssociations.home;
  static final Desk desk= Util.isWindows() ? new WindowsAssociations() : Util.isLinux() ? new LinuxAssociations() : new MacAssociations();
  private static final Object monitor= new Object();
  public FileAssociations{ if (GraphicsEnvironment.isHeadless()){ throw new Error("FileAssociations needs a desk with a screen, and this Java runtime is headless."); } }
  public void setExtensions(FamilyId familyId, List<Objective> silent, List<Objective> asked){
    var all= Util.push(silent, asked);
    distinct(all.stream().map(Objective::extension).toList());
    locked(() -> set(familyId, all, asked));
  }
  private void set(FamilyId familyId, List<Objective> all, List<Objective> asked){
    all.stream().filter(o -> reservedExtensions.contains(o.extension())).findFirst().ifPresent(o -> { throw reservedExtension.of(familyId, o); });
    all.stream().filter(o -> !Files.isRegularFile(o.program()) || !Files.isExecutable(o.program())).findFirst().ifPresent(o -> { throw noProgram.of(familyId, o); });
    all.forEach(o -> wrong(o.picture()).ifPresent(w -> { throw noPicture.of(familyId, o, w); }));
    var held= desk.associations(familyId, this);
    var todo= all.stream().filter(o -> !held.contains(o)).toList();
    if (todo.isEmpty()){ return; }
    var obstacles= desk.obstacles(familyId, todo, this);
    if (!obstacles.none()){ throw notAble.of(familyId, todo, obstacles.notWritable(), obstacles.blocked()); }
    var question= asked.stream().filter(todo::contains).toList();
    if (!question.isEmpty() && !ask.test(question)){ throw refused.of(familyId, question); }
    desk.commit(familyId, todo, this);
  }
  private Optional<String> wrong(Path picture){
    return Images.wrong(picture).or(() -> Optional.of("can not be turned into an icon").filter(_ -> !desk.ableToMakeIcon(picture, this)));
  }
  public void releaseExtensions(FamilyId familyId, List<Extension> extensions){
    distinct(extensions);
    locked(() -> release(familyId, extensions::contains));
  }
  public void eradicateAll(FamilyId familyId){ locked(() -> release(familyId, _ -> true)); }
  private void release(FamilyId familyId, Predicate<Extension> gone){
    var inEffect= desk.associations(familyId, this);
    var obstacles= desk.obstaclesToRelease(familyId, gone);
    if (!obstacles.none()){ throw notAble.of(familyId, inEffect.stream().filter(o -> gone.test(o.extension())).toList(), obstacles.notWritable(), obstacles.blocked()); }
    desk.release(familyId, gone, inEffect);
  }
  public List<Objective> associations(FamilyId familyId){ return desk.associations(familyId, this).stream().sorted(Comparator.comparing(Objective::extension)).toList(); }
  private static void distinct(List<Extension> extensions){
    var twice= extensions.stream().filter(e -> extensions.indexOf(e) != extensions.lastIndexOf(e)).findFirst();
    twice.ifPresent(e -> { throw new IllegalArgumentException("The extension \""+e.name()+"\" is twice in the Objectives or the Extensions of one call: a call names each extension at most once."); });
  }
  static void locked(Runnable body){ synchronized (monitor){ lockedInThisProgram(body); } }
  private static void lockedInThisProgram(Runnable body){
    var missing= Stream.iterate(lockFolder, Objects::nonNull, Path::getParent).takeWhile(d -> !Files.exists(d)).toList();
    try{ Files.createDirectories(lockFolder); }
    catch (IOException _){ throw new Error("Broken Environment"); }
    try{ while (!lockedOnce(body)){} }
    finally{ Stream.concat(Stream.of(lockFolder), missing.stream()).distinct().takeWhile(d -> Util.entries(d).isEmpty()).forEach(d -> d.toFile().delete()); }
  }
  private static boolean lockedOnce(Runnable body){
    var file= lockFolder.resolve("lock");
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
      if (!Files.isWritable(lockFolder) || Files.exists(file) && !Files.isWritable(file)){ throw new Error("Broken Environment"); }
      return false;
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
}
