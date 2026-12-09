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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
    var todo= locked(() -> todo(familyId, all, desk::obstacles));
    if (todo.isEmpty()){ return; }
    var question= asked.stream().filter(todo::contains).toList();
    if (!question.isEmpty() && !ask.test(question)){ throw refused.of(familyId, question); }
    locked(() -> todo(familyId, todo, desk::commit));
  }
  private interface Step{ Desk.Obstacles of(FamilyId familyId, Map<Objective,List<byte[]>> icons, List<Objective> inEffect); }
  private List<Objective> todo(FamilyId familyId, List<Objective> objectives, Step step){
    objectives.stream().filter(o -> reservedExtensions.contains(o.extension())).findFirst().ifPresent(o -> { throw reservedExtension.of(familyId, o); });
    objectives.stream().filter(o -> !runnable(o.program())).findFirst().ifPresent(o -> { throw noProgram.of(familyId, o); });
    var inEffect= desk.inEffect(familyId);
    var icons= new LinkedHashMap<Objective,List<byte[]>>();
    for (var o : objectives){
      var icon= desk.madeIcon(this, o.picture());
      if (icon.isEmpty()){ throw noPicture.of(familyId, o, Images.wrong(o.picture()).orElse("can not be turned into an icon")); }
      if (!inEffect.contains(o) || !Arrays.equals(Util.joined(icon.get()), desk.icon(familyId, o))){ icons.put(o, icon.get()); }
    }
    var todo= List.copyOf(icons.keySet());
    if (!todo.isEmpty()){ able(familyId, todo, step.of(familyId, icons, inEffect)); }
    return todo;
  }
  private static boolean runnable(Path program){ return Files.isRegularFile(program) && Files.isExecutable(program); }
  private void able(FamilyId familyId, List<Objective> objectives, Desk.Obstacles obstacles){
    if (!obstacles.none()){ throw notAble.of(familyId, objectives, obstacles.notWritable(), obstacles.blocked()); }
  }
  public void releaseExtensions(FamilyId familyId, List<Extension> extensions){
    distinct(extensions);
    locked(() -> released(familyId, programs(familyId), extensions::contains));
  }
  public void eradicateAll(FamilyId familyId){ locked(() -> eradicated(familyId)); }
  private List<Objective> eradicated(FamilyId familyId){
    var programs= programs(familyId);
    var all= shared(programs, _ -> true).stream().map(Objective::extension).toList();
    return released(familyId, programs, programs.isEmpty() ? _ -> true : all::contains);
  }
  private List<Objective> released(FamilyId familyId, Set<Path> programs, Predicate<Extension> gone){
    var leaving= shared(programs, gone);
    if (!leaving.isEmpty() || programs.isEmpty()){ able(familyId, leaving, desk.release(familyId, gone, programs)); }
    return leaving;
  }
  private Set<Path> programs(FamilyId familyId){ return desk.stored(familyId).stream().map(Objective::program).collect(Collectors.toUnmodifiableSet()); }
  private List<Objective> shared(Set<Path> programs, Predicate<Extension> gone){
    return desk.families().stream().flatMap(g -> desk.stored(g).stream()).filter(o -> gone.test(o.extension()) && programs.contains(o.program())).distinct().sorted(Comparator.comparing(Objective::extension)).toList();
  }
  public List<Objective> associations(FamilyId familyId){ return locked(() -> desk.stored(familyId).stream().sorted(Comparator.comparing(Objective::extension)).toList()); }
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
