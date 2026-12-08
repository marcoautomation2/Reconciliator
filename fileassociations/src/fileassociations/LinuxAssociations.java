package fileassociations;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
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
me=$(id -u)
nl='
'
implicit(){ command -v dconf && [ -z "$(dconf read "/$(echo "$1" | tr . /)/$2")" ]; }
back(){ if [ "$4" = unset ]; then gsettings reset "$1" "$2"; else gsettings set "$1" "$2" "$3"; fi; }
bump(){
  v=$(gsettings get "$1" thumbnail-limit | sed 's/.* //'); case "$v" in ''|*[!0-9]*) return 0;; esac
  if implicit "$1" thumbnail-limit; then u=unset; else u=set; fi
  gsettings set "$1" thumbnail-limit $((v+1)); sleep ${2:-0}; back "$1" thumbnail-limit "$v" $u
}
flip(){
  v=$(gsettings get "$1" "$2"); case "$v" in true) o=false;; false) o=true;; *) return 0;; esac
  if implicit "$1" "$2"; then u=unset; else u=set; fi
  gsettings set "$1" "$2" "$o"; sleep ${3:-0}; back "$1" "$2" "$v" $u
}
nudge(){
  bump org.gnome.nautilus.preferences; bump org.mate.caja.preferences 2; bump org.nemo.preferences
  flip org.gtk.gtk4.Settings.FileChooser show-hidden; flip org.gtk.Settings.FileChooser show-hidden
  flip org.mate.caja.preferences show-backup-files 2
  flip org.gnome.shell.extensions.ding check-x11wayland; flip io.elementary.files.preferences show-local-thumbnails
  dbus-send --session --type=signal /KIconLoader org.kde.KIconLoader.iconChanged int32:0
  for s in $(dbus-send --session --print-reply --dest=org.freedesktop.DBus /org/freedesktop/DBus org.freedesktop.DBus.ListNames | grep -o 'org[.]kde[.]dolphin-[0-9]*'); do
    for n in 1 2 3 4 5 6 7 8 9; do dbus-send --session --print-reply --dest=$s /dolphin/Dolphin_$n org.kde.KMainWindow.activateAction string:view_redisplay; done
  done
}
unescaped(){ sed 's/\\\\\\([0-7][0-7][0-7]\\)/\\\\0\\1/g' | while IFS= read -r m; do printf '%b\\n' "$m"; done; }
places(){
  c=${XDG_CONFIG_HOME:-$HOME/.config}
  printf '%s\\n' "$HOME" "$HOME/Desktop"
  sed -n 's|^XDG_[A-Z]*_DIR="\\(.*\\)"$|\\1|p' "$c/user-dirs.dirs" | sed "s|^\\$HOME|$HOME|"
  sed -n 's|.*Path("\\(.*\\)").*|\\1|p' "$c/cosmic/com.system76.CosmicFiles/v1/favorites"
  awk '{ for (i=7; $i != "-"; i++); print $(i+2), $5 }' /proc/self/mountinfo | while read v m; do r=/sys/class/block/${v##*/}; [ -e "$r/partition" ] && r=$r/..; [ "$(cat "$r/removable")" = 1 ] && printf '%s\\n' "$m"; done | unescaped
  sed -n 's|^file://\\([^ ]*\\).*|\\1|p' "$c/gtk-3.0/bookmarks" | LC_ALL=C awk 'function h(x){ return index("0123456789abcdef", tolower(x)) - 1 } { s=$0; o=""; while (match(s, /%[0-9A-Fa-f][0-9A-Fa-f]/)){ o=o substr(s, 1, RSTART-1) sprintf("%c", h(substr(s, RSTART+1, 1))*16 + h(substr(s, RSTART+2, 1))); s=substr(s, RSTART+3) } print o s }'
}
watched(){
  for fd in /proc/$1/fd/*; do [ "$(readlink "$fd")" = anon_inode:inotify ] && sed -n 's/^inotify.* ino:\\([0-9a-f]*\\) sdev:\\([0-9a-f]*\\) .*/\\2 \\1/p' "/proc/$1/fdinfo/${fd##*/}"; done | sort -u | awk '{ a[$1]=a[$1] " " $2 } END { for (d in a) print d a[d] }'
}
mounted(){ awk -v d="$(($1 >> 20)):$(($1 & 1048575))" '$3 == d { print $5 }' /proc/self/mountinfo | unescaped; }
single(){ awk '{ p=substr($0, length($1 " " $2 " ") + 1) } !($1 in d) { d[$1]=$2; f[$1]=p } d[$1] != $2 { bad[$1]=1 } END { for (k in f) if (!(k in bad)) print f[k] }'; }
folders(){
  k=$(places)
  watched $1 | while read d i; do
    set --; for n in $i; do case "$n" in [89a-f]???????????????) ;; *) set -- "$@" -o -inum $((0x$n));; esac; done; [ $# -gt 0 ] || continue; shift
    mounted 0x$d | while IFS= read -r m; do find "$m" -xdev \\( -name '.?*' -o -path "*$nl*" \\) -prune -o -type d -user "$me" \\( "$@" \\) -printf '%i %D %p\\n'; done | single
  done | while IFS= read -r f; do [ -d "$f" ] && ! printf '%s\\n' "$k" | grep -qxF "$f" && printf '%s\\n' "$f"; done
}
sample(){
  awk '{ print $14 + $15, "cpu" }' /proc/$1/stat
  for fd in /proc/$1/fd/*; do f=$(readlink "$fd"); [ "${fd##*/}" -gt 2 ] && [ -f "$f" ] && echo "$(($(stat -c %s "$f") + $(sed -n 's/^pos:[[:space:]]*//p' "/proc/$1/fdinfo/${fd##*/}"))) $f"; done
}
moved(){ printf '%s\\n' "$1" - "$2" | awk '$0 == "-" { n=1; next } { k=substr($0, length($1) + 2) } !n { v[k]=$1; next } (k in v) && $1 - v[k] > (k == "cpu" ? 12 : 0) { g=1 } END { exit !g }'; }
ended(){
  old=$(sample $1); quiet=0
  while [ $quiet -lt 3 ]; do sleep 0.5; new=$(sample $1); if moved "$old" "$new"; then quiet=0; else quiet=$((quiet+1)); fi; old=$new; done
  kill $1; i=0; while kill -0 $1 && [ $i -lt 50 ]; do sleep 0.1; i=$((i+1)); done
}
started(){
  n=$1; e=$2; a=$3; set --
  while IFS= read -r v; do case "$v" in [A-Za-z_]*=*) set -- "$@" "$v";; esac; done <<END
