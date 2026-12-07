package fileassociations;

import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;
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
  public static final List<Integer> windowsIconSizes= List.of(16, 20, 24, 32, 40, 48, 64, 256);
  public static final List<Extension> reservedExtensions= Stream.of("http", "https", "htm", "html", "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "app", "pkg", "mpkg").map(Extension::new).toList();
  static Path lockFile= Util.isLinux() ? Path.of(Optional.ofNullable(System.getenv("XDG_RUNTIME_DIR")).orElseThrow(() -> new Error("Broken Environment")), "fileassociations.lock")
    : Path.of(System.getProperty("java.io.tmpdir"), "fileassociations.lock");
  static final Desk desk= Util.isWindows() ? new WindowsAssociations() : Util.isLinux() ? new LinuxAssociations() : new MacAssociations();
  private static final Object monitor= new Object();
  public FileAssociations{ if (GraphicsEnvironment.isHeadless()){ throw new Error("FileAssociations needs a desk with a screen, and this Java runtime is headless."); } }
  public void setExtensions(FamilyId familyId, List<Objective> silent, List<Objective> asked){
    var all= Util.push(silent, asked);
    distinct(all.stream().map(Objective::extension).toList());
    var todo= locked(() -> checked(familyId, all));
    if (todo.isEmpty()){ return; }
    var question= asked.stream().filter(todo::contains).toList();
    if (!question.isEmpty() && !ask.test(question)){ throw refused.of(familyId, question); }
    locked(() -> { able(familyId, todo); desk.commit(familyId, todo, this); return todo; });
  }
  private List<Objective> checked(FamilyId familyId, List<Objective> all){
    all.stream().filter(o -> reservedExtensions.contains(o.extension())).findFirst().ifPresent(o -> { throw reservedExtension.of(familyId, o); });
    all.stream().filter(o -> !Files.isRegularFile(o.program()) || !Files.isExecutable(o.program())).findFirst().ifPresent(o -> { throw noProgram.of(familyId, o); });
    all.forEach(o -> wrong(o.picture()).ifPresent(w -> { throw noPicture.of(familyId, o, w); }));
    var held= associations(familyId);
    var todo= all.stream().filter(o -> !held.contains(o)).toList();
    if (!todo.isEmpty()){ able(familyId, todo); }
    return todo;
  }
  private void able(FamilyId familyId, List<Objective> todo){
    var obstacles= desk.obstacles(familyId, todo, this);
    if (!obstacles.none()){ throw notAble.of(familyId, todo, obstacles.notWritable(), obstacles.blocked()); }
  }
  private Optional<String> wrong(Path picture){
    return Images.wrong(picture).or(() -> Optional.of("can not be turned into an icon").filter(_ -> desk.icon(picture, this).isEmpty()));
  }
  public void releaseExtensions(FamilyId familyId, List<Extension> extensions){
    distinct(extensions);
    locked(() -> released(familyId, extensions::contains, programs -> extensions.stream().map(desk::opener).flatMap(Optional::stream).anyMatch(programs::contains)));
  }
  public void eradicateAll(FamilyId familyId){ locked(() -> released(familyId, _ -> true, _ -> true)); }
  private List<Objective> released(FamilyId familyId, Predicate<Extension> gone, Predicate<Set<Path>> held){
    var inEffect= associations(familyId);
    var programs= inEffect.stream().map(Objective::program).collect(Collectors.toUnmodifiableSet());
    if (programs.isEmpty() || !held.test(programs)){ return inEffect; }
    var obstacles= desk.obstaclesToRelease(familyId, gone, programs);
    if (!obstacles.none()){ throw notAble.of(familyId, inEffect.stream().filter(o -> gone.test(o.extension())).toList(), obstacles.notWritable(), obstacles.blocked()); }
    desk.release(familyId, gone, programs);
    return inEffect;
  }
  public List<Objective> associations(FamilyId familyId){ return desk.associations(familyId).stream().filter(this::shown).map(Desk.Kept::objective).sorted(Comparator.comparing(Objective::extension)).toList(); }
  private boolean shown(Desk.Kept k){
    var picture= k.objective().picture();
    return Images.wrong(picture).isEmpty() && desk.icon(picture, this).filter(i -> Arrays.equals(i, k.icon())).isPresent();
  }
  private static void distinct(List<Extension> extensions){
    var twice= extensions.stream().filter(e -> extensions.indexOf(e) != extensions.lastIndexOf(e)).findFirst();
    twice.ifPresent(e -> { throw new IllegalArgumentException("The extension \""+e.name()+"\" is twice in the Objectives or the Extensions of one call: a call names each extension at most once."); });
  }
  static <T> T locked(Supplier<T> body){
    synchronized (monitor){
      try (var ch= FileChannel.open(lockFile, StandardOpenOption.CREATE, StandardOpenOption.WRITE); var _= ch.lock()){ return body.get(); }
      catch (IOException e){ throw new UncheckedIOException(e); }
    }
  }
}
