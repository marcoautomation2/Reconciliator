# fileassociations: user guide

fileassociations is a small Java library.
The 'calling program' is a program that calls the library.
The calling program calls the library to change two things on the computer of a person:
which program starts when the person double clicks a file, and which icon the screen shows for that file.
Other calls release those changes.

A 'desk' is an operating system with its file systems, its screen and its mouse: Windows, macOS, or Linux with one of its desktops.
An 'extension' is the end of a file name after the last dot, written in lowercase letters and digits, with no dot: `csv` for `table.csv`.

The library needs Java 22 or newer and the module `java.desktop`.
It has no other dependency.
On Windows and macOS the library calls the system directly; start the calling program with the Java option `--enable-native-access=fileassociations`, or Java prints a warning.

## What a person sees

After a calling program has set the extension `csv`:

- every file whose name ends with `.csv` shows the icon that the calling program chose, on the desktop and in the file manager;
- a file whose name ends with `.CSV` or `.Csv` shows the same icon;
- a double click on such a file starts the program that the calling program chose.

After the calling program has released `csv`, the files show the icon they had before; "Releasing" says which program a double click starts then.

The desk asks the person no question about these changes, except on Windows after a release, see "Releasing"; on macOS this is to be checked.
The library asks the person through the calling program, at most once for each call; see "The question".

## Adding the library to a calling program

The library is the one file `fileassociations.jar`, a Java module named `fileassociations`.

```java
module csv_example{
  requires fileassociations;
  requires com.github.weisj.jsvg;
  requires java.desktop;
  exports csvexample;
}
```

The lines with `jsvg` and `exports` are only for the example program of this repository, which draws its pictures from SVG files.

## The words of the library

- A `FamilyId` is the name under which the desk keeps the changes of a calling program: 1 to 24 lowercase letters from `a` to `z`. The example uses `new FamilyId("csvexample")`. Choose a name that no other calling program uses.
- An `Extension` is an extension as above: 1 to 14 lowercase letters and digits. `new Extension("csv")`.
- An `Objective` is one wish made of an `Extension`, the path of a program and the path of a picture: for the files with the extension, a double click starts the program, and the screen shows an icon made from the picture. Both paths are absolute. On Linux a path can hold bytes that are not valid Unicode text; on Windows and macOS such paths are to be checked.

An Objective 'holds' when a double click on a file with its extension starts its program and the screen shows its icon for that file.
The desk 'keeps' an Objective of a `FamilyId` from the `setExtensions` that set it under that `FamilyId` until a release removes it: also after its program was deleted or is not executable any more, after its picture was deleted or replaced, and while another program wins the double click.
The 'programs of a `FamilyId`' are the programs of the Objectives that the desk keeps for that `FamilyId`.
To 'set' an extension is to make an Objective for that extension hold.
To 'release' an extension is to make the desk keep no Objective for that extension and a program of the `FamilyId`, and to delete the choices for that extension that name one of those programs.
A 'change' is a call of `setExtensions`, `releaseExtensions` or `eradicateAll` that writes to the desk.

A wrong `FamilyId` or `Extension`, such as `new Extension("CSV")`, throws an `IllegalArgumentException` at once.

## Making a `FileAssociations`

A `FileAssociations` object keeps what the library needs from the calling program: five functions that make the exceptions of the five errors, three functions that convert pictures, and the question to the person.
This is the one of the example program:

