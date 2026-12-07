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
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import java.util.stream.Stream;

public record FileAssociations(
    BiFunction<FamilyId,List<Objective>,RuntimeException> refused,
    NotAble notAble,
    BiFunction<FamilyId,Objective,RuntimeException> reservedExtension,
    BiFunction<FamilyId,Objective,RuntimeException> noProgram,
    NoPicture noPicture,
    BiFunction<Path,Integer,byte[]> svgToPng,
    BiFunction<Path,List<Integer>,byte[]> svgToIco,
    BiFunction<Path,List<Integer>,byte[]> pngToIco,
    Predicate<List<Objective>> ask){
  public interface NotAble{ RuntimeException of(FamilyId familyId, List<Objective> objectives, List<Path> notWritable, List<Extension> blocked); }
  public interface NoPicture{ RuntimeException of(FamilyId familyId, Objective objective, String wrong); }
  public static final String openedByDesk= "OpenedByDesk";
  public static final List<String> reservedExtensions= List.of("http", "https", "htm", "html", "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "app", "pkg", "mpkg");
  static Path lockFolder= Util.isWindows() ? Path.of(System.getenv("LOCALAPPDATA")) : Util.isLinux() ? LinuxAssociations.dataHome() : MacAssociations.home.getParent();
  static final Desk desk= Util.isWindows() ? new WindowsAssociations() : Util.isLinux() ? new LinuxAssociations() : new MacAssociations();
  public FileAssociations{ if (GraphicsEnvironment.isHeadless()){ throw new Error("FileAssociations needs a desk with a screen, and this Java runtime is headless."); } }
  public void setExtensions(FamilyId familyId, List<Objective> silent, List<Objective> asked){
    var all= Util.push(silent, asked);
    distinct(all.stream().map(Objective::extension).toList());
    locked(() -> set(familyId, all, asked));
  }
  private void set(FamilyId familyId, List<Objective> all, List<Objective> asked){
    all.stream().filter(o -> reservedExtensions.contains(o.extension().name())).findFirst().ifPresent(o -> { throw reservedExtension.apply(familyId, o); });
    all.stream().filter(o -> !Files.isRegularFile(o.program()) || !Files.isExecutable(o.program())).findFirst().ifPresent(o -> { throw noProgram.apply(familyId, o); });
    all.forEach(o -> Images.wrong(o.picture()).ifPresent(w -> { throw noPicture.of(familyId, o, w); }));
    var held= desk.associations(familyId, this);
    var todo= all.stream().filter(o -> !held.contains(o)).toList();
    if (todo.isEmpty()){ return; }
    var refusal= desk.notAble(familyId, todo, this);
    if (!refusal.none()){ throw notAble.of(familyId, todo, refusal.notWritable(), refusal.blocked()); }
    var question= asked.stream().filter(todo::contains).toList();
    if (!question.isEmpty() && !ask.test(question)){ throw refused.apply(familyId, question); }
    desk.commit(familyId, todo, this);
  }
  public void releaseExtensions(FamilyId familyId, List<Extension> extensions){
    distinct(extensions);
    locked(() -> released(familyId, extensions::contains));
  }
  public void eradicateAll(FamilyId familyId){ locked(() -> released(familyId, _ -> true)); }
  private void released(FamilyId familyId, Predicate<Extension> released){
    var held= associations(familyId).stream().filter(o -> released.test(o.extension())).toList();
    var refusal= desk.notAbleToRelease(familyId, released);
    if (!refusal.none()){ throw notAble.of(familyId, held, refusal.notWritable(), refusal.blocked()); }
    desk.release(familyId, released, !held.isEmpty());
  }
  public List<Objective> associations(FamilyId familyId){ return desk.associations(familyId, this).stream().sorted((a, b) -> a.extension().name().compareTo(b.extension().name())).toList(); }
  private static void distinct(List<Extension> extensions){
    var twice= extensions.stream().filter(e -> extensions.indexOf(e) != extensions.lastIndexOf(e)).findFirst();
    twice.ifPresent(e -> { throw new IllegalArgumentException("The extension \""+e.name()+"\" is twice in the Objectives or the Extensions of one call: a call names each extension at most once."); });
  }
  static void locked(Runnable body){
    var missing= Stream.iterate(lockFolder, Objects::nonNull, Path::getParent).takeWhile(d -> !Files.exists(d)).toList();
    try{ Files.createDirectories(lockFolder); }
    catch (IOException _){ throw new Error("Broken Environment"); }
    try{ while (!lockedOnce(body)){} }
    finally{ missing.stream().takeWhile(d -> Util.entries(d).isEmpty()).forEach(d -> d.toFile().delete()); }
  }
  private static boolean lockedOnce(Runnable body){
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
      if (!Files.isWritable(lockFolder) || Files.exists(file) && !Files.isWritable(file)){ throw new Error("Broken Environment"); }
      return false;
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
}