$e
END
  set -- "$@" "$n"
  while IFS= read -r v; do [ -n "$v" ] && set -- "$@" "$v"; done <<END
$a
END
  setsid env -i "$@" </dev/null 9<&- &
}
environ(){ tr '\\0' '\\n' < /proc/$1/environ; }
arguments(){ tr '\\0' '\\n' < /proc/$1/cmdline | sed -n '2,$p'; }
restarted(){
  for p in $(pgrep -u "$me" -x "$1"); do
    e=$(environ $p); a=$(arguments $p); ended $p; sleep 1
    pgrep -u "$me" -x "$1" || started "$1" "$e" "$a"
  done
}
tree(){
  case "$1" in
    thunar) case "$(xfconf-query -c thunar -p /last-side-pane)" in ThunarTreePane|THUNAR_SIDEPANE_TYPE_TREE) return 0;; esac; return 1;;
    nemo) [ "$(gsettings get org.nemo.window-state start-with-sidebar)" = true ] && [ "$(gsettings get org.nemo.window-state side-pane-view)" = "'tree'" ];;
    pcmanfm-qt) for t in "${XDG_CONFIG_HOME:-$HOME/.config}"/pcmanfm-qt/*/settings.conf; do grep -qx SidePaneMode=dirtree "$t" && grep -qx SidePaneVisible=true "$t" && return 0; done; return 1;;
    *) return 1;;
  esac
}
reopened(){
  for p in $(pgrep -u "$me" -xi "$1"); do
    e=$(environ $p); a=$(arguments $p | grep -v -e '^/' -e '^file:'); f=$(folders $p); ended $p; tree "$1" && f=
    kill -0 $p && continue
    [ -n "$a" ] && { started "$1" "$e" "$a"; sleep 2; }
    [ -n "$f" ] && started "$1" "$e" "$f"
  done
}
forget(){
  k=${XDG_STATE_HOME:-$HOME/.local/state}/kickerstaterc
  for n in $1; do
    grep -qF "$n" "$k" || continue
    awk -v n="$n" -v g="[Application][$n]" '/^\\[/{skip=($0==g)} skip{next} /^InstalledApps=/{r=""; m=split(substr($0,15),a,","); for(i=1;i<=m;i++) if(a[i]!=n) r=r (r==""?"":",") a[i]; print "InstalledApps=" r; next} {print}' "$k" > "$k.new" && cat "$k.new" > "$k"; rm -f "$k.new"
  done
}
refresh(){
  nudge
  reopened thunar; reopened nemo; restarted nemo-desktop; for p in $(pgrep -u "$me" -x cosmic-files-ap); do ended $p; done; reopened cosmic-files
  if pgrep -u "$me" -x xfdesktop; then
    case "$(xfdesktop --version | head -n 1)" in
      *" 4.1"[0-8].*) restarted xfdesktop;;
      *) xfdesktop --reload;;
    esac
  fi
  if pgrep -u "$me" -x pcmanfm-qt; then reopened pcmanfm-qt; sleep 2; pkill -USR1 -u "$me" -x picom; fi
  if systemctl --user is-active plasma-plasmashell.service; then
    systemctl --user reset-failed plasma-plasmashell.service; systemctl --user stop plasma-plasmashell.service; forget "$1"; systemctl --user start plasma-plasmashell.service
  else forget "$1"; restarted plasmashell; fi
}
latest(){ [ "$(cat "$queue")" = "$ticket" ]; }
queue=$XDG_RUNTIME_DIR/fileassociations.refresh; ticket="$$ $(date +%s%N)"; echo "$ticket" > "$queue"
flock 9
if latest; then refresh "$1"; else forget "$1"; fi
flock -u 9
sleep 6; flock 9; latest && nudge; forget "$1"; flock -u 9
if [ -n "$1" ]; then sleep 30; forget "$1"; fi
""";
  static final List<Integer> sizes= List.of(16, 22, 24, 32, 48, 64, 128, 256);
  private static final String library= "fileassociations";
  private static final String libraryTypes= "application/x-fileassociations-";
  private static final String programKey= "X-FileAssociations-Program=";
  private static final String pictureKey= "X-FileAssociations-Picture-";
  private static final Pattern typeAttribute= Pattern.compile("<mime-type type=[\"']([^\"']*)[\"']");
  private static final Pattern iconAttribute= Pattern.compile("<icon name=\"([^\"]*)\"");
  private static final Pattern weightAttribute= Pattern.compile(" weight=\"([0-9]+)\"");
  private static final Pattern programLine= Pattern.compile(Pattern.quote(programKey)+"((?:[0-9a-f]{2})+)");
  private static final Pattern pictureLine= Pattern.compile(Pattern.quote(pictureKey)+"([^=]+)=((?:[0-9a-f]{2})+)");
  private static final Pattern familyFile= Pattern.compile(library+"_([a-z]+)(?:_[0-9a-f]{16}[.]desktop|[.]xml)");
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
  record Item(Objective objective, String type, String iconName, String line){
    String key(){ return Util.lower(type); }
  }
  record Choice(Path file, String section, String line){
    String key(){ return Util.lower(line.substring(0, Math.max(line.indexOf('='), 0)).strip()); }
    List<String> values(){ return split(line.substring(line.indexOf('=') + 1)).toList(); }
    boolean names(){ return section.equals("[Default Applications]") || section.equals("[Added Associations]"); }
    Optional<String> without(Set<String> names){
      if (values().stream().noneMatch(names::contains)){ return Optional.of(line); }
      var left= values().stream().filter(n -> !names.contains(n)).toList();
      return Optional.of(left).filter(l -> !l.isEmpty()).map(l -> line.substring(0, line.indexOf('=')).strip()+"="+Util.join(l, "", ";", ";"));
    }
  }
  record Plan(Map<Path,byte[]> write, List<Path> delete, List<Extension> blocked){}
  public List<Objective> associations(FamilyId f){
    var globs= globs();
    var items= declared(f);
    return items.stream().filter(i -> inEffect(f, i, items, globs)).map(Item::objective).toList();
  }
  private static boolean inEffect(FamilyId f, Item i, List<Item> items, List<Glob> globs){
    var o= i.objective();
    var entry= entryFile(f, o.program());
    var name= entry.getFileName().toString();
    var weight= weightOf(i.line());
    var wins= globs.stream().filter(g -> g.matches(o.extension())).allMatch(g -> g.weight() < weight);
    var built= Util.lines(data("mime/globs2")).contains(weight+":"+i.type()+":*."+o.extension().name());
    var inIndex= indexed(i.type()).contains(name);
    var chosen= choices().stream().allMatch(c -> keeps(c, i.key(), name));
    return wins && built && inIndex && chosen && written(f, o.program(), items);
  }
  private static boolean written(FamilyId f, Path program, List<Item> items){
    return Arrays.equals(Util.content(entryFile(f, program)), Util.utf8(entry(f, program, items))) && Arrays.equals(Util.content(launcher(f, program)), launcherText(program));
  }
  private static boolean keeps(Choice c, String type, String entry){ return !c.key().equals(type) || c.names() && c.values().equals(List.of(entry)); }
  public byte[] icon(FamilyId f, Objective o){
    var iconName= declared(f).stream().filter(i -> i.objective().equals(o)).findFirst().orElseThrow().iconName();
    return joined(sizes.stream().map(s -> Util.content(iconFile(s, iconName))).toList());
  }
  public Optional<byte[]> madeIcon(Path picture, FileAssociations fa){ return pngs(picture, fa).map(LinuxAssociations::joined); }
  private static byte[] joined(List<byte[]> parts){
    var out= new ByteArrayOutputStream();
    parts.forEach(out::writeBytes);
    return out.toByteArray();
  }
  private static Optional<List<byte[]>> pngs(Path picture, FileAssociations fa){
    var res= sizes.stream().map(s -> Images.png(fa, picture, s)).toList();
    return Optional.of(res).filter(r -> r.stream().allMatch(Optional::isPresent)).map(r -> r.stream().map(Optional::orElseThrow).toList());
  }
  public Optional<Path> opener(Extension e){
    var type= allGlobs().stream().filter(g -> g.matches(e)).max(Comparator.comparingInt(Glob::weight)).map(Glob::type);
    return type.flatMap(LinuxAssociations::defaultEntry).flatMap(LinuxAssociations::program);
  }
  private static Optional<Path> defaultEntry(String type){
    var lines= choices().stream().filter(c -> c.key().equals(type)).toList();
    var removed= lines.stream().filter(c -> c.section().equals("[Removed Associations]")).flatMap(c -> c.values().stream()).toList();
    var named= Stream.of("[Default Applications]", "[Added Associations]").flatMap(s -> lines.stream().filter(c -> c.section().equals(s))).flatMap(c -> c.values().stream());
    var found= openers(type).stream().map(p -> p.getFileName().toString()).filter(n -> !removed.contains(n));
    return Stream.concat(named, found).map(LinuxAssociations::entryNamed).flatMap(Optional::stream).findFirst();
  }
  private static List<Path> openers(String type){ return appDirs().stream().flatMap(d -> listed(d, ".desktop").stream()).filter(p -> opens(p).map(Util::lower).anyMatch(type::equals)).toList(); }
  private static Optional<Path> entryNamed(String name){ return appDirs().stream().map(d -> d.resolve(name)).filter(Files::isRegularFile).findFirst(); }
  private static Optional<Path> program(Path entry){ return marked(entry) ? programOf(Util.lines(entry)) : runs(entry); }
  private static Optional<Path> programOf(List<String> text){ return text.stream().map(programLine::matcher).filter(Matcher::matches).findFirst().flatMap(m -> Util.unhex(m.group(1))); }
  public Obstacles obstacles(FamilyId f, List<Objective> objectives, FileAssociations fa){ return obstacles(commitPlan(f, objectives, fa)); }
  private static Obstacles obstacles(Plan plan){
    var fixed= Stream.of(data("mime"), data("mime/application"), data("applications/mimeinfo.cache"), madeFile());
    var changed= Stream.concat(plan.write().keySet().stream(), plan.delete().stream()).flatMap(p -> Stream.of(p, p.getParent()));
    var notWritable= Stream.concat(fixed, changed).filter(p -> !Util.changeable(p));
    var undecodable= Stream.concat(choiceFiles().stream(), Stream.of(data("applications/mimeinfo.cache"))).filter(p -> !decodable(p));
    return new Obstacles(Stream.concat(notWritable, undecodable).distinct().toList(), plan.blocked());
  }
  public Obstacles commit(FamilyId f, List<Objective> objectives, FileAssociations fa){ return changed(commitPlan(f, objectives, fa)); }
  public Obstacles release(FamilyId f, Predicate<Extension> gone, Set<Path> programs){ return changed(releasePlan(f, gone, programs)); }
  private static Obstacles changed(Plan plan){
    var res= obstacles(plan);
    if (!res.none()){ return res; }
    applied(plan);
    refreshed(plan);
    return res;
  }
  private static Plan commitPlan(FamilyId f, List<Objective> objectives, FileAssociations fa){
    var current= declared(f);
    var globs= globs();
    var exts= objectives.stream().map(Objective::extension).toList();
    var icons= new LinkedHashMap<Path,byte[]>();
    var next= new ArrayList<>(current.stream().filter(i -> !exts.contains(i.objective().extension())).toList());
    for (var o : objectives){
      var pngs= pngs(o.picture(), fa).orElseThrow();
      var iconName= library+"_"+f.name()+"_"+o.extension().name()+"_"+Util.hash(pngs.getLast());
      var earlier= current.stream().filter(i -> i.objective().extension().equals(o.extension()) && !i.iconName().equals(iconName)).map(Item::iconName);
      Stream.concat(Stream.of(iconName), earlier).forEach(n -> sizes.forEach(s -> icons.put(iconFile(s, n), pngs.get(sizes.indexOf(s)))));
      next.add(new Item(o, typeOf(f, o.extension()), iconName, mimeType(f, o.extension(), iconName, globs)));
    }
    var families= losing(i -> exts.contains(i.objective().extension()) && !objectives.contains(i.objective()));
    families.put(f, next);
    var leaving= departing(families);
    var entries= objectives.stream().collect(Collectors.toMap(o -> typeOf(f, o.extension()), o -> entryFile(f, o.program()).getFileName().toString()));
    var edits= rewritten(c -> chosenLine(c, leaving, entries));
    var foreign= Files.exists(packageFile(f)) && !ownPackage(f, packageFile(f));
    var blocked= exts.stream().filter(e -> foreign || globs.stream().anyMatch(g -> g.weight() >= 100 && g.matches(e))).toList();
    return plan(families, icons, edits, blocked);
  }
  private static Optional<String> chosenLine(Choice c, Set<String> leaving, Map<String,String> entries){
    var stays= !leaving.contains(c.key()) && (!entries.containsKey(c.key()) || keeps(c, c.key(), entries.get(c.key())));
    return Optional.of(c.line()).filter(_ -> stays);
  }
  private static Plan releasePlan(FamilyId f, Predicate<Extension> gone, Set<Path> programs){
    var current= declared(f);
    var globs= globs();
    var families= losing(i -> gone.test(i.objective().extension()) && programs.contains(i.objective().program()));
    families.put(f, current.stream().filter(i -> !gone.test(i.objective().extension())).toList());
    var leaving= departing(families);
    var runners= runners(f, families.keySet(), programs);
    var handMade= appDirs().stream().flatMap(d -> listed(d, ".desktop").stream()).filter(p -> !marked(p) && runs(p).filter(programs::contains).isPresent()).toList();
    handMade.forEach(p -> runners.putIfAbsent(p.getFileName().toString(), runs(p).orElseThrow()));
    var editable= handMade.stream().filter(p -> p.getParent().equals(data("applications"))).toList();
    var chosen= choices().stream().filter(c -> c.values().stream().anyMatch(runners::containsKey)).map(Choice::key);
    var typed= Stream.concat(chosen, editable.stream().flatMap(LinuxAssociations::opens).map(Util::lower)).flatMap(t -> extensionsOf(t, globs).stream());
    var exts= Stream.concat(current.stream().map(i -> i.objective().extension()), typed).filter(gone).distinct().sorted().toList();
    var systemTypes= globs.stream().filter(g -> exts.stream().anyMatch(g::matches)).map(Glob::type).collect(Collectors.toUnmodifiableSet());
    Predicate<String> leaves= t -> leaving.contains(Util.lower(t)) || systemTypes.contains(Util.lower(t));
    var edits= new LinkedHashMap<Path,byte[]>();
    for (var p : editable){ retyped(p, leaves).ifPresent(b -> edits.put(p, b)); }
    var dropped= new HashSet<>(editable.stream().flatMap(LinuxAssociations::opens).filter(leaves).map(Util::lower).toList());
    var entriesLeft= entryNames(families);
    var deleted= runners.keySet().stream().filter(n -> n.startsWith(library+"_") && !entriesLeft.contains(n)).collect(Collectors.toUnmodifiableSet());
    Function<Choice,Optional<String>> unchosen= c -> unchosen(c, leaving, systemTypes, runners.keySet(), deleted);
    choices().stream().filter(c -> systemTypes.contains(c.key()) && !unchosen.apply(c).equals(Optional.of(c.line()))).forEach(c -> dropped.add(c.key()));
    edits.putAll(rewritten(unchosen));
    Predicate<String> stuck= t -> stuck(t, dropped, globs, gone) || picked(t, programs, unchosen, editable);
    var blocked= exts.stream().filter(e -> globs.stream().filter(g -> g.matches(e)).map(Glob::type).anyMatch(stuck)).toList();
    return plan(families, Map.of(), edits, blocked);
  }
  private static LinkedHashMap<String,Path> runners(FamilyId f, Set<FamilyId> families, Set<Path> programs){
    var res= new LinkedHashMap<String,Path>();
    for (var g : families){
      declared(g).stream().map(i -> i.objective().program()).filter(p -> g.equals(f) || programs.contains(p)).forEach(p -> res.put(entryFile(g, p).getFileName().toString(), p));
    }
    return res;
  }
  private static Optional<byte[]> retyped(Path entry, Predicate<String> leaves){
    var types= opens(entry).toList();
    var left= types.stream().filter(leaves.negate()).toList();
    if (left.size() == types.size()){ return Optional.empty(); }
    var line= "MimeType="+Util.join(left.stream().map(t -> t+";"), "", "", "");
    return Optional.of(Util.utf8(Util.join(Util.lines(entry).stream().map(x -> x.startsWith("MimeType=") ? line : x), "", "\n", "\n")));
  }
  private static boolean covered(String type, List<Glob> globs, Predicate<Extension> gone){
    return globs.stream().filter(g -> g.type().equals(type)).map(Glob::extension).flatMap(Optional::stream).allMatch(gone);
  }
  private static Set<String> entryNames(Map<FamilyId,List<Item>> families){
    return families.entrySet().stream().flatMap(e -> e.getValue().stream().map(i -> entryFile(e.getKey(), i.objective().program()).getFileName().toString())).collect(Collectors.toUnmodifiableSet());
  }
  private static Optional<String> unchosen(Choice c, Set<String> leaving, Set<String> systemTypes, Set<String> runners, Set<String> deleted){
    if (leaving.contains(c.key())){ return Optional.empty(); }
    return c.without(systemTypes.contains(c.key()) ? runners : deleted);
  }
  private static boolean stuck(String type, Set<String> dropped, List<Glob> globs, Predicate<Extension> gone){ return dropped.contains(type) && !covered(type, globs, gone); }
  private static boolean picked(String type, Set<Path> programs, Function<Choice,Optional<String>> unchosen, List<Path> editable){
    var chosen= choices().stream().filter(c -> c.key().equals(type) && c.names()).map(unchosen).anyMatch(Optional::isPresent);
    var pick= openers(type).stream().filter(p -> !editable.contains(p)).findFirst();
    return !chosen && pick.flatMap(LinuxAssociations::runs).filter(programs::contains).isPresent();
  }
  private static LinkedHashMap<FamilyId,List<Item>> losing(Predicate<Item> leaves){
    var res= new LinkedHashMap<FamilyId,List<Item>>();
    for (var g : families()){
      var items= declared(g);
      var next= items.stream().filter(leaves.negate()).toList();
      if (next.size() != items.size()){ res.put(g, next); }
    }
    return res;
  }
  private static Set<String> departing(Map<FamilyId,List<Item>> families){
    var remaining= families.values().stream().flatMap(List::stream).map(Item::key).collect(Collectors.toUnmodifiableSet());
    return families.keySet().stream().flatMap(g -> declared(g).stream()).map(Item::key).filter(t -> !remaining.contains(t)).collect(Collectors.toUnmodifiableSet());
  }
  private static List<FamilyId> families(){
    var names= Stream.of(data("mime/packages"), data("applications")).flatMap(d -> Util.entries(d).stream()).map(p -> familyFile.matcher(p.getFileName().toString()));
    return names.filter(Matcher::matches).map(m -> m.group(1)).flatMap(n -> FamilyId.read(n).stream()).toList();
  }
  private static Plan plan(Map<FamilyId,List<Item>> families, Map<Path,byte[]> icons, Map<Path,byte[]> edits, List<Extension> blocked){
    var wanted= new LinkedHashMap<Path,byte[]>(icons);
    families.forEach((g, items) -> wanted.putAll(files(g, items)));
    var keep= families.values().stream().flatMap(List::stream).flatMap(i -> sizes.stream().map(s -> iconFile(s, i.iconName()))).collect(Collectors.toUnmodifiableSet());
    var write= new LinkedHashMap<Path,byte[]>(edits);
    wanted.entrySet().stream().filter(e -> !Arrays.equals(Util.content(e.getKey()), e.getValue())).forEach(e -> write.put(e.getKey(), e.getValue()));
    var delete= families.keySet().stream().flatMap(g -> filesOf(g).stream()).filter(p -> !wanted.containsKey(p) && !keep.contains(p)).toList();
    return new Plan(write, delete, blocked);
  }
  private static Map<Path,byte[]> files(FamilyId f, List<Item> items){
    var next= items.stream().sorted(Comparator.comparing(i -> i.objective().extension())).toList();
    var res= new LinkedHashMap<Path,byte[]>();
    if (!next.isEmpty()){ res.put(packageFile(f), Util.utf8(packageText(next))); }
    for (var p : next.stream().map(i -> i.objective().program()).toList()){
      res.put(entryFile(f, p), Util.utf8(entry(f, p, next)));
      res.put(launcher(f, p), launcherText(p));
    }
    return res;
  }
  private static void applied(Plan plan){
    plan.delete().forEach(p -> Util.ofV(() -> Files.delete(p)));
    var packaged= Stream.concat(plan.write().keySet().stream(), Util.entries(data("mime/packages")).stream()).anyMatch(LinuxAssociations::isPackage);
    plan.write().keySet().forEach(p -> folder(p.getParent()));
    if (packaged && !Files.exists(data("mime/mime.cache"))){
      recorded("database");
      run.accept(List.of("update-mime-database", data("mime").toString()));
    }
    if (packaged && !Files.isDirectory(data("mime/application"))){ recorded("mime/application"); }
    plan.write().forEach(Util::write);
    plan.write().keySet().stream().filter(p -> p.getParent().equals(own())).forEach(p -> Util.ofV(() -> Files.setPosixFilePermissions(p, PosixFilePermissions.fromString("rwx------"))));
    var touched= Stream.concat(plan.write().keySet().stream(), plan.delete().stream()).filter(p -> p.getParent().equals(data("applications"))).map(p -> p.getFileName().toString()).toList();
    run.accept(List.of("update-mime-database", data("mime").toString()));
    reindexed(touched);
    tidy();
    kde().ifPresent(k -> run.accept(List.of(k)));
  }
  private static boolean isPackage(Path p){ return p.getParent().equals(data("mime/packages")) && familyFile.matcher(p.getFileName().toString()).matches(); }
  private static Optional<String> kde(){ return Optional.ofNullable(env.apply("KDE_SESSION_VERSION")).map(v -> "kbuildsycoca"+v); }
  private static void refreshed(Plan plan){
    var deleted= plan.delete().stream().filter(p -> p.getParent().equals(data("applications"))).map(p -> p.getFileName().toString()).toList();
    var theme= data("icons/hicolor");
    if (Files.isDirectory(theme)){ Util.ofV(() -> Files.setLastModifiedTime(theme, FileTime.fromMillis(Math.max(System.currentTimeMillis(), Files.getLastModifiedTime(theme).toMillis() + 1000)))); }
    start.accept(List.of("sh", "-c", nudges, "sh", String.join(" ", deleted)));
  }
  private static Map<Path,byte[]> rewritten(Function<Choice,Optional<String>> rewrite){
    var res= new LinkedHashMap<Path,byte[]>();
    var all= choices();
    for (var file : choiceFiles()){
      var before= all.stream().filter(c -> c.file().equals(file)).toList();
      var after= before.stream().map(rewrite).flatMap(Optional::stream).toList();
      if (!after.equals(before.stream().map(Choice::line).toList())){ res.put(file, Util.utf8(Util.join(after, "", "\n", "\n"))); }
    }
    return res;
  }
  private static Optional<Path> runs(Path entry){
    var exec= Util.lines(entry).stream().filter(l -> l.startsWith("Exec=")).findFirst().map(l -> l.substring("Exec=".length()).replace("\\\\", "\\"));
    return exec.map(LinuxAssociations::command).map(c -> Path.of(c.replace("%%", "%")));
  }
  private static String command(String exec){
    var m= quoted.matcher(exec);
    return m.matches() ? m.group(1).replaceAll("\\\\(.)", "$1") : exec.split(" ")[0];
  }
  private static List<Extension> extensionsOf(String type, List<Glob> globs){ return globs.stream().filter(g -> g.type().equals(type)).flatMap(g -> g.extension().stream()).toList(); }
  private static String packageText(List<Item> items){
    return """
<?xml version="1.0" encoding="UTF-8"?>
<mime-info xmlns="http://www.freedesktop.org/standards/shared-mime-info">
%s</mime-info>
""".formatted(Util.join(items.stream().map(i -> i.line()+"\n"), "", "", ""));
  }
  private static List<Item> declared(FamilyId f){
    var types= declaredTypes(f);
    var res= new LinkedHashMap<Extension,Item>();
    for (var file : entryFiles(f)){
      var text= Util.lines(file);
      var program= programOf(text);
      for (var m : program.isEmpty() ? List.<Matcher>of() : text.stream().map(pictureLine::matcher).filter(Matcher::matches).toList()){
        var e= Extension.read(m.group(1)).filter(types::containsKey);
        var picture= Util.unhex(m.group(2));
        if (e.isPresent() && picture.isPresent()){ res.put(e.get(), item(new Objective(e.get(), program.get(), picture.get()), types.get(e.get()))); }
      }
    }
    return List.copyOf(res.values());
  }
  private static Item item(Objective o, String line){ return new Item(o, typeAttribute.matcher(line).results().findFirst().orElseThrow().group(1), iconAttribute.matcher(line).results().map(r -> r.group(1)).findFirst().orElse(""), line); }
  private static Map<Extension,String> declaredTypes(FamilyId f){
    var res= new LinkedHashMap<Extension,String>();
    for (var l : ownPackage(f, packageFile(f)) ? Util.lines(packageFile(f)) : List.<String>of()){
      declaredExtension(f, l).ifPresent(e -> res.put(e, l));
    }
    return res;
  }
  private static Optional<Extension> declaredExtension(FamilyId f, String line){
    return typeAttribute.matcher(line).results().map(r -> Util.lower(r.group(1))).filter(t -> t.startsWith(typesOf(f))).flatMap(t -> Extension.read(t.substring(typesOf(f).length())).stream()).findFirst();
  }
  private static int weightOf(String line){ return weightAttribute.matcher(line).results().map(r -> Integer.parseInt(r.group(1))).findFirst().orElse(0); }
  private static boolean ownPackage(FamilyId f, Path pack){
    var types= typeAttribute.matcher(Util.join(Util.lines(pack), "", "\n", "")).results().map(r -> Util.lower(r.group(1))).toList();
    return !types.isEmpty() && types.stream().allMatch(t -> t.startsWith(typesOf(f)));
  }
  private static boolean marked(Path entry){ return new String(Util.content(entry), StandardCharsets.ISO_8859_1).lines().anyMatch(l -> l.startsWith(programKey)); }
  private static List<Path> entryFiles(FamilyId f){
    return listed(data("applications"), ".desktop").stream().filter(p -> p.getFileName().toString().matches(library+"_"+f.name()+"_[0-9a-f]{16}[.]desktop") && marked(p)).toList();
  }
  private static List<Path> filesOf(FamilyId f){
    var start= library+"_"+f.name()+"_";
    var icons= sizes.stream().flatMap(s -> listed(iconFile(s, "x").getParent(), ".png").stream()).filter(p -> p.getFileName().toString().startsWith(start));
    var launchers= listed(own(), "").stream().filter(p -> p.getFileName().toString().startsWith(start));
    return Stream.of(Stream.of(packageFile(f)).filter(Files::exists), entryFiles(f).stream(), icons, launchers).flatMap(s -> s).toList();
  }
  private static List<Glob> allGlobs(){
    var res= new ArrayList<Glob>();
    var cleared= new HashSet<String>();
    for (var dir : mimeDirs()){
      var here= fields(dir.resolve("globs2")).filter(g -> g.size() > 2 && !cleared.contains(g.get(1))).toList();
      here.forEach(g -> res.add(Glob.of(Integer.parseInt(g.get(0)), g.get(1), g.get(2))));
      here.stream().filter(g -> g.get(2).equals("__NOGLOBS__")).forEach(g -> cleared.add(g.get(1)));
    }
    return List.copyOf(res);
  }
  private static List<Glob> globs(){ return allGlobs().stream().filter(g -> !g.type().startsWith(libraryTypes)).toList(); }
  private static Stream<List<String>> fields(Path file){
    return Util.lines(file).stream().filter(l -> !l.isBlank() && !l.startsWith("#")).map(l -> List.of(l.strip().split(":")));
  }
  private static Stream<String> opens(Path entry){
    return Util.lines(entry).stream().filter(l -> l.startsWith("MimeType=")).findFirst().stream().flatMap(l -> split(l.substring("MimeType=".length())));
  }
  private static Path madeFile(){ return own().resolve("made.txt"); }
  private static void recorded(String what){
    folder(own());
    var all= Util.lines(madeFile());
    if (!all.contains(what)){ Util.write(madeFile(), Util.join(Util.push(all, what), "", "\n", "\n")); }
  }
  private static void folder(Path dir){
    if (Files.isDirectory(dir)){ return; }
    if (dir.equals(dataHome())){ Util.ofV(() -> Files.createDirectories(dir)); return; }
    folder(dir.getParent());
    Util.ofV(() -> Files.createDirectory(dir));
    recorded(dataHome().relativize(dir).toString());
  }
  private static void tidy(){
    if (listed(data("applications"), ".desktop").stream().anyMatch(LinuxAssociations::marked)){ return; }
    var mime= data("mime");
    var made= Util.lines(madeFile());
    if (made.contains("database") && Util.entries(mime.resolve("packages")).isEmpty()){ generated.forEach(n -> Util.ofV(() -> Files.deleteIfExists(mime.resolve(n)))); }
    Util.ofV(() -> Files.deleteIfExists(madeFile()));
    made.reversed().forEach(d -> emptied(dataHome().resolve(d)));
  }
  private static void emptied(Path dir){
    if (Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS) && Util.entries(dir).isEmpty()){ Util.ofV(() -> Files.delete(dir)); }
  }
  private static Path data(String folder){ return dataHome().resolve(folder); }
  private static Path own(){ return data(library); }
  private static Path packageFile(FamilyId f){ return data("mime/packages").resolve(library+"_"+f.name()+".xml"); }
  private static Path entryFile(FamilyId f, Path program){ return data("applications").resolve(library+"_"+f.name()+"_"+Util.hash(Util.bytes(program))+".desktop"); }
  private static Path launcher(FamilyId f, Path program){ return own().resolve(library+"_"+f.name()+"_"+Util.hash(Util.bytes(program))); }
  private static byte[] launcherText(Path program){ return Util.launcher(program, "\"$@\""); }
  private static Path iconFile(int size, String iconName){ return data("icons/hicolor/"+size+"x"+size+"/mimetypes").resolve(iconName+".png"); }
  private static String typesOf(FamilyId f){ return libraryTypes+f.name()+"-"; }
  private static String typeOf(FamilyId f, Extension e){ return typesOf(f)+e.name(); }
  private static String mimeType(FamilyId f, Extension e, String iconName, List<Glob> globs){
    var matching= globs.stream().filter(g -> g.matches(e)).toList();
    var weight= 1 + matching.stream().mapToInt(Glob::weight).max().orElse(49);
    var subclass= Util.join(matching.stream().map(Glob::type).distinct().map(t -> "<sub-class-of type=\"%s\"/>".formatted(t)), "", "", "");
    return "  <mime-type type=\"%s\"><glob pattern=\"*.%s\" weight=\"%s\"/>%s<icon name=\"%s\"/><generic-icon name=\"%s\"/></mime-type>"
      .formatted(typeOf(f, e), e.name(), weight, subclass, iconName, iconName);
  }
  private static String entry(FamilyId f, Path program, List<Item> items){
    var mine= items.stream().filter(i -> i.objective().program().equals(program)).toList();
    return """
[Desktop Entry]
Type=Application
Name=%s
NoDisplay=true
Exec=%s %%f
Terminal=false
MimeType=%s
%s%s
%s""".formatted(f.name(), execArg(launcher(f, program).toString()), Util.join(mine.stream().map(i -> i.type()+";"), "", "", ""), programKey, Util.hex(program),
      Util.join(mine.stream().map(i -> pictureKey+i.objective().extension().name()+"="+Util.hex(i.objective().picture())+"\n"), "", "", ""));
  }
  private static String execArg(String s){
    return ("\""+s.replaceAll("[\"`$\\\\]", "\\\\$0")+"\"").replace("%", "%%").replace("\\", "\\\\");
  }
  private static List<Path> mimeDirs(){ return dataRoots().stream().map(d -> d.resolve("mime")).toList(); }
  private static List<Path> dataRoots(){ return Util.<Path>push(List.of(dataHome()), dataDirs()); }
  private static Stream<String> split(String types){ return Stream.of(types.split(";")).map(String::strip).filter(s -> !s.isEmpty()); }
  private static List<Path> listed(Path dir, String suffix){ return Util.entries(dir).stream().filter(p -> p.getFileName().toString().endsWith(suffix) && Files.isRegularFile(p)).toList(); }
  private static boolean decodable(Path file){
    try{ StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(Util.content(file))); return true; }
    catch (CharacterCodingException _){ return false; }
  }
  private static Path dataHome(){ return dir("XDG_DATA_HOME", userHome().resolve(".local").resolve("share")); }
  private static Path configHome(){ return dir("XDG_CONFIG_HOME", userHome().resolve(".config")); }
  private static Path userHome(){ return Path.of(System.getProperty("user.home")); }
  private static List<Path> dataDirs(){ return dirs("XDG_DATA_DIRS", List.of(Path.of("/usr/local/share"), Path.of("/usr/share"))); }
  private static List<Path> configDirs(){ return dirs("XDG_CONFIG_DIRS", List.of(Path.of("/etc/xdg"))); }
  private static List<Path> appDirs(){ return dataRoots().stream().map(d -> d.resolve("applications")).toList(); }
  private static List<String> listNames(){
    var desktops= Stream.of(Objects.requireNonNullElse(env.apply("XDG_CURRENT_DESKTOP"), "").split(":"));
    return Util.push(desktops.map(de -> Util.lower(de)+"-mimeapps.list").toList(), "mimeapps.list");
  }
  private static List<Path> choiceFiles(){
    return Stream.of(List.of(configHome()), configDirs(), appDirs()).flatMap(List::stream).flatMap(root -> listNames().stream().map(root::resolve)).distinct().toList();
  }
  private static List<Choice> choices(){
    var res= new ArrayList<Choice>();
    for (var file : choiceFiles()){
      var section= "";
      for (var l : Util.lines(file)){
        if (l.strip().startsWith("[")){ section = l.strip(); }
        res.add(new Choice(file, section, l));
      }
    }
    return List.copyOf(res);
  }
  private static Path dir(String name, Path fallback){
    var v= env.apply(name);
    if (v == null){ return fallback; }
    var res= Path.of(v);
    return res.isAbsolute() ? res.normalize() : fallback;
  }
  private static List<Path> dirs(String name, List<Path> fallback){
    var v= env.apply(name);
    if (v == null || v.isBlank()){ return fallback; }
    return Stream.of(v.split(":")).map(Path::of).filter(Path::isAbsolute).map(Path::normalize).toList();
  }
  private static List<String> indexed(String type){
    return Util.lines(data("applications/mimeinfo.cache")).stream().filter(l -> l.startsWith(type+"=")).flatMap(l -> split(l.substring(type.length() + 1))).toList();
  }
  private static void reindexed(List<String> touched){
    var dir= data("applications");
    var all= listed(dir, ".desktop");
    var redone= all.stream().filter(f -> marked(f) || touched.contains(f.getFileName().toString())).toList();
    var names= Stream.concat(redone.stream().map(f -> f.getFileName().toString()), touched.stream()).collect(Collectors.toUnmodifiableSet());
    var cache= dir.resolve("mimeinfo.cache");
    var ownIndex= Util.lines(madeFile()).contains("index") || !Files.exists(cache);
    if (ownIndex && all.stream().noneMatch(LinuxAssociations::marked)){ Util.ofV(() -> Files.deleteIfExists(cache)); return; }
    var byType= new TreeMap<String,ArrayList<String>>();
    for (var l : ownIndex ? List.<String>of() : Util.lines(cache)){
      var eq= l.indexOf('=');
      var left= eq < 0 ? List.<String>of() : split(l.substring(eq + 1)).filter(n -> !names.contains(n)).toList();
      if (!left.isEmpty()){ byType.put(l.substring(0, eq), new ArrayList<>(left)); }
    }
    (ownIndex ? all : redone).forEach(f -> opens(f).distinct().forEach(t -> byType.computeIfAbsent(t, _ -> new ArrayList<>()).add(f.getFileName().toString())));
    if (!Files.exists(cache)){ recorded("index"); }
    Util.write(cache, byType.entrySet().stream().map(e -> e.getKey()+"="+String.join(";", e.getValue())+";\n").collect(Collectors.joining("", "[MIME Cache]\n", "")));
  }
}