```java
static FileAssociations fileAssociations(){
  return new FileAssociations(
    (_, objectives) -> new CanNotOpen("CSV Example does not open "+described(objectives)+": the permission was refused."),
    (_, objectives, notWritable, blocked) -> new CanNotOpen(notAble(objectives, notWritable, blocked)),
    (_, o) -> new CanNotOpen("CSV Example can not open "+described(List.of(o))+": the extension "+o.extension().name()+" is reserved."),
    (_, o) -> new CanNotOpen("CSV Example can not open "+described(List.of(o))+": there is no program at "+o.program()),
    (_, o, wrong) -> new CanNotOpen("CSV Example can not open "+described(List.of(o))+": the picture "+o.picture()+" "+wrong+"."),
    Icons::svgToPng, Icons::svgToIco, Icons::pngToIco, Main::allowed);
}
private static String notAble(List<Objective> objectives, List<Path> notWritable, List<Extension> blocked){
  var places= notWritable.stream().map(p -> "\n"+p+" can not be written.").collect(Collectors.joining());
  var settings= blocked.stream().map(e -> "\nThe desk does not let CSV Example change the setting for the files ending with ."+e.name()+".").collect(Collectors.joining());
  return "The desk does not let CSV Example open "+described(objectives)+"."+places+settings;
}
private static String described(List<Objective> objectives){ return objectives.stream().map(o -> "the files ending with ."+o.extension().name()).collect(Collectors.joining(" and ")); }
```

The library makes no exception class of its own.
Each error function returns the exception that the library throws.
Each error function receives the `FamilyId` of the call first.

| Error | The call ends with this error when | What the function receives after the `FamilyId` |
|---|---|---|
| Refused | the person answered no to the question | the Objectives of the question |
| NotAble | the desk does not let the library make the change | the Objectives of the change, the files and folders that can not be written, and the extensions whose setting the desk does not let the library change |
| ReservedExtension | an Objective names an extension that the library never sets: `http`, `https`, `htm`, `html`, `pdf`, `doc`, `docx`, `xls`, `xlsx`, `ppt`, `pptx`, `app`, `pkg`, `mpkg` | that Objective |
| NoProgram | no program file is at the path of the program of an Objective, or that file is not executable | that Objective |
| NoPicture | the picture of an Objective is not a file, can not be read, is neither an SVG file nor a PNG file, is a PNG file that can not be read or is not square, or can not be turned into an icon because a conversion of the calling program returned an empty `Optional` | that Objective, and what is wrong with the picture, as words that follow the path of the picture in a sentence |

After any of these errors the desk is as it was before the call.

The `FileAssociations` constructor throws an `Error` when the Java runtime has no screen: the library is for programs with windows.

## The question

The last function of the constructor is the question to the person.
It receives the Objectives that the library asks about, and returns `true` for yes.
The calling program draws the question itself:

```java
static boolean allowed(List<Objective> objectives){
  var question= "Do you allow CSV Example to open "+described(objectives)+" when you double click them, and to show them with its icon?";
  return JOptionPane.showConfirmDialog(null, question, "CSV Example", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION;
}
```

## Setting: `setExtensions`

```java
static void register(){
  var launcher= Path.of(System.getProperty("jpackage.app-path"));
  var picture= Path.of(System.getProperty("csvexample.pictures"), "database.svg");
  fileAssociations().setExtensions(familyId, List.of(), List.of(new Objective(new Extension("csv"), launcher, picture)));
}
```

`setExtensions(familyId, silent, asked)` takes two lists of Objectives.
An extension is in at most one Objective of the two lists; otherwise the call throws an `IllegalArgumentException`.
The call goes in this order:

1. The call ends with ReservedExtension, NoProgram or NoPicture when an Objective of either list has that problem.
2. The call ends, with no change, when every Objective already holds.
3. The call ends with NotAble when the desk does not let the library make the Objectives that do not hold yet hold.
4. The person is asked one question about the Objectives of the list `asked` that do not hold yet. When the answer is no, the call ends with Refused, with no change.
5. The call checks the Objectives and the desk again: it ends, with no change, with NoProgram or NoPicture when a program or a picture changed during the question, and with NotAble when the desk changed so that the library can not make the change any more.
6. The library makes every Objective of both lists that does not hold yet hold, and the desk shows the new icons.

