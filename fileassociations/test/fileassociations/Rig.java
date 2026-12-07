package fileassociations;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.imageio.ImageIO;

import fileassociations.MacAssociations.Declared;

final class Rig implements AutoCloseable{
  static final FamilyId familyId= new FamilyId("fassoctest");
  static final FamilyId otherFamilyId= new FamilyId("fassocother");
  static final Extension one= new Extension("fassocone");
  static final Extension two= new Extension("fassoctwo");
  static final Extension three= new Extension("fassocthree");
  static final List<Extension> extensions= List.of(one, two, three);
  static final String hkcu= "HKEY_CURRENT_USER\\Software\\";
  static final String fileExts= hkcu+"Microsoft\\Windows\\CurrentVersion\\Explorer\\FileExts\\";
  final Path root;
  final List<List<Objective>> asked= new ArrayList<>();
  final List<List<String>> started= new ArrayList<>();
  final List<String> shellNotified= new ArrayList<>();
  final List<Path> registered= new ArrayList<>();
  final Map<String,List<Declared>> declared= new HashMap<>();
  final Map<String,List<String>> tags= new HashMap<>();
  final Map<String,Path> holders= new HashMap<>();
  final Map<String,String> desk= new HashMap<>();
  final List<String> ran= new ArrayList<>();
  private final Path lockFolder= FileAssociations.lockFolder;
  private final Function<String,String> env= LinuxAssociations.env;
  private final Consumer<List<String>> start= LinuxAssociations.start;
  private final Consumer<List<String>> run= LinuxAssociations.run;
  private final Runnable notifyShell= WindowsAssociations.notifyShell;
  private final Path macHome= MacAssociations.home;
  private final Function<String,List<Declared>> macDeclared= MacAssociations.declared;
  private final Function<String,List<String>> macTags= MacAssociations.tags;
  private final ToIntFunction<Path> macRegister= MacAssociations.register;
  private final Function<String,Optional<Path>> macHolder= MacAssociations.holder;
  private final String preferences= MacAssociations.preferences;
  private final List<String> reload= MacAssociations.reload;
  Rig(Path root){
    this.root = Util.of(root::toRealPath);
    FileAssociations.lockFolder = this.root.resolve("lock");
    if (Util.isWindows()){ cleanWindows(); WindowsAssociations.notifyShell = () -> shellNotified.add("SHChangeNotify"); return; }
    if (Util.isMac()){
      MacAssociations.home = this.root.resolve("home");
      MacAssociations.declared = e -> declared.getOrDefault(e, List.of());
      MacAssociations.tags = t -> tags.getOrDefault(t, List.of());
      MacAssociations.register = b -> { registered.add(b); return 0; };
      MacAssociations.holder = this::holder;
      MacAssociations.preferences = "fassoc_test_"+root.getFileName();
      MacAssociations.reload = List.of("true");
      return;
    }
    desk.putAll(Map.of("XDG_DATA_HOME", path("home"), "XDG_DATA_DIRS", path("sys"), "XDG_CONFIG_HOME", path("config"), "XDG_CONFIG_DIRS", path("etc"), "XDG_CURRENT_DESKTOP", ""));
    LinuxAssociations.env = desk::get;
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
    FileAssociations.lockFolder = lockFolder;
    if (Util.isWindows()){ cleanWindows(); WindowsAssociations.notifyShell = notifyShell; return; }
    if (Util.isMac()){
      Util.ofV(() -> Files.deleteIfExists(choicesFile()));
      MacAssociations.home = macHome;
      MacAssociations.declared = macDeclared;
      MacAssociations.tags = macTags;
      MacAssociations.register = macRegister;
      MacAssociations.holder = macHolder;
      MacAssociations.preferences = preferences;
      MacAssociations.reload = reload;
      return;
    }
    LinuxAssociations.env = env;
    LinuxAssociations.start = start;
    LinuxAssociations.run = run;
  }
  FileAssociations fa(boolean answer){
    return new FileAssociations(
      (f, os) -> new IllegalStateException("Refused "+f.name()+" "+shown(os)),
      (f, os, notWritable, blocked) -> new IllegalStateException("NotAble "+f.name()+" "+shown(os)+" "+notWritable+" "+blocked.stream().map(Extension::name).toList()),
      (f, o) -> new IllegalStateException("ReservedExtension "+f.name()+" "+o.extension().name()),
      (f, o) -> new IllegalStateException("NoProgram "+f.name()+" "+o.program()),
      (f, o, wrong) -> new IllegalStateException("NoPicture "+f.name()+" "+o.picture().getFileName()+" "+wrong),
      Rig::svgToPng, Rig::toIco, Rig::toIco,
      os -> { asked.add(os); return answer; });
  }
  static String shown(List<Objective> objectives){ return objectives.stream().map(o -> o.extension().name()).collect(Collectors.joining(",", "[", "]")); }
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
    var command= exec.substring("Exec=\"".length(), exec.lastIndexOf('"')).replace("\\\\", "\\");
    var p= Util.of(new ProcessBuilder(command, file)::start);
    assertEquals(0, p.onExit().join().exitValue());
    var log= root.resolve("launched.log");
    var res= Util.of(() -> Files.readAllLines(log));
    Util.ofV(() -> Files.delete(log));
    return res;
  }
  Objective objective(Extension e, String program, int rgb){ return new Objective(e, program(program), picture(rgb)); }
  String snapshot(){
    if (Util.isWindows()){ return Util.join(extensions.stream().flatMap(e -> Stream.of(hkcu+"Classes\\."+e.name(), fileExts+"."+e.name(), hkcu+"Classes\\"+familyId.name()+"."+e.name(), hkcu+"Classes\\"+otherFamilyId.name()+"."+e.name())).map(k -> k+"\n"+reg("query", k, "/s")), "", "\n", ""); }
    var places= Util.isMac() ? List.of(root.resolve("home"), choicesFile()) : List.of(root.resolve("home"), root.resolve("config"), root.resolve("etc"), root.resolve("sys"));
    return Util.join(places.stream().flatMap(p -> Util.tree(p).stream()).sorted().map(this::shown), "", "\n", "");
  }
  private String shown(Path p){
    if (Files.isDirectory(p)){ return root.relativize(p)+"/"; }
    return root.relativize(p)+" "+Util.hash(Util.of(() -> Files.readAllBytes(p)));
  }
  void chosen(Extension e, String program){
    if (Util.isWindows()){ importReg(regKey(fileExts+"."+e.name()+"\\UserChoice", "ProgId", program+"."+e.name())); return; }
    if (Util.isMac()){ pick(typeOf(e), program); return; }
    Util.write(root.resolve("sys/applications").resolve(program+".desktop"), "[Desktop Entry]\nType=Application\nName="+program+"\nExec="+program+" %f\n");
    Util.write(root.resolve("config/mimeapps.list"), "[Default Applications]\n"+systemType(e)+"="+program+".desktop\n");
  }
  void opened(Extension e, String program){
    if (Util.isWindows()){ importReg(regKey(hkcu+"Classes\\."+e.name(), "", program+"."+e.name())); return; }
    if (Util.isMac()){ holders.put(e.name(), Path.of("/Applications/"+program+".app")); return; }
    Util.write(root.resolve("sys/applications").resolve(program+".desktop"), "[Desktop Entry]\nType=Application\nName="+program+"\nExec="+program+" %f\nMimeType="+systemType(e)+";\n");
  }
  static String systemType(Extension e){ return e.equals(one) ? "text/x-fassocone" : "application/x-fassoc-"+e.name(); }
  String typeOf(Extension e){ return declared.getOrDefault(e.name(), List.of()).stream().map(Declared::type).findFirst().orElse(familyId.name()+"."+e.name()); }
  private Optional<Path> holder(String e){
    var types= Stream.concat(Stream.of(familyId.name()+"."+e, otherFamilyId.name()+"."+e), declared.getOrDefault(e, List.of()).stream().map(Declared::type)).toList();
    var json= Files.exists(choicesFile()) ? plutil("-extract", "LSHandlers", "json", "-o", "-", choicesFile().toString()) : "";
    var m= Pattern.compile("\\{\"LSHandlerContentType\":\"([^\"]*)\",\"LSHandlerRoleAll\":\"([^\"]*)\"\\}").matcher(json);
    var res= Optional.ofNullable(holders.get(e));
    while (m.find()){
      var bundle= MacAssociations.home.resolve(m.group(2).replaceFirst("^fileassociations[.]", "").replace('.', '_')+".app");
      if (types.stream().anyMatch(m.group(1)::equalsIgnoreCase) && registered.contains(bundle) && Files.exists(bundle)){ res = Optional.of(bundle); }
    }
    return res;
  }
  static Path choicesFile(){ return Path.of(System.getProperty("user.home"), "Library", "Preferences", MacAssociations.preferences+".plist"); }
  static String plutil(String... args){
    var p= Util.of(new ProcessBuilder(Util.push("plutil", List.of(args))).redirectErrorStream(true)::start);
    return new String(Util.of(() -> p.getInputStream().readAllBytes()), StandardCharsets.UTF_8);
  }
  static void pick(String type, String program){
    var file= choicesFile().toString();
    if (!Files.exists(choicesFile())){ plutil("-create", "binary1", file); }
    plutil("-insert", "LSHandlers", "-array", file);
    assertEquals("", plutil("-insert", "LSHandlers", "-json", "{\"LSHandlerContentType\":\""+type+"\",\"LSHandlerRoleAll\":\""+program+"\"}", "-append", file));
  }
  static String reg(String... args){
    var p= Util.of(new ProcessBuilder(Util.push("reg", List.of(args))).redirectErrorStream(true)::start);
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
    var shown= name.isEmpty() ? "@" : "\""+name+"\"";
    return "\r\n["+key+"]\r\n"+shown+"=\""+data.replace("\\", "\\\\").replace("\"", "\\\"")+"\"\r\n";
  }
  private static void cleanWindows(){
    for (var e : extensions){
      reg("delete", hkcu+"Classes\\."+e.name(), "/f");
      reg("delete", fileExts+"."+e.name(), "/f");
      reg("delete", hkcu+"Classes\\otherProgram."+e.name(), "/f");
      for (var f : List.of(familyId, otherFamilyId)){
        reg("delete", hkcu+"Classes\\"+f.name()+"."+e.name(), "/f");
        reg("delete", hkcu+"Microsoft\\Windows\\CurrentVersion\\ApplicationAssociationToasts", "/v", f.name()+"."+e.name()+"_."+e.name(), "/f");
      }
    }
  }
}
