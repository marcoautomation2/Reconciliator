package fileassociations;

import static fileassociations.FileAssociations.baseName;
import static fileassociations.FileAssociations.same;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Stream;


final class LinuxAssociations{
  public static Function<String,String> env= System::getenv;
  public static BiConsumer<List<String>,Function<String,RuntimeException>> run= LinuxAssociations::req;
  public static Consumer<List<String>> start= cmd -> Util.of(() -> Util.processBuilder(cmd).start());
  public static final String nudges= """
exec >/dev/null 2>&1 9<"$HOME"
implicit(){ command -v dconf && [ -z "$(dconf read "/$(echo "$1" | tr . /)/$2")" ]; }
back(){ if [ "$4" = unset ]; then gsettings reset "$1" "$2"; else gsettings set "$1" "$2" "$3"; fi; }
bump(){
  v=$(gsettings get "$1" thumbnail-limit | sed 's/.* //'); case "$v" in ''|*[!0-9]*) return 0;; esac
  if implicit "$1" thumbnail-limit; then u=unset; else u=set; fi
  gsettings set "$1" thumbnail-limit $((v+1)); back "$1" thumbnail-limit "$v" $u
}
flip(){
  v=$(gsettings get "$1" "$2"); case "$v" in true) o=false;; false) o=true;; *) return 0;; esac
  if implicit "$1" "$2"; then u=unset; else u=set; fi
  gsettings set "$1" "$2" "$o"; back "$1" "$2" "$v" $u
}
me=$(id -u)
ended(){ i=0; while pgrep -u "$me" -x "$1" && [ $i -lt 50 ]; do sleep 0.1; i=$((i+1)); done; }
nudge(){
  find "$HOME" -xdev -name '.?*' -prune -o -type f -print | grep -iE "$1" | while IFS= read -r f; do touch -r "$f" "$f"; done
  flock 9
  bump org.gnome.nautilus.preferences; bump org.mate.caja.preferences; bump org.nemo.preferences
  flip org.gnome.shell.extensions.ding check-x11wayland; flip io.elementary.files.preferences show-local-thumbnails
  if pgrep -u "$me" -x thunar || pgrep -u "$me" -x Thunar; then
    p=/misc-change-window-icon; v=$(xfconf-query -c thunar -p $p)
    if [ "$v" = true ]; then xfconf-query -c thunar -p $p -s false; xfconf-query -c thunar -p $p -s true
    else xfconf-query -c thunar -p $p -n -t bool -s true; xfconf-query -c thunar -p $p -s false; [ -n "$v" ] || xfconf-query -c thunar -p $p -r; fi
  fi
  c=$XDG_CONFIG_HOME; [ -n "$c" ] || c=$HOME/.config; if [ -f "$c/lxqt/lxqt.conf" ]; then touch "$c/lxqt/lxqt.conf"; fi
  dbus-send --session --type=signal /KIconLoader org.kde.KIconLoader.iconChanged int32:0
  for s in $(dbus-send --session --print-reply --dest=org.freedesktop.DBus /org/freedesktop/DBus org.freedesktop.DBus.ListNames | grep -o 'org[.]kde[.]dolphin-[0-9]*'); do
    for n in 1 2 3 4 5 6 7 8 9; do dbus-send --session --print-reply --dest=$s /dolphin/Dolphin_$n org.kde.KMainWindow.activateAction string:view_redisplay; done
  done
  flock -u 9
}
nudge "$1"
forget(){
  s=$XDG_STATE_HOME; [ -n "$s" ] || s=$HOME/.local/state; k=$s/kickerstaterc
  for n in $1; do
    grep -qF "$n" "$k" || continue
    awk -v n="$n" -v g="[Application][$n]" '/^\\[/{skip=($0==g)} skip{next} /^InstalledApps=/{r=""; m=split(substr($0,15),a,","); for(i=1;i<=m;i++) if(a[i]!=n) r=r (r==""?"":",") a[i]; print "InstalledApps=" r; next} {print}' "$k" > "$k.new" && cat "$k.new" > "$k"; rm -f "$k.new"
  done
}
if systemctl --user is-active plasma-plasmashell.service; then
  systemctl --user reset-failed plasma-plasmashell.service; systemctl --user stop plasma-plasmashell.service; forget "$2"; systemctl --user start plasma-plasmashell.service
elif pgrep -u "$me" -x plasmashell; then pkill -u "$me" -x plasmashell; ended plasmashell; forget "$2"; setsid plasmashell </dev/null &
else forget "$2"; fi
pkill -u "$me" -x cosmic-files-ap
for p in $(pgrep -u "$me" -x cosmic-files); do
  a=$(tr '\\0' '\\n' < /proc/$p/cmdline | sed -n 2p); kill $p
  if [ -n "$a" ]; then setsid cosmic-files "$a" </dev/null & else setsid cosmic-files </dev/null & fi
done
sleep 6; nudge "$1"; forget "$2"
if [ -n "$2" ]; then sleep 30; forget "$2"; fi
""";
  private static final Map<String,Pattern> regexes= new ConcurrentHashMap<>();
  private static final Pattern declared= Pattern.compile("<mime-type type=[\"']([^\"']*)[\"']");
  record Glob(int weight, String type, String shown, boolean suffix){
    static Glob of(int weight, String type, String pattern, boolean cs){
      var shown= cs ? pattern : pattern.toLowerCase(Locale.ROOT);
      var suffix= shown.startsWith("*") && shown.chars().skip(1).noneMatch(c -> "*?[".indexOf(c) >= 0);
      return new Glob(weight, type, suffix ? shown.substring(1) : shown, suffix);
    }
    boolean matches(String name){ return suffix ? name.endsWith(shown) : regexes.computeIfAbsent(shown, Glob::regex).matcher(name).matches(); }
    private static Pattern regex(String shown){
      var regex= new StringBuilder();
      for (var c : shown.replace("[!", "[^").toCharArray()){ regex.append(wildcard(c)); }
      return Pattern.compile(regex.toString());
    }
    private static String wildcard(char c){
      return switch (c){
        case '*' -> ".*";
        case '?' -> ".";
        case '[', ']', '-', '^' -> String.valueOf(c);
        default -> Character.isLetterOrDigit(c) ? String.valueOf(c) : "\\"+c;
      };
    }
  }
  static void reconcile(String identity, String name, Predicate<String> belongsToFamily, Path command,
      List<Icon> extensions, List<String> existing, List<String> takenOver, byte[] programPng, Consumer<Path> replaced,
      Function<Map<String,String>,RuntimeException> notTaken,
      Function<String,RuntimeException> notWritable,
      Function<String,RuntimeException> halfDone){
    var types= takenOver.stream().map(e -> typeOf(identity, e)).collect(Collectors.toUnmodifiableSet());
    var chosen= choiceFiles().stream().filter(f -> lines(f).stream().anyMatch(l -> keyed(l, types))).toList();
    var untaken= new LinkedHashMap<String,List<String>>();
    takenOver.forEach(e -> untaken.put(e, chosen.stream().filter(f -> !Files.isWritable(f) && lines(f).stream().anyMatch(l -> keyed(l, Set.of(typeOf(identity, e))))).map(Path::toString).toList()));
    var globs= globs(belongsToFamily);
    extensions.stream().map(Icon::extension).filter(e -> weight(e, globs) > 100).forEach(e -> untaken.put(e, systemTypes(e, globs).toList()));
    FileAssociations.refuseUntaken(untaken, notTaken);
    var unwritable= registrations().stream().filter(f -> existing.contains(identityOf(f)))
      .flatMap(f -> Stream.of(f, f.getParent())).distinct().filter(f -> !Files.isWritable(f));
    var targets= (extensions.isEmpty() && existing.isEmpty()) ? Stream.<Path>of()
      : Stream.of(home("applications"), home("mime/packages"), iconDir("mimetypes"), iconDir("apps")).filter(d -> !writableForCreation(d));
    var refused= Stream.concat(unwritable, targets).map(Path::toString).toList();
    if (!refused.isEmpty()){ throw notWritable.apply(Util.join(refused, "", "\n", "")); }
    forgotten(types, Set.of());
    var wanted= extensions.isEmpty() ? Map.<Path,byte[]>of() : wanted(identity, name, command, extensions, programPng, globs);
    var mine= owned(identity::equals);
    if (mine.stream().allMatch(Files::exists) && same(existing, identity, mine, wanted)){ if (!wanted.isEmpty() && !built(identity)){ rebuild(List.of(), halfDone); } return; }
    var shown= Stream.concat(existing.stream().flatMap(s -> declared(s).stream()), extensions.stream().map(Icon::extension)).collect(Collectors.toCollection(TreeSet::new));
    existing.forEach(s -> commandOf(s).filter(c -> !c.equals(command)).ifPresent(replaced));
    var kept= extensions.stream().map(i -> typeOf(identity, i.extension())).collect(Collectors.toUnmodifiableSet());
    forgotten(types(existing).filter(t -> !kept.contains(t)).collect(Collectors.toUnmodifiableSet()), existing.stream().filter(s -> !s.equals(identity) || extensions.isEmpty()).map(s -> s+".desktop").collect(Collectors.toUnmodifiableSet()));
    var gone= owned(Util.push(existing, identity)::contains);
    gone.stream().filter(f -> !wanted.containsKey(f)).forEach(f -> Util.ofV(() -> Files.delete(f)));
    wanted.keySet().forEach(f -> folder(f.getParent()));
    if (!wanted.isEmpty() && !Files.exists(home("mime/mime.cache"))){
      made("database", true);
      run.accept(List.of("update-mime-database", home("mime").toString()), halfDone);
    }
    if (!wanted.isEmpty() && !Files.isDirectory(home("mime/application"))){ made("mime/application", true); }
    var images= new IdentityHashMap<byte[],Path>();
    wanted.forEach((f,bytes) -> Util.ofV(() -> written(f, bytes, images.putIfAbsent(bytes, f))));
    rebuild(gone, halfDone);
    told(shown, existing.stream().filter(s -> !s.equals(identity) || extensions.isEmpty()).toList());
  }
  private static Stream<String> types(List<String> identities){ return identities.stream().flatMap(s -> declared(s).stream().map(e -> typeOf(s, e))); }
  private static void forgotten(Set<String> types, Set<String> programs){
    for (var f : choiceFiles()){
      var before= lines(f);
      var after= before.stream().map(l -> without(l, types, programs)).flatMap(Optional::stream).toList();
      if (!after.equals(before) && Files.isWritable(f)){ Util.ofV(() -> Files.writeString(f, Util.join(after.stream(), "", "\n", "\n", ""))); }
    }
  }
  private static Optional<String> without(String line, Set<String> types, Set<String> programs){
    var eq= line.indexOf('=');
    if (eq <= 0){ return Optional.of(line); }
    if (types.contains(line.substring(0, eq).strip())){ return Optional.empty(); }
    var named= split(line.substring(eq + 1)).toList();
    var left= named.stream().filter(n -> !programs.contains(n)).toList();
    if (left.equals(named)){ return Optional.of(line); }
    return Optional.of(left).filter(l -> !l.isEmpty()).map(l -> line.substring(0, eq + 1)+Util.join(l, "", ";", ";"));
  }
  private static boolean built(String identity){
    return newer(home("mime/version"), home("mime/packages").resolve(identity+".xml")) && newer(home("applications/mimeinfo.cache"), home("applications").resolve(identity+".desktop"));
  }
  private static boolean newer(Path made, Path source){
    return Files.exists(made) && Util.of(() -> Files.getLastModifiedTime(made).compareTo(Files.getLastModifiedTime(source)) >= 0);
  }
  private static void told(TreeSet<String> extensions, List<String> left){
    var theme= home("icons/hicolor");
    if (Files.isDirectory(theme)){ Util.ofV(() -> Files.setLastModifiedTime(theme, FileTime.fromMillis(Math.max(System.currentTimeMillis(), Files.getLastModifiedTime(theme).toMillis() + 1000)))); }
    start.accept(List.of("sh", "-c", nudges, "sh", extensions.isEmpty() ? "^$" : Util.join(extensions.stream().map(e -> e.replaceAll("[.+]", "[$0]")), "(", "|", ")$"), Util.join(left.stream().map(s -> s+".desktop"), "", " ", "")));
  }
  private static void written(Path file, byte[] bytes, Path image) throws IOException{
    var kept= image == null
      ? Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) && Arrays.equals(Files.readAllBytes(file), bytes)
      : Files.isSymbolicLink(file) && Files.readSymbolicLink(file).equals(image.getFileName());
    if (kept){ return; }
    Files.deleteIfExists(file);
    if (image == null){ Files.write(file, bytes); return; }
    Files.createSymbolicLink(file, image.getFileName());
  }
  static void eradicateAll(Predicate<String> belongsToFamily, Function<String,RuntimeException> notWritable, Function<String,RuntimeException> halfDone){
    var existing= existingIdentities(belongsToFamily);
    var refused= owned(belongsToFamily).stream().map(Path::getParent).distinct().filter(d -> !Files.isWritable(d)).map(Path::toString).toList();
    if (!refused.isEmpty()){ throw notWritable.apply(Util.join(refused, "", "\n", "")); }
    var shown= existing.stream().flatMap(s -> declared(s).stream()).collect(Collectors.toCollection(TreeSet::new));
    forgotten(types(existing).collect(Collectors.toUnmodifiableSet()), existing.stream().map(s -> s+".desktop").collect(Collectors.toUnmodifiableSet()));
    var gone= owned(belongsToFamily);
    gone.forEach(f -> Util.ofV(() -> Files.delete(f)));
    if (existing.isEmpty()){ return; }
    rebuild(gone, halfDone);
    told(shown, existing);
  }
  static Map<String,String> holders(List<String> extensions){
    var database= globs(_ -> false);
    var parents= mimeDirs().stream().flatMap(d -> fields(d.resolve("subclasses"), " ")).collect(Collectors.groupingBy(p -> p.get(0), Collectors.mapping(p -> p.get(1), Collectors.toList())));
    var installed= desktops().map(f -> f.getFileName().toString()).collect(Collectors.toUnmodifiableSet());
    var choices= entries();
    var listing= new HashMap<String,List<String>>();
    var seen= new HashSet<Path>();
    desktops().filter(f -> seen.add(f.getFileName())).forEach(f -> opens(f).distinct().forEach(t -> listing.computeIfAbsent(t, _ -> new ArrayList<>()).add(f.getFileName().toString())));
    var res= new LinkedHashMap<String,String>();
    for (var e : extensions){
      var types= database.stream().filter(g -> g.matches("x"+e)).max(Comparator.comparingInt(Glob::weight)).map(Glob::type).stream().collect(Collectors.toCollection(ArrayList::new));
      for (var i= 0; i<types.size(); i++){ parents.getOrDefault(types.get(i), List.of()).stream().filter(p -> !types.contains(p)).forEach(types::add); }
      types.stream().flatMap(t -> holderOf(t, installed, choices, listing).stream()).findFirst().ifPresent(h -> res.put(e, h));
    }
    return res;
  }
  private static Optional<String> holderOf(String type, Set<String> installed, Map<String,Map<String,List<String>>> choices, Map<String,List<String>> listing){
    Function<String,List<String>> in= section -> choices.getOrDefault(section, Map.of()).getOrDefault(type, List.of());
    var removed= in.apply("[Removed Associations]");
    return Stream.concat(in.apply("[Default Applications]").stream(), Stream.concat(in.apply("[Added Associations]").stream(), listing.getOrDefault(type, List.of()).stream()).filter(n -> !removed.contains(n)))
      .filter(installed::contains).findFirst().map(n -> n.replaceFirst("\\.desktop$", ""));
  }
  private static Map<String,Map<String,List<String>>> entries(){
    var res= new HashMap<String,Map<String,List<String>>>();
    for (var list : choiceFiles()){
      var here= "";
      for (var l : lines(list).stream().map(String::strip).toList()){
        if (l.startsWith("[")){ here = l; continue; }
        var eq= l.indexOf('=');
        if (eq <= 0){ continue; }
        var types= res.computeIfAbsent(here, _ -> new HashMap<>()).computeIfAbsent(l.substring(0, eq).strip(), _ -> new ArrayList<>());
        split(l.substring(eq + 1)).forEach(types::add);
      }
    }
    return res;
  }
  private static boolean keyed(String line, Set<String> types){
    var eq= line.indexOf('=');
    return eq>0 && types.contains(line.substring(0, eq).strip());
  }
  private static Stream<Path> desktops(){ return appDirs().stream().flatMap(d -> listed(d, ".desktop").stream()); }
  private static final Pattern globbed= Pattern.compile("<glob pattern=\"\\*([^\"]*)\"");
  private static final Pattern namedIcon= Pattern.compile("<glob pattern=\"\\*([^\"]*)\".*<icon name=\"([^\"]*)\"");
  private static Map<String,String> named(String identity){
    return lines(home("mime/packages").resolve(identity+".xml")).stream().map(namedIcon::matcher).filter(Matcher::find).collect(Collectors.toMap(m -> m.group(1), m -> m.group(2)));
  }
  static List<String> declared(String identity){
    return lines(home("mime/packages").resolve(identity+".xml")).stream().map(globbed::matcher).filter(Matcher::find).map(m -> m.group(1)).toList();
  }
  static Optional<Path> commandOf(String identity){
    return desktops().filter(f -> baseName(f).equals(identity)).findFirst()
      .flatMap(f -> lines(f).stream().filter(l -> l.startsWith("TryExec=")).findFirst())
      .map(l -> Path.of(l.substring("TryExec=".length()).replace("\\\\", "\\")));
  }
  private static List<Path> registrations(){
    return Stream.concat(desktops(), mimeDirs().stream().flatMap(d -> listed(d.resolve("packages"), ".xml").stream())).toList();
  }
  static List<String> existingIdentities(Predicate<String> belongsToFamily){
    return registrations().stream().map(LinuxAssociations::identityOf).filter(belongsToFamily).distinct().sorted().toList();
  }
  private static List<Path> owned(Predicate<String> owner){
    var icons= icons().stream().filter(f -> baseName(f).matches(".+-[0-9a-f]+") && owner.test(identityOf(f)));
    var named= listed(iconDir("apps"), ".png").stream().filter(f -> owner.test(baseName(f)));
    var registered= registrations().stream().filter(f -> owner.test(identityOf(f)));
    return Stream.of(icons, named, registered).flatMap(s -> s).toList();
  }
  private static List<Glob> globs(Predicate<String> belongsToFamily){
    var res= new ArrayList<Glob>();
    var cleared= new HashSet<String>();
    for (var dir : mimeDirs()){
      var keep= keep(dir, belongsToFamily);
      var here= fields(dir.resolve("globs2"), ":").filter(f -> f.size()>2 && keep.test(f.get(1)) && !cleared.contains(f.get(1))).toList();
      here.stream().filter(f -> !f.get(2).equals("__NOGLOBS__"))
        .forEach(f -> res.add(Glob.of(Integer.parseInt(f.get(0)), f.get(1), f.get(2), f.size()>3 && List.of(f.get(3).split(",")).contains("cs"))));
      here.stream().filter(f -> f.get(2).equals("__NOGLOBS__")).forEach(f -> cleared.add(f.get(1)));
    }
    return List.copyOf(res);
  }
  private static Predicate<String> keep(Path dir, Predicate<String> belongsToFamily){
    var packages= listed(dir.resolve("packages"), ".xml").stream().collect(Collectors.partitioningBy(f -> belongsToFamily.test(baseName(f))));
    var family= packages.get(true).stream().flatMap(f -> lines(f).stream())
      .map(declared::matcher).filter(Matcher::find).map(m -> m.group(1)).collect(Collectors.toUnmodifiableSet());
    if (!dir.equals(home("mime"))){ return t -> !family.contains(t); }
    var others= Util.join(packages.get(false).stream().flatMap(f -> lines(f).stream()), "", "\n", "", "");
    return t -> !family.contains(t) && (others.contains("\""+t+"\"") || others.contains("'"+t+"'"));
  }
  private static Stream<List<String>> fields(Path file, String separator){
    return lines(file).stream().filter(l -> !l.isBlank() && !l.startsWith("#")).map(l -> List.of(l.strip().split(separator)));
  }
  private static Stream<String> opens(Path desktopFile){
    return lines(desktopFile).stream().filter(l -> l.startsWith("MimeType=")).findFirst().stream().flatMap(l -> split(l.substring("MimeType=".length())));
  }
  static boolean writableForCreation(Path dir){
    return Stream.iterate(dir, Objects::nonNull, Path::getParent).filter(Files::exists).findFirst().filter(Files::isWritable).isPresent();
  }
  private static Map<Path,byte[]> wanted(String identity, String name, Path command, List<Icon> extensions, byte[] programPng, List<Glob> globs){
    var res= new LinkedHashMap<Path,byte[]>();
    var body= new StringBuilder();
    var kept= icons().stream().map(FileAssociations::baseName).toList();
    var named= named(identity);
    for (var icon : extensions){
      var bytes= icon.png();
      var prefix= identity+"-"+HexFormat.of().formatHex(utf8(icon.extension()));
      var current= prefix+Util.hash(bytes);
      var earlier= Optional.ofNullable(named.get(icon.extension())).filter(n -> !n.equals(current))
        .or(() -> kept.stream().filter(n -> !n.equals(current) && n.startsWith(prefix) && n.substring(prefix.length()).matches("[0-9a-f]{16}")).findFirst());
      Stream.concat(Stream.of(current), earlier.stream()).forEach(n -> res.put(iconDir("mimetypes").resolve(n+".png"), bytes));
      body.append(mimeType(identity, icon.extension(), current, globs));
    }
    var types= extensions.stream().map(i -> typeOf(identity, i.extension())).toList();
    res.put(home("applications").resolve(identity+".desktop"), utf8(desktopEntry(identity, name, command.toString(), windowClass(System.getProperty("sun.java.command")), types)));
    res.put(home("mime/packages").resolve(identity+".xml"), utf8("""
<?xml version="1.0" encoding="UTF-8"?>
<mime-info xmlns="http://www.freedesktop.org/standards/shared-mime-info">
%s</mime-info>
""".formatted(body)));
    res.put(iconDir("apps").resolve(identity+".png"), programPng);
    return Collections.unmodifiableMap(res);
  }
  private static void rebuild(List<Path> gone, Function<String,RuntimeException> halfDone){
    mimeDirs().stream().filter(d -> d.equals(home("mime")) || gone.stream().anyMatch(f -> f.getParent().equals(d.resolve("packages"))))
      .forEach(d -> run.accept(List.of("update-mime-database", d.toString()), halfDone));
    appDirs().stream().filter(d -> d.equals(home("applications")) || gone.stream().anyMatch(f -> f.getParent().equals(d))).forEach(d -> indexed(d, gone));
    tidy();
  }
  private static final List<String> generated= List.of("aliases", "generic-icons", "globs", "globs2", "icons", "magic", "mime.cache", "subclasses", "treemagic", "types", "version", "XMLnamespaces");
  private static Path made(){ return dataHome().resolve("fileassociations.made"); }
  private static void made(String what, boolean now){
    var all= new ArrayList<>(lines(made()));
    if (now == all.contains(what)){ return; }
    if (now){ all.add(what); }
    else{ all.remove(what); }
    if (all.isEmpty()){ Util.ofV(() -> Files.deleteIfExists(made())); return; }
    Util.write(made(), Util.join(all, "", "\n", "\n"));
  }
  private static void folder(Path dir){
    if (Files.isDirectory(dir)){ return; }
    if (dir.equals(dataHome())){ Util.dirs(dir); return; }
    folder(dir.getParent());
    made(dataHome().relativize(dir).toString(), true);
    Util.ofV(() -> Files.createDirectory(dir));
  }
  private static void tidy(){
    if (listed(home("applications"), ".desktop").stream().anyMatch(f -> lines(f).contains(mark))){ return; }
    var mime= home("mime");
    var made= lines(made());
    if (made.contains("database") && entries(mime.resolve("packages")).isEmpty()){ generated.forEach(n -> Util.ofV(() -> Files.deleteIfExists(mime.resolve(n)))); }
    made.reversed().stream().filter(d -> !d.equals("database") && !d.equals("index")).forEach(d -> emptied(dataHome().resolve(d)));
    Util.ofV(() -> Files.deleteIfExists(made()));
  }
  private static void emptied(Path dir){
    if (Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS) && entries(dir).isEmpty()){ Util.ofV(() -> Files.delete(dir)); }
  }
  private static List<Path> entries(Path dir){
    if (!Files.isDirectory(dir)){ return List.of(); }
    return Util.of(() -> { try (var s= Files.list(dir)){ return s.toList(); } });
  }
  private static Path home(String folder){ return dataHome().resolve(folder); }
  private static Path iconDir(String kind){ return home("icons/hicolor/256x256").resolve(kind); }
  public static String typeOf(String identity, String ext){ return ("application/x-"+identity+"-"+ext.substring(1)).toLowerCase(Locale.ROOT); }
  private static Stream<String> systemTypes(String ext, List<Glob> globs){ return globs.stream().filter(g -> g.matches("*"+ext)).map(Glob::type).distinct(); }
  private static int weight(String ext, List<Glob> globs){ return 1 + globs.stream().filter(g -> g.matches("*"+ext)).mapToInt(Glob::weight).max().orElse(49); }
  private static byte[] utf8(String text){ return text.getBytes(StandardCharsets.UTF_8); }
  private static String mimeType(String identity, String ext, String icon, List<Glob> globs){
    var subclass= Util.join(systemTypes(ext, globs).map(t -> "<sub-class-of type=\"%s\"/>".formatted(t)), "", "", "", "");
    return ("  <mime-type type=\"%s\">"
      +"<glob pattern=\"*%s\" weight=\"%s\"/>%s<icon name=\"%s\"/><generic-icon name=\"%s\"/></mime-type>\n")
      .formatted(typeOf(identity, ext), ext, weight(ext, globs), subclass, icon, icon);
  }
  private static final String mark= "X-FileAssociations=true";
  public static String desktopEntry(String identity, String name, String command, String windowClass, List<String> types){
    return """
[Desktop Entry]
Type=Application
Name=%s
Exec=%s %%f
TryExec=%s
Icon=%s
StartupWMClass=%s
Terminal=false
MimeType=%s;
%s
""".formatted(name, execArg(command), command.replace("\\", "\\\\"), identity, windowClass, Util.join(types, "", ";", ""), mark);
  }
  private static String execArg(String s){
    return ("\""+s.replaceAll("[\"`$\\\\]", "\\\\$0")+"\"").replace("%", "%%").replace("\\", "\\\\");
  }
  public static String windowClass(String javaCommand){
    var main= javaCommand.split(" ")[0];
    return main.substring(main.indexOf('/') + 1).replace('.', '-');
  }
  private static List<Path> mimeDirs(){ return Util.push(dataHome(), dataDirs()).stream().map(d -> d.resolve("mime")).toList(); }
  private static Stream<String> split(String types){ return Stream.of(types.split(";")).map(String::strip).filter(s -> !s.isEmpty()); }
  private static List<Path> icons(){ return entries(iconDir("mimetypes")).stream().filter(f -> f.getFileName().toString().endsWith(".png") && !Files.isDirectory(f)).sorted().toList(); }
  private static List<Path> listed(Path dir, String suffix){
    if (!Files.isDirectory(dir)){ return List.of(); }
    return Util.of(() -> { try (var s= Files.list(dir)){ return s.filter(p -> p.getFileName().toString().endsWith(suffix) && Files.isRegularFile(p)).sorted().toList(); } });
  }
  private static List<String> lines(Path file){
    if (!Files.isRegularFile(file)){ return List.of(); }
    try{ return Files.readAllLines(file); }
    catch (MalformedInputException _){ return List.of(); }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  private static String identityOf(Path file){ return baseName(file).replaceFirst("-[0-9a-f]+$", ""); }
  static Path dataHome(){ return dir("XDG_DATA_HOME", userHome().resolve(".local").resolve("share")); }
  private static Path configHome(){ return dir("XDG_CONFIG_HOME", userHome().resolve(".config")); }
  private static Path userHome(){ return Path.of(System.getProperty("user.home")); }
  private static List<Path> dataDirs(){ return dirs("XDG_DATA_DIRS", List.of(Path.of("/usr/local/share"), Path.of("/usr/share"))); }
  private static List<Path> configDirs(){ return dirs("XDG_CONFIG_DIRS", List.of(Path.of("/etc/xdg"))); }
  private static List<Path> appDirs(){ return Util.push(dataHome(), dataDirs()).stream().map(d -> d.resolve("applications")).toList(); }
  private static List<String> listNames(){
    var prefixed= Stream.of(Objects.requireNonNullElse(env.apply("XDG_CURRENT_DESKTOP"), "").split(":"))
      .filter(de -> !de.isEmpty()).map(de -> de.toLowerCase(Locale.ROOT)+"-mimeapps.list").toList();
    return Util.push(prefixed, "mimeapps.list");
  }
  private static List<Path> choiceFiles(){
    return Stream.of(List.of(configHome()), configDirs(), appDirs()).flatMap(List::stream)
      .flatMap(root -> listNames().stream().map(root::resolve)).toList();
  }
  private static Path dir(String name, Path fallback){
    var v= env.apply(name);
    if (v==null || v.isBlank()){ return fallback; }
    var res= Path.of(v);
    return res.isAbsolute() ? res.normalize() : fallback;
  }
  private static List<Path> dirs(String name, List<Path> fallback){
    var v= env.apply(name);
    if (v==null || v.isBlank()){ return fallback; }
    var res= Stream.of(v.split(":")).filter(part -> !part.isBlank()).map(Path::of).filter(Path::isAbsolute).map(Path::normalize).toList();
    return res.isEmpty() ? fallback : res;
  }
  static void indexed(Path dir, List<Path> gone){
    if (!Files.isDirectory(dir)){ return; }
    var all= listed(dir, ".desktop");
    var ours= all.stream().filter(f -> lines(f).contains(mark)).toList();
    var names= Stream.concat(ours.stream(), gone.stream().filter(f -> f.getParent().equals(dir))).map(f -> f.getFileName().toString()).collect(Collectors.toUnmodifiableSet());
    var cache= dir.resolve("mimeinfo.cache");
    var mine= lines(made()).contains("index") || !Files.exists(cache);
    if (mine && ours.isEmpty()){ Util.ofV(() -> Files.deleteIfExists(cache)); made("index", false); return; }
    var byType= new TreeMap<String,List<String>>();
    for (var l : mine ? List.<String>of() : lines(cache)){
      var eq= l.indexOf('=');
      var kept= eq <= 0 ? List.<String>of() : split(l.substring(eq + 1)).filter(n -> !names.contains(n)).toList();
      if (!kept.isEmpty()){ byType.put(l.substring(0, eq), new ArrayList<>(kept)); }
    }
    (mine ? all : ours).forEach(f -> opens(f).distinct().forEach(t -> byType.computeIfAbsent(t, _ -> new ArrayList<>()).add(f.getFileName().toString())));
    if (!Files.exists(cache)){ made("index", true); }
    Util.write(cache, byType.entrySet().stream().map(e -> e.getKey()+"="+String.join(";", e.getValue())+";\n").collect(Collectors.joining("", "[MIME Cache]\n", "")));
  }
  static void req(List<String> cmd, Function<String,RuntimeException> stepFailed){
    var shown= Util.join(cmd, "", " ", "")+"\n";
    Process p;
    try{ p= Util.processBuilder(cmd).redirectErrorStream(true).start(); }
    catch (IOException _){ throw stepFailed.apply(shown+"The program could not be started."); }
    var out= Util.of(() -> new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
    if (p.onExit().join().exitValue() != 0){ throw stepFailed.apply((shown+out).strip()); }
  }
}
