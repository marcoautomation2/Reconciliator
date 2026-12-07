# FileAssociations: user guide

FileAssociations is a small Java library.
A program calls it to tell the desk of the person two things:
which files the program opens, and which icon those files show.
A second call takes all of that away again, as if the program had never been on the machine.

In this guide the 'desk' is the graphical system the person works in: Windows, macOS, or one of the Linux desktops.
An 'extension' is the end of a file name with its dot, in lower case, for example `.csv`.

The library needs Java 22 or newer and the module `java.desktop`. It has no other dependency.
On Windows and macOS the library calls the system directly; start the program with the Java option `--enable-native-access=fileassociations`, or Java prints a warning.

## What a person sees

After a program has called `reconcile` for the extension `.csv`:

- every file whose name ends in `.csv` shows the icon the program gave, on the desktop and in the file manager;
- a double click on such a file starts the program with that file;
- the program is listed, with its name and its icon, where the desk lists the programs that can open a file.

After the program has called `eradicateAll`, the files show the icon they had before, and a double click starts the program that opened them before.

Calling `reconcile` again with the same arguments changes nothing and starts nothing.
A program can call it at every start.

## Adding the library to a program

The library is the one file `fileassociations.jar`, a Java module named `reconciliator`.

```java
module csv_example{
  requires fileassociations;
  requires com.github.weisj.jsvg;
  requires java.desktop;
}
```

The second line is only for the example program of this repository, which reads its icons from SVG files; see "Icons" below.

## Registering: `FileAssociations.reconcile`

This is the whole registration of the example program `csv_example`, a small editor of CSV files:

```java
static void register(){
  var launcher= Path.of(System.getProperty("jpackage.app-path"));
  var icons= temporary();
  try{
    FileAssociations.reconcile(identity, "CSV Example", identity::equals, launcher, icons.resolve("spreadsheet.svg"),
      Map.of(".csv", icons.resolve("database.svg")), List.of(".csv"), Main::svg, _ -> {},
      found -> new Refused("More than one registration of CSV Example was found:\n"+found),
      held -> new Refused("Another program opens these files:\n"+held),
      locked -> new Refused("The desk does not let CSV Example open these files:\n"+locked),
      places -> new Refused("CSV Example can not write here:\n"+places),
      step -> new Refused("The registration of CSV Example stopped half way:\n"+step));
  }
  finally{ deleted(icons); }
}
```

The arguments, in order:

1. `identity`: the name under which the desk knows this registration. A letter followed by letters, digits and `_`. The example uses `"csv_example"`. The library treats everything registered under this name, and under that name followed by `-` and hexadecimal digits, as its own: choose a name no other program uses.
2. `name`: the name of the program as a person reads it, here `"CSV Example"`.
3. `belongsToFamily`: a test on identities. It holds for `identity`, and for every identity that an earlier version of the same program used. The library removes what those earlier versions registered. A program that never changes its identity passes `identity::equals`.
4. `command`: the file the desk starts. It must be a real program file, not a script line with arguments. The example passes its own launcher.
5. `programIcon`: the icon of the program, an SVG or a PNG file. It is the icon the desk shows where it lists the programs that open a file. Where the desk shows the program file itself, it shows the icon stored inside that file.
6. `icons`: for each extension, the icon of its files, an SVG or a PNG file. The extensions of this map are exactly the extensions the program has after the call: an extension of an earlier call that is missing here is given back.
7. `taken`: the extensions of the map that the program takes even when another program opens them now. An extension that another program opens and that is not in this list makes the call stop with `notOurs`.
8. `svg`: how to read an SVG file; see "Icons".
9. `replaced`: called with the command of an earlier registration of the family when that command is another file than `command`. A program that keeps a background process of an older copy can stop that copy here. The example does nothing.
10. to 14. Five functions, one for each way the call can stop. Each receives a text or a table and returns the exception that `reconcile` then throws. The program decides what the exception is and what happens to it; the example shows the text in a dialog and goes on.

| Function | The call stops because | What the function receives |
|---|---|---|
| `ambiguous` | two or more identities of the family are registered, so the library can not tell which one to continue | the identities, one for each line |
| `notOurs` | another program opens an extension of the map, and the extension is not in `taken` | for each such extension, the name of that program |
| `notTaken` | the desk does not allow a change for an extension in `taken` | for each such extension, what blocks the change |
| `notWritable` | a place the library must write is read only | the places, one for each line |
| `halfDone` | a step failed after the first change was made | the step and what the desk answered |