While the person is asked, other calls of the library do not wait.
A calling program can call `setExtensions` at every start: after a yes, later calls change nothing and ask nothing; after a no, the next call asks again.
An Objective of the list `silent` is made to hold with no question.

One calling program can set several extensions, and one `FamilyId` can set several programs, one for each extension.
When a `FamilyId` F2 sets for an extension an Objective that differs from the Objective that another `FamilyId` F1 had set for that extension, the desk stops keeping the Objective of F1.
On Linux a later release of that extension by F2 does not give the extension back to F1; on Windows and macOS this is to be checked.
When F2 sets exactly the Objective that F1 holds, the desk keeps it for both.

On macOS one setting can cover several extensions, for example `jpg` and `jpeg`.
There a call that sets only one of these extensions ends with NotAble; a call that sets all of these extensions to the same program and the same picture works.
On Linux a call can set one of them alone.
On Windows this is to be checked.

## Pictures

A picture is an SVG file or a square PNG file.
The library makes from it each icon file in each size that the desk uses.
Java can not read SVG by itself, so the calling program gives three conversions to the library:

```java
public static Optional<byte[]> svgToPng(Path svg, int size){ return loaded(url(svg)).map(d -> png(drawn(d, size))); }
public static Optional<byte[]> svgToIco(Path svg, List<Integer> sizes){ return loaded(url(svg)).map(d -> ico(sizes, s -> drawn(d, s))); }
public static Optional<byte[]> pngToIco(Path png, List<Integer> sizes){
  try (var in= Files.newInputStream(png)){ return Optional.ofNullable(ImageIO.read(in)).map(image -> ico(sizes, s -> scaled(image, s))); }
  catch (IOException _){ return Optional.empty(); }
}
```

- `svgToPng` returns a PNG image of `size` by `size` pixels.
- `svgToIco` and `pngToIco` return a Windows icon file holding one image for each of the `sizes`.
- Each returns an empty `Optional` when it can not convert that file; then `setExtensions` ends with NoPicture.

The library asks for the sizes it needs.
The example draws SVG files with the small library JSVG; its class `Icons` also writes the Windows icon files.

Two rules hold for the pictures:

- A conversion of the same picture gives the same bytes each time; otherwise each `setExtensions` finds a different icon and changes the desk again.
- The picture stays where it is, with the same content, while the extension is set.

Only `setExtensions` reads the picture again: it checks whether an Objective holds by making the icon again from the picture and comparing it with the icon that the desk keeps.
When the picture moved or changed, the Objective does not hold for `setExtensions`, which makes it hold again with the new icon, after the question when the Objective is in the list `asked`.
`associations`, `releaseExtensions` and `eradicateAll` read neither the picture nor the program: they work with the Objectives that the desk keeps.
The example keeps its picture in the folder of its application.

## Being started with a file

On Windows and on Linux the desk starts the program of the Objective with the path of the file as its one argument.

On macOS the desk starts the program of the Objective with the one argument `FileAssociations.openedByDesk`, and hands over the files a moment later.
The example covers the three desks in its `main`:

```java
public static void main(String[] args){
  try{ register(); }
  catch (CanNotOpen e){ JOptionPane.showMessageDialog(null, e.getMessage(), "CSV Example", JOptionPane.WARNING_MESSAGE); }
  if (args.length == 1 && args[0].equals(FileAssociations.openedByDesk)){
    var arrived= new CountDownLatch(1);
    Desktop.getDesktop().setOpenFileHandler(e -> opened(e.getFiles(), arrived));
    try{ arrived.await(10, TimeUnit.SECONDS); }
    catch (InterruptedException e){ throw new AssertionError(e); }
    return;
  }
  var file= Optional.of(args).filter(a -> a.length == 1).map(a -> Path.of(a[0]).toAbsolutePath());
  EventQueue.invokeLater(() -> new Editor(file));
}
private static void opened(List<File> files, CountDownLatch arrived){
  files.forEach(f -> EventQueue.invokeLater(() -> new Editor(Optional.of(f.toPath()))));
  arrived.countDown();
}
```

