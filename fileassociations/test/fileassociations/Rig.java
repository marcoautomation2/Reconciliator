package fileassociations;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.lang.ProcessBuilder.Redirect;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.imageio.ImageIO;

import fileassociations.MacAssociations.SystemType;

final class Rig implements AutoCloseable{
  static boolean isMac(){ return Util.lower(System.getProperty("os.name")).contains("mac"); }
  static final FamilyId familyId= new FamilyId("fassoctest");
  static final FamilyId otherFamilyId= new FamilyId("fassocother");
  static final Extension one= new Extension("fassocone");
  static final Extension two= new Extension("fassoctwo");
  static final Extension three= new Extension("fassocthree");
  static final List<Extension> extensions= List.of(one, two, three);
  static final String hkcu= "HKEY_CURRENT_USER\\Software\\";
  static final String fileExts= hkcu+"Microsoft\\Windows\\CurrentVersion\\Explorer\\FileExts\\";
  static final String toasts= hkcu+"Microsoft\\Windows\\CurrentVersion\\ApplicationAssociationToasts";
  final Path root;
  final List<List<Objective>> asked= new ArrayList<>();
  final List<List<String>> started= new ArrayList<>();
  final List<String> shellNotified= new ArrayList<>();
  final List<Path> registered= new ArrayList<>();
  final Map<String,List<SystemType>> systemTypes= new HashMap<>();
  final Map<String,List<String>> tags= new HashMap<>();
  final Map<String,Path> holders= new HashMap<>();
  final Map<String,String> variables= new HashMap<>();
  final List<String> ran= new ArrayList<>();
  private final Path lockFile= FileAssociations.lockFile;
  private final Function<String,String> env= LinuxAssociations.env;
  private final Consumer<List<String>> start= LinuxAssociations.start;
  private final Consumer<List<String>> run= LinuxAssociations.run;
  private final Runnable notifyShell= WindowsAssociations.notifyShell;
  private final String userHome= System.getProperty("user.home");
  private final Function<String,List<SystemType>> macSystemTypes= MacAssociations.systemTypes;
  private final Function<String,List<String>> macTags= MacAssociations.tags;
  private final ToIntFunction<Path> macRegister= MacAssociations.register;
  private final Function<String,Optional<Path>> macHolder= MacAssociations.holder;
  private final List<String> reload= MacAssociations.reload;
  private final String launchServices= MacAssociations.launchServices;
  Rig(Path root){
    this.root = Util.of(root::toRealPath);
    FileAssociations.lockFile = this.root.resolve("fileassociations.lock");
    if (Util.isWindows()){ cleanWindows(); WindowsAssociations.notifyShell = () -> shellNotified.add("SHChangeNotify"); return; }
    if (Rig.isMac()){
      System.setProperty("user.home", path("home"));
      MacAssociations.systemTypes = e -> systemTypes.getOrDefault(e, List.of());
      MacAssociations.tags = t -> tags.getOrDefault(t, List.of());
      MacAssociations.register = b -> { registered.add(b); return 0; };
      MacAssociations.holder = this::holder;
      MacAssociations.reload = List.of("true");
      MacAssociations.launchServices = choicesFile().toString().replaceFirst("[.]plist$", "");
      return;
    }
    variables.putAll(Map.of("XDG_DATA_HOME", path("home"), "XDG_DATA_DIRS", path("sys"), "XDG_CONFIG_HOME", path("config"), "XDG_CONFIG_DIRS", path("etc"), "XDG_CURRENT_DESKTOP", ""));
    LinuxAssociations.env = variables::get;
    LinuxAssociations.start = started::add;
    LinuxAssociations.run = this::ran;
    Util.ofV(() -> Files.createDirectories(this.root.resolve("home")));
    Util.write(this.root.resolve("sys/mime/globs2"), "50:text/x-fassocone:*.fassocone\n50:text/plain:*.txt\n");
    Util.write(this.root.resolve("sys/applications/viewer.desktop"), "[Desktop Entry]\nType=Application\nName=Viewer\nExec=viewer %f\nMimeType=text/x-fassocone;\n");
  }
  private String path(String name){ return root.resolve(name).toString(); }
  private void ran(List<String> command){
    ran.add(command.getFirst());
    if (!command.getFirst().startsWith("kbuildsycoca")){ Util.req(command); }
  }
  @Override public void close(){
    try{ fa(true).eradicateAll(familyId); fa(true).eradicateAll(otherFamilyId); }
    finally{ restore(); }
  }
  private void restore(){
    FileAssociations.lockFile = lockFile;
    if (Util.isWindows()){ cleanWindows(); WindowsAssociations.notifyShell = notifyShell; return; }
    if (Rig.isMac()){
      System.setProperty("user.home", userHome);
      MacAssociations.systemTypes = macSystemTypes;
      MacAssociations.tags = macTags;
      MacAssociations.register = macRegister;
      MacAssociations.holder = macHolder;
      MacAssociations.reload = reload;
      MacAssociations.launchServices = launchServices;
      return;
    }
    LinuxAssociations.env = env;
    LinuxAssociations.start = start;
    LinuxAssociations.run = run;
  }
  FileAssociations fa(boolean answer){ return fa(objectives -> { asked.add(objectives); return answer; }); }
  FileAssociations fa(Predicate<List<Objective>> ask){
    return new FileAssociations(
      (f, objectives) -> new IllegalStateException("Refused "+f.name()+" "+extensions(objectives)),
      (f, objectives, notWritable, blocked) -> new IllegalStateException("NotAble "+f.name()+" "+extensions(objectives)+" "+notWritable+" "+blocked.stream().map(Extension::name).toList()),
      (f, o) -> new IllegalStateException("ReservedExtension "+f.name()+" "+o.extension().name()),
      (f, o) -> new IllegalStateException("NoProgram "+f.name()+" "+o.program()),
      (f, o, wrong) -> new IllegalStateException("NoPicture "+f.name()+" "+o.picture().getFileName()+" "+wrong),
      Rig::svgToPng, Rig::toIco, Rig::toIco, ask);
  }
  static String extensions(List<Objective> objectives){ return objectives.stream().map(o -> o.extension().name()).collect(Collectors.joining(",", "[", "]")); }
  static Optional<byte[]> svgToPng(Path svg, int size){
    var text= Util.of(() -> Files.readString(svg));
    return Optional.of(text).filter(t -> t.contains("fill=")).map(t -> png(Integer.parseInt(t.replaceAll("(?s).*fill=\"#([0-9a-f]{6})\".*", "$1"), 16), size));
  }
  static Optional<byte[]> toIco(Path picture, List<Integer> sizes){
    var out= new ByteArrayOutputStream();
    out.writeBytes(("ico "+sizes+" ").getBytes(StandardCharsets.UTF_8));
    out.writeBytes(Util.of(() -> Files.readAllBytes(picture)));
    return Optional.of(out.toByteArray());
  }
  static byte[] png(int rgb, int size){
    var img= new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
    var g= img.createGraphics();
    g.setColor(new Color(rgb));
    g.fillRect(0, 0, size, size);
    g.dispose();
    var out= new ByteArrayOutputStream();
    Util.ofV(() -> ImageIO.write(img, "png", out));
    return out.toByteArray();
  }
  Path picture(int rgb){
    var file= root.resolve("pictures").resolve(Integer.toHexString(rgb)+".png");
    Util.write(file, png(rgb, 64));
    return file;
  }
  Path svg(int rgb){
    var file= root.resolve("pictures").resolve(Integer.toHexString(rgb)+".svg");
    Util.write(file, "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 1 1\"><rect width=\"1\" height=\"1\" fill=\"#%06x\"/></svg>\n".formatted(rgb));
    return file;
  }
  Path program(String name){ return executable(root.resolve("programs").resolve(Util.isWindows() ? name+".exe" : name)); }
  Path raw(String relative){ return Path.of(URI.create(root.toUri()+relative)); }
  Path executable(Path file){
    Util.write(file, "#!/bin/sh\necho \"ran $*\" >> '"+root.resolve("launched.log")+"'\n");
    if (!Util.isWindows()){ Util.ofV(() -> Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rwx------"))); }
    return file;
  }
  List<String> launched(Path entry, String file){
    var exec= Util.of(() -> Files.readAllLines(entry)).stream().filter(l -> l.startsWith("Exec=\"")).findFirst().orElseThrow();
    var command= exec.substring("Exec=\"".length(), exec.lastIndexOf('"')).replace("\\\\", "\\").replace("%%", "%").replaceAll("\\\\(.)", "$1");
    var p= Util.of(new ProcessBuilder(command, file)::start);
    assertEquals(0, p.onExit().join().exitValue());
    var log= root.resolve("launched.log");
    var res= Util.of(() -> Files.readAllLines(log));
    Util.ofV(() -> Files.delete(log));
    return res;
  }
  static void withReadOnly(Path p, Runnable body){
    assertTrue(p.toFile().setWritable(false));
    try{
      assertFalse(Files.isWritable(p), "This test needs a user that the permission denies: run the tests as a normal user, not as root.");
      body.run();
    }
    finally{ p.toFile().setWritable(true); }
  }
  Optional<Path> opener(Extension e){
    if (Util.isWindows()){ return WindowsAssociations.choice("."+e.name()).flatMap(p -> WindowsAssociations.runs("HKEY_CLASSES_ROOT\\"+p)); }
    if (Rig.isMac()){ return holder(e.name()).flatMap(b -> b.startsWith(MacAssociations.own()) ? MacAssociations.programIn(MacAssociations.objectiveLines(b)) : Optional.of(b)); }
    var type= LinuxAssociations.allGlobs().stream().filter(g -> g.matches(e)).max(Comparator.comparingInt(LinuxAssociations.Glob::weight)).map(LinuxAssociations.Glob::type);
    return type.flatMap(Rig::defaultEntry).flatMap(p -> LinuxAssociations.marked(p) ? LinuxAssociations.programOf(Util.lines(p)) : Util.lines(p).stream().filter(l -> l.startsWith("Exec=")).findFirst().map(l -> Path.of(l.substring(5).split(" ")[0])));
  }
  private static Optional<Path> defaultEntry(String type){
    var lines= LinuxAssociations.choices().stream().filter(c -> c.key().equals(type)).toList();
    var removed= lines.stream().filter(c -> c.section().equals("[Removed Associations]")).flatMap(c -> c.values().stream()).toList();
    var named= Stream.of("[Default Applications]", "[Added Associations]").flatMap(s -> lines.stream().filter(c -> c.section().equals(s))).flatMap(c -> c.values().stream());
    var found= LinuxAssociations.openers(type).stream().map(p -> p.getFileName().toString()).filter(n -> !removed.contains(n));
    return Stream.concat(named, found).flatMap(n -> LinuxAssociations.appDirs().stream().map(d -> d.resolve(n)).filter(Files::isRegularFile).limit(1)).findFirst();
  }
  Path entry(FamilyId f, Path program){ return root.resolve("home/applications/fileassociations_"+f.name()+"_"+Util.hash(Util.bytes(program))+".desktop"); }
  Objective objective(Extension e, String program, int rgb){ return new Objective(e, program(program), picture(rgb)); }
  String snapshot(){
    if (Util.isWindows()){ return windowsSnapshot(); }
    var places= Rig.isMac() ? List.of(root.resolve("home")) : List.of(root.resolve("home"), root.resolve("config"), root.resolve("etc"), root.resolve("sys"));
    return Util.join(places.stream().flatMap(p -> Util.tree(p).stream()).sorted().map(this::line), "\n", "");
  }
  private static String windowsSnapshot(){
    var keys= extensions.stream().flatMap(e -> Stream.of(hkcu+"Classes\\."+e.name(), fileExts+"."+e.name(), hkcu+"Classes\\"+familyId.name()+"."+e.name(), hkcu+"Classes\\"+otherFamilyId.name()+"."+e.name()));
    var toastLines= reg("query", toasts, "/s").lines().filter(l -> l.contains(familyId.name()+".") || l.contains(otherFamilyId.name()+"."));
    var icos= Util.tree(Path.of(System.getenv("LOCALAPPDATA"), "fileassociations")).stream().sorted().map(p -> p+" "+(Files.isDirectory(p) ? "" : Util.hash(Util.content(p))));
    return Util.join(Stream.of(keys.map(k -> k+"\n"+reg("query", k, "/s")), toastLines, icos).flatMap(x -> x), "\n", "");
  }
  private String line(Path p){
    if (Files.isDirectory(p)){ return root.relativize(p)+"/"; }
    return root.relativize(p)+" "+Util.hash(Util.of(() -> Files.readAllBytes(p)));
  }
  void chosen(Extension e, String program){
    if (Util.isWindows()){ importReg(regKey(fileExts+"."+e.name()+"\\UserChoice", "ProgId", program+"."+e.name())); return; }
    if (Rig.isMac()){ pick(typeOf(e), program); return; }
    Util.write(root.resolve("sys/applications").resolve(program+".desktop"), "[Desktop Entry]\nType=Application\nName="+program+"\nExec="+program+" %f\n");
    Util.write(root.resolve("config/mimeapps.list"), "[Default Applications]\n"+systemType(e)+"="+program+".desktop\n");
  }
  void opened(Extension e, String program){
    if (Util.isWindows()){ importReg(regKey(hkcu+"Classes\\."+e.name(), "", program+"."+e.name())); return; }
    if (Rig.isMac()){ holders.put(e.name(), Path.of("/Applications/"+program+".app")); return; }
    Util.write(root.resolve("sys/applications").resolve(program+".desktop"), "[Desktop Entry]\nType=Application\nName="+program+"\nExec="+program+" %f\nMimeType="+systemType(e)+";\n");
  }
  static String systemType(Extension e){ return e.equals(one) ? "text/x-fassocone" : "application/x-fassoc-"+e.name(); }
  String typeOf(Extension e){ return systemTypes.getOrDefault(e.name(), List.of()).stream().map(SystemType::type).findFirst().orElse("fileassociations."+familyId.name()+"."+e.name()); }
  private Optional<Path> holder(String e){
    var types= Stream.concat(Stream.of("fileassociations."+familyId.name()+"."+e, "fileassociations."+otherFamilyId.name()+"."+e), systemTypes.getOrDefault(e, List.of()).stream().map(SystemType::type)).toList();
    var json= Files.exists(choicesFile()) ? plutil("-extract", "LSHandlers", "json", "-o", "-", choicesFile().toString()) : "";
    var m= Pattern.compile("\\{\"LSHandlerContentType\":\"([^\"]*)\",\"LSHandlerRoleAll\":\"([^\"]*)\"\\}").matcher(json);
    var res= Optional.ofNullable(holders.get(e));
    while (m.find()){
      var bundle= macOwn().resolve(m.group(2).replace('.', '_')+".app");
      if (types.stream().anyMatch(m.group(1)::equalsIgnoreCase) && registered.contains(bundle) && Files.exists(bundle)){ res = Optional.of(bundle); }
    }
    return res;
  }
  static Path choicesFile(){ return Path.of(System.getProperty("user.home"), "Library", "Preferences", "com.apple.LaunchServices", "com.apple.launchservices.secure.plist"); }
  static Path macOwn(){ return Path.of(System.getProperty("user.home"), "Library", "Application Support", "fileassociations"); }
  static String plutil(String... args){
    var p= Util.of(new ProcessBuilder(Util.<String>push(List.of("plutil"), List.of(args))).redirectErrorStream(true)::start);
    return new String(Util.of(() -> p.getInputStream().readAllBytes()), StandardCharsets.UTF_8);
  }
  static void pick(String type, String program){
    var file= choicesFile().toString();
    if (!Files.exists(choicesFile())){ plutil("-create", "binary1", file); }
    plutil("-insert", "LSHandlers", "-array", file);
    assertEquals("", plutil("-insert", "LSHandlers", "-json", "{\"LSHandlerContentType\":\""+type+"\",\"LSHandlerRoleAll\":\""+program+"\"}", "-append", file));
  }
  static String reg(String... args){
    var p= Util.of(new ProcessBuilder(Util.<String>push(List.of("reg"), List.of(args))).redirectErrorStream(true)::start);
    var out= new String(Util.of(() -> p.getInputStream().readAllBytes()), StandardCharsets.UTF_8);
    return p.onExit().join().exitValue() == 0 ? out : "";
  }
  void importReg(String keys){
    var file= root.resolve("keys.reg");
    Util.ofV(() -> Files.write(file, ("\uFEFFWindows Registry Editor Version 5.00\r\n"+keys).getBytes(StandardCharsets.UTF_16LE)));
    var p= Util.of(new ProcessBuilder("reg", "import", file.toString()).redirectErrorStream(true).redirectOutput(Redirect.DISCARD)::start);
    assertEquals(0, p.onExit().join().exitValue(), keys);
  }
  static String regKey(String key, String name, String data){
    var valueName= name.isEmpty() ? "@" : "\""+name+"\"";
    return "\r\n["+key+"]\r\n"+valueName+"=\""+data.replace("\\", "\\\\").replace("\"", "\\\"")+"\"\r\n";
  }
  private static void cleanWindows(){
    for (var e : extensions){
      reg("delete", hkcu+"Classes\\."+e.name(), "/f");
      reg("delete", fileExts+"."+e.name(), "/f");
      reg("delete", hkcu+"Classes\\otherProgram."+e.name(), "/f");
      for (var f : List.of(familyId, otherFamilyId)){
        reg("delete", hkcu+"Classes\\"+f.name()+"."+e.name(), "/f");
        reg("delete", toasts, "/v", f.name()+"."+e.name()+"_."+e.name(), "/f");
      }
    }
  }
}
