package fileassociations;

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
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
import java.util.stream.Stream;

final class MacAssociations implements Desk{
  record Declared(String type, Path bundle){}
  record Item(Objective objective, String type, String icon){}
  static Path home= Path.of(System.getProperty("user.home"), "Library", "Application Support", "fileassociations");
  static Function<String,List<Declared>> declared= MacAssociations::declaredOnDesktop;
  static Function<String,List<String>> tags= MacAssociations::tagsOnDesktop;
  static ToIntFunction<Path> register= MacAssociations::registerOnDesktop;
  static Function<String,Optional<Path>> holder= MacAssociations::holderOnDesktop;
  static String preferences= "com.apple.LaunchServices/com.apple.launchservices.secure";
  static List<String> reload= List.of("killall", "lsd");
  private static final Pattern launcher= Pattern.compile("#!/bin/sh\nexec '(.*)' "+FileAssociations.openedByDesk+"\n", Pattern.DOTALL);
  private static final Pattern item= Pattern.compile("([a-z0-9]{1,14}) (\\S+) ([0-9a-f]{16}[.]icns) ((?:[0-9a-f]{2})+)");
  private static final int utf8= 0x08000100;
  private static final Path gone= Path.of("/");
  public List<Objective> associations(FamilyId f, FileAssociations fa){
    return bundles(f).stream().flatMap(b -> items(b).stream().filter(i -> inEffect(b, i, fa))).map(Item::objective).toList();
  }
  private static boolean inEffect(Path bundle, Item i, FileAssociations fa){
    var picture= i.objective().picture();
    if (Images.wrong(picture).isPresent()){ return false; }
    var file= bundle.resolve("Contents/Resources").resolve(i.icon());
    return Files.isRegularFile(file) && Arrays.equals(Util.of(() -> Files.readAllBytes(file)), Images.icns(fa, picture)) && holder.apply(i.objective().extension().name()).equals(Optional.of(bundle));
  }
  private static List<Path> bundles(FamilyId f){ return Util.entries(home).stream().filter(p -> p.getFileName().toString().matches(f.name()+"-[0-9a-f]{16}[.]app")).toList(); }
  private static Path bundle(FamilyId f, Path program){ return home.resolve(f.name()+"-"+Util.hash(program.toString().getBytes(UTF_8))+".app"); }
  private static String bundleIdentifier(Path bundle){ return bundle.getFileName().toString().replaceFirst("[.]app$", ""); }
  private static List<Item> items(Path bundle){
    var script= bundle.resolve("Contents/MacOS").resolve(bundleIdentifier(bundle).replaceFirst("-.*", ""));
    var m= launcher.matcher(Files.isRegularFile(script) ? new String(Util.of(() -> Files.readAllBytes(script)), UTF_8) : "");
    if (!m.matches()){ return List.of(); }
    var program= Path.of(m.group(1).replace("'\\''", "'"));
    var file= bundle.resolve("Contents/Resources/objectives.txt");
    var lines= Files.isRegularFile(file) ? Util.of(() -> Files.readAllLines(file)) : List.<String>of();
    return lines.stream().map(item::matcher).filter(Matcher::matches)
      .map(l -> new Item(new Objective(new Extension(l.group(1)), program, Path.of(new String(HexFormat.of().parseHex(l.group(4)), UTF_8))), l.group(2), l.group(3))).toList();
  }
  private static List<Item> items(FamilyId f){ return bundles(f).stream().flatMap(b -> items(b).stream()).toList(); }
  public Refusal notAble(FamilyId f, List<Objective> objectives, FileAssociations fa){
    var held= associations(f, fa);
    var covered= objectives.stream().filter(o -> others(o.extension()).stream().filter(d -> tags.apply(d.type()).stream().map(t -> t.toLowerCase(Locale.ROOT)).filter(t -> !t.equals(o.extension().name()))
      .anyMatch(t -> Stream.concat(objectives.stream(), held.stream()).noneMatch(x -> x.extension().name().equals(t) && x.program().equals(o.program()) && x.picture().equals(o.picture())))).findAny().isPresent()).map(Objective::extension).toList();
    return new Refusal(unwritable(f), covered);
  }
  public Refusal notAbleToRelease(FamilyId f, Predicate<Extension> released){ return new Refusal(unwritable(f), List.of()); }
  private static List<Path> unwritable(FamilyId f){
    var places= Stream.concat(Stream.of(home, choices()), bundles(f).stream().flatMap(b -> Util.tree(b).stream().filter(Files::isDirectory)));
    return places.filter(p -> Files.exists(p) ? !Files.isWritable(p) : !LinuxAssociations.writableForCreation(p)).toList();
  }
  private static Optional<Declared> others(Extension e){ return declared.apply(e.name()).stream().filter(d -> !d.bundle().startsWith(home)).findFirst(); }
  public void commit(FamilyId f, List<Objective> objectives, FileAssociations fa){
    var exts= objectives.stream().map(Objective::extension).collect(Collectors.toUnmodifiableSet());
    var icons= new LinkedHashMap<Objective,byte[]>();
    objectives.forEach(o -> icons.put(o, Images.icns(fa, o.picture())));
    var fresh= objectives.stream().map(o -> new Item(o, others(o.extension()).map(Declared::type).orElse(f.name()+"."+o.extension().name()), Util.hash(icons.get(o))+".icns")).toList();
    var current= items(f);
    var next= Stream.concat(current.stream().filter(i -> !exts.contains(i.objective().extension())), fresh.stream()).toList();
    var touched= Stream.concat(objectives.stream().map(o -> bundle(f, o.program())), current.stream().filter(i -> exts.contains(i.objective().extension())).map(i -> bundle(f, i.objective().program()))).distinct().toList();
    var added= new LinkedHashMap<String,byte[]>();
    fresh.forEach(i -> added.put(i.icon(), icons.get(i.objective())));
    touched.forEach(b -> written(f, b, next.stream().filter(i -> bundle(f, i.objective().program()).equals(b)).toList(), added));
    var chosen= new LinkedHashMap<String,String>();
    fresh.forEach(i -> chosen.put(i.type(), bundleIdentifier(bundle(f, i.objective().program()))));
    choose(f, chosen);
  }
  public void release(FamilyId f, Predicate<Extension> released, boolean refresh){
    var all= items(f);
    var gone= all.stream().filter(i -> released.test(i.objective().extension())).toList();
    var emptied= bundles(f).stream().filter(b -> items(b).stream().allMatch(gone::contains)).map(MacAssociations::bundleIdentifier).collect(Collectors.toUnmodifiableSet());
    bundles(f).stream().filter(b -> items(b).isEmpty() || items(b).stream().anyMatch(gone::contains)).forEach(b -> written(f, b, items(b).stream().filter(i -> !gone.contains(i)).toList(), Map.of()));
    restored(f, gone.stream().map(Item::type).collect(Collectors.toUnmodifiableSet()), emptied, refresh);
  }
  private static void written(FamilyId f, Path bundle, List<Item> items, Map<String,byte[]> added){
    if (items.isEmpty()){ removed(f, bundle); return; }
    var contents= bundle.resolve("Contents");
    var resources= contents.resolve("Resources");
    var documents= Util.join(items.stream().map(i -> document(i.icon(), i.type(), own(f, i) ? "Owner" : "Alternate")), "", "", "");
    var exported= Util.join(items.stream().filter(i -> own(f, i)).map(i -> exported(i.type(), i.objective().extension().name(), i.icon())), "", "", "");
    var lines= Util.join(items.stream().map(i -> i.objective().extension().name()+" "+i.type()+" "+i.icon()+" "+HexFormat.of().formatHex(i.objective().picture().toString().getBytes(UTF_8))+"\n"), "", "", "");
    var icons= items.stream().map(Item::icon).toList();
    Util.entries(resources).stream().filter(p -> p.getFileName().toString().endsWith(".icns") && !icons.contains(p.getFileName().toString())).forEach(p -> Util.ofV(() -> Files.delete(p)));
    items.stream().filter(i -> added.containsKey(i.icon())).forEach(i -> Util.write(resources.resolve(i.icon()), added.get(i.icon())));
    Util.write(resources.resolve("objectives.txt"), lines);
    Util.write(contents.resolve("Info.plist"), plist(f, bundleIdentifier(bundle), documents, exported));
    var script= contents.resolve("MacOS").resolve(f.name());
    Util.write(script, "#!/bin/sh\nexec '"+items.getFirst().objective().program().toString().replace("'", "'\\''")+"' "+FileAssociations.openedByDesk+"\n");
    var executable= script.toFile().setExecutable(true);
    assert executable;
    registered(bundle);
  }
  private static boolean own(FamilyId f, Item i){ return i.type().equals(f.name()+"."+i.objective().extension().name()); }
  private static void removed(FamilyId f, Path bundle){
    if (!Files.exists(bundle)){ return; }
    Util.cleanDir(bundle);
    Util.write(bundle.resolve("Contents/Info.plist"), plist(f, bundleIdentifier(bundle), "", ""));
    registered(bundle);
    Util.rmTree(bundle);
    if (Util.entries(home).isEmpty()){ Util.ofV(() -> Files.deleteIfExists(home)); }
  }
  private static void registered(Path bundle){ if (register.applyAsInt(bundle) != 0){ throw new Error("Broken Environment"); } }
  private static Path choices(){ return Path.of(System.getProperty("user.home"), "Library", "Preferences", preferences+".plist"); }
  private static Path previous(FamilyId f){ return home.resolve(f.name()+".previous.plist"); }
  @SuppressWarnings("restricted")
  private static MemorySegment read(Path file){
    var bytes= Files.exists(file) ? Util.of(() -> Files.readAllBytes(file)) : new byte[0];
    var read= ptr("CFPropertyListCreateWithData", MemorySegment.NULL, ptr("CFDataCreate", MemorySegment.NULL, Arena.ofAuto().allocateFrom(ValueLayout.JAVA_BYTE, bytes), (long)bytes.length), 1L, MemorySegment.NULL, MemorySegment.NULL);
    var isMap= !read.equals(MemorySegment.NULL) && (long)call("CFGetTypeID", ValueLayout.JAVA_LONG, read) == (long)call("CFDictionaryGetTypeID", ValueLayout.JAVA_LONG);
    return isMap ? read : ptr("CFDictionaryCreateMutable", MemorySegment.NULL, 0L, symbol("kCFTypeDictionaryKeyCallBacks"), symbol("kCFTypeDictionaryValueCallBacks"));
  }
  @SuppressWarnings("restricted")
  private static void write(Path file, MemorySegment map){
    var written= ptr("CFPropertyListCreateData", MemorySegment.NULL, map, 200L, 0L, MemorySegment.NULL);
    long size= call("CFDataGetLength", ValueLayout.JAVA_LONG, written);
    Util.write(file, ptr("CFDataGetBytePtr", written).reinterpret(size).toArray(ValueLayout.JAVA_BYTE));
  }
  private static MemorySegment handlers(MemorySegment map){
    var old= ptr("CFDictionaryGetValue", map, cfString("LSHandlers"));
    if (!old.equals(MemorySegment.NULL)){ return old; }
    var res= ptr("CFArrayCreateMutable", MemorySegment.NULL, 0L, symbol("kCFTypeArrayCallBacks"));
    call("CFDictionarySetValue", null, map, cfString("LSHandlers"), res);
    return res;
  }
  private static boolean absent(MemorySegment map){ return !ptr("CFDictionaryGetValue", map, cfString("Absent")).equals(MemorySegment.NULL); }
  private static void markAbsent(MemorySegment map){ call("CFDictionarySetValue", null, map, cfString("Absent"), cfString("yes")); }
  private static void choose(FamilyId f, Map<String,String> chosen){
    var file= read(choices());
    var all= handlers(file);
    var listed= LongStream.range(0, count(all)).filter(i -> type(all, i).filter(t -> chosen.keySet().stream().anyMatch(t::equalsIgnoreCase)).isPresent()).boxed().toList();
    var kept= read(previous(f));
    var keptAll= handlers(kept);
    if (!Files.exists(choices()) && !Files.exists(previous(f))){ markAbsent(kept); }
    for (var i : listed.reversed()){
      if (role(all, i).filter(r -> r.startsWith(f.name()+"-")).isEmpty()){ call("CFArrayAppendValue", null, keptAll, ptr("CFArrayGetValueAtIndex", all, i)); }
      call("CFArrayRemoveValueAtIndex", null, all, i);
    }
    chosen.forEach((t, id) -> {
      var choice= ptr("CFDictionaryCreateMutable", MemorySegment.NULL, 0L, symbol("kCFTypeDictionaryKeyCallBacks"), symbol("kCFTypeDictionaryValueCallBacks"));
      call("CFDictionarySetValue", null, choice, cfString("LSHandlerContentType"), cfString(t));
      call("CFDictionarySetValue", null, choice, cfString("LSHandlerRoleAll"), cfString(id));
      call("CFArrayAppendValue", null, all, choice);
    });
    Util.dirs(home);
    write(previous(f), kept);
    write(choices(), file);
    LinuxAssociations.req(reload);
  }
  private static void restored(FamilyId f, Set<String> types, Set<String> emptied, boolean refresh){
    var file= read(choices());
    var all= handlers(file);
    Predicate<Long> mine= i -> role(all, i).filter(r -> r.startsWith(f.name()+"-") && (emptied.contains(r) || type(all, i).filter(t -> types.stream().anyMatch(t::equalsIgnoreCase)).isPresent())).isPresent();
    var named= LongStream.range(0, count(all)).boxed().filter(mine).toList();
    named.reversed().forEach(i -> call("CFArrayRemoveValueAtIndex", null, all, i));
    var kept= read(previous(f));
    var keptAll= handlers(kept);
    var back= LongStream.range(0, count(keptAll)).boxed().filter(i -> type(keptAll, i).filter(t -> types.stream().anyMatch(t::equalsIgnoreCase)).isPresent()).toList();
    back.forEach(i -> call("CFArrayAppendValue", null, all, ptr("CFArrayGetValueAtIndex", keptAll, i)));
    back.reversed().forEach(i -> call("CFArrayRemoveValueAtIndex", null, keptAll, i));
    var finished= count(keptAll) == 0 && LongStream.range(0, count(all)).noneMatch(i -> role(all, i).filter(r -> r.startsWith(f.name()+"-")).isPresent());
    if (finished){ Util.ofV(() -> Files.deleteIfExists(previous(f))); }
    else{ write(previous(f), kept); }
    if (named.isEmpty() && back.isEmpty()){ return; }
    var nothingElse= count(all) == 0 && (long)call("CFDictionaryGetCount", ValueLayout.JAVA_LONG, file) == 1;
    if (finished && absent(kept) && nothingElse){ Util.ofV(() -> Files.deleteIfExists(choices())); }
    else{ write(choices(), file); }
    if (refresh){ LinuxAssociations.req(reload); }
    if (Util.entries(home).isEmpty()){ Util.ofV(() -> Files.deleteIfExists(home)); }
  }
  private static long count(MemorySegment array){ return call("CFArrayGetCount", ValueLayout.JAVA_LONG, array); }
  private static Optional<String> type(MemorySegment array, long i){
    return field(array, i, "LSHandlerContentType");
  }
  private static Optional<String> role(MemorySegment array, long i){ return field(array, i, "LSHandlerRoleAll"); }
  private static Optional<String> field(MemorySegment array, long i, String key){
    var value= ptr("CFDictionaryGetValue", ptr("CFArrayGetValueAtIndex", array, i), cfString(key));
    return value.equals(MemorySegment.NULL) ? Optional.empty() : Optional.of(text(value));
  }
  private static String text(MemorySegment cf){
    var buffer= Arena.ofAuto().allocate(4096);
    boolean converted= call("CFStringGetCString", ValueLayout.JAVA_BOOLEAN, cf, buffer, 4096L, utf8);
    assert converted;
    return buffer.getString(0);
  }
  private static String string(String value){ return "<string>"+value+"</string>"; }
  private static String document(String icon, String type, String rank){
    return "<dict><key>CFBundleTypeRole</key>"+string("Viewer")+"<key>CFBundleTypeIconFile</key>"+string(icon)
      +"<key>LSHandlerRank</key>"+string(rank)+"<key>LSItemContentTypes</key><array>"+string(type)+"</array></dict>\n";
  }
  private static String exported(String type, String ext, String icon){
    return "<dict><key>UTTypeIdentifier</key>"+string(type)+"<key>UTTypeIconFile</key>"+string(icon)
      +"<key>UTTypeConformsTo</key><array>"+string("public.data")+"</array>"
      +"<key>UTTypeTagSpecification</key><dict><key>public.filename-extension</key><array>"+string(ext)+"</array></dict></dict>\n";
  }
  static String plist(FamilyId f, String identifier, String documents, String exported){
    return """
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0"><dict>
<key>CFBundleExecutable</key><string>%s</string>
<key>CFBundleIdentifier</key><string>%s</string>
<key>CFBundleName</key><string>%s</string>
<key>CFBundlePackageType</key><string>APPL</string>
<key>CFBundleVersion</key><string>1</string>
<key>CFBundleDocumentTypes</key><array>
%s</array>
<key>UTExportedTypeDeclarations</key><array>
%s</array>
</dict></plist>
""".formatted(f.name(), identifier, f.name(), documents, exported);
  }
  private static final class Desktop{
    @SuppressWarnings("restricted")
    static final SymbolLookup lib= SymbolLookup.libraryLookup("/System/Library/Frameworks/AppKit.framework/AppKit", Arena.global());
  }
  private static MemoryLayout layout(Object arg){
    return switch (arg){
      case MemorySegment _ -> ValueLayout.ADDRESS;
      case Long _ -> ValueLayout.JAVA_LONG;
      case Integer _ -> ValueLayout.JAVA_INT;
      case Boolean _ -> ValueLayout.JAVA_BOOLEAN;
      default -> throw new AssertionError();
    };
  }
  private static final Map<List<Object>,MethodHandle> handles= new ConcurrentHashMap<>();
  @SuppressWarnings("restricted")
  private static MethodHandle handle(List<Object> key){ return Linker.nativeLinker().downcallHandle(Desktop.lib.find((String)key.getFirst()).orElseThrow(), (FunctionDescriptor)key.getLast()); }
  @SuppressWarnings("unchecked")
  private static <T> T call(String name, MemoryLayout res, Object... args){
    var layouts= Stream.of(args).map(MacAssociations::layout).toArray(MemoryLayout[]::new);
    var type= res == null ? FunctionDescriptor.ofVoid(layouts) : FunctionDescriptor.of(res, layouts);
    try{ return (T)handles.computeIfAbsent(List.of(name, type), MacAssociations::handle).invokeWithArguments(args); }
    catch (Throwable e){ throw new AssertionError(e); }
  }
  private static MemorySegment ptr(String name, Object... args){ return call(name, ValueLayout.ADDRESS, args); }
  private static MemorySegment symbol(String name){ return Desktop.lib.find(name).orElseThrow(); }
  private static MemorySegment cfString(String s){ return ptr("CFStringCreateWithCString", MemorySegment.NULL, Arena.ofAuto().allocateFrom(s), utf8); }
  private static MemorySegment cfUrl(Path p){
    var bytes= p.toString().getBytes(UTF_8);
    return ptr("CFURLCreateFromFileSystemRepresentation", MemorySegment.NULL, Arena.ofAuto().allocateFrom(ValueLayout.JAVA_BYTE, bytes), (long)bytes.length, true);
  }
  private static List<Declared> declaredOnDesktop(String ext){
    var types= ptr("UTTypeCreateAllIdentifiersForTag", cfString("public.filename-extension"), cfString(ext), MemorySegment.NULL);
    var res= new ArrayList<Declared>();
    var buffer= Arena.ofAuto().allocate(4096);
    for (var i= 0; i < (int)count(types); i += 1){
      var type= ptr("CFArrayGetValueAtIndex", types, (long)i);
      var url= ptr("UTTypeCopyDeclaringBundleURL", type);
      var name= text(type);
      if (url.equals(MemorySegment.NULL)){
        if (!name.startsWith("dyn.")){ res.add(new Declared(name, gone)); }
        continue;
      }
      boolean located= call("CFURLGetFileSystemRepresentation", ValueLayout.JAVA_BOOLEAN, url, true, buffer, 4096L);
      assert located;
      res.add(new Declared(name, Path.of(buffer.getString(0))));
    }
    return List.copyOf(res);
  }
  private static int registerOnDesktop(Path bundle){ return call("LSRegisterURL", ValueLayout.JAVA_INT, cfUrl(bundle), true); }
  private static List<String> tagsOnDesktop(String type){
    var all= ptr("UTTypeCopyAllTagsWithClass", cfString(type), cfString("public.filename-extension"));
    if (all.equals(MemorySegment.NULL)){ return List.of(); }
    return LongStream.range(0, count(all)).mapToObj(i -> text(ptr("CFArrayGetValueAtIndex", all, i))).toList();
  }
  private static Optional<Path> holderOnDesktop(String ext){
    var type= ptr("UTTypeCreatePreferredIdentifierForTag", cfString("public.filename-extension"), cfString(ext), MemorySegment.NULL);
    var url= ptr("LSCopyDefaultApplicationURLForContentType", type, -1, MemorySegment.NULL);
    if (url.equals(MemorySegment.NULL)){ return Optional.empty(); }
    var buffer= Arena.ofAuto().allocate(4096);
    boolean located= call("CFURLGetFileSystemRepresentation", ValueLayout.JAVA_BOOLEAN, url, true, buffer, 4096L);
    assert located;
    return Optional.of(Path.of(buffer.getString(0)));
  }
}