## Releasing: `releaseExtensions` and `eradicateAll`

`releaseExtensions(familyId, extensions)` releases the extensions in the list from the programs of the `FamilyId`.
Afterwards the desk keeps nothing that the library made for the `FamilyId` only for those extensions; what still serves another extension, such as the launcher of a program, stays.
`eradicateAll(familyId)` releases every extension of the Objectives that the desk keeps, under any `FamilyId`, for the programs of the `FamilyId`.
Afterwards the desk keeps nothing that the library made for the `FamilyId`.
The button "Unregister" of the example calls `eradicateAll`:

```java
static void unregister(){ fileAssociations().eradicateAll(familyId); }
```

For each extension that `releaseExtensions` or `eradicateAll` releases, the call also deletes the choices that the person made by hand for that extension and a program of the `FamilyId`.
The call also releases that extension from the Objectives that another `FamilyId` set with those programs.
Afterwards a double click on such a file starts none of those programs.
On Linux a double click starts the program that opened those files before any `FamilyId` set the extension.
On Windows, when the person had chosen a program by hand before, the desk asks the person which program to start instead.
On macOS this is to be checked.
`eradicateAll` ends with no change when the desk keeps no Objective for the `FamilyId`.
`releaseExtensions` ends with no change when the desk keeps, under any `FamilyId`, no Objective for an extension of the list and a program of the `FamilyId`.
The two calls end with NotAble, with no change, in these cases:

- a file or folder that they must change can not be written;
- the desk does not let a program delete a choice the person made by hand;
- one setting of the desk covers the released extension and other extensions that the call does not release;
- after the release, the desk would choose by itself a program of the `FamilyId` through a file of the system that the library can not change.

## Reading: `associations`

`associations(familyId)` gives the Objectives that the desk keeps for the `FamilyId`, ordered by extension.

## While the desk shows a change

A call that is not a change does not change the screen.

| Desk | What the person notices |
|---|---|
| Linux with GNOME (also Ubuntu) or Pantheon; the file manager Files on Hyprland | The open windows of the file manager read their folders again: hidden files can show for a moment, and a window can go back to the top of its folder and lose its selection. The icons on the desktop change too. |
| Linux with MATE | The open windows of Caja read their folders again: backup files can show for a moment, and a window can go back to the top of its folder and lose its selection. The icons on the desktop change too. |
| Linux with Xfce | The program Thunar is ended and started again: every Thunar window closes. Then, for each folder that a Thunar window or a Thunar tab showed, a new Thunar window opens on that folder; a tab comes back as a window of its own, and the windows do not come back at their earlier positions. A window on the home folder, on a folder of the side pane (Desktop, Documents, Downloads, Music, Pictures, Videos, Templates, Public, the bookmarks), on a hidden folder or on a folder that the person does not own does not come back. When the side pane of the program shows the tree of folders, no window comes back. While Thunar copies, moves or deletes files, Thunar is ended only after that operation ended: its window of progress stays until then. This happens at every change, also when only the picture changes. With Xfce 4.18 the desktop program xfdesktop is also ended and started again: the icons on the desktop and the picture behind them disappear for a moment and come back with the new pictures. With Xfce 4.20 and later xfdesktop is not ended: the icons on the desktop change in place. |
| Linux with Cinnamon | The program Nemo is ended and started again: every Nemo window closes, and the folders come back as for Thunar with Xfce, one window for each folder. The desktop program nemo-desktop is also ended and started again: the icons on the desktop disappear for a moment and come back with the new pictures, and the picture behind them stays. |
| Linux with LXQt | The program PCManFM-Qt, which also draws the desktop, is ended and started again: the icons on the desktop and the picture behind them disappear for a moment and come back with the new pictures, and every PCManFM-Qt window closes. The folders come back as for Thunar with Xfce, as tabs of one new window. Then the whole screen is drawn again once. |
| Thunar on Sway or i3 | The program Thunar is ended and started again, as with Xfce; the window manager places the new windows. |
| Linux with KDE Plasma 5 or 6 | The panels and the icons on the desktop disappear for a few seconds and then come back. The open windows of Dolphin draw their icons again without closing. The menu of programs marks no program of the change as new: the programs that the library sets are not in that menu. |
| Linux with COSMIC | The icons on the desktop disappear and then come back. Each open window of the file manager closes and opens again on its folder, as for Thunar with Xfce. A window that copies, moves or deletes files closes only after that operation ended. |
| Windows | To be checked: the icons on the desktop and in the open windows of the file manager are drawn again, and the screen flickers while they are. |
| macOS | To be checked: the icons in the open windows of the Finder are drawn again, and the screen flickers while they are. |

