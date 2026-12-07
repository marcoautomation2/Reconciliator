package fileassociations;

import java.lang.foreign.Arena;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

final class WindowsAssociations implements Desk{
  record Entry(String key, String name, String data){}
  record Item(Objective objective, String progId, Path icon){}
  private static final String prefix= "fileassociations";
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
  private static final Pattern command= Pattern.compile("\"([^\"<>|?*]*)\".*|([^ \"<>|?*]+)(?: .*)?");
  private static final Pattern progIdName= Pattern.compile("([a-z]{1,24})[.]([a-z0-9]{1,14})");
  static Runnable notifyShell= WindowsAssociations::notifyShellOfChange;
  public List<Kept> associations(FamilyId f){ return declared(f).stream().filter(WindowsAssociations::inEffect).map(i -> new Kept(i.objective(), Util.content(i.icon()))).toList(); }
  private static boolean inEffect(Item i){
    var command= value(classes+i.progId()+"\\shell\\open\\command", "").equals(Optional.of(openCommand(i.objective().program())));
    return choice(dotted(i.objective().extension())).equals(Optional.of(i.progId())) && command;
  }
  private static Optional<String> choice(String ext){ return userChoices(ext).flatMap(k -> chosen(k).stream()).findFirst().or(() -> value("HKEY_CLASSES_ROOT\\"+ext, "")); }
  private static Optional<String> chosen(String userChoice){ return value(userChoice.endsWith("Latest") ? userChoice+"\\ProgId" : userChoice, "ProgId"); }
  private static List<Item> declared(FamilyId f){
    var res= new ArrayList<Item>();
    for (var progId : progIds(f)){
      var program= value(classes+progId+"\\shell\\open\\command", "").map(opened::matcher).filter(Matcher::matches).map(m -> Path.of(m.group(1)));
      var picture= value(classes+progId, pictureValue).filter(v -> v.matches("(?:[0-9a-f]{2})+")).flatMap(Util::unhex);
      var icon= value(classes+progId+"\\DefaultIcon", "").filter(v -> v.endsWith(",0")).map(v -> Path.of(v.substring(0, v.length() - 2)));
      if (program.isPresent() && picture.isPresent() && icon.isPresent()){ res.add(new Item(new Objective(extensionOf(progId), program.get(), picture.get()), progId, icon.get())); }
    }
    return List.copyOf(res);
  }
  private static List<String> libraryProgIds(){ return subkeys(classes.substring(0, classes.length() - 1)).stream().filter(k -> progIdName.matcher(Util.lower(k)).matches() && marked(k)).toList(); }
  private static List<String> progIds(FamilyId f){ return libraryProgIds().stream().filter(k -> Util.lower(k).startsWith(f.name()+".")).toList(); }
  private static List<String> others(FamilyId f, Extension e){ return libraryProgIds().stream().filter(k -> Util.lower(k).endsWith("."+e.name()) && !Util.lower(k).startsWith(f.name()+".")).toList(); }
  private static boolean marked(String progId){ return names(classes+progId).stream().anyMatch(pictureValue::equalsIgnoreCase); }
  private static Extension extensionOf(String progId){ return Extension.read(progId.substring(progId.indexOf('.') + 1)).orElseThrow(); }
  private static Extension extensionAt(String key){ return Extension.read(key.substring(fileExts.length() + 1, key.indexOf('\\', fileExts.length()))).orElseThrow(); }
  private static Optional<Path> programOf(String progId){ return value(classes+progId+"\\shell\\open\\command", "").map(opened::matcher).filter(Matcher::matches).map(m -> Path.of(m.group(1))); }
  public Optional<byte[]> icon(Path picture, FileAssociations fa){ return Images.ico(fa, picture); }
  public Optional<Path> opener(Extension e){
    var line= choice(dotted(e)).flatMap(p -> value("HKEY_CLASSES_ROOT\\"+p+"\\shell\\open\\command", "")).map(command::matcher).filter(Matcher::matches);
    return line.map(m -> Path.of(m.group(1) != null ? m.group(1) : m.group(2)));
  }
  public Obstacles obstacles(FamilyId f, List<Objective> objectives, FileAssociations fa){
    var blocked= objectives.stream().map(Objective::extension).filter(e -> !ableToChange(f, e)).toList();
    return new Obstacles(Stream.of(own()).filter(p -> !Util.changeable(p)).toList(), blocked);
  }
  private static boolean ableToChange(FamilyId f, Extension e){
    var ext= dotted(e);
    var progId= progId(f, e);
    var foreign= status(classes+progId, keyRead) != notFound && !marked(progId);
    var keys= Stream.concat(Stream.of(classes+ext, classes+progId, toasts), others(f, e).stream().map(k -> classes+k)).allMatch(WindowsAssociations::writable);
    return !foreign && keys && plain(ext) && userChoices(ext).flatMap(k -> tree(k).stream()).allMatch(WindowsAssociations::deletable);
  }
  private static boolean plain(String ext){ return type(classes+ext, "").filter(t -> t != regSz).isEmpty(); }
  public void commit(FamilyId f, List<Objective> objectives, FileAssociations fa){
    for (var o : objectives){
      var e= dotted(o.extension());
      var progId= progId(f, o.extension());
      others(f, o.extension()).forEach(WindowsAssociations::dropped);
      userChoices(e).forEach(WindowsAssociations::deleteKey);
      var previous= value(classes+progId, previousValue).or(() -> value(classes+e, "").filter(p -> !p.equals(progId) && !p.isEmpty()));
      var ico= Images.ico(fa, o.picture()).orElseThrow();
      var file= own().resolve(prefix+"_"+f.name()+"_"+Util.hash(ico)+".ico");
      Util.write(file, ico);
      deleteKey(classes+progId);
      entries(o, progId, file, previous).forEach(WindowsAssociations::set);
      setDword(toasts, progId+"_"+e);
    }
    tidyIcons();
    notifyShell.run();
  }
  private static List<Entry> entries(Objective o, String progId, Path ico, Optional<String> previous){
    var e= dotted(o.extension());
    var res= new ArrayList<>(List.of(new Entry(classes+progId, pictureValue, Util.hex(o.picture())),
      new Entry(classes+progId+"\\DefaultIcon", "", ico+",0"),
      new Entry(classes+progId+"\\shell\\open\\command", "", openCommand(o.program())),
      new Entry(classes+e, "", progId),
      new Entry(classes+e+"\\OpenWithProgids", progId, "")));
    previous.ifPresent(p -> res.add(new Entry(classes+progId, previousValue, p)));
    return List.copyOf(res);
  }
  public Obstacles obstaclesToRelease(FamilyId f, Predicate<Extension> gone, Set<Path> programs){
    var mine= mine(f, gone, programs);
    var chosen= chosen(gone, names(mine, programs));
    var exts= Stream.of(mine.stream().map(WindowsAssociations::extensionOf), chosen.stream().map(WindowsAssociations::extensionAt), openedWith(gone, programs).stream().map(v -> extensionAt(v.key()))).flatMap(s -> s).distinct();
    var blocked= exts.filter(e -> !ableToRelease(e, mine, chosen)).toList();
    return new Obstacles(Stream.of(own()).filter(p -> Files.exists(p) && !Files.isWritable(p)).toList(), blocked);
  }
  private static boolean ableToRelease(Extension e, List<String> mine, List<String> chosen){
    var ext= dotted(e);
    var keys= Stream.of(classes+ext, classes+ext+"\\OpenWithProgids", toasts, fileExts+ext+"\\OpenWithProgids", fileExts+ext+"\\OpenWithList").allMatch(WindowsAssociations::writable);
    var gone= Stream.concat(mine.stream().filter(p -> extensionOf(p).equals(e)).map(p -> classes+p), chosen.stream().filter(k -> k.startsWith(fileExts+ext+"\\"))).flatMap(k -> tree(k).stream());
    return keys && plain(ext) && gone.allMatch(WindowsAssociations::deletable);
  }
  public void release(FamilyId f, Predicate<Extension> gone, Set<Path> programs){
    var mine= mine(f, gone, programs);
    chosen(gone, names(mine, programs)).forEach(WindowsAssociations::deleteKey);
    openedWith(gone, programs).forEach(v -> deleteValue(v.key(), v.name()));
    mine.forEach(WindowsAssociations::dropped);
    tidyIcons();
    notifyShell.run();
  }
  private static List<String> mine(FamilyId f, Predicate<Extension> gone, Set<Path> programs){
    var others= libraryProgIds().stream().filter(p -> !Util.lower(p).startsWith(f.name()+".") && programOf(p).filter(programs::contains).isPresent());
    return Stream.concat(progIds(f).stream(), others).filter(p -> gone.test(extensionOf(p))).toList();
  }
  private static List<String> names(List<String> progIds, Set<Path> programs){ return Stream.concat(progIds.stream(), programs.stream().map(WindowsAssociations::application)).toList(); }
  private static String application(Path program){ return "Applications\\"+program.getFileName(); }
  private static void dropped(String progId){
    var e= "."+extensionOf(progId).name();
    var extKey= classes+e;
    var previous= value(classes+progId, previousValue).filter(p -> status("HKEY_CLASSES_ROOT\\"+p, keyRead) != notFound);
    if (value(extKey, "").equals(Optional.of(progId))){ previous.ifPresentOrElse(p -> set(new Entry(extKey, "", p)), () -> deleteValue(extKey, "")); }
    deleteKey(classes+progId);
    deleteValue(extKey+"\\OpenWithProgids", progId);
    if (names(extKey+"\\OpenWithProgids").isEmpty()){ deleteKey(extKey+"\\OpenWithProgids"); }
    if (subkeys(extKey).isEmpty() && names(extKey).isEmpty()){ deleteKey(extKey); }
    deleteValue(toasts, progId+"_"+e);
    deleteValue(fileExts+e+"\\OpenWithProgids", progId);
  }
  private static List<String> released(Predicate<Extension> gone){
    return subkeys(fileExts.substring(0, fileExts.length() - 1)).stream().filter(k -> k.startsWith(".") && Extension.read(k.substring(1)).filter(gone).isPresent()).toList();
  }
  private static List<String> chosen(Predicate<Extension> gone, List<String> names){
    return released(gone).stream().flatMap(WindowsAssociations::userChoices).filter(k -> chosen(k).filter(names::contains).isPresent()).toList();
  }
  private static List<Entry> openedWith(Predicate<Extension> gone, Set<Path> programs){
    var exes= programs.stream().map(p -> p.getFileName().toString()).toList();
    return released(gone).stream().map(e -> fileExts+e+"\\OpenWithList").flatMap(k -> values(k).stream()).filter(v -> exes.contains(v.data())).toList();
  }
  private static void tidyIcons(){
    var used= libraryProgIds().stream().flatMap(p -> value(classes+p+"\\DefaultIcon", "").stream()).toList();
    Util.entries(own()).stream().filter(p -> !used.contains(p+",0")).forEach(p -> Util.ofV(() -> Files.delete(p)));
    if (Files.isDirectory(own()) && Util.entries(own()).isEmpty()){ Util.ofV(() -> Files.delete(own())); }
  }
  private static Stream<String> userChoices(String ext){ return Stream.of(fileExts+ext+"\\UserChoiceLatest", fileExts+ext+"\\UserChoice"); }
  private static List<String> tree(String key){ return Stream.concat(Stream.of(key), subkeys(key).stream().flatMap(s -> tree(key+"\\"+s).stream())).toList(); }
  private static boolean deletable(String key){ return status(key, delete) != accessDenied; }
  private static boolean writable(String key){ return status(key, keyWrite) != accessDenied; }
  private static int status(String key, int access){
    var result= Arena.ofAuto().allocate(ValueLayout.ADDRESS);
    var status= reg("RegOpenKeyExW", key, 0, access, result);
    if (status == 0){ call("RegCloseKey", result.get(ValueLayout.ADDRESS, 0)); }
    return status;
  }
  private static Path own(){ return Path.of(System.getenv("LOCALAPPDATA"), prefix); }
  private static String dotted(Extension e){ return "."+e.name(); }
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
  private static List<Entry> values(String key){ return names(key).stream().filter(n -> !n.isEmpty()).flatMap(n -> value(key, n).map(v -> new Entry(key, n, v)).stream()).toList(); }
  private static List<String> names(String key){ return enumerated("RegEnumValueW", key); }
  private static List<String> subkeys(String key){ return enumerated("RegEnumKeyExW", key); }
  private static List<String> enumerated(String enumerate, String key){
    var result= Arena.ofAuto().allocate(ValueLayout.ADDRESS);
    if (reg("RegOpenKeyExW", key, 0, keyRead, result) != 0){ return List.of(); }
    var handle= result.get(ValueLayout.ADDRESS, 0);
    var name= Arena.ofAuto().allocate(2L * nameMax + 2);
    var size= Arena.ofAuto().allocate(ValueLayout.JAVA_INT);
    var res= new ArrayList<String>();
    var status= 0;
    for (int i= 0; status == 0; i += 1){
      size.set(ValueLayout.JAVA_INT, 0, nameMax);
      name.fill((byte)0);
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
  private static MemorySegment wide(String s){ return Arena.ofAuto().allocateFrom(ValueLayout.JAVA_BYTE, Util.windowsBytes(s+"\0")); }
  private static String string(MemorySegment wide){
    var all= Util.windowsString(wide.toArray(ValueLayout.JAVA_BYTE));
    return all.substring(0, all.indexOf('\0'));
  }
  private static int reg(String function, String key, Object... rest){
    var root= MemorySegment.ofAddress(key.startsWith("HKEY_CLASSES_ROOT\\") ? 0x80000000 : 0x80000001);
    var sub= wide(key.substring(key.indexOf('\\') + 1));
    return call(function, Stream.concat(Stream.of(root, sub), Stream.of(rest)).toArray());
  }
  private static final class Native{ static final SymbolLookup lib= Stream.of("advapi32.dll", "kernel32.dll", "shell32.dll").map(Util::library).reduce(SymbolLookup::or).orElseThrow(); }
  private static Object called(String function, MemoryLayout res, Object... args){
    var layouts= Stream.of(args).map(a -> a instanceof Integer ? ValueLayout.JAVA_INT : ValueLayout.ADDRESS).toArray(MemoryLayout[]::new);
    return Util.call(Native.lib, function, res, layouts, args);
  }
  private static int call(String function, Object... args){ return (int)called(function, ValueLayout.JAVA_INT, args); }
  private static void notifyShellOfChange(){ called("SHChangeNotify", null, assocChanged, 0, MemorySegment.NULL, MemorySegment.NULL); }
}
