package fileassociations;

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
  private static final int anyType= 0xffff;
  private static final int keyRead= 0x20019;
  private static final int keyWrite= 0x20006;
  private static final int delete= 0x00010000;
  private static final int accessDenied= 5;
  private static final int nameMax= 16384;
  private static final Pattern opened= Pattern.compile("\"([^\"]*)\" \"%1\"");
  static Runnable notifyShell= WindowsAssociations::notifyShellOfChange;
  public List<Objective> associations(FamilyId f, FileAssociations fa){ return declared(f).stream().filter(i -> inEffect(i, fa)).map(Item::objective).toList(); }
  private static boolean inEffect(Item i, FileAssociations fa){
    var e= "."+i.objective().extension().name();
    var chosen= value(fileExts+e+"\\UserChoiceLatest\\ProgId", "ProgId").or(() -> value(fileExts+e+"\\UserChoice", "ProgId")).or(() -> value("HKEY_CLASSES_ROOT\\"+e, ""));
    var command= value(classes+i.progId()+"\\shell\\open\\command", "").equals(Optional.of(openCommand(i.objective().program())));
    var icon= Images.ico(fa, i.objective().picture()).filter(ico -> Files.isRegularFile(i.icon()) && Arrays.equals(Util.of(() -> Files.readAllBytes(i.icon())), ico));
    return chosen.equals(Optional.of(i.progId())) && command && Images.wrong(i.objective().picture()).isEmpty() && icon.isPresent();
  }
  private static List<Item> declared(FamilyId f){
    var res= new ArrayList<Item>();
    for (var progId : progIds(f)){
      var program= value(classes+progId+"\\shell\\open\\command", "").map(opened::matcher).filter(Matcher::matches).map(m -> Path.of(m.group(1)));
      var picture= value(classes+progId, pictureValue).filter(v -> v.matches("(?:[0-9a-f]{2})+")).map(Util::unhex);
      var icon= value(classes+progId+"\\DefaultIcon", "").filter(v -> v.endsWith(",0")).map(v -> Path.of(v.substring(0, v.length() - 2)));
      var e= Extension.read(progId.substring(f.name().length() + 1)).orElseThrow();
      if (program.isPresent() && picture.isPresent() && icon.isPresent()){ res.add(new Item(new Objective(e, program.get(), picture.get()), progId, icon.get())); }
    }
    return List.copyOf(res);
  }
  private static List<String> progIds(FamilyId f){ return subkeys(classes.substring(0, classes.length() - 1)).stream().filter(k -> k.startsWith(f.name()+".") && Extension.read(k.substring(f.name().length() + 1)).isPresent()).toList(); }
  public boolean ableToMakeIcon(Path picture, FileAssociations fa){ return Images.ico(fa, picture).isPresent(); }
  public Obstacles obstacles(FamilyId f, List<Objective> objectives, FileAssociations fa){
    var blocked= objectives.stream().map(Objective::extension).filter(e -> !ableToChange(f, e)).toList();
    return new Obstacles(Stream.of(icons(f)).filter(p -> !Util.writableForCreation(p)).toList(), blocked);
  }
  private static boolean ableToChange(FamilyId f, Extension e){
    var ext= "."+e.name();
    var keys= Stream.of(classes+ext, classes+progId(f, e)).allMatch(WindowsAssociations::writable);
    var plain= type(classes+ext, "").filter(t -> t != regSz).isEmpty();
    return keys && plain && userChoices(ext).flatMap(k -> tree(k).stream()).allMatch(WindowsAssociations::deletable);
  }
  public void commit(FamilyId f, List<Objective> objectives, FileAssociations fa){
    for (var o : objectives){
      var e= "."+o.extension().name();
      var progId= progId(f, o.extension());
      userChoices(e).forEach(WindowsAssociations::deleteKey);
      var previous= value(classes+progId, previousValue).or(() -> value(classes+e, "").filter(p -> !p.equals(progId) && !p.isEmpty()));
      var ico= Images.ico(fa, o.picture()).orElseThrow();
      var file= icons(f).resolve(Util.hash(ico)+".ico");
      Util.write(file, ico);
      deleteKey(classes+progId);
      entries(f, o, file, previous).forEach(WindowsAssociations::set);
      setDword(toasts, progId+"_"+e);
    }
    tidyIcons(f);
    notifyShell.run();
  }
  private static List<Entry> entries(FamilyId f, Objective o, Path ico, Optional<String> previous){
    var e= "."+o.extension().name();
    var progId= progId(f, o.extension());
    var res= new ArrayList<>(List.of(new Entry(classes+progId, pictureValue, Util.hex(o.picture())),
      new Entry(classes+progId+"\\DefaultIcon", "", ico+",0"),
      new Entry(classes+progId+"\\shell\\open\\command", "", openCommand(o.program())),
      new Entry(classes+e, "", progId),
      new Entry(classes+e+"\\OpenWithProgids", progId, "")));
    previous.ifPresent(p -> res.add(new Entry(classes+progId, previousValue, p)));
    return List.copyOf(res);
  }
  public Obstacles obstaclesToRelease(FamilyId f, Predicate<Extension> gone){
    var mine= mine(f, gone);
    var keys= chosen(gone, mine).stream().filter(k -> !deletable(k)).map(k -> k.substring(fileExts.length() + 1, k.indexOf('\\', fileExts.length())));
    var plain= mine.stream().map(i -> i.objective().extension()).filter(e -> type(classes+"."+e.name(), "").filter(t -> t != regSz).isPresent());
    return new Obstacles(List.of(), Stream.concat(keys.flatMap(k -> Extension.read(k).stream()), plain).distinct().toList());
  }
  public void release(FamilyId f, Predicate<Extension> gone, List<Objective> inEffect){
    var mine= mine(f, gone);
    var chosen= chosen(gone, mine);
    var listed= openedWith(gone, mine);
    if (mine.isEmpty() && chosen.isEmpty() && listed.isEmpty()){ return; }
    var named= chosen.stream().map(k -> value(k.endsWith("Latest") ? k+"\\ProgId" : k, "ProgId").orElseThrow()).toList();
    chosen.forEach(WindowsAssociations::deleteKey);
    listed.forEach(v -> deleteValue(v.key(), v.name()));
    mine.forEach(i -> dropped(i.progId()));
    tidyIcons(f);
    var programs= inEffect.stream().map(o -> "Applications\\"+o.program().getFileName()).toList();
    if (inEffect.stream().anyMatch(o -> gone.test(o.extension())) || named.stream().anyMatch(programs::contains)){ notifyShell.run(); }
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
  private static List<Item> mine(FamilyId f, Predicate<Extension> gone){ return declared(f).stream().filter(i -> gone.test(i.objective().extension())).toList(); }
  private static List<String> released(Predicate<Extension> gone){
    return subkeys(fileExts.substring(0, fileExts.length() - 1)).stream().filter(k -> k.startsWith(".") && Extension.read(k.substring(1)).filter(gone).isPresent()).toList();
  }
  private static List<String> chosen(Predicate<Extension> gone, List<Item> mine){
    var names= Stream.concat(mine.stream().map(Item::progId), mine.stream().map(i -> "Applications\\"+i.objective().program().getFileName())).toList();
    return released(gone).stream().flatMap(WindowsAssociations::userChoices).filter(k -> value(k.endsWith("Latest") ? k+"\\ProgId" : k, "ProgId").filter(names::contains).isPresent()).toList();
  }
  private static List<Entry> openedWith(Predicate<Extension> gone, List<Item> mine){
    var exes= mine.stream().map(i -> i.objective().program().getFileName().toString()).toList();
    return released(gone).stream().map(e -> fileExts+e+"\\OpenWithList").flatMap(k -> listedWith(k, exes)).toList();
  }
  private static Stream<Entry> listedWith(String key, List<String> exes){ return values(key).entrySet().stream().filter(v -> exes.contains(v.getValue())).map(v -> new Entry(key, v.getKey(), v.getValue())); }
  private static void tidyIcons(FamilyId f){
    var used= declared(f).stream().map(Item::icon).toList();
    Util.entries(icons(f)).stream().filter(p -> !used.contains(p)).forEach(p -> Util.ofV(() -> Files.delete(p)));
    if (Files.isDirectory(icons(f)) && Util.entries(icons(f)).isEmpty()){ Util.ofV(() -> Files.delete(icons(f))); }
  }
  private static Stream<String> userChoices(String ext){ return Stream.of(fileExts+ext+"\\UserChoice", fileExts+ext+"\\UserChoiceLatest"); }
  private static List<String> tree(String key){ return Stream.concat(Stream.of(key), subkeys(key).stream().flatMap(s -> tree(key+"\\"+s).stream())).toList(); }
  private static boolean deletable(String key){ return opens(key, delete); }
  private static boolean writable(String key){ return opens(key, keyWrite); }
  private static boolean opens(String key, int access){
    var result= Arena.ofAuto().allocate(ValueLayout.ADDRESS);
    var status= reg("RegOpenKeyExW", key, 0, access, result);
    if (status == 0){ call("RegCloseKey", result.get(ValueLayout.ADDRESS, 0)); }
    return status != accessDenied;
  }
  private static Path icons(FamilyId f){ return FileAssociations.lockFolder.resolve(f.name()+"_icons"); }
  private static String openCommand(Path program){ return "\""+program+"\" \"%1\""; }
  private static String progId(FamilyId f, Extension e){ return f.name()+"."+e.name(); }
  private static Optional<String> value(String key, String name){
    var size= Arena.ofAuto().allocate(ValueLayout.JAVA_INT);
    size.set(ValueLayout.JAVA_INT, 0, 1024);
    var data= Arena.ofAuto().allocate(1024);
    var status= reg("RegGetValueW", key, wide(name), onlyRegSz, MemorySegment.NULL, data, size);
    if (status == moreData){ data = Arena.ofAuto().allocate(size.get(ValueLayout.JAVA_INT, 0)); status = reg("RegGetValueW", key, wide(name), onlyRegSz, MemorySegment.NULL, data, size); }
    return status == 0 ? Optional.of(string(data)) : Optional.empty();
  }
  private static Optional<Integer> type(String key, String name){
    var type= Arena.ofAuto().allocate(ValueLayout.JAVA_INT);
    var status= reg("RegGetValueW", key, wide(name), anyType, type, MemorySegment.NULL, MemorySegment.NULL);
    return status == 0 ? Optional.of(type.get(ValueLayout.JAVA_INT, 0)) : Optional.empty();
  }
  private static Map<String,String> values(String key){
    var res= new LinkedHashMap<String,String>();
    names(key).stream().filter(n -> !n.isEmpty()).forEach(n -> value(key, n).ifPresent(v -> res.put(n, v)));
    return Map.copyOf(res);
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
      if (status == 0){ res.add(string(name)); }
    }
    assert status == noMoreItems;
    call("RegCloseKey", handle);
    return List.copyOf(res);
  }
  private static void set(Entry e){
    var data= wide(e.data());
    succeeded(reg("RegSetKeyValueW", e.key(), wide(e.name()), regSz, data, (int)data.byteSize()));
  }
  private static void setDword(String key, String name){ succeeded(reg("RegSetKeyValueW", key, wide(name), regDword, Arena.ofAuto().allocate(ValueLayout.JAVA_INT), 4)); }
  private static void deleteKey(String key){ succeeded(reg("RegDeleteTreeW", key)); }
  private static void deleteValue(String key, String name){ succeeded(reg("RegDeleteKeyValueW", key, wide(name))); }
  private static void succeeded(int status){ if (status != 0 && status != notFound){ throw new Error("Broken Environment"); } }
  private static MemorySegment wide(String s){
    var res= Arena.ofAuto().allocate(2L * (s.length() + 1));
    for (var i= 0; i < s.length(); i += 1){ res.set(ValueLayout.JAVA_CHAR_UNALIGNED, 2L * i, s.charAt(i)); }
    return res;
  }
  private static String string(MemorySegment wide){
    var res= new StringBuilder();
    for (var i= 0L; wide.get(ValueLayout.JAVA_CHAR_UNALIGNED, i) != 0; i += 2){ res.append(wide.get(ValueLayout.JAVA_CHAR_UNALIGNED, i)); }
    return res.toString();
  }
  private static int reg(String function, String key, Object... rest){
    var root= MemorySegment.ofAddress(key.startsWith("HKEY_CLASSES_ROOT\\") ? 0x80000000 : 0x80000001);
    var sub= wide(key.substring(key.indexOf('\\') + 1));
    return call(function, Stream.concat(Stream.of(root, sub), Stream.of(rest)).toArray());
  }
  private static final class Native{
    @SuppressWarnings("restricted")
    static final SymbolLookup lib= Stream.of("advapi32.dll", "kernel32.dll", "shell32.dll").map(n -> SymbolLookup.libraryLookup(n, Arena.global())).reduce(SymbolLookup::or).orElseThrow();
  }
  private static final Map<List<Object>,MethodHandle> handles= new ConcurrentHashMap<>();
  @SuppressWarnings("restricted")
  private static MethodHandle handle(List<Object> key){ return Linker.nativeLinker().downcallHandle(Native.lib.find((String)key.getFirst()).orElseThrow(), (FunctionDescriptor)key.getLast()); }
  private static Object called(String function, MemoryLayout res, Object... args){
    var layouts= Stream.of(args).map(a -> a instanceof Integer ? ValueLayout.JAVA_INT : ValueLayout.ADDRESS).toArray(MemoryLayout[]::new);
    var type= res == null ? FunctionDescriptor.ofVoid(layouts) : FunctionDescriptor.of(res, layouts);
    try{ return handles.computeIfAbsent(List.of(function, type), WindowsAssociations::handle).invokeWithArguments(args); }
    catch (Throwable e){ throw new AssertionError(e); }
  }
  private static int call(String function, Object... args){ return (int)called(function, ValueLayout.JAVA_INT, args); }
  private static void notifyShellOfChange(){ called("SHChangeNotify", null, assocChanged, 0, MemorySegment.NULL, MemorySegment.NULL); }
}
