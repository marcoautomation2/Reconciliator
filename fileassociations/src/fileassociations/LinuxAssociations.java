package fileassociations;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

final class LinuxAssociations implements Desk{
  static Function<String,String> env= System::getenv;
  static Consumer<List<String>> run= Util::req;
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
  private static final Pattern typeAttribute= Pattern.compile("<mime-type type=[\"']([^\"']*)[\"']");
  private static final Pattern iconAttribute= Pattern.compile("<icon name=\"([^\"]*)\"");
  private static final Pattern weightAttribute= Pattern.compile(" weight=\"([0-9]+)\"");
  private static final Pattern programLine= Pattern.compile(Pattern.quote(programKey)+"((?:[0-9a-f]{2})+)");
  private static final Pattern pictureLine= Pattern.compile(Pattern.quote(pictureKey)+"([A-Za-z0-9]{1,14})=((?:[0-9a-f]{2})+)");
  private static final Pattern quoted= Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\".*");
  private static final List<String> generated= List.of("aliases", "generic-icons", "globs", "globs2", "icons", "magic", "mime.cache", "subclasses", "treemagic", "types", "version", "XMLnamespaces");
  record Glob(int weight, String type, String pattern, boolean suffix){
    static Glob of(int weight, String type, String desk){
      var pattern= Util.lower(desk);
      var suffix= pattern.startsWith("*") && pattern.chars().skip(1).noneMatch(c -> "*?[".indexOf(c) >= 0);
      return new Glob(weight, Util.lower(type), suffix ? pattern.substring(1) : pattern, suffix);
    }
    boolean matches(Extension e){
      var name= "x."+e.name();
      return suffix ? name.endsWith(pattern) : name.matches(regex());
    }
    private String regex(){
      var res= new StringBuilder();
      for (var c : pattern.replace("[!", "[^").toCharArray()){ res.append(wildcard(c)); }
      return res.toString();
    }
    private static String wildcard(char c){
      return switch (c){
        case '*' -> ".*";
        case '?' -> ".";
        case '[', ']', '-', '^' -> String.valueOf(c);
        default -> Character.isLetterOrDigit(c) ? String.valueOf(c) : "\\"+c;
      };
    }
    Optional<Extension> extension(){ return Optional.of(pattern).filter(p -> suffix && p.startsWith(".")).flatMap(p -> Extension.read(p.substring(1))); }
  }
  record Item(Objective objective, String type, String icon, String line){}
  record Choice(Path file, String section, String line){
    String key(){
      var eq= line.indexOf('=');
      return eq <= 0 ? "" : Util.lower(line.substring(0, eq).strip());
    }
    List<String> values(){ return split(line.substring(line.indexOf('=') + 1)).toList(); }
    Optional<String> without(Set<String> names){
      if (key().isEmpty() || values().stream().noneMatch(names::contains)){ return Optional.of(line); }
      var left= values().stream().filter(n -> !names.contains(n)).toList();
      return Optional.of(left).filter(l -> !l.isEmpty()).map(l -> line.substring(0, line.indexOf('=')).strip()+"="+Util.join(l, "", ";", ";"));
    }
  }
  record Plan(Map<Path,byte[]> write, List<Path> delete, List<Extension> blocked, List<Extension> shown, Set<Path> programs){
    boolean empty(){ return write.isEmpty() && delete.isEmpty(); }
  }
  public List<Objective> associations(FamilyId f, FileAssociations fa){
    var globs= globs(f);
    var items= declared(f);
    return items.stream().filter(i -> inEffect(f, i, items, globs, fa)).map(Item::objective).toList();
  }
  private static boolean inEffect(FamilyId f, Item i, List<Item> items, List<Glob> globs, FileAssociations fa){
    var o= i.objective();
    var entry= entryFile(f, o.program());
    var weight= weightOf(i.line());
    var wins= globs.stream().filter(g -> g.matches(o.extension())).allMatch(g -> g.weight() < weight);
    var built= lines(data("mime/globs2")).contains(weight+":"+i.type()+":*."+o.extension().name());
    var indexed= lines(data("applications/mimeinfo.cache")).stream().anyMatch(l -> l.startsWith(i.type()+"=") && split(l.substring(i.type().length() + 1)).anyMatch(entry.getFileName().toString()::equals));
    var chosen= choices().stream().allMatch(c -> kept(c, i.type(), entry.getFileName().toString()));
    var written= Arrays.equals(bytes(entry), Util.utf8(entry(f, o.program(), items.stream().filter(x -> x.objective().program().equals(o.program())).toList())))
      && Arrays.equals(bytes(launcher(f, o.program())), Util.launcher(o.program(), "\"$@\""));
    return wins && built && indexed && chosen && written && Images.wrong(o.picture()).isEmpty()
      && sizes.stream().allMatch(s -> Images.png(fa, o.picture(), s).filter(png -> Arrays.equals(bytes(iconFile(s, i.icon())), png)).isPresent());
  }
  private static boolean kept(Choice c, String type, String entry){
    var mine= c.section().equals("[Default Applications]") || c.section().equals("[Added Associations]");
    return !c.key().equals(Util.lower(type)) || mine && c.values().equals(List.of(entry));
  }
  public boolean ableToMakeIcon(Path picture, FileAssociations fa){ return sizes.stream().allMatch(s -> Images.png(fa, picture, s).isPresent()); }
  public Obstacles obstacles(FamilyId f, List<Objective> objectives, FileAssociations fa){ return obstacles(commitPlan(f, objectives, fa)); }
  public Obstacles obstaclesToRelease(FamilyId f, Predicate<Extension> gone){ return obstacles(releasePlan(f, gone)); }
  private static Obstacles obstacles(Plan plan){
    if (plan.empty()){ return new Obstacles(List.of(), plan.blocked()); }
    var fixed= Stream.of(data("mime"), data("mime/application"), data("applications/mimeinfo.cache"), made(), data("icons/hicolor"));
    var changed= Stream.concat(plan.write().keySet().stream(), plan.delete().stream()).flatMap(p -> Stream.of(p, p.getParent()));
    var notWritable= Stream.concat(fixed, changed).distinct().filter(p -> !Util.writableForCreation(p));
    var unreadable= Stream.concat(choiceFiles().stream(), Stream.of(data("applications/mimeinfo.cache"))).filter(p -> Files.isRegularFile(p) && !readable(p));
    return new Obstacles(Stream.concat(notWritable, unreadable).distinct().toList(), plan.blocked());
  }
  public void commit(FamilyId f, List<Objective> objectives, FileAssociations fa){
    var kde= kde();
    var plan= commitPlan(f, objectives, fa);
    applied(f, plan, kde);
    refreshed(plan);
  }
  private static Plan commitPlan(FamilyId f, List<Objective> objectives, FileAssociations fa){
    var current= declared(f);
    var globs= globs(f);
    var exts= objectives.stream().map(Objective::extension).collect(Collectors.toUnmodifiableSet());
    var icons= new LinkedHashMap<Path,byte[]>();
    var next= new ArrayList<>(current.stream().filter(i -> !exts.contains(i.objective().extension())).toList());
    for (var o : objectives){
      var pngs= sizes.stream().map(s -> Images.png(fa, o.picture(), s).orElseThrow()).toList();
      var icon= f.name()+"_"+o.extension().name()+"_"+Util.hash(pngs.getLast());
      var earlier= current.stream().filter(i -> i.objective().extension().equals(o.extension()) && !i.icon().equals(icon)).map(Item::icon);
      Stream.concat(Stream.of(icon), earlier).forEach(n -> sizes.forEach(s -> icons.put(iconFile(s, n), pngs.get(sizes.indexOf(s)))));
      next.add(new Item(o, typeOf(f, o.extension()), icon, mimeType(f, o.extension(), icon, globs)));
    }
    var entries= objectives.stream().collect(Collectors.toMap(o -> typeOf(f, o.extension()), o -> entryFile(f, o.program()).getFileName().toString()));
    var edits= new LinkedHashMap<Path,Optional<byte[]>>(rewritten(c -> Optional.of(c.line()).filter(_ -> !entries.containsKey(c.key()) || kept(c, c.key(), entries.get(c.key())))));
    var heaviest= objectives.stream().map(Objective::extension).filter(e -> globs.stream().anyMatch(g -> g.weight() >= 100 && g.matches(e))).toList();
    return plan(f, next, icons, edits, heaviest, objectives.stream().map(Objective::extension).toList(), Set.of());
  }
  public void release(FamilyId f, Predicate<Extension> gone, List<Objective> inEffect){
    var kde= kde();
    var plan= releasePlan(f, gone);
    if (plan.empty()){ return; }
    applied(f, plan, kde);
    var programs= inEffect.stream().map(Objective::program).collect(Collectors.toUnmodifiableSet());
    if (inEffect.stream().anyMatch(o -> gone.test(o.extension())) || plan.programs().stream().anyMatch(programs::contains)){ refreshed(plan); }
  }
  private static Plan releasePlan(FamilyId f, Predicate<Extension> gone){
    var current= declared(f);
    var globs= globs(f);
    var next= current.stream().filter(i -> !gone.test(i.objective().extension())).toList();
    var programs= current.stream().map(i -> i.objective().program()).collect(Collectors.toUnmodifiableSet());
    var run= new LinkedHashMap<String,Path>();
    current.forEach(i -> run.put(entryFile(f, i.objective().program()).getFileName().toString(), i.objective().program()));
    var handMade= appDirs().stream().flatMap(d -> listed(d, ".desktop").stream()).filter(p -> !ours(p) && runs(p).filter(programs::contains).isPresent()).toList();
    handMade.forEach(p -> run.putIfAbsent(p.getFileName().toString(), runs(p).orElseThrow()));
    var mine= handMade.stream().filter(p -> p.getParent().equals(data("applications"))).toList();
    var chosen= choices().stream().filter(c -> !c.key().isEmpty() && c.values().stream().anyMatch(run::containsKey)).map(Choice::key);
    var typed= Stream.concat(chosen, mine.stream().flatMap(LinuxAssociations::opens)).flatMap(t -> extensionsOf(f, t, globs).stream());
    var exts= Stream.concat(current.stream().map(i -> i.objective().extension()), typed).filter(gone).distinct().sorted().toList();
    var ourTypes= exts.stream().map(e -> typeOf(f, e)).collect(Collectors.toUnmodifiableSet());
    var systemTypes= globs.stream().filter(g -> exts.stream().anyMatch(g::matches)).map(Glob::type).collect(Collectors.toUnmodifiableSet());
    var edits= new LinkedHashMap<Path,Optional<byte[]>>();
    var touched= new HashSet<String>();
    for (var p : mine){
      var types= opens(p).toList();
      var left= types.stream().filter(t -> !ourTypes.contains(Util.lower(t)) && !systemTypes.contains(Util.lower(t))).toList();
      if (left.size() == types.size()){ continue; }
      types.stream().filter(t -> !left.contains(t)).forEach(t -> touched.add(Util.lower(t)));
      edits.put(p, Optional.of(left).filter(l -> !l.isEmpty()).map(l -> Util.utf8(Util.join(lines(p).stream().map(x -> x.startsWith("MimeType=") ? "MimeType="+Util.join(l, "", ";", ";") : x), "", "\n", "\n"))));
    }
    var kept= next.stream().map(i -> entryFile(f, i.objective().program()).getFileName().toString()).collect(Collectors.toUnmodifiableSet());
    var deleted= Stream.concat(entryFiles(f).stream().map(p -> p.getFileName().toString()).filter(n -> !kept.contains(n)), edits.entrySet().stream().filter(e -> e.getValue().isEmpty()).map(e -> e.getKey().getFileName().toString()))
      .collect(Collectors.toUnmodifiableSet());
    Function<Choice,Optional<String>> unchosen= c -> ourTypes.contains(c.key()) ? Optional.empty() : c.without(systemTypes.contains(c.key()) ? run.keySet() : deleted);
    var changed= choices().stream().filter(c -> !unchosen.apply(c).equals(Optional.of(c.line()))).toList();
    changed.stream().filter(c -> systemTypes.contains(c.key())).forEach(c -> touched.add(c.key()));
    edits.putAll(rewritten(unchosen));
    var blocked= exts.stream().filter(e -> touched.stream().anyMatch(t -> !covered(t, globs, gone) && globs.stream().anyMatch(g -> g.type().equals(t) && g.matches(e)))).toList();
    var named= Stream.concat(changed.stream().flatMap(c -> c.values().stream()).map(run::get).filter(Objects::nonNull), edits.keySet().stream().map(p -> run.get(p.getFileName().toString())).filter(Objects::nonNull));
    var shown= current.stream().map(i -> i.objective().extension()).filter(gone).toList();
    return plan(f, next, Map.of(), edits, blocked, shown, named.collect(Collectors.toUnmodifiableSet()));
  }
  private static boolean covered(String type, List<Glob> globs, Predicate<Extension> gone){
    return globs.stream().filter(g -> g.type().equals(type)).allMatch(g -> g.extension().filter(gone).isPresent());
  }
  private static Plan plan(FamilyId f, List<Item> items, Map<Path,byte[]> icons, Map<Path,Optional<byte[]>> edits, List<Extension> blocked, List<Extension> shown, Set<Path> programs){
    var next= items.stream().sorted(Comparator.comparing(i -> i.objective().extension())).toList();
    var wanted= new LinkedHashMap<Path,byte[]>(icons);
    if (!next.isEmpty()){ wanted.put(packageFile(f), Util.utf8(packageText(next))); }
    for (var p : next.stream().map(i -> i.objective().program()).distinct().toList()){
      wanted.put(entryFile(f, p), Util.utf8(entry(f, p, next.stream().filter(i -> i.objective().program().equals(p)).toList())));
      wanted.put(launcher(f, p), Util.launcher(p, "\"$@\""));
    }
    var keep= next.stream().flatMap(i -> sizes.stream().map(s -> iconFile(s, i.icon()))).collect(Collectors.toUnmodifiableSet());
    var write= new LinkedHashMap<Path,byte[]>();
    wanted.entrySet().stream().filter(e -> !Arrays.equals(bytes(e.getKey()), e.getValue())).forEach(e -> write.put(e.getKey(), e.getValue()));
    edits.forEach((p, b) -> b.ifPresent(x -> write.put(p, x)));
    var delete= Stream.concat(owned(f).stream().filter(p -> !wanted.containsKey(p) && !keep.contains(p)), edits.entrySet().stream().filter(e -> e.getValue().isEmpty()).map(Map.Entry::getKey)).toList();
    return new Plan(write, delete, blocked, shown, programs);
  }
  private static void applied(FamilyId f, Plan plan, Optional<String> kde){
    var packaged= plan.write().containsKey(packageFile(f)) || Files.exists(packageFile(f)) && !plan.delete().contains(packageFile(f));
    plan.delete().forEach(p -> Util.ofV(() -> Files.delete(p)));
    plan.write().keySet().forEach(p -> folder(p.getParent()));
    if (packaged && !Files.exists(data("mime/mime.cache"))){
      made("database", true);
      run.accept(List.of("update-mime-database", data("mime").toString()));
    }
    if (packaged && !Files.isDirectory(data("mime/application"))){ made("mime/application", true); }
    plan.write().forEach(Util::write);
    plan.write().keySet().stream().filter(p -> p.getParent().equals(own())).forEach(p -> Util.ofV(() -> Files.setPosixFilePermissions(p, PosixFilePermissions.fromString("rwx------"))));
    var touched= Stream.concat(plan.write().keySet().stream(), plan.delete().stream()).filter(p -> p.getParent().equals(data("applications"))).map(p -> p.getFileName().toString()).toList();
    if (Files.isDirectory(data("mime"))){ run.accept(List.of("update-mime-database", data("mime").toString())); }
    indexed(data("applications"), touched);
    tidy();
    kde.ifPresent(k -> run.accept(List.of(k)));
  }
  private static Optional<String> kde(){ return Optional.ofNullable(env.apply("KDE_SESSION_VERSION")).map(v -> "kbuildsycoca"+v); }
  private static void refreshed(Plan plan){
    var gone= plan.delete().stream().filter(p -> p.getParent().equals(data("applications"))).map(p -> p.getFileName().toString()).toList();
    var theme= data("icons/hicolor");
    if (Files.isDirectory(theme)){ Util.ofV(() -> Files.setLastModifiedTime(theme, FileTime.fromMillis(Math.max(System.currentTimeMillis(), Files.getLastModifiedTime(theme).toMillis() + 1000)))); }
    var shown= plan.shown().isEmpty() ? "^$" : Util.join(plan.shown().stream().map(e -> "[.]"+e.name()), "(", "|", ")$");
    start.accept(List.of("sh", "-c", nudges, "sh", shown, String.join(" ", gone)));
  }
  private static Map<Path,Optional<byte[]>> rewritten(Function<Choice,Optional<String>> rewrite){
    var res= new LinkedHashMap<Path,Optional<byte[]>>();
    var all= choices();
    for (var file : choiceFiles()){
      var before= all.stream().filter(c -> c.file().equals(file)).toList();
      var after= before.stream().map(rewrite).flatMap(Optional::stream).toList();
      if (!after.equals(before.stream().map(Choice::line).toList())){ res.put(file, Optional.of(Util.utf8(Util.join(after, "", "\n", "\n")))); }
    }
    return res;
  }
  private static Optional<Path> runs(Path entry){
    var exec= lines(entry).stream().filter(l -> l.startsWith("Exec=")).findFirst().map(l -> l.substring("Exec=".length()).replace("\\\\", "\\"));
    return exec.map(LinuxAssociations::command).map(c -> Path.of(c.replace("%%", "%"))).filter(Path::isAbsolute);
  }
  private static String command(String exec){
    var m= quoted.matcher(exec);
    return m.matches() ? m.group(1).replaceAll("\\\\(.)", "$1") : exec.split(" ")[0];
  }
  private static List<Extension> extensionsOf(FamilyId f, String type, List<Glob> globs){
    var prefix= typePrefix(f);
    if (Util.lower(type).startsWith(prefix)){ return Extension.read(type.substring(prefix.length())).stream().toList(); }
    return globs.stream().filter(g -> g.type().equals(Util.lower(type))).flatMap(g -> g.extension().stream()).toList();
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
    for (var l : lines(packageFile(f))){
      var type= typeAttribute.matcher(l).results().map(r -> r.group(1)).filter(t -> Util.lower(t).startsWith(typePrefix(f))).findFirst();
      type.flatMap(t -> Extension.read(t.substring(typePrefix(f).length()))).ifPresent(e -> lines.put(e, l));
    }
    var res= new LinkedHashMap<Extension,Item>();
    for (var file : entryFiles(f)){
      var text= lines(file);
      var program= text.stream().map(programLine::matcher).filter(Matcher::matches).findFirst().map(m -> Util.unhex(m.group(1)));
      for (var m : program.isEmpty() ? List.<Matcher>of() : text.stream().map(pictureLine::matcher).filter(Matcher::matches).toList()){
        var e= Extension.read(m.group(1)).orElseThrow();
        var line= Optional.ofNullable(lines.get(e));
        if (line.isPresent() && !res.containsKey(e)){ res.put(e, new Item(new Objective(e, program.get(), Util.unhex(m.group(2))), typeIn(line.get()), iconOf(line.get()), line.get())); }
      }
    }
    return List.copyOf(res.values());
  }
  private static String typeIn(String line){ return typeAttribute.matcher(line).results().findFirst().orElseThrow().group(1); }
  private static String iconOf(String line){ return iconAttribute.matcher(line).results().map(r -> r.group(1)).findFirst().orElse(""); }
  private static int weightOf(String line){ return weightAttribute.matcher(line).results().map(r -> Integer.parseInt(r.group(1))).findFirst().orElse(0); }
  private static List<Path> entryFiles(FamilyId f){
    return listed(data("applications"), ".desktop").stream().filter(p -> p.getFileName().toString().matches(f.name()+"_[0-9a-f]{16}[.]desktop")).toList();
  }
  private static List<Path> owned(FamilyId f){
    var icons= sizes.stream().flatMap(s -> listed(iconFile(s, "x").getParent(), ".png").stream().filter(p -> p.getFileName().toString().matches(f.name()+"_[A-Za-z0-9]{1,14}_[0-9a-f]{16}[.]png")));
    var launchers= listed(own(), "").stream().filter(p -> p.getFileName().toString().matches(f.name()+"_[0-9a-f]{16}"));
    return Stream.of(Stream.of(packageFile(f)).filter(Files::exists), entryFiles(f).stream(), icons, launchers).flatMap(s -> s).toList();
  }
  private static List<Glob> globs(FamilyId f){
    var res= new ArrayList<Glob>();
    var cleared= new HashSet<String>();
    for (var dir : mimeDirs()){
      var keep= keep(dir, f);
      var here= fields(dir.resolve("globs2"), ":").filter(g -> g.size() > 2 && keep.test(g.get(1)) && !cleared.contains(g.get(1))).toList();
      here.stream().filter(g -> !g.get(2).equals("__NOGLOBS__")).forEach(g -> res.add(Glob.of(Integer.parseInt(g.get(0)), g.get(1), g.get(2))));
      here.stream().filter(g -> g.get(2).equals("__NOGLOBS__")).forEach(g -> cleared.add(g.get(1)));
    }
    return List.copyOf(res);
  }
  private static Predicate<String> keep(Path dir, FamilyId f){
    Predicate<String> others= t -> !Util.lower(t).startsWith(typePrefix(f));
    if (!dir.equals(data("mime"))){ return others; }
    var declared= Util.join(listed(dir.resolve("packages"), ".xml").stream().filter(p -> !p.equals(packageFile(f))).flatMap(p -> lines(p).stream()), "", "\n", "");
    return others.and(t -> declared.contains("\""+t+"\"") || declared.contains("'"+t+"'"));
  }
  private static Stream<List<String>> fields(Path file, String separator){
    return lines(file).stream().filter(l -> !l.isBlank() && !l.startsWith("#")).map(l -> List.of(l.strip().split(separator)));
  }
  private static Stream<String> opens(Path desktopFile){
    return lines(desktopFile).stream().filter(l -> l.startsWith("MimeType=")).findFirst().stream().flatMap(l -> split(l.substring("MimeType=".length())));
  }
  private static Path made(){ return own().resolve("made.txt"); }
  private static void made(String what, boolean now){
    folder(own());
    var all= new ArrayList<>(lines(made()));
    if (now == all.contains(what)){ return; }
    if (now){ all.add(what); }
    else{ all.remove(what); }
    if (all.isEmpty()){ Util.ofV(() -> Files.deleteIfExists(made())); return; }
    Util.write(made(), Util.join(all, "", "\n", "\n"));
  }
  private static void folder(Path dir){
    if (Files.isDirectory(dir)){ return; }
    if (dir.equals(dataHome())){ Util.ofV(() -> Files.createDirectories(dir)); return; }
    folder(dir.getParent());
    Util.ofV(() -> Files.createDirectory(dir));
    made(dataHome().relativize(dir).toString(), true);
  }
  private static void tidy(){
    if (listed(data("applications"), ".desktop").stream().anyMatch(LinuxAssociations::ours)){ return; }
    var mime= data("mime");
    var made= lines(made());
    if (made.contains("database") && Util.entries(mime.resolve("packages")).isEmpty()){ generated.forEach(n -> Util.ofV(() -> Files.deleteIfExists(mime.resolve(n)))); }
    Util.ofV(() -> Files.deleteIfExists(made()));
    made.reversed().stream().filter(d -> !d.equals("database") && !d.equals("index")).forEach(d -> emptied(dataHome().resolve(d)));
  }
  private static boolean ours(Path entry){ return lines(entry).stream().anyMatch(l -> l.startsWith(programKey)); }
  private static void emptied(Path dir){
    if (Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS) && Util.entries(dir).isEmpty()){ Util.ofV(() -> Files.delete(dir)); }
  }
  private static Path data(String folder){ return dataHome().resolve(folder); }
  static Path own(){ return data("fileassociations"); }
  private static Path packageFile(FamilyId f){ return data("mime/packages").resolve(f.name()+".xml"); }
  private static Path entryFile(FamilyId f, Path program){ return data("applications").resolve(f.name()+"_"+Util.hash(Util.bytes(program))+".desktop"); }
  private static Path launcher(FamilyId f, Path program){ return own().resolve(f.name()+"_"+Util.hash(Util.bytes(program))); }
  private static Path iconFile(int size, String icon){ return data("icons/hicolor/"+size+"x"+size+"/mimetypes").resolve(icon+".png"); }
  private static String typePrefix(FamilyId f){ return "application/x-fileassociations-"+f.name()+"-"; }
  private static String typeOf(FamilyId f, Extension e){ return typePrefix(f)+e.name(); }
  private static byte[] bytes(Path file){ return Files.isRegularFile(file) ? Util.of(() -> Files.readAllBytes(file)) : new byte[0]; }
  private static String mimeType(FamilyId f, Extension e, String icon, List<Glob> globs){
    var others= globs.stream().filter(g -> g.matches(e)).toList();
    var weight= 1 + others.stream().mapToInt(Glob::weight).max().orElse(49);
    var subclass= Util.join(others.stream().map(Glob::type).distinct().map(t -> "<sub-class-of type=\"%s\"/>".formatted(t)), "", "", "");
    return "  <mime-type type=\"%s\"><glob pattern=\"*.%s\" weight=\"%s\"/>%s<icon name=\"%s\"/><generic-icon name=\"%s\"/></mime-type>"
      .formatted(typeOf(f, e), e.name(), weight, subclass, icon, icon);
  }
  private static String entry(FamilyId f, Path program, List<Item> items){
    return """
[Desktop Entry]
Type=Application
Name=%s
NoDisplay=true
Exec=%s %%f
Terminal=false
MimeType=%s
%s%s
%s""".formatted(f.name(), execArg(launcher(f, program).toString()), Util.join(items.stream().map(i -> i.type()+";"), "", "", ""), programKey, Util.hex(program),
      Util.join(items.stream().map(i -> pictureKey+i.objective().extension().name()+"="+Util.hex(i.objective().picture())+"\n"), "", "", ""));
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
  private static boolean readable(Path file){
    try{ StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes(file))); return true; }
    catch (CharacterCodingException _){ return false; }
  }
  static Path dataHome(){ return dir("XDG_DATA_HOME", userHome().resolve(".local").resolve("share")); }
  private static Path configHome(){ return dir("XDG_CONFIG_HOME", userHome().resolve(".config")); }
  private static Path userHome(){ return Path.of(System.getProperty("user.home")); }
  private static List<Path> dataDirs(){ return dirs("XDG_DATA_DIRS", List.of(Path.of("/usr/local/share"), Path.of("/usr/share"))); }
  private static List<Path> configDirs(){ return dirs("XDG_CONFIG_DIRS", List.of(Path.of("/etc/xdg"))); }
  private static List<Path> appDirs(){ return Util.push(dataHome(), dataDirs()).stream().map(d -> d.resolve("applications")).distinct().toList(); }
  private static List<String> listNames(){
    var desktops= Stream.of(Objects.requireNonNullElse(env.apply("XDG_CURRENT_DESKTOP"), "").split(":")).filter(de -> !de.isEmpty());
    return Util.push(desktops.map(de -> Util.lower(de)+"-mimeapps.list").toList(), "mimeapps.list");
  }
  private static List<Path> choiceFiles(){
    return Stream.of(List.of(configHome()), configDirs(), appDirs()).flatMap(List::stream).flatMap(root -> listNames().stream().map(root::resolve)).distinct().toList();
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
    return List.copyOf(res);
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
  private static void indexed(Path dir, List<String> touched){
    if (!Files.isDirectory(dir)){ return; }
    var all= listed(dir, ".desktop");
    var redone= all.stream().filter(f -> ours(f) || touched.contains(f.getFileName().toString())).toList();
    var names= Stream.concat(redone.stream().map(f -> f.getFileName().toString()), touched.stream()).collect(Collectors.toUnmodifiableSet());
    var cache= dir.resolve("mimeinfo.cache");
    var mine= lines(made()).contains("index") || !Files.exists(cache);
    if (mine && all.stream().noneMatch(LinuxAssociations::ours)){ Util.ofV(() -> Files.deleteIfExists(cache)); made("index", false); return; }
    var byType= new TreeMap<String,ArrayList<String>>();
    for (var l : mine ? List.<String>of() : lines(cache)){
      var eq= l.indexOf('=');
      var kept= eq <= 0 ? List.<String>of() : split(l.substring(eq + 1)).filter(n -> !names.contains(n)).toList();
      if (!kept.isEmpty()){ byType.put(l.substring(0, eq), new ArrayList<>(kept)); }
    }
    (mine ? all : redone).forEach(f -> opens(f).distinct().forEach(t -> byType.computeIfAbsent(t, _ -> new ArrayList<>()).add(f.getFileName().toString())));
    if (!Files.exists(cache)){ made("index", true); }
    Util.write(cache, byType.entrySet().stream().map(e -> e.getKey()+"="+String.join(";", e.getValue())+";\n").collect(Collectors.joining("", "[MIME Cache]\n", "")));
  }
}