After `ambiguous`, `notOurs` and `notTaken` nothing has changed.
After `notWritable` nothing has changed, except on Windows, where the person's own choice of program for an extension in `taken` may already be gone.
After `halfDone` a later call of `reconcile` or of `eradicateAll` finishes or removes what is there.

Two programs can call the library at the same moment: the calls run one after the other.

## Icons

An icon is a square image, as an SVG file or as a PNG file.
The library turns it into what each desk needs; the program does not prepare other formats.

Java can not read SVG by itself, and SVG readers are large, so the library does not bring one.
The program gives the library a function that draws an SVG file as a square image of a given size in pixels.
The example uses the small library JSVG:

```java
static BufferedImage rendered(URL svg, int size){
  var document= new SVGLoader().load(svg);
  var image= new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
  var g= image.createGraphics();
  g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
  g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
  document.render((Component)null, g, new ViewBox(0, 0, size, size));
  g.dispose();
  return image;
}
```

```java
static BufferedImage svg(Path file, int size){
  try{ return rendered(file.toUri().toURL(), size); }
  catch (IOException e){ throw new UncheckedIOException(e); }
}
```

A program whose icons are all PNG files passes `(file, size) -> null`.

The same conversions are public, for a program that needs them elsewhere:

```java
byte[] png= Images.png(Path.of("icon.svg"), Main::svg);
byte[] ico= Images.ico(Path.of("icon.png"), Main::svg);
```

`Images.png` gives a PNG image of 256 by 256 pixels.
`Images.ico` gives a Windows icon with the sizes 16, 20, 24, 32, 40, 48, 64 and 256.

## Being started with a file

On Windows and on Linux the desk starts `command` with the path of the file as its one argument.

On macOS the desk starts `command` with the one argument `FileAssociations.openedByDesk`, and hands over the files a moment later.
The example covers the three desks in its `main`:

```java
public static void main(String[] args){
  try{ register(); }
  catch (Refused e){ JOptionPane.showMessageDialog(null, e.getMessage(), "CSV Example", JOptionPane.WARNING_MESSAGE); }
  if (args.length == 1 && args[0].equals(FileAssociations.openedByDesk)){
    var arrived= new CountDownLatch(1);
    Desktop.getDesktop().setOpenFileHandler(e -> { e.getFiles().forEach(f -> EventQueue.invokeLater(() -> new Editor(Optional.of(f.toPath())))); arrived.countDown(); });
    try{ arrived.await(10, TimeUnit.SECONDS); }
    catch (InterruptedException e){ throw new AssertionError(e); }
    return;
  }
  var file= Optional.of(args).filter(a -> a.length == 1).map(a -> Path.of(a[0]).toAbsolutePath());
  EventQueue.invokeLater(() -> new Editor(file));
}
```

## Unregistering: `FileAssociations.eradicateAll`

The button "Unregister" of the example removes everything and ends the program:

```java
static void unregister(){
  FileAssociations.eradicateAll(identity::equals,
    places -> new Refused("CSV Example can not write here:\n"+places),
    step -> new Refused("The removal of CSV Example stopped half way:\n"+step));
}
```

The first argument is the same test on identities as in `reconcile`: every identity of the family goes.
The two functions are `notWritable` and `halfDone`, as above.

## Asking the desk

```java
Map<String,String> who= FileAssociations.holders(List.of(".csv", ".txt"));
List<String> mine= FileAssociations.declared("csv_example");
List<String> versions= FileAssociations.identities(name -> name.startsWith("csv_example"));
Optional<Path> program= FileAssociations.commandOf("csv_example");
```

- `holders` gives, for each extension that a program opens, the name of that program. For a program registered through this library the name is its identity.
- `declared` gives the extensions an identity has.
- `identities` gives the registered identities of a family.
- `commandOf` gives the command of an identity.

A program that wants to ask the person before it takes an extension calls `holders` first, and puts the extension into `taken` only after a yes.

## What the person notices while the desk learns a change

A change is a call of `reconcile` that registers, changes an icon, adds or drops an extension, or a call of `eradicateAll`.
A call that changes nothing shows nothing.

| Desk | What the person notices |
|---|---|
| Linux with GNOME (also Ubuntu), Cinnamon, MATE, Xfce, LXQt, Pantheon; the file managers Files, Nemo, Caja, Thunar, PCManFM-Qt on any other Linux desk | Only the icons change, on the desktop and in open folder windows. Nothing closes, moves or flickers. |
| Linux with KDE Plasma 5 or 6 | The panel and the icons on the wallpaper disappear for about one second and come back. Open windows stay. Dolphin shows the new icons in the tab in front, and in another tab when the person brings that tab to the front. |
| Linux with COSMIC | The icons on the wallpaper disappear for a moment and come back. The open folder windows of the file manager close and open again, each on the folder it was started with; a copy or a move that the file manager is doing at that moment stops. |
| Windows | The icons are drawn again. Not yet observed on a real machine. |
| macOS | The icons are drawn again. Not yet observed on a real machine. |