On Linux the programs that are ended and started again show their windows and the new icons again about 2 to 4 seconds after the call.

The seconds until the screen shows the new icons, measured after the first `setExtensions` of an extension and after a change of its picture:

| Desk | First set | Changed picture |
|---|---|---|
| Debian 12 with Xfce 4.18 | 5 | 3 |
| Xubuntu with Xfce 4.20 | 4.5 | 3.5 |
| Thunar on Sway | 3.5 | 3.5 |
| Thunar on i3 | 3 | 3 |
| Debian with Cinnamon | 4 | 4 |
| Linux Mint with Cinnamon | 1.5 | 4.5 |
| Lubuntu with LXQt | 3.5 | 3.5 |
| Kubuntu with Plasma 6 | 6.5 | 1.5 |
| Fedora Kinoite with Plasma 6 | 4.5 | 1.5 |
| Debian 12 with Plasma 5 | 1 | 1 |
| openSUSE with Plasma 6 | 10.5 | 2.5 |
| Fedora with COSMIC | 3.5 | 3.5 |
| Ubuntu 24.04 with GNOME | 0.5 | 1.5 |
| Ubuntu 22.04 with GNOME | 1 | 1 |
| Fedora with GNOME | 1.5 | 1.5 |
| Debian with GNOME on X11 | 1 | 1 |
| Debian with MATE | 3.5 | 11 |
| elementary OS with Pantheon | 1 | 7 |
| Files on Hyprland | 1.5 | 1.5 |
| Ubuntu 24.04 with GNOME, this machine of the tests | 1 | about 7 |

Until then a file can show the generic icon of a file, or the earlier icon.
On Linux, for up to about 15 seconds after `setExtensions`, the screen can show any icon for a file with that extension, in a window of the file manager or on the desktop: the generic icon of a file, or the earlier icon.
On Linux each of these changes of the screen can happen a second time, about 6 seconds later.
On Linux, a double click in a window of the file manager that was open before the call, or on the desktop, can still start the program that opened the file before the call: for about 2 seconds after a call of `setExtensions`.
When that call of `setExtensions` comes about 8 seconds after a call of `eradicateAll`, the earlier program can start for up to about 15 seconds.

Two programs can call the library at the same moment: the calls run one after the other.

## The example program

`csv_example` is a window with a table and the buttons "Open", "Save", "Add row", "Add column" and "Unregister".
At its first start it asks the person to open the files ending with `.csv`.
"Unregister" releases the extension `csv` and ends the other processes started from the same launcher of the example.
On Linux it also puts back the folder `.java/fonts` in the home folder of the person as it was before the first start of the example: the Java runtime of a program with windows writes a small file about fonts there.

To build the library, run its tests, and build the example, from the top folder of the repository:

```
java build/TestAll.java
java build/DeployExample.java
```

The first command writes `fileassociations.jar`.
The second writes the folder `out/csv_example`, a program that runs on the machine it was built on with no Java installed; its launcher is in that folder.
