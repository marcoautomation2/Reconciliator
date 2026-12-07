package fileassociations;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

final class LinuxAssociations implements Desk{
  static Function<String,String> env= System::getenv;
  static Consumer<List<String>> run= LinuxAssociations::req;
  static Consumer<List<String>> start= cmd -> Util.of(() -> Util.processBuilder(cmd).start());
  static final String nudges= """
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
  static final List<Integer> sizes= List.of(16, 22, 24, 32, 48, 64, 128, 256);
  private static final String programKey= "X-FileAssociations-Program=";
  private static final String pictureKey= "X-FileAssociations-Picture-";
  private static final Map<String,Pattern> regexes= new ConcurrentHashMap<>();
  private static final Pattern declaredType= Pattern.compile("<mime-type type=[\"']([^\"']*)[\"']");
  record Glob(int weight, String type, String shown, boolean suffix){
    static Glob of(int weight, String type, String pattern){
      var shown= lower(pattern);
      var suffix= shown.startsWith("*") && shown.chars().skip(1).noneMatch(c -> "*?[".indexOf(c) >= 0);
      return new Glob(weight, type, suffix ? shown.substring(1) : shown, suffix);
    }
    boolean matches(Extension e){
      var name= "x."+e.name();
      return suffix ? name.endsWith(shown) : regexes.computeIfAbsent(shown, Glob::regex).matcher(name).matches();
    }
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
  record Item(Objective objective, String type, String icon, String line){}
  record Choice(Path file, String section, String line){
    String key(){
      var eq= line.indexOf('=');
      return eq <= 0 ? "" : lower(line.substring(0, eq).strip());
    }
    List<String> values(){ return split(line.substring(line.indexOf('=') + 1)).toList(); }
    Optional<String> without(Set<String> names){
      if (key().isEmpty() || values().stream().noneMatch(names::contains)){ return Optional.of(line); }
      var left= values().stream().filter(n -> !names.contains(n)).toList();
      return Optional.of(left).filter(l -> !l.isEmpty()).map(l -> line.substring(0, line.indexOf('=')).strip()+"="+Util.join(l, "", ";", ";"));
    }
  }
  public List<Objective> associations(FamilyId f, FileAssociations fa){
    var globs= globs(f);
    return declared(f).stream().filter(i -> inEffect(f, i, globs, fa)).map(Item::objective).toList();
  }
  private static boolean inEffect(FamilyId f, Item i, List<Glob> globs, FileAssociations fa){
    var o= i.objective();
    var type= i.type();
    var entry= entryFile(f, o.program()).getFileName().toString();
    var weight= weightOf(i.line());
    var wins= globs.stream().filter(g -> g.matches(o.extension())).allMatch(g -> g.weight() < weight);
    var built= lines(home("mime/globs2")).contains(weight+":"+type+":*."+o.extension().name());
    var indexed= lines(home("applications/mimeinfo.cache")).stream().map(l -> new Choice(Path.of(""), "", l)).anyMatch(c -> c.key().equals(type) && c.values().contains(entry));
    var chosen= choices().stream().allMatch(c -> kept(c, type, entry));
    return wins && built && indexed && chosen && Images.wrong(o.picture()).isEmpty()
      && sizes.stream().allMatch(s -> Arrays.equals(bytes(iconFile(s, i.icon())), Images.png(fa, o.picture(), s)));
  }
  private static boolean kept(Choice c, String type, String entry){
    var mine= c.section().equals("[Default Applications]") || c.section().equals("[Added Associations]");
    return !c.key().equals(lower(type)) || mine && c.values().equals(List.of(entry));
  }
  public Refusal notAble(FamilyId f, List<Objective> objectives, FileAssociations fa){
    var globs= globs(f);
    var heaviest= objectives.stream().map(Objective::extension).filter(e -> globs.stream().anyMatch(g -> g.weight() >= 100 && g.matches(e))).toList();
    var types= objectives.stream().map(o -> Map.entry(typeOf(f, o.extension()), entryFile(f, o.program()).getFileName().toString())).toList();
    var chosen= choices().stream().filter(c -> types.stream().anyMatch(t -> !kept(c, t.getKey(), t.getValue()))).map(Choice::file);
    return new Refusal(unwritable(f, chosen), heaviest);
  }
  public Refusal notAbleToRelease(FamilyId f, Predicate<Extension> released){
    var r= released(f, released);
    var chosen= choices().stream().filter(c -> !forgotten(c, r).equals(Optional.of(c.line()))).map(Choice::file);
    return new Refusal(unwritable(f, Stream.concat(chosen, r.hand().keySet().stream().flatMap(p -> Stream.of(p, p.getParent())))), List.of());
  }
  private static List<Path> unwritable(FamilyId f, Stream<Path> edited){
    var targets= Stream.concat(Stream.of(home("applications"), home("mime/packages"), home("fileassociations")), sizes.stream().map(s -> iconFile(s, "x").getParent()));
    var owned= owned(f).stream().flatMap(p -> Stream.of(p, p.getParent()));
    return Stream.of(targets, owned, edited).flatMap(s -> s).distinct().filter(p -> Files.exists(p) ? !Files.isWritable(p) : !writableForCreation(p)).toList();
  }
  public void commit(FamilyId f, List<Objective> objectives, FileAssociations fa){
    var current= declared(f);
    var globs= globs(f);
    var exts= objectives.stream().map(Objective::extension).collect(Collectors.toUnmodifiableSet());
    var icons= new LinkedHashMap<Path,byte[]>();
    var next= new ArrayList<>(current.stream().filter(i -> !exts.contains(i.objective().extension())).toList());
    for (var o : objectives){
      var pngs= sizes.stream().map(s -> Images.png(fa, o.picture(), s)).toList();
      var icon= f.name()+"-"+o.extension().name()+"-"+Util.hash(pngs.getLast());
      var earlier= current.stream().filter(i -> i.objective().extension().equals(o.extension()) && !i.icon().equals(icon)).map(Item::icon);
      Stream.concat(Stream.of(icon), earlier).forEach(n -> sizes.forEach(s -> icons.put(iconFile(s, n), pngs.get(sizes.indexOf(s)))));
      next.add(new Item(o, typeOf(f, o.extension()), icon, mimeType(f, o.extension(), icon, globs)));
    }
    var entries= objectives.stream().collect(Collectors.toMap(o -> typeOf(f, o.extension()), o -> entryFile(f, o.program()).getFileName().toString()));
    var changed= written(f, next, icons);
    forgotten(c -> Optional.of(c.line()).filter(_ -> !entries.containsKey(c.key()) || kept(c, c.key(), entries.get(c.key()))));
    rebuilt(changed);
    refreshed(objectives.stream().map(Objective::extension).toList(), changed);
  }
  record Release(Set<String> ourTypes, Set<String> systemTypes, Set<String> entries, Set<String> deleted, Map<Path,Optional<String>> hand){}
  public void release(FamilyId f, Predicate<Extension> released, boolean refresh){
    var current= declared(f);
    var r= released(f, released);
    var changed= new ArrayList<>(written(f, current.stream().filter(i -> !released.test(i.objective().extension())).toList(), Map.of()));
    r.hand().forEach((p, text) -> text.ifPresentOrElse(t -> Util.write(p, t), () -> Util.ofV(() -> Files.delete(p))));
    changed.addAll(r.hand().keySet());
    var edited= forgotten(c -> forgotten(c, r));
    if (!changed.isEmpty() || edited){ rebuilt(changed); }
    if (refresh){ refreshed(current.stream().map(i -> i.objective().extension()).filter(released).toList(), changed); }
  }
  private static Optional<String> forgotten(Choice c, Release r){
    if (r.ourTypes().contains(c.key())){ return Optional.empty(); }
    return c.without(r.systemTypes().contains(c.key()) ? r.entries() : r.deleted());
  }
  private static Release released(FamilyId f, Predicate<Extension> released){
    var current= declared(f);
    var kept= current.stream().filter(i -> !released.test(i.objective().extension())).map(i -> entryFile(f, i.objective().program())).collect(Collectors.toUnmodifiableSet());
    var programs= current.stream().map(i -> i.objective().program()).collect(Collectors.toUnmodifiableSet());
    var handMade= listed(home("applications"), ".desktop").stream().filter(p -> !ours(p) && runs(p).filter(programs::contains).isPresent()).toList();
    var entries= Stream.concat(entryFiles(f).stream(), handMade.stream()).map(p -> p.getFileName().toString()).collect(Collectors.toUnmodifiableSet());
    var globs= globs(f);
    var chosen= choices().stream().filter(c -> !c.key().isEmpty() && c.values().stream().anyMatch(entries::contains)).map(Choice::key);
    var typed= Stream.concat(chosen, handMade.stream().flatMap(LinuxAssociations::opens)).flatMap(t -> extensionsOf(f, t, globs).stream());
    var exts= Stream.concat(current.stream().map(i -> i.objective().extension()), typed).filter(released).collect(Collectors.toUnmodifiableSet());
    var ourTypes= exts.stream().map(e -> typeOf(f, e)).collect(Collectors.toUnmodifiableSet());
    var systemTypes= globs.stream().filter(g -> exts.stream().anyMatch(g::matches)).map(g -> lower(g.type())).collect(Collectors.toUnmodifiableSet());
    var hand= new LinkedHashMap<Path,Optional<String>>();
    for (var p : handMade){
      var types= opens(p).toList();
      var left= types.stream().filter(t -> !ourTypes.contains(lower(t)) && !systemTypes.contains(lower(t))).toList();
      if (left.size() == types.size()){ continue; }
      hand.put(p, Optional.of(left).filter(l -> !l.isEmpty()).map(l -> Util.join(lines(p).stream().map(x -> x.startsWith("MimeType=") ? "MimeType="+Util.join(l, "", ";", ";") : x), "", "\n", "\n")));
    }
    var deleted= Stream.concat(entryFiles(f).stream().filter(p -> !kept.contains(p)), hand.entrySet().stream().filter(e -> e.getValue().isEmpty()).map(Map.Entry::getKey))
      .map(p -> p.getFileName().toString()).collect(Collectors.toUnmodifiableSet());
    return new Release(ourTypes, systemTypes, entries, deleted, hand);
  }
  private static final Pattern quoted= Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\".*");
  private static Optional<Path> runs(Path entry){
    var exec= lines(entry).stream().filter(l -> l.startsWith("Exec=")).findFirst().map(l -> l.substring("Exec=".length()).replace("\\\\", "\\"));
    return exec.map(LinuxAssociations::command).map(c -> Path.of(c.replace("%%", "%"))).filter(Path::isAbsolute);
  }
  private static String command(String exec){
    var m= quoted.matcher(exec);
    return m.matches() ? m.group(1).replaceAll("\\\\(.)", "$1") : exec.split(" ")[0];
  }
  private static Optional<Extension> extension(String name){ return Optional.of(lower(name)).filter(n -> n.matches("[a-z0-9]{1,14}")).map(Extension::new); }
  private static String lower(String s){ return s.toLowerCase(Locale.ROOT); }
  private static List<Extension> extensionsOf(FamilyId f, String type, List<Glob> globs){
    var prefix= "application/x-"+f.name()+"-";
    if (lower(type).startsWith(prefix)){ return extension(type.substring(prefix.length())).stream().toList(); }
    return globs.stream().filter(g -> lower(g.type()).equals(lower(type)) && g.suffix() && g.shown().startsWith(".")).flatMap(g -> extension(g.shown().substring(1)).stream()).toList();
  }
  private static void rebuilt(List<Path> changed){
    var touched= changed.stream().filter(p -> p.getParent().equals(home("applications"))).map(p -> p.getFileName().toString()).toList();
    if (Files.isDirectory(home("mime"))){ run.accept(List.of("update-mime-database", home("mime").toString())); }
    indexed(home("applications"), touched);
    tidy();
    if (desktops().contains("KDE")){ run.accept(List.of("kbuildsycoca"+Objects.requireNonNull(env.apply("KDE_SESSION_VERSION")))); }
  }
  private static void refreshed(List<Extension> extensions, List<Path> changed){
    var gone= changed.stream().filter(p -> p.getParent().equals(home("applications")) && !Files.exists(p)).map(p -> p.getFileName().toString()).toList();
    var theme= home("icons/hicolor");
    if (Files.isDirectory(theme)){ Util.ofV(() -> Files.setLastModifiedTime(theme, FileTime.fromMillis(Math.max(System.currentTimeMillis(), Files.getLastModifiedTime(theme).toMillis() + 1000)))); }
    var shown= extensions.isEmpty() ? "^$" : Util.join(extensions.stream().map(e -> "[.]"+e.name()), "(", "|", ")$");
    start.accept(List.of("sh", "-c", nudges, "sh", shown, String.join(" ", gone)));
  }
  private static List<Path> written(FamilyId f, List<Item> items, Map<Path,byte[]> icons){
    var next= items.stream().sorted((a, b) -> a.objective().extension().name().compareTo(b.objective().extension().name())).toList();
    var wanted= new LinkedHashMap<Path,byte[]>(icons);
    if (!next.isEmpty()){ wanted.put(packageFile(f), utf8(packageText(next))); }
    next.stream().map(i -> i.objective().program()).distinct().forEach(p -> wanted.put(entryFile(f, p), utf8(entry(f, p, next.stream().filter(i -> i.objective().program().equals(p)).toList()))));
    next.stream().map(i -> i.objective().program()).distinct().forEach(p -> wanted.put(launcher(f, p), launcherText(p)));
    var keep= next.stream().flatMap(i -> sizes.stream().map(s -> iconFile(s, i.icon()))).collect(Collectors.toUnmodifiableSet());
    var stale= owned(f).stream().filter(p -> !wanted.containsKey(p) && !keep.contains(p)).toList();
    var differ= wanted.entrySet().stream().filter(e -> !Arrays.equals(bytes(e.getKey()), e.getValue())).map(Map.Entry::getKey).toList();
    stale.forEach(p -> Util.ofV(() -> Files.delete(p)));
    differ.forEach(p -> folder(p.getParent()));
    if (!next.isEmpty() && !Files.exists(home("mime/mime.cache"))){
      made("database", true);
      run.accept(List.of("update-mime-database", home("mime").toString()));
    }
    if (!next.isEmpty() && !Files.isDirectory(home("mime/application"))){ made("mime/application", true); }
    differ.forEach(p -> Util.write(p, wanted.get(p)));
    differ.stream().filter(p -> p.getParent().equals(home("fileassociations"))).forEach(p -> Util.ofV(() -> Files.setPosixFilePermissions(p, PosixFilePermissions.fromString("rwx------"))));
    return Util.push(stale, differ);
  }
  private static String packageText(List<Item> items){
    return """
<?xml version="1.0" encoding="UTF-8"?>
<mime-info xmlns="http://www.freedesktop.org/standards/shared-mime-info">
%s</mime-info>
""".formatted(Util.join(items.stream().map(i -> i.line()+"\n"), "", "", ""));
  }
  private static List<Item> declared(FamilyId f){
    var lines= new LinkedHashMap<Extension,String>();
    var prefix= "application/x-"+f.name()+"-";
    for (var l : lines(packageFile(f))){
      var m= declaredType.matcher(l);
      if (m.find() && lower(m.group(1)).startsWith(prefix)){ extension(m.group(1).substring(prefix.length())).ifPresent(e -> lines.put(e, l)); }
    }
    var res= new LinkedHashMap<Extension,Item>();
    for (var file : entryFiles(f)){
      var text= lines(file);
      var program= text.stream().map(programLine::matcher).filter(Matcher::matches).findFirst().map(m -> unhex(m.group(1)));
      for (var m : program.isEmpty() ? List.<Matcher>of() : text.stream().map(pictureLine::matcher).filter(Matcher::matches).toList()){
        var e= new Extension(lower(m.group(1)));
        var line= Optional.ofNullable(lines.get(e));
        if (line.isPresent() && !res.containsKey(e)){ res.put(e, new Item(new Objective(e, program.get(), unhex(m.group(2))), typeIn(line.get()), iconOf(line.get()), line.get())); }
      }
    }
    return List.copyOf(res.values());
  }
  private static final Pattern programLine= Pattern.compile(Pattern.quote(programKey)+"((?:[0-9a-f]{2})+)");
  private static final Pattern pictureLine= Pattern.compile(Pattern.quote(pictureKey)+"([A-Za-z0-9]{1,14})=((?:[0-9a-f]{2})+)");
  private static final Pattern iconName= Pattern.compile("<icon name=\"([^\"]*)\"");
  private static final Pattern weightAttribute= Pattern.compile(" weight=\"([0-9]+)\"");
  private static String typeIn(String line){
    var m= declaredType.matcher(line);
    return m.find() ? m.group(1) : "";
  }
  private static String iconOf(String line){
    var m= iconName.matcher(line);
    return m.find() ? m.group(1) : "";
  }
  private static int weightOf(String line){
    var m= weightAttribute.matcher(line);
    return m.find() ? Integer.parseInt(m.group(1)) : 0;
  }
  private static List<Path> entryFiles(FamilyId f){
    return listed(home("applications"), ".desktop").stream().filter(p -> p.getFileName().toString().matches(f.name()+"-[0-9a-f]{16}[.]desktop")).toList();
  }
  private static List<Path> owned(FamilyId f){
    var icons= sizes.stream().flatMap(s -> listed(iconFile(s, "x").getParent(), ".png").stream().filter(p -> p.getFileName().toString().matches(f.name()+"-[A-Za-z0-9]{1,14}-[0-9a-f]{16}[.]png")));
    var launchers= listed(home("fileassociations"), "").stream().filter(p -> p.getFileName().toString().matches(f.name()+"-[0-9a-f]{16}"));
    return Stream.of(Stream.of(packageFile(f)).filter(Files::exists), entryFiles(f).stream(), icons, launchers).flatMap(s -> s).toList();
  }
  private static List<Glob> globs(FamilyId f){
    var res= new ArrayList<Glob>();
    var cleared= new HashSet<String>();
    for (var dir : mimeDirs()){
      var keep= keep(dir, f);
      var here= fields(dir.resolve("globs2"), ":").filter(g -> g.size() > 2 && keep.test(g.get(1)) && !cleared.contains(g.get(1))).toList();
      here.stream().filter(g -> !g.get(2).equals("__NOGLOBS__"))
        .forEach(g -> res.add(Glob.of(Integer.parseInt(g.get(0)), g.get(1), g.get(2))));
      here.stream().filter(g -> g.get(2).equals("__NOGLOBS__")).forEach(g -> cleared.add(g.get(1)));
    }
    return List.copyOf(res);
  }
  private static Predicate<String> keep(Path dir, FamilyId f){
    Predicate<String> others= t -> !lower(t).startsWith("application/x-"+f.name()+"-");
    if (!dir.equals(home("mime"))){ return others; }
    var declared= Util.join(listed(dir.resolve("packages"), ".xml").stream().filter(p -> !p.equals(packageFile(f))).flatMap(p -> lines(p).stream()), "", "\n", "");
    return others.and(t -> declared.contains("\""+t+"\"") || declared.contains("'"+t+"'"));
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
    if (listed(home("applications"), ".desktop").stream().anyMatch(LinuxAssociations::ours)){ return; }
    var mime= home("mime");
    var made= lines(made());
    if (made.contains("database") && entries(mime.resolve("packages")).isEmpty()){ generated.forEach(n -> Util.ofV(() -> Files.deleteIfExists(mime.resolve(n)))); }
    made.reversed().stream().filter(d -> !d.equals("database") && !d.equals("index")).forEach(d -> emptied(dataHome().resolve(d)));
    Util.ofV(() -> Files.deleteIfExists(made()));
  }
  private static boolean ours(Path entry){ return lines(entry).stream().anyMatch(l -> l.startsWith(programKey)); }
  private static void emptied(Path dir){
    if (Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS) && entries(dir).isEmpty()){ Util.ofV(() -> Files.delete(dir)); }
  }
  private static List<Path> entries(Path dir){
    if (!Files.isDirectory(dir)){ return List.of(); }
    return Util.of(() -> { try (var s= Files.list(dir)){ return s.toList(); } });
  }
  private static Path home(String folder){ return dataHome().resolve(folder); }
  private static Path packageFile(FamilyId f){ return home("mime/packages").resolve(f.name()+".xml"); }
  private static Path entryFile(FamilyId f, Path program){ return home("applications").resolve(f.name()+"-"+Util.hash(Util.bytes(program))+".desktop"); }
  private static Path launcher(FamilyId f, Path program){ return home("fileassociations").resolve(f.name()+"-"+Util.hash(Util.bytes(program))); }
  private static byte[] launcherText(Path program){
    var out= new java.io.ByteArrayOutputStream();
    out.writeBytes(utf8("#!/bin/sh\nexec '"));
    for (var b : Util.bytes(program)){ out.writeBytes(b == '\'' ? utf8("'\\''") : new byte[]{b}); }
    out.writeBytes(utf8("' \"$@\"\n"));
    return out.toByteArray();
  }
  private static Path iconFile(int size, String icon){ return home("icons/hicolor/"+size+"x"+size+"/mimetypes").resolve(icon+".png"); }
  static String typeOf(FamilyId f, Extension e){ return "application/x-"+f.name()+"-"+e.name(); }
  private static byte[] utf8(String text){ return text.getBytes(StandardCharsets.UTF_8); }
  private static byte[] bytes(Path file){ return Files.isRegularFile(file) ? Util.of(() -> Files.readAllBytes(file)) : new byte[0]; }
  private static String hex(Path p){ return HexFormat.of().formatHex(Util.bytes(p)); }
  private static Path unhex(String hex){ return Util.path(HexFormat.of().parseHex(hex)); }
  private static String mimeType(FamilyId f, Extension e, String icon, List<Glob> globs){
    var others= globs.stream().filter(g -> g.matches(e)).toList();
    var weight= 1 + others.stream().mapToInt(Glob::weight).max().orElse(49);
    var subclass= Util.join(others.stream().map(Glob::type).distinct().map(t -> "<sub-class-of type=\"%s\"/>".formatted(t)), "", "", "");
    return "  <mime-type type=\"%s\"><glob pattern=\"*.%s\" weight=\"%s\"/>%s<icon name=\"%s\"/><generic-icon name=\"%s\"/></mime-type>"
      .formatted(typeOf(f, e), e.name(), weight, subclass, icon, icon);
  }
  static String entry(FamilyId f, Path program, List<Item> items){
    return """
[Desktop Entry]
Type=Application
Name=%s
NoDisplay=true
Exec=%s %%f
Terminal=false
MimeType=%s
%s%s
%s""".formatted(f.name(), execArg(launcher(f, program).toString()), Util.join(items.stream().map(i -> i.type()+";"), "", "", ""), programKey, hex(program),
      Util.join(items.stream().map(i -> pictureKey+i.objective().extension().name()+"="+hex(i.objective().picture())+"\n"), "", "", ""));
  }
  private static String execArg(String s){
    return ("\""+s.replaceAll("[\"`$\\\\]", "\\\\$0")+"\"").replace("%", "%%").replace("\\", "\\\\");
  }
  private static List<Path> mimeDirs(){ return Util.push(dataHome(), dataDirs()).stream().map(d -> d.resolve("mime")).toList(); }
  private static Stream<String> split(String types){ return Stream.of(types.split(";")).map(String::strip).filter(s -> !s.isEmpty()); }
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
  static Path dataHome(){ return dir("XDG_DATA_HOME", userHome().resolve(".local").resolve("share")); }
  private static Path configHome(){ return dir("XDG_CONFIG_HOME", userHome().resolve(".config")); }
  private static Path userHome(){ return Path.of(System.getProperty("user.home")); }
  private static List<Path> dataDirs(){ return dirs("XDG_DATA_DIRS", List.of(Path.of("/usr/local/share"), Path.of("/usr/share"))); }
  private static List<Path> configDirs(){ return dirs("XDG_CONFIG_DIRS", List.of(Path.of("/etc/xdg"))); }
  private static List<Path> appDirs(){ return Util.push(dataHome(), dataDirs()).stream().map(d -> d.resolve("applications")).toList(); }
  private static List<String> listNames(){
    return Util.push(desktops().stream().map(de -> de.toLowerCase(Locale.ROOT)+"-mimeapps.list").toList(), "mimeapps.list");
  }
  private static List<String> desktops(){ return Stream.of(Objects.requireNonNullElse(env.apply("XDG_CURRENT_DESKTOP"), "").split(":")).filter(de -> !de.isEmpty()).toList(); }
  private static List<Path> choiceFiles(){
    return Stream.of(List.of(configHome()), configDirs(), appDirs()).flatMap(List::stream)
      .flatMap(root -> listNames().stream().map(root::resolve)).toList();
  }
  private static List<Choice> choices(){
    var res= new ArrayList<Choice>();
    for (var file : choiceFiles()){
      var section= "";
      for (var l : lines(file)){
        if (l.strip().startsWith("[")){ section = l.strip(); }
        res.add(new Choice(file, section, l));
      }
    }
    return res;
  }
  private static boolean forgotten(Function<Choice,Optional<String>> rewrite){
    var edited= false;
    for (var file : choiceFiles()){
      var before= choices().stream().filter(c -> c.file().equals(file)).toList();
      var after= before.stream().map(rewrite).flatMap(Optional::stream).toList();
      if (after.equals(before.stream().map(Choice::line).toList())){ continue; }
      Util.write(file, Util.join(after, "", "\n", "\n"));
      edited = true;
    }
    return edited;
  }
  private static Path dir(String name, Path fallback){
    var v= env.apply(name);
    if (v == null || v.isBlank()){ return fallback; }
    var res= Path.of(v);
    return res.isAbsolute() ? res.normalize() : fallback;
  }
  private static List<Path> dirs(String name, List<Path> fallback){
    var v= env.apply(name);
    if (v == null || v.isBlank()){ return fallback; }
    var res= Stream.of(v.split(":")).filter(part -> !part.isBlank()).map(Path::of).filter(Path::isAbsolute).map(Path::normalize).toList();
    return res.isEmpty() ? fallback : res;
  }
  static void indexed(Path dir, List<String> touched){
    if (!Files.isDirectory(dir)){ return; }
    var all= listed(dir, ".desktop");
    var ours= all.stream().filter(f -> ours(f) || touched.contains(f.getFileName().toString())).toList();
    var names= Stream.concat(ours.stream().map(f -> f.getFileName().toString()), touched.stream()).collect(Collectors.toUnmodifiableSet());
    var cache= dir.resolve("mimeinfo.cache");
    var mine= lines(made()).contains("index") || !Files.exists(cache);
    if (mine && all.stream().noneMatch(LinuxAssociations::ours)){ Util.ofV(() -> Files.deleteIfExists(cache)); made("index", false); return; }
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
  static void req(List<String> cmd){
    Process p;
    try{ p= Util.processBuilder(cmd).redirectErrorStream(true).start(); }
    catch (IOException _){ throw new Error("Broken Environment"); }
    Util.of(() -> p.getInputStream().readAllBytes());
    if (p.onExit().join().exitValue() != 0){ throw new Error("Broken Environment"); }
  }
}
