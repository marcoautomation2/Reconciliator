package fileassociations;

import static java.nio.charset.StandardCharsets.UTF_16LE;
import static java.nio.charset.StandardCharsets.UTF_8;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

final class WindowsAssociations implements Desk{
  record Entry(String key, String name, String data){}
  record Item(Objective objective, String progId, Path icon){}
  private static final String classes= "HKEY_CURRENT_USER\\Software\\Classes\\";
  private static final String fileExts= "HKEY_CURRENT_USER\\Software\\Microsoft\\Windows\\CurrentVersion\\Explorer\\FileExts\\";
  private static final String toasts= "HKEY_CURRENT_USER\\Software\\Microsoft\\Windows\\CurrentVersion\\ApplicationAssociationToasts";
  private static final String pictureValue= "FileAssociationsPicture";
  private static final String previousValue= "FileAssociationsPrevious";
  private static final int assocChanged= 0x08000000;
  private static final int notFound= 2;
  private static final int noMoreItems= 259;
  private static final int moreData= 234;
  private static final int regSz= 1;
  private static final int regDword= 4;
  private static final int onlyRegSz= 2;
  private static final int keyRead= 0x20019;
  private static final int delete= 0x00010000;
  private static final int accessDenied= 5;
  private static final int nameMax= 16384;
  private static final Pattern opened= Pattern.compile("\"([^\"]*)\" \"%1\"");
  static Runnable notifyShell= WindowsAssociations::notifyShellOfChange;
  public List<Objective> associations(FamilyId f, FileAssociations fa){
    return declared(f).stream().filter(i -> inEffect(i, fa)).map(Item::objective).toList();
  }
  private static boolean inEffect(Item i, FileAssociations fa){
    var e= "."+i.objective().extension().name();
    var chosen= value(fileExts+e+"\\UserChoiceLatest\\ProgId", "ProgId").or(() -> value(fileExts+e+"\\UserChoice", "ProgId")).or(() -> value("HKEY_CLASSES_ROOT\\"+e, ""));
    var command= value(classes+i.progId()+"\\shell\\open\\command", "").equals(Optional.of(openCommand(i.objective().program())));
    return chosen.equals(Optional.of(i.progId())) && command && Images.wrong(i.objective().picture()).isEmpty()
      && Files.isRegularFile(i.icon()) && Arrays.equals(Util.of(() -> Files.readAllBytes(i.icon())), Images.ico(fa, i.objective().picture()));
  }
  private static List<Item> declared(FamilyId f){
    var res= new ArrayList<Item>();
    for (var progId : progIds(f)){
      var program= value(classes+progId+"\\shell\\open\\command", "").map(opened::matcher).filter(Matcher::matches).map(m -> Path.of(m.group(1)));
      var picture= value(classes+progId, pictureValue).filter(v -> v.matches("(?:[0-9a-f]{2})+")).map(v -> Path.of(new String(HexFormat.of().parseHex(v), UTF_8)));
      var icon= value(classes+progId+"\\DefaultIcon", "").filter(v -> v.endsWith(",0")).map(v -> Path.of(v.substring(0, v.length() - 2)));
      var e= new Extension(progId.substring(f.name().length() + 1));
      if (program.isPresent() && picture.isPresent() && icon.isPresent()){ res.add(new Item(new Objective(e, program.get(), picture.get()), progId, icon.get())); }
    }
    return List.copyOf(res);
  }
  private static List<String> progIds(FamilyId f){ return subkeys(classes.substring(0, classes.length() - 1)).stream().filter(k -> k.startsWith(f.name()+".") && k.substring(f.name().length() + 1).matches("[a-z0-9]{1,14}")).toList(); }
  public Refusal notAble(FamilyId f, List<Objective> objectives, FileAssociations fa){
    var blocked= objectives.stream().map(Objective::extension).filter(e -> choices("."+e.name()).flatMap(k -> tree(k).stream()).anyMatch(k -> !deletable(k))).toList();
    return new Refusal(List.of(), blocked);
  }
  public void commit(FamilyId f, List<Objective> objectives, FileAssociations fa){
    for (var o : objectives){
      var e= "."+o.extension().name();
      var progId= progId(f, o.extension());
      choices(e).forEach(WindowsAssociations::deleteKey);
      var previous= value(classes+progId, previousValue).or(() -> value(classes+e, "").filter(p -> !p.equals(progId) && !p.isEmpty()));
      var ico= Images.ico(fa, o.picture());
      var file= icons(f).resolve(Util.hash(ico)+".ico");
      Util.write(file, ico);
      deleteKey(classes+progId);
      setup(f, o, file, previous).forEach(WindowsAssociations::set);
      setDword(toasts, progId+"_"+e);
    }
    tidyIcons(f);
    notifyShell.run();
  }
  static List<Entry> setup(FamilyId f, Objective o, Path ico, Optional<String> previous){
    var e= "."+o.extension().name();
    var progId= progId(f, o.extension());
    var res= new ArrayList<>(List.of(new Entry(classes+progId, pictureValue, HexFormat.of().formatHex(o.picture().toString().getBytes(UTF_8))),
      new Entry(classes+progId+"\\DefaultIcon", "", ico+",0"),
      new Entry(classes+progId+"\\shell\\open\\command", "", openCommand(o.program())),
      new Entry(classes+e, "", progId),
      new Entry(classes+e+"\\OpenWithProgids", progId, "")));
    previous.ifPresent(p -> res.add(new Entry(classes+progId, previousValue, p)));
    return List.copyOf(res);
  }
  public Refusal notAbleToRelease(FamilyId f, Predicate<Extension> released){
    var keys= chosen(f, released).stream().filter(k -> !deletable(k)).map(k -> k.substring(fileExts.length() + 1, k.indexOf('\\', fileExts.length())));
    return new Refusal(List.of(), keys.map(e -> e.toLowerCase(java.util.Locale.ROOT)).filter(e -> e.matches("[a-z0-9]{1,14}")).distinct().map(Extension::new).toList());
  }
  public void release(FamilyId f, Predicate<Extension> released, boolean refresh){
    var gone= progIds(f).stream().filter(p -> released.test(new Extension(p.substring(f.name().length() + 1)))).toList();
    var chosen= chosen(f, released);
    var listed= openedWith(f, released);
    chosen.forEach(WindowsAssociations::deleteKey);
    listed.forEach(v -> deleteValue(v.key(), v.name()));
    gone.forEach(WindowsAssociations::dropped);
    tidyIcons(f);
    if (refresh){ notifyShell.run(); }
  }
  private static void dropped(String progId){
    var e= progId.substring(progId.indexOf('.'));
    var extKey= classes+e;
    var previous= value(classes+progId, previousValue).filter(p -> !subkeys("HKEY_CLASSES_ROOT\\"+p).isEmpty() || !names("HKEY_CLASSES_ROOT\\"+p).isEmpty());
    if (value(extKey, "").equals(Optional.of(progId))){ previous.ifPresentOrElse(p -> set(new Entry(extKey, "", p)), () -> deleteValue(extKey, "")); }
    deleteKey(classes+progId);
    deleteValue(extKey+"\\OpenWithProgids", progId);
    if (names(extKey+"\\OpenWithProgids").isEmpty()){ deleteKey(extKey+"\\OpenWithProgids"); }
    if (subkeys(extKey).isEmpty() && names(extKey).isEmpty()){ deleteKey(extKey); }
    deleteValue(toasts, progId+"_"+e);
    deleteValue(fileExts+e+"\\OpenWithProgids", progId);
  }
  private static List<Item> mine(FamilyId f, Predicate<Extension> released){ return declared(f).stream().filter(i -> released.test(i.objective().extension())).toList(); }
  private static List<String> chosen(FamilyId f, Predicate<Extension> released){
    var mine= mine(f, released);
    var names= Stream.concat(mine.stream().map(Item::progId), mine.stream().map(i -> "Applications\\"+i.objective().program().getFileName())).toList();
    return subkeys(fileExts.substring(0, fileExts.length() - 1)).stream().flatMap(WindowsAssociations::choices)
      .filter(k -> value(k.endsWith("Latest") ? k+"\\ProgId" : k, "ProgId").filter(names::contains).isPresent()).toList();
  }
  private static List<Entry> openedWith(FamilyId f, Predicate<Extension> released){
    var exes= mine(f, released).stream().map(i -> i.objective().program().getFileName().toString()).toList();
    return subkeys(fileExts.substring(0, fileExts.length() - 1)).stream().map(e -> fileExts+e+"\\OpenWithList")
      .flatMap(k -> values(k).entrySet().stream().filter(v -> exes.contains(v.getValue())).map(v -> new Entry(k, v.getKey(), v.getValue()))).toList();
  }
  private static void tidyIcons(FamilyId f){
    var used= declared(f).stream().map(Item::icon).toList();
    Util.entries(icons(f)).stream().filter(p -> !used.contains(p)).forEach(p -> Util.ofV(() -> Files.delete(p)));
    if (Files.isDirectory(icons(f)) && Util.entries(icons(f)).isEmpty()){ Util.ofV(() -> Files.delete(icons(f))); }
  }
  private static Stream<String> choices(String ext){ return Stream.of(fileExts+ext+"\\UserChoice", fileExts+ext+"\\UserChoiceLatest"); }
  private static List<String> tree(String key){ return Stream.concat(Stream.of(key), subkeys(key).stream().flatMap(s -> tree(key+"\\"+s).stream())).toList(); }
  private static boolean deletable(String key){
    var result= Arena.ofAuto().allocate(ValueLayout.ADDRESS);
    var status= reg("RegOpenKeyExW", key, 0, delete, result);
    if (status == 0){ call("RegCloseKey", result.get(ValueLayout.ADDRESS, 0)); }
    return status != accessDenied;
  }
  private static Path icons(FamilyId f){ return FileAssociations.lockFolder.resolve(f.name()+"_icons"); }
  private static String openCommand(Path program){ return "\""+program+"\" \"%1\""; }
  static String progId(FamilyId f, Extension e){ return f.name()+"."+e.name(); }
  private static Optional<String> value(String key, String name){
    var size= Arena.ofAuto().allocate(ValueLayout.JAVA_INT);
    size.set(ValueLayout.JAVA_INT, 0, 1024);
    var data= Arena.ofAuto().allocate(1024);
    var status= reg("RegGetValueW", key, wide(name), onlyRegSz, MemorySegment.NULL, data, size);
    if (status == moreData){ data = Arena.ofAuto().allocate(size.get(ValueLayout.JAVA_INT, 0)); status = reg("RegGetValueW", key, wide(name), onlyRegSz, MemorySegment.NULL, data, size); }
    return status == 0 ? Optional.of(data.getString(0, UTF_16LE)) : Optional.empty();
  }
  private static Map<String,String> values(String key){
    var res= new LinkedHashMap<String,String>();
    names(key).stream().filter(n -> !n.isEmpty()).forEach(n -> value(key, n).ifPresent(v -> res.put(n, v)));
    return Collections.unmodifiableMap(res);
  }
  private static List<String> names(String key){ return listed("RegEnumValueW", key); }
  private static List<String> subkeys(String key){ return listed("RegEnumKeyExW", key); }
  private static List<String> listed(String enumerate, String key){
    var result= Arena.ofAuto().allocate(ValueLayout.ADDRESS);
    if (reg("RegOpenKeyExW", key, 0, keyRead, result) != 0){ return List.of(); }
    var handle= result.get(ValueLayout.ADDRESS, 0);
    var name= Arena.ofAuto().allocate(2L * nameMax);
    var size= Arena.ofAuto().allocate(ValueLayout.JAVA_INT);
    var res= new ArrayList<String>();
    var status= 0;
    for (int i= 0; status == 0; i += 1){
      size.set(ValueLayout.JAVA_INT, 0, nameMax);
      status= call(enumerate, handle, i, name, size, MemorySegment.NULL, MemorySegment.NULL, MemorySegment.NULL, MemorySegment.NULL);
      if (status == 0){ res.add(name.getString(0, UTF_16LE)); }
    }
    assert status == noMoreItems;
    call("RegCloseKey", handle);
    return List.copyOf(res);
  }
  private static void set(Entry e){
    var data= wide(e.data());
    written(reg("RegSetKeyValueW", e.key(), wide(e.name()), regSz, data, (int)data.byteSize()));
  }
  private static void setDword(String key, String name){ written(reg("RegSetKeyValueW", key, wide(name), regDword, Arena.ofAuto().allocate(ValueLayout.JAVA_INT), 4)); }
  private static void deleteKey(String key){ written(reg("RegDeleteTreeW", key)); }
  private static void deleteValue(String key, String name){ written(reg("RegDeleteKeyValueW", key, wide(name))); }
  private static void written(int status){ if (status != 0 && status != notFound){ throw new Error("Broken Environment"); } }
  private static MemorySegment wide(String s){ return Arena.ofAuto().allocateFrom(s, UTF_16LE); }
  private static int reg(String function, String key, Object... rest){
    var root= MemorySegment.ofAddress(key.startsWith("HKEY_CLASSES_ROOT\\") ? 0x80000000 : 0x80000001);
    var sub= wide(key.substring(key.indexOf('\\') + 1));
    return call(function, Stream.concat(Stream.of(root, sub), Stream.of(rest)).toArray());
  }
  private static final class Desktop{
    @SuppressWarnings("restricted")
    static final SymbolLookup lib= Stream.of("advapi32.dll", "kernel32.dll", "shell32.dll").map(n -> SymbolLookup.libraryLookup(n, Arena.global())).reduce(SymbolLookup::or).orElseThrow();
  }
  private static final Map<String,MethodHandle> handles= new ConcurrentHashMap<>();
  @SuppressWarnings("restricted")
  private static MethodHandle handle(String function, Object... args){
    var layouts= Stream.of(args).map(a -> a instanceof Integer ? ValueLayout.JAVA_INT : ValueLayout.ADDRESS).toArray(MemoryLayout[]::new);
    return Linker.nativeLinker().downcallHandle(Desktop.lib.find(function).orElseThrow(), FunctionDescriptor.of(ValueLayout.JAVA_INT, layouts));
  }
  private static int call(String function, Object... args){
    try{ return (int)handles.computeIfAbsent(function, f -> handle(f, args)).invokeWithArguments(args); }
    catch (Throwable e){ throw new AssertionError(e); }
  }
  @SuppressWarnings("restricted")
  private static void notifyShellOfChange(){
    var notify= FunctionDescriptor.ofVoid(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS);
    try{ Linker.nativeLinker().downcallHandle(Desktop.lib.find("SHChangeNotify").orElseThrow(), notify).invokeWithArguments(assocChanged, 0, MemorySegment.NULL, MemorySegment.NULL); }
    catch (Throwable e){ throw new AssertionError(e); }
  }
}