On Linux the new icons are on the screen within fifteen seconds of the call; on a slow machine that registers thousands of extensions, within a minute.

On Linux every file in the home folder of the person whose name ends with an extension of the change keeps its content and its modification time, but the time of its last change of properties moves to the moment of the call.
A backup program that looks at that time copies such files again.

Limits on Linux:

- A file in a hidden folder, or outside the home folder, that an open folder window shows while its program changes, keeps its old icon in that window until the person opens the folder again. This does not apply to KDE Plasma and COSMIC.
- A file manager that is not named in the table shows the new icons when it starts again.

## What the library leaves on the machine

The numbers below are upper bounds.
`E` is the number of extensions of the program.
`T` is the number of those extensions that another program opened before.
`C` is the number of places where the desk recorded a choice made by hand that names this program, or names a kind of file of this program; `C` is 0 when nobody made such a choice.
"Back in its earlier state" means the same content for the desk: the time of a file and the order of entries whose order has no meaning can differ.

| Desk | Files added | Existing files edited | Added files left after `eradicateAll` | Edited files not back in their earlier state after `eradicateAll` |
|---|---|---|---|---|
| Linux, every desk of the table above | at most 17 + 3 x E, in at most 11 new folders | at most 17 + C | 0 | 0 |
| Windows | at most 1 + E, in 1 new folder; at most 3 + 6 x E new entries in the settings of the desk | at most E entries in the settings of the desk | 0 | at most 2 x T entries in the settings of the desk |
| macOS | at most 7 + E, in at most 6 new folders | at most 2 | 0 | 0 |

Notes:

- While a call runs, one more file exists; it is gone when the call returns.
- On Linux most of the added files are index files that the desk keeps about kinds of files and programs. On a machine where the person already has such index files they are edited instead of added, and the count of added files is 4 + 3 x E. The library removes an index file at the end only when the library added it.
- On Linux the edited files are the index files above, 3 settings files of file managers in which one value is changed and changed back, the memory of the launcher menu of KDE Plasma, and the `C` places of choices by hand, which are edited only to remove this program.
- On macOS the edited files are the person's choices of programs, edited only when the program takes an extension, and the desk's list of registered programs.
- For each extension the library keeps the current icon and at most the one before it, so a program that calls `reconcile` over and over does not add files.
- Windows: when the program takes an extension for which the person had chosen a program by hand, that choice is removed, and `eradicateAll` can not put it back, because Windows does not let a program write such a choice. The program that opened the extension before the person chose it opens it again.
- The bounds come from the code. The Linux bounds are checked with the example program on 19 desks, where no measured number exceeded them and the last two columns were 0: Ubuntu 22.04 and 24.04, Fedora with GNOME, with KDE Plasma (the image-based Kinoite) and with COSMIC, Debian 12 and 13 with GNOME, KDE Plasma 5, Cinnamon, MATE and Xfce, Kubuntu, Xubuntu, Lubuntu, Linux Mint, openSUSE with KDE Plasma, elementary OS, Arch with Sway, Void with i3, and Omarchy with Hyprland. The Windows and macOS bounds are not checked on a machine yet.

What the desk itself does, outside the library, and what the table does not count:

- KDE Plasma: when the panel starts again, the desk rewrites the settings of the panel and counts one more start of the panel in its own usage statistics. The rewritten settings can list the items of the system tray in another way.
- Every desk: a window manager, a file indexer or a cache of icons can remember a program that had a window, the files in the folder of a program, or an icon it drew. The library does not touch what those remember.
- The Java runtime of a program with a window can write a small file about fonts into the home folder of the person. The example program puts that folder back as it was when the person presses "Unregister".

## The example program

`csv_example` is a window with a table, the buttons "Open", "Save", "Add row", "Add column" and "Unregister".
It registers itself at every start, takes `.csv`, and gives `.csv` back when the person presses "Unregister".
"Unregister" also ends every other window of the example, and puts back the font folder of its Java runtime.

To build the library, run its tests, and build the example, from the top folder of the repository:

```
java build/TestAll.java
java build/DeployExample.java
```

The first command writes `fileassociations.jar`.
The second writes the folder `out/csv_example`, a program that runs on the machine it was built on with no Java installed; its launcher is in that folder.
