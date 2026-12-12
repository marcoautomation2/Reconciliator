package fileassociations;

import static fileassociations.Rig.familyId;
import static fileassociations.Rig.one;
import static fileassociations.Rig.three;
import static fileassociations.Rig.two;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class LinuxTest{
  @TempDir Path tmp;
  Rig rig;
  @BeforeEach void desk(){
    assumeTrue(Util.isLinux());
    rig = new Rig(tmp);
  }
  @AfterEach void restored(){ if (rig != null){ rig.close(); } }
  private Path home(String file){ return rig.root.resolve("home").resolve(file); }
  private static String entry(Path program){ return "fileassociations_fassoctest_"+Util.hash(Util.bytes(program))+".desktop"; }
  private Path launcher(Path program){ return home("fileassociations/fileassociations_fassoctest_"+Util.hash(Util.bytes(program))); }
  private Path pack(){ return home("mime/packages/fileassociations_fassoctest.xml"); }
  private static String icon(Extension e, int rgb){ return "fileassociations_fassoctest_"+e.name()+"_"+Util.hash(Rig.png(rgb, 256)); }
  private String read(Path file){ return Util.of(() -> Files.readString(file)); }
  private List<String> icons(){
    return LinuxAssociations.sizes.stream().flatMap(s -> Util.entries(home("icons/hicolor/"+s+"x"+s+"/mimetypes")).stream()).map(p -> rig.root.relativize(p).toString()).sorted().toList();
  }
  private String refused(Runnable call){ return assertThrows(IllegalStateException.class, call::run).getMessage(); }
  @Test void oneHiddenEntryForEachProgramNamedAfterTheFamilyId(){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "editor", 2);
    var o3= rig.objective(three, "my viewer", 3);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2, o3), List.of());
    assertEquals("""
[Desktop Entry]
Type=Application
Name=fassoctest
NoDisplay=true
Exec="%s" %%f
Terminal=false
MimeType=application/x-fileassociations-fassoctest-fassocone;application/x-fileassociations-fassoctest-fassoctwo;
X-FileAssociations-Program=%s
X-FileAssociations-Picture-fassocone=%s
X-FileAssociations-Picture-fassoctwo=%s
""".formatted(launcher(o1.program()), Util.hex(o1.program()), Util.hex(o1.picture()), Util.hex(o2.picture())), read(home("applications/"+entry(o1.program()))));
    assertEquals("#!/bin/sh\nexec '"+o1.program()+"' \"$@\"\n", read(launcher(o1.program())));
    Err.strCmp("[###]MimeType=application/x-fileassociations-fassoctest-fassocthree;\n[###]", read(home("applications/"+entry(o3.program()))));
    assertEquals(List.of("ran /tmp/it's here.fassocthree"), rig.launched(home("applications/"+entry(o3.program())), "/tmp/it's here.fassocthree"));
  }
  @Test void theTypeOfAnExtensionWeighsMoreThanTheTypesOfTheDeskAndInheritsFromThem(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var icon= icon(one, 1);
    assertEquals("""
<?xml version="1.0" encoding="UTF-8"?>
<mime-info xmlns="http://www.freedesktop.org/standards/shared-mime-info">
  <mime-type type="application/x-fileassociations-fassoctest-fassocone"><glob pattern="*.fassocone" weight="51"/><sub-class-of type="text/x-fassocone"/><icon name="%s"/><generic-icon name="%s"/></mime-type>
</mime-info>
""".formatted(icon, icon), read(pack()));
    Err.strCmp("[###]\n51:application/x-fileassociations-fassoctest-fassocone:*.fassocone[###]", read(home("mime/globs2")));
  }
  @Test void aTypeOfTheDeskThatComesLaterWithAHigherWeightEndsTheObjective(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(), List.of(o));
    Util.write(rig.root.resolve("sys/mime/globs2"), "80:text/x-heavy:*.fassocone\n");
    assertEquals(List.of(), FileAssociations.desk.inEffect(familyId));
    rig.fa(true).setExtensions(familyId, List.of(), List.of(o));
    assertEquals(List.of(List.of(o), List.of(o)), rig.asked);
    assertEquals(List.of(o), FileAssociations.desk.inEffect(familyId));
    Err.strCmp("[###]weight=\"81\"/><sub-class-of type=\"text/x-heavy\"/>[###]", read(pack()));
  }
  @Test void aDeletedLauncherOrAChangedEntryEndsTheObjective(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    Util.ofV(() -> Files.delete(launcher(o.program())));
    assertEquals(List.of(), FileAssociations.desk.inEffect(familyId));
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var entry= home("applications/"+entry(o.program()));
    Util.write(entry, read(entry).replaceFirst("Exec=.*", "Exec=/bin/false %f"));
    assertEquals(List.of(), FileAssociations.desk.inEffect(familyId));
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(List.of(o), FileAssociations.desk.inEffect(familyId));
  }
  @Test void theIconIsInEachSizeAndAChangedPictureKeepsTheEarlierNameUntilTheNextChange(){
    var first= icon(one, 1);
    var second= icon(one, 2);
    var third= icon(one, 3);
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    assertEquals(names(first), icons());
    LinuxAssociations.sizes.forEach(s -> assertArrayEquals(Rig.png(1, s), Util.of(() -> Files.readAllBytes(home("icons/hicolor/"+s+"x"+s+"/mimetypes/"+first+".png")))));
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 2)), List.of());
    assertEquals(names(first, second), icons());
    assertArrayEquals(Rig.png(2, 48), Util.of(() -> Files.readAllBytes(home("icons/hicolor/48x48/mimetypes/"+first+".png"))));
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 3)), List.of());
    assertEquals(names(second, third), icons());
  }
  @Test void theTypesAndTheIconAreInPlaceBeforeTheEntryIsWritten(){
    var o= rig.objective(one, "editor", 1);
    var seen= new ArrayList<List<Boolean>>();
    var ran= LinuxAssociations.run;
    LinuxAssociations.run= c -> { seen.add(List.of(Files.exists(pack()), Files.exists(home("icons/hicolor/48x48/mimetypes/"+icon(one, 1)+".png")), Files.exists(home("applications/"+entry(o.program()))))); ran.accept(c); };
    try{ rig.fa(true).setExtensions(familyId, List.of(o), List.of()); }
    finally{ LinuxAssociations.run= ran; }
    assertEquals(List.of(true, true, false), seen.getLast());
  }
  private static List<String> names(String... icons){
    return LinuxAssociations.sizes.stream().flatMap(s -> List.of(icons).stream().map(n -> "home/icons/hicolor/"+s+"x"+s+"/mimetypes/"+n+".png")).sorted().toList();
  }
  @Test void aChoiceForTheTypeOfTheFamilyIdThatNamesAnotherProgramIsRemoved(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var config= rig.root.resolve("config/mimeapps.list");
    Util.write(config, "[Default Applications]\ntext/plain=viewer.desktop\napplication/x-fileassociations-fassoctest-fassocone=viewer.desktop\n[Added Associations]\napplication/x-fileassociations-fassoctest-fassocone="+entry(o.program())+";\n");
    assertEquals(List.of(), FileAssociations.desk.inEffect(familyId));
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals("[Default Applications]\ntext/plain=viewer.desktop\n[Added Associations]\napplication/x-fileassociations-fassoctest-fassocone="+entry(o.program())+";\n", read(config));
    assertEquals(List.of(o), FileAssociations.desk.inEffect(familyId));
  }
  @Test void aListOfChoicesInTwoFoldersOfTheDeskIsEditedOnce(){
    rig.variables.put("XDG_DATA_DIRS", rig.root.resolve("sys")+":"+rig.root.resolve("home"));
    var list= home("applications/mimeapps.list");
    Util.write(list, "[Added Associations]\ntext/plain=other.desktop;\napplication/x-fileassociations-fassoctest-fassocone=viewer.desktop;\n");
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    assertEquals("[Added Associations]\ntext/plain=other.desktop;\n", read(list));
  }
  @Test void aListOfChoicesThatIsNotUtf8IsNotAble(){
    var list= rig.root.resolve("config/mimeapps.list");
    Util.write(list, new byte[]{'[', 'A', ']', '\n', (byte)0xff, '\n'});
    var before= rig.snapshot();
    assertEquals("NotAble fassoctest [fassocone] ["+list+"] []", refused(() -> rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of())));
    assertEquals(before, rig.snapshot());
  }
  @Test void aChoiceThatCanNotBeChangedIsNotAble(){
    var etc= rig.root.resolve("etc/mimeapps.list");
    Util.write(etc, "[Default Applications]\napplication/x-fileassociations-fassoctest-fassocone=viewer.desktop\n");
    var before= rig.snapshot();
    Rig.withReadOnly(etc, () -> assertEquals("NotAble fassoctest [fassocone] ["+etc+"] []", refused(() -> rig.fa(true).setExtensions(familyId, List.of(), List.of(rig.objective(one, "editor", 1))))));
    assertEquals(before, rig.snapshot());
    assertEquals(List.of(), rig.asked);
  }
  @Test void aTypeOfTheHighestWeightIsNotAble(){
    Util.write(rig.root.resolve("sys/mime/globs2"), "100:text/x-top:*.fassocthree\n");
    assertEquals("NotAble fassoctest [fassocthree] [] [fassocthree]", refused(() -> rig.fa(true).setExtensions(familyId, List.of(rig.objective(three, "editor", 1)), List.of())));
  }
  @Test void aFolderThatCanNotBeWrittenIsNotAble(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var apps= home("applications");
    var before= rig.snapshot();
    Rig.withReadOnly(apps, () -> {
      var places= List.of(apps.resolve("mimeinfo.cache"), apps.resolve(entry(o.program())), apps);
      assertEquals("NotAble fassoctest [fassoctwo] "+places+" []", refused(() -> rig.fa(true).setExtensions(familyId, List.of(rig.objective(two, "editor", 2)), List.of())));
      assertEquals("NotAble fassoctest [fassocone] "+places+" []", refused(() -> rig.fa(true).eradicateAll(familyId)));
    });
    assertEquals(before, rig.snapshot());
  }
  @Test void aFolderThatTwoChangedFilesShareIsListedOnceByNotAble(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    var apps= home("applications");
    Rig.withReadOnly(apps, () -> {
      var text= refused(() -> rig.fa(true).setExtensions(familyId, List.of(rig.objective(two, "viewer", 2), rig.objective(three, "player", 3)), List.of()));
      assertEquals(1, text.split(java.util.regex.Pattern.quote(apps+"]")+"|"+java.util.regex.Pattern.quote(apps+", "), -1).length - 1, text);
    });
  }
  @Test void aFolderOfTypesThatCanNotBeWrittenIsNotAbleAndChangesNothing(){
    var mime= home("mime");
    Util.ofV(() -> Files.createDirectories(mime));
    var before= rig.snapshot();
    var places= List.of(mime, mime.resolve("application"), mime.resolve("packages/fileassociations_fassoctest.xml"), mime.resolve("packages"));
    Rig.withReadOnly(mime, () -> assertEquals("NotAble fassoctest [fassocone] "+places+" []", refused(() -> rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of()))));
    assertEquals(before, rig.snapshot());
  }
  @Test void nothingToReleaseEndsWithDoneAlsoWhereTheDeskCanNotBeWritten(){
    var apps= home("applications");
    Util.ofV(() -> Files.createDirectories(apps));
    var before= rig.snapshot();
    Rig.withReadOnly(apps, () -> {
      rig.fa(true).releaseExtensions(familyId, List.of(one));
      rig.fa(true).eradicateAll(familyId);
    });
    assertEquals(before, rig.snapshot());
    assertEquals(List.of(), rig.started);
  }
  @Test void releasingRemovesTheChoicesOfThePersonForTheProgramsOfTheFamilyId(){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "viewer", 2);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    var editor= entry(o1.program());
    var viewer= entry(o2.program());
    var config= rig.root.resolve("config/mimeapps.list");
    Util.write(config, "[Default Applications]\ntext/x-fassocone="+editor+"\ntext/plain="+editor+";"+viewer+";other.desktop;\n[Added Associations]\ntext/x-fassocone="+viewer+";other.desktop;\n");
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals("[Default Applications]\ntext/plain="+viewer+";other.desktop;\n[Added Associations]\ntext/x-fassocone=other.desktop;\n", read(config));
    rig.fa(true).eradicateAll(familyId);
    assertEquals("[Default Applications]\ntext/plain=other.desktop;\n[Added Associations]\ntext/x-fassocone=other.desktop;\n", read(config));
  }
  @Test void releasingRemovesTheChoicesOfThePersonForAnEntryOfTheSystemThatRunsAProgramOfTheFamilyId(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    Util.write(rig.root.resolve("sys/applications/editor.desktop"), "[Desktop Entry]\nType=Application\nName=editor\nExec=\""+o.program()+"\" %f\nMimeType=text/x-fassocone;\n");
    var config= rig.root.resolve("config/mimeapps.list");
    Util.write(config, "[Default Applications]\ntext/x-fassocone=editor.desktop;viewer.desktop;\n");
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals("[Default Applications]\ntext/x-fassocone=viewer.desktop;\n", read(config));
    assertTrue(Files.exists(rig.root.resolve("sys/applications/editor.desktop")));
  }
  @Test void aDeclarationInUppercaseIsKeptByACommitAndRemovedByItsRelease(){
    var o2= rig.objective(two, "editor", 2);
    rig.fa(true).setExtensions(familyId, List.of(o2), List.of());
    var entry= home("applications/"+entry(o2.program()));
    var pack= pack();
    var written= read(pack);
    var upper= "  <mime-type type=\"application/x-fileassociations-fassoctest-FASSOCONE\"><glob pattern=\"*.FASSOCONE\" weight=\"60\" case-sensitive=\"true\"/><icon name=\"fileassociations_fassoctest_FASSOCONE_0123456789abcdef\"/></mime-type>\n";
    Util.write(pack, written.replace("</mime-info>", upper+"</mime-info>"));
    var entryText= read(entry);
    Util.write(entry, entryText.replace("MimeType=", "MimeType=application/x-fileassociations-fassoctest-FASSOCONE;")+"X-FileAssociations-Picture-FASSOCONE="+Util.hex(rig.picture(1))+"\n");
    var o3= rig.objective(three, "editor", 3);
    rig.fa(true).setExtensions(familyId, List.of(o3), List.of());
    Err.strCmp("[###]"+upper+"[###]", read(pack));
    Err.strCmp("[###]MimeType=application/x-fileassociations-fassoctest-FASSOCONE;application/x-fileassociations-fassoctest-fassocthree;application/x-fileassociations-fassoctest-fassoctwo;\n[###]", read(entry));
    rig.fa(true).releaseExtensions(familyId, List.of(one, three));
    assertEquals(written, read(pack));
    assertEquals(entryText, read(entry));
    assertEquals(List.of(o2), rig.fa(true).associations(familyId));
  }
  @Test void releasingRemovesTheChoicesForADeskTypeOfTheExtensionInUppercase(){
    Util.write(rig.root.resolve("sys/mime/globs2"), "50:text/x-fassocone:*.fassocone\n50:text/x-upper:*.FASSOCONE:cs\n50:text/plain:*.txt\n");
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    Err.strCmp("[###]<sub-class-of type=\"text/x-fassocone\"/><sub-class-of type=\"text/x-upper\"/>[###]", read(pack()));
    var config= rig.root.resolve("config/mimeapps.list");
    Util.write(config, "[Added Associations]\ntext/x-upper="+entry(o.program())+";\ntext/plain=other.desktop;\n");
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals("[Added Associations]\ntext/plain=other.desktop;\n", read(config));
  }
  @Test void releasingRemovesTheTypesFromTheEntriesThePersonMadeByHandAndKeepsTheEntries(){
    var o1= rig.objective(one, "my editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o1, rig.objective(two, "my editor", 2)), List.of());
    var exec= "Exec=\""+o1.program()+"\" %f\n";
    var both= home("applications/userapp-editor-A1B2C3.desktop");
    var only= home("applications/userapp-editor-D4E5F6.desktop");
    var other= home("applications/userapp-viewer-G7H8I9.desktop");
    Util.write(both, "[Desktop Entry]\nType=Application\nName=editor\n"+exec+"MimeType=text/x-fassocone;text/plain;\nNoDisplay=true\n");
    Util.write(only, "[Desktop Entry]\nType=Application\nName=editor\n"+exec+"MimeType=text/x-fassocone;\nNoDisplay=true\n");
    Util.write(other, "[Desktop Entry]\nType=Application\nName=viewer\nExec=/usr/bin/viewer %f\nMimeType=text/x-fassocone;\n");
    var plain= home("applications/userapp-editor-J1K2L3.desktop");
    Util.write(plain, "[Desktop Entry]\nType=Application\nName=editor\n"+exec+"MimeType=text/plain\n");
    var config= rig.root.resolve("config/mimeapps.list");
    Util.write(config, "[Default Applications]\ntext/x-fassocone=userapp-editor-D4E5F6.desktop\ntext/plain=userapp-editor-A1B2C3.desktop\n");
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals("[Desktop Entry]\nType=Application\nName=editor\n"+exec+"MimeType=\nNoDisplay=true\n", read(only));
    assertEquals("[Desktop Entry]\nType=Application\nName=editor\n"+exec+"MimeType=text/plain;\nNoDisplay=true\n", read(both));
    assertTrue(Files.exists(other));
    assertEquals("[Desktop Entry]\nType=Application\nName=editor\n"+exec+"MimeType=text/plain\n", read(plain));
    assertEquals("[Default Applications]\ntext/plain=userapp-editor-A1B2C3.desktop\n", read(config));
    rig.fa(true).eradicateAll(familyId);
    assertEquals("[Desktop Entry]\nType=Application\nName=editor\n"+exec+"MimeType=text/plain;\nNoDisplay=true\n", read(both));
    assertTrue(Files.exists(other));
    assertEquals("[Default Applications]\ntext/plain=userapp-editor-A1B2C3.desktop\n", read(config));
  }
  @Test void anEntryByHandForAnExtensionWithNothingStoredStaysWhenThatExtensionIsReleased(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var hand= home("applications/userapp-editor-A1B2C3.desktop");
    Util.write(hand, "[Desktop Entry]\nType=Application\nName=editor\nExec=\""+o.program()+"\" %f\nMimeType=text/plain;\n");
    var refreshes= rig.started.size();
    rig.fa(true).releaseExtensions(familyId, List.of(new Extension("txt")));
    assertEquals("[Desktop Entry]\nType=Application\nName=editor\nExec=\""+o.program()+"\" %f\nMimeType=text/plain;\n", read(hand));
    assertEquals(refreshes, rig.started.size());
    assertEquals(List.of(o), rig.fa(true).associations(familyId));
  }
  @Test void aReleaseThatWouldChangeAnotherExtensionOfTheSameDeskTypeIsNotAble(){
    Util.write(rig.root.resolve("sys/mime/globs2"), "50:text/x-pair:*.fassocone\n50:text/x-pair:*.fassoctwo\n");
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    Util.write(home("applications/userapp-editor-A1B2C3.desktop"), "[Desktop Entry]\nType=Application\nName=editor\nExec=\""+o.program()+"\" %f\nMimeType=text/x-pair;\n");
    var before= rig.snapshot();
    assertEquals("NotAble fassoctest [fassocone] [] [fassocone]", refused(() -> rig.fa(true).releaseExtensions(familyId, List.of(one))));
    assertEquals(before, rig.snapshot());
    rig.fa(true).releaseExtensions(familyId, List.of(one, two));
    Err.strCmp("[###]MimeType=\n", read(home("applications/userapp-editor-A1B2C3.desktop")));
  }
  @Test void theTypesOfTheLibraryDoNotCollideWithTypesOfTheDesk(){
    var ms= new FamilyId("ms");
    var wim= new Extension("wim");
    Util.write(rig.root.resolve("sys/mime/globs2"), "50:application/x-ms-wim:*.wim\n");
    var config= rig.root.resolve("config/mimeapps.list");
    var chosen= "[Default Applications]\napplication/x-ms-wim=viewer.desktop\n";
    Util.write(config, chosen);
    try{
      rig.fa(true).setExtensions(ms, List.of(rig.objective(wim, "editor", 1)), List.of());
      Err.strCmp("[###]<mime-type type=\"application/x-fileassociations-ms-wim\">[###]<sub-class-of type=\"application/x-ms-wim\"/>[###]", read(home("mime/packages/fileassociations_ms.xml")));
      assertEquals(chosen, read(config));
    }
    finally{ rig.fa(true).eradicateAll(ms); }
    assertEquals(chosen, read(config));
  }
  @Test void onKdeEachChangeRebuildsTheDatabaseOfProgramsOfThatPlasma(){
    for (var version : List.of("5", "6")){
      rig.variables.put("KDE_SESSION_VERSION", version);
      var o= rig.objective(one, "editor", Integer.parseInt(version));
      rig.fa(true).setExtensions(familyId, List.of(o), List.of());
      assertEquals(List.of(o), rig.fa(true).associations(familyId));
      rig.fa(true).releaseExtensions(familyId, List.of(one));
      rig.fa(true).setExtensions(familyId, List.of(o), List.of());
      rig.fa(true).eradicateAll(familyId);
    }
    var mime= "update-mime-database";
    assertEquals(List.of(mime, "kbuildsycoca5", mime, "kbuildsycoca5", mime, "kbuildsycoca5", mime, "kbuildsycoca5",
      mime, "kbuildsycoca6", mime, "kbuildsycoca6", mime, "kbuildsycoca6", mime, "kbuildsycoca6"), rig.ran);
    rig.ran.clear();
    rig.fa(true).eradicateAll(familyId);
    assertEquals(List.of(), rig.ran);
  }
  @Test void onDesksOtherThanKdeNoDatabaseOfProgramsIsRebuilt(){
    rig.variables.put("XDG_CURRENT_DESKTOP", "KDE");
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    rig.fa(true).eradicateAll(familyId);
    assertEquals(List.of("update-mime-database", "update-mime-database"), rig.ran);
  }
  @Test void theIndexOfProgramsGetsAndLosesOnlyTheLinesOfTheLibrary(){
    var o= rig.objective(two, "editor", 1);
    var cache= home("applications/mimeinfo.cache");
    var line= "application/x-fileassociations-fassoctest-fassoctwo="+entry(o.program())+";\n";
    Util.write(home("applications/other.desktop"), "[Desktop Entry]\nMimeType=text/x-other;\n");
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals("[MIME Cache]\n"+line+"text/x-other=other.desktop;\n", read(cache));
    rig.fa(true).eradicateAll(familyId);
    assertFalse(Files.exists(cache));
    Util.write(cache, "[MIME Cache]\ntext/x-other=other.desktop;\n");
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals("[MIME Cache]\n"+line+"text/x-other=other.desktop;\n", read(cache));
    rig.fa(true).eradicateAll(familyId);
    assertEquals("[MIME Cache]\ntext/x-other=other.desktop;\n", read(cache));
  }
  @Test void theFolderOfTheLibraryLeavesWithItsLastFile(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    assertTrue(Files.isDirectory(home("fileassociations")));
    rig.fa(true).eradicateAll(familyId);
    assertFalse(Files.exists(home("fileassociations")));
  }
  @Test void whatTheDeskHadBeforeIsThereAfterTheLastFamilyIdLeft(){
    var files= List.of(home("mime/mime.cache"), home("mime/globs2"), home("applications/mimeinfo.cache"));
    files.forEach(f -> Util.write(f, ""));
    var folders= List.of(home("mime/packages"), home("mime/application"), home("icons/hicolor"));
    folders.forEach(d -> Util.ofV(() -> Files.createDirectories(d)));
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(two, "editor", 1)), List.of());
    assertTrue(Files.exists(home("fileassociations/made.txt")));
    rig.fa(true).eradicateAll(familyId);
    files.forEach(f -> assertTrue(Files.isRegularFile(f), f.toString()));
    folders.forEach(d -> assertTrue(Files.isDirectory(d), d.toString()));
    assertEquals(List.of(), Util.entries(home("icons/hicolor")));
    assertFalse(Files.exists(home("fileassociations")));
  }
  @Test void aDatabaseOfTypesThatWasNotRebuiltEndsTheObjective(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var globs= home("mime/globs2");
    Util.write(globs, read(globs).replaceAll("(?m)^.*fassoctest.*\n", ""));
    assertEquals(List.of(), FileAssociations.desk.inEffect(familyId));
  }
  @Test void anIndexOfProgramsWithoutTheEntryEndsTheObjective(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    Util.write(home("applications/mimeinfo.cache"), "[MIME Cache]\n");
    assertEquals(List.of(), FileAssociations.desk.inEffect(familyId));
  }
  @Test void aChoiceForTheTypeOfTheFamilyIdInTheRemovedAssociationsEndsTheObjectiveAndTheNextChangeRemovesIt(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var config= rig.root.resolve("config/mimeapps.list");
    Util.write(config, "[Removed Associations]\napplication/x-fileassociations-fassoctest-fassocone="+entry(o.program())+";\n");
    assertEquals(List.of(), FileAssociations.desk.inEffect(familyId));
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals("[Removed Associations]\n", read(config));
    assertEquals(List.of(o), FileAssociations.desk.inEffect(familyId));
  }
  @Test void releasingRemovesTheChoicesForTheTypeOfTheFamilyId(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o, rig.objective(two, "editor", 2)), List.of());
    var config= rig.root.resolve("config/mimeapps.list");
    Util.write(config, "[Default Applications]\napplication/x-fileassociations-fassoctest-fassocone="+entry(o.program())+"\ntext/plain=viewer.desktop\n");
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals("[Default Applications]\ntext/plain=viewer.desktop\n", read(config));
  }
  @Test void aTypeWhoseGlobsTheDeskDeletesIsNotATypeOfTheExtension(){
    Util.write(home("mime/packages/person.xml"), "<?xml version=\"1.0\"?>\n<mime-info xmlns=\"http://www.freedesktop.org/standards/shared-mime-info\"><mime-type type=\"text/x-fassocone\"><glob-deleteall/></mime-type></mime-info>\n");
    Util.req(List.of("update-mime-database", home("mime").toString()));
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    Err.strCmp("[###]<glob pattern=\"*.fassocone\" weight=\"50\"/><icon [###]", read(pack()));
  }
  @Test void aGlobWithASetOfCharactersMakesATypeOfTheExtension(){
    Util.write(rig.root.resolve("sys/mime/globs2"), "50:text/x-c:*.fassocon[ef]\n50:text/x-not:*.fassocon[!e]\n");
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    Err.strCmp("[###]weight=\"51\"/><sub-class-of type=\"text/x-c\"/><icon [###]", read(pack()));
  }
  @Test void aChangeWhereTheFolderOfTheLibraryCanNotBeWrittenIsNotAble(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    Util.rmTree(home("icons/hicolor/16x16"));
    var own= home("fileassociations");
    var before= rig.snapshot();
    Rig.withReadOnly(own, () -> Err.strCmp("NotAble fassoctest [fassocone] [[###]"+own.resolve("made.txt")+"[###]] []", refused(() -> rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 2)), List.of()))));
    assertEquals(before, rig.snapshot());
  }
  @Test void anIndexOfProgramsThatCanNotBeWrittenIsNotAble(){
    var cache= home("applications/mimeinfo.cache");
    Util.write(cache, "[MIME Cache]\n");
    var before= rig.snapshot();
    Rig.withReadOnly(cache, () -> Err.strCmp("NotAble fassoctest [fassocone] [[###]"+cache+"[###]] []", refused(() -> rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of()))));
    assertEquals(before, rig.snapshot());
  }
  @Test void releasingAnEntryByHandUpdatesTheIndexOfProgramsOfTheDesk(){
    var o= rig.objective(one, "editor", 1);
    var hand= home("applications/userapp-editor-A1B2C3.desktop");
    Util.write(hand, "[Desktop Entry]\nType=Application\nName=editor\nExec=\""+o.program()+"\" %f\nMimeType=text/x-fassocone;text/plain;\n");
    var cache= home("applications/mimeinfo.cache");
    Util.write(cache, "[MIME Cache]\ntext/plain=userapp-editor-A1B2C3.desktop;\ntext/x-fassocone=userapp-editor-A1B2C3.desktop;\n");
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals("[MIME Cache]\ntext/plain=userapp-editor-A1B2C3.desktop;\n", read(cache));
  }
  @Test void aListOfChoicesNamedTwiceByTheDeskIsEditedOnce(){
    rig.variables.put("XDG_CONFIG_DIRS", rig.root.resolve("config").toString());
    var list= rig.root.resolve("config/mimeapps.list");
    Util.write(list, "[Added Associations]\ntext/plain=other.desktop;\napplication/x-fileassociations-fassoctest-fassocone=viewer.desktop;\n");
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    assertEquals("[Added Associations]\ntext/plain=other.desktop;\n", read(list));
  }
  @Test void aListOfChoicesThatIsALinkStaysALink(){
    var target= rig.root.resolve("dotfiles/mimeapps.list");
    Util.write(target, "[Default Applications]\napplication/x-fileassociations-fassoctest-fassocone=viewer.desktop\ntext/plain=viewer.desktop\n");
    var list= rig.root.resolve("config/mimeapps.list");
    Util.ofV(() -> Files.createDirectories(list.getParent()));
    Util.ofV(() -> Files.createSymbolicLink(list, target));
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    assertTrue(Files.isSymbolicLink(list));
    assertEquals("[Default Applications]\ntext/plain=viewer.desktop\n", read(target));
  }
  @Test void aDeclarationWithoutIconOrWeightIsNotInEffectAndLeavesWithTheRelease(){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "editor", 2);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    Util.write(pack(), read(pack()).replaceFirst(" weight=\"[0-9]+\"", "").replaceFirst("<icon name=\"[^\"]*\"/>", ""));
    assertEquals(List.of(o2), FileAssociations.desk.inEffect(familyId));
    rig.fa(true).eradicateAll(familyId);
    assertFalse(Files.exists(pack()));
  }
  @Test void aFolderOfTheDeskThatIsNotAbsoluteIsIgnored(){
    var home= System.getProperty("user.home");
    System.setProperty("user.home", rig.root.resolve("user").toString());
    try{
      rig.variables.put("XDG_CONFIG_HOME", "relative");
      Util.write(rig.root.resolve("relative/mime/globs2"), "80:text/x-heavy:*.fassocone\n");
      rig.variables.put("XDG_DATA_DIRS", Path.of("").toAbsolutePath().relativize(rig.root.resolve("relative"))+":"+rig.root.resolve("sys"));
      var list= rig.root.resolve("user/.config/mimeapps.list");
      Util.write(list, "[Default Applications]\napplication/x-fileassociations-fassoctest-fassocone=viewer.desktop\n");
      rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
      assertEquals("[Default Applications]\n", read(list));
      Err.strCmp("[###]weight=\"51\"/><sub-class-of type=\"text/x-fassocone\"/>[###]", read(pack()));
    }
    finally{ System.setProperty("user.home", home); }
  }
  @Test void aFolderOfTheLibraryThatThePersonTurnedIntoALinkStays(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    var folder= home("icons/hicolor/256x256/mimetypes");
    var elsewhere= rig.root.resolve("elsewhere");
    Util.ofV(() -> Files.move(folder, elsewhere));
    Util.ofV(() -> Files.createSymbolicLink(folder, elsewhere));
    assertEquals(1, rig.fa(true).associations(familyId).size());
    rig.fa(true).eradicateAll(familyId);
    assertTrue(Files.isSymbolicLink(folder));
    assertEquals(List.of(), Util.entries(elsewhere));
  }
  @Test void aTypeOfTheDeskIsCoveredOnlyByTheGlobsOfItsExtensions(){
    Util.write(rig.root.resolve("sys/mime/globs2"), "50:text/x-pair:*.fassocone\n50:text/x-pair:*,v\n50:text/x-pair:*xfassoctwo\n");
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var hand= home("applications/userapp-editor-A1B2C3.desktop");
    Util.write(hand, "[Desktop Entry]\nType=Application\nName=editor\nExec=\""+o.program()+"\" %f\nMimeType=text/x-pair;\n");
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    Err.strCmp("[###]MimeType=\n", read(hand));
  }
  @Test void aReleaseWhereTheDeskWouldPickAnEntryOfTheSystemForAProgramOfTheFamilyIdIsNotAble(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    Util.write(rig.root.resolve("sys/applications/editor.desktop"), "[Desktop Entry]\nType=Application\nName=editor\nExec=\""+o.program()+"\" %f\nMimeType=text/x-fassocone;\n");
    var before= rig.snapshot();
    assertEquals("NotAble fassoctest [fassocone] [] [fassocone]", refused(() -> rig.fa(true).releaseExtensions(familyId, List.of(one))));
    assertEquals(before, rig.snapshot());
    Util.write(rig.root.resolve("config/mimeapps.list"), "[Removed Associations]\ntext/x-fassocone=other.desktop;\n");
    assertEquals("NotAble fassoctest [fassocone] [] [fassocone]", refused(() -> rig.fa(true).releaseExtensions(familyId, List.of(one))));
    Util.write(rig.root.resolve("config/mimeapps.list"), "");
    Util.ofV(() -> Files.delete(rig.root.resolve("sys/applications/editor.desktop")));
  }
  @Test void anEntryOfTheLibraryWithDataThatCanNotBeReadIsNotInEffectAndLeavesWithTheRelease(){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "viewer", 2);
    var o3= rig.objective(three, "third", 3);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2, o3), List.of());
    var e1= home("applications/"+entry(o1.program()));
    Util.write(e1, read(e1).replaceFirst("X-FileAssociations-Program=.*", "X-FileAssociations-Program=41"));
    var e2= home("applications/"+entry(o2.program()));
    Util.write(e2, joined(Util.content(e2), new byte[]{(byte)0xff}));
    assertEquals(List.of(o3), rig.fa(true).associations(familyId));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(List.of(), Util.entries(home("applications")).stream().filter(p -> p.getFileName().toString().startsWith("fileassociations_")).toList());
  }
  @Test void theOnlyEntryOfTheFamilyIdDeletedLeavesNothingOfTheFamilyId(){ damaged(e -> Util.ofV(() -> Files.delete(e))); }
  @Test void theOnlyEntryOfTheFamilyIdWithAProgramThatIsNotAPathLeavesNothingOfTheFamilyId(){ damaged(e -> Util.write(e, read(e).replaceFirst("X-FileAssociations-Program=.*", "X-FileAssociations-Program=41"))); }
  @Test void theOnlyEntryOfTheFamilyIdThatCanNotBeDecodedLeavesNothingOfTheFamilyId(){ damaged(e -> Util.write(e, joined(Util.content(e), new byte[]{(byte)0xff}))); }
  private void damaged(java.util.function.Consumer<Path> damage){
    var before= rig.snapshot();
    for (var release : List.of(false, true)){
      var o= rig.objective(one, "editor", 1);
      rig.fa(true).setExtensions(familyId, List.of(o), List.of());
      damage.accept(home("applications/"+entry(o.program())));
      assertEquals(List.of(), rig.fa(true).associations(familyId));
      if (release){ rig.fa(true).releaseExtensions(familyId, List.of(one)); }
      else{ rig.fa(true).eradicateAll(familyId); }
      assertEquals(before, rig.snapshot(), release ? "releaseExtensions" : "eradicateAll");
    }
  }
  @Test void aReleaseWithNoReadableProgramRemovesOnlyWhatTheFamilyIdStoresForTheExtensionsOfTheCallWithTwoPrograms(){ releasedWithNoReadableProgram("viewer"); }
  @Test void aReleaseWithNoReadableProgramRemovesOnlyWhatTheFamilyIdStoresForTheExtensionsOfTheCallWithOneProgram(){ releasedWithNoReadableProgram("editor"); }
  private void releasedWithNoReadableProgram(String secondProgram){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, secondProgram, 2);
    rig.fa(true).setExtensions(familyId, List.of(o2), List.of());
    unreadable(o2);
    var expected= rig.snapshot();
    rig.fa(true).eradicateAll(familyId);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    unreadable(o1);
    unreadable(o2);
    assertEquals(List.of(), rig.fa(true).associations(familyId));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(expected, rig.snapshot());
  }
  @Test void aReleaseOfTheDamagedExtensionRemovesWhatTheFamilyIdStoresForItAndEradicateAllRemovesAll(){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "viewer", 2);
    var before= rig.snapshot();
    rig.fa(true).setExtensions(familyId, List.of(o1), List.of());
    var healthy= rig.snapshot();
    rig.fa(true).eradicateAll(familyId);
    for (var release : List.of(true, false)){
      rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
      unreadable(o2);
      assertEquals(List.of(o1), rig.fa(true).associations(familyId));
      if (release){ rig.fa(true).releaseExtensions(familyId, List.of(two)); }
      else{ rig.fa(true).eradicateAll(familyId); }
      assertEquals(release ? healthy : before, rig.snapshot(), release ? "releaseExtensions" : "eradicateAll");
    }
  }
  @Test void aReleaseOfTheHealthyExtensionKeepsWhatTheFamilyIdStoresForTheDamagedExtension(){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "viewer", 2);
    rig.fa(true).setExtensions(familyId, List.of(o2), List.of());
    unreadable(o2);
    var expected= rig.snapshot();
    rig.fa(true).eradicateAll(familyId);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    unreadable(o2);
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(expected, rig.snapshot());
  }
  private void unreadable(Objective o){
    var e= home("applications/"+entry(o.program()));
    if (Files.exists(e)){ Util.write(e, read(e).replaceFirst("X-FileAssociations-Program=.*", "X-FileAssociations-Program=41")); }
  }
  @Test void aChoiceThatNamesTheDeletedEntryOfTheFamilyIdLeavesWithEradicateAll(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var list= rig.root.resolve("config/mimeapps.list");
    Util.write(list, "[Default Applications]\ntext/plain="+entry(o.program())+";\n");
    Util.ofV(() -> Files.delete(home("applications/"+entry(o.program()))));
    rig.fa(true).eradicateAll(familyId);
    assertEquals("[Default Applications]\n", read(list));
    Util.write(list, "");
  }
  @Test void entriesOfTheLibraryWithNoReadableObjectiveLeaveWithEradicateAll(){
    var before= rig.snapshot();
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "viewer", 2);
    var o3= rig.objective(three, "third", 3);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2, o3), List.of());
    var e1= home("applications/"+entry(o1.program()));
    Util.write(e1, read(e1).replaceFirst("X-FileAssociations-Program=.*", "X-FileAssociations-Program=41"));
    var e2= home("applications/"+entry(o2.program()));
    Util.write(e2, joined(Util.content(e2), new byte[]{(byte)0xff}));
    Util.ofV(() -> Files.delete(home("applications/"+entry(o3.program()))));
    assertEquals(List.of(), rig.fa(true).associations(familyId));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(before, rig.snapshot());
  }
  private static byte[] joined(byte[] a, byte[] b){
    var res= Arrays.copyOf(a, a.length + b.length);
    System.arraycopy(b, 0, res, a.length, b.length);
    return res;
  }
  @Test void theGlobOfATypeOfTheLibraryHasNoCaseSensitiveAttribute(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    Err.strCmp("[###]<glob pattern=\"*.fassocone\" weight=\"51\"/>[###]", read(pack()));
  }
  @Test void typesOfTheLibraryNeverCountEachOther(){
    var o= rig.objective(one, "editor", 1);
    var other= rig.objective(one, "viewer", 2);
    for (var i= 0; i < 3; i += 1){
      rig.fa(true).setExtensions(familyId, List.of(o), List.of());
      rig.fa(true).setExtensions(Rig.otherFamilyId, List.of(other), List.of());
    }
    Err.strCmp("[###]<glob pattern=\"*.fassocone\" weight=\"51\"/><sub-class-of type=\"text/x-fassocone\"/><icon [###]", read(home("mime/packages/fileassociations_fassocother.xml")));
    assertFalse(Files.exists(pack()));
  }
  @Test void aFolderOfTheSystemThatThePersonCanNotReadIsIgnored(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var hidden= rig.root.resolve("sys/applications");
    assertTrue(hidden.toFile().setReadable(false));
    try{ rig.fa(true).releaseExtensions(familyId, List.of(one)); }
    finally{ hidden.toFile().setReadable(true); }
    assertEquals(List.of(), rig.fa(true).associations(familyId));
  }
  @Test void anEntryOfTheSystemThatThePersonCanNotReadIsIgnored(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var hidden= rig.root.resolve("sys/applications/hidden.desktop");
    Util.write(hidden, "[Desktop Entry]\nType=Application\nName=hidden\nExec=\""+o.program()+"\" %f\nMimeType=text/x-fassocone;\n");
    assertTrue(hidden.toFile().setReadable(false));
    try{ rig.fa(true).releaseExtensions(familyId, List.of(one)); }
    finally{ hidden.toFile().setReadable(true); }
    assertEquals(List.of(), rig.fa(true).associations(familyId));
  }
  @Test void aGlobWithARangeOrADotMatchesAsTheDeskMatchesIt(){
    Util.write(rig.root.resolve("sys/mime/globs2"), "50:text/x-range:*.fassoc[n-p]ne\n50:text/x-range:*.fassocon[e]\n50:text/x-any:*.fassoc?ne\n50:text/x-dot:*.fass.c[o]ne\n");
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    Err.strCmp("[###]weight=\"51\"/><sub-class-of type=\"text/x-range\"/><sub-class-of type=\"text/x-any\"/><icon [###]", read(pack()));
  }
  @Test void aCommentOrAShortLineOfTheGlobsIsIgnored(){
    Util.write(rig.root.resolve("sys/mime/globs2"), "#80:text/x-comment:*.fassocone\n80:text/x-short\n50:text/x-fassocone:*.fassocone\n");
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    Err.strCmp("[###]weight=\"51\"/><sub-class-of type=\"text/x-fassocone\"/><icon [###]", read(pack()));
  }
  @Test void theProgramThatOpensAnExtensionFollowsTheChoicesAndTheEntriesOfTheDesk(){
    var list= rig.root.resolve("config/mimeapps.list");
    assertEquals(Optional.of(Path.of("viewer")), rig.opener(one));
    Util.write(list, "[Removed Associations]\ntext/x-fassocone=viewer.desktop;\n");
    assertEquals(Optional.empty(), rig.opener(one));
    Util.write(rig.root.resolve("sys/applications/first.desktop"), "[Desktop Entry]\nType=Application\nName=first\nExec=first %f\n");
    Util.write(rig.root.resolve("sys/applications/second.desktop"), "[Desktop Entry]\nType=Application\nName=second\nExec=second %f\n");
    Util.write(list, "[Added Associations]\ntext/x-fassocone=first.desktop;\n[Default Applications]\ntext/x-fassocone=second.desktop\n");
    assertEquals(Optional.of(Path.of("second")), rig.opener(one));
    Util.write(list, "");
    Util.write(rig.root.resolve("sys/applications/viewer.desktop"), "[Desktop Entry]\nType=Application\nName=Viewer\nExec=viewer %f\nMimeType=Text/X-FassocOne;\n");
    assertEquals(Optional.of(Path.of("viewer")), rig.opener(one));
  }
  @Test void anIndexOfProgramsThatIsNotUtf8IsNotAble(){
    var cache= home("applications/mimeinfo.cache");
    Util.write(cache, new byte[]{'[', 'A', ']', '\n', (byte)0xff, '\n'});
    var before= rig.snapshot();
    assertEquals("NotAble fassoctest [fassocone] ["+cache+"] []", refused(() -> rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of())));
    assertEquals(before, rig.snapshot());
  }
  @Test void aFileThatWouldGetTheSameBytesIsNotWritten(){
    var o1= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o1, rig.objective(two, "editor", 2)), List.of());
    var old= FileTime.fromMillis(946684800000L);
    Util.ofV(() -> Files.setLastModifiedTime(launcher(o1.program()), old));
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(two, "editor", 3)), List.of());
    assertEquals(old, Util.of(() -> Files.getLastModifiedTime(launcher(o1.program()))));
  }
  @Test void eachChangeMakesTheFolderOfTheIconThemeNewer(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    var theme= home("icons/hicolor");
    var later= FileTime.fromMillis(System.currentTimeMillis() + 3_600_000);
    Util.ofV(() -> Files.setLastModifiedTime(theme, later));
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 2)), List.of());
    assertEquals(later.toMillis() + 1000, Util.of(() -> Files.getLastModifiedTime(theme)).toMillis());
  }
  @Test void aPictureOfAnEntryWithoutItsTypeInThePackageEndsTheObjectiveAndLeavesWithTheRelease(){
    var o= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "viewer", 2);
    rig.fa(true).setExtensions(familyId, List.of(o, o2), List.of());
    var e= home("applications/"+entry(o.program()));
    Util.write(e, read(e)+"X-FileAssociations-Picture-fassocthree="+Util.hex(o.picture())+"\n");
    assertEquals(List.of(o2), FileAssociations.desk.inEffect(familyId));
    rig.fa(true).eradicateAll(familyId);
    assertFalse(Files.exists(e));
  }
  @Test void aPackageWithoutTypesIsNotOfTheLibrary(){
    Util.write(pack(), "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<mime-info xmlns=\"http://www.freedesktop.org/standards/shared-mime-info\"/>\n");
    var before= rig.snapshot();
    assertEquals("NotAble fassoctest [fassocone] [] [fassocone]", refused(() -> rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of())));
    assertEquals(before, rig.snapshot());
  }
  @Test void aFolderOfDataWithAPercentSignThatDidNotExistStaysAfterTheLastFamilyIdLeft(){
    var data= rig.root.resolve("new/da%ta");
    rig.variables.put("XDG_DATA_HOME", data.toString());
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var e= data.resolve("applications/"+entry(o.program()));
    var own= data.resolve("fileassociations/fileassociations_fassoctest_"+Util.hash(Util.bytes(o.program())));
    Err.strCmp("[###]\nExec=\""+own.toString().replace("%", "%%")+"\" %f\n[###]", read(e));
    assertEquals(List.of("ran /tmp/a.fassocone"), rig.launched(e, "/tmp/a.fassocone"));
    rig.fa(true).eradicateAll(familyId);
    assertTrue(Files.isDirectory(data));
    assertEquals(List.of(), Util.entries(data));
  }
  @Test void anEmptyListOfFoldersOfDataMeansTheFoldersOfTheSystem(){
    rig.variables.put("XDG_DATA_DIRS", "");
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(new Extension("csv"), "editor", 1)), List.of());
    Err.strCmp("[###]<sub-class-of type=\"text/csv\"/>[###]", read(pack()));
  }
  @Test void settingWhatHoldsEndsWithDoneAlsoWhereTheDeskCanNotBeWritten(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var refreshes= rig.started.size();
    Rig.withReadOnly(home("mime"), () -> rig.fa(true).setExtensions(familyId, List.of(o), List.of()));
    assertEquals(refreshes, rig.started.size());
  }
  @Test void aReleaseThatWouldRemoveAChoiceForATypeOfTheDeskOfAnotherExtensionIsNotAble(){
    Util.write(rig.root.resolve("sys/mime/globs2"), "50:text/x-pair:*.fassocone\n50:text/x-pair:*.fassoctwo\n");
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    Util.write(rig.root.resolve("config/mimeapps.list"), "[Default Applications]\ntext/x-pair="+entry(o.program())+"\n");
    var before= rig.snapshot();
    assertEquals("NotAble fassoctest [fassocone] [] [fassocone]", refused(() -> rig.fa(true).releaseExtensions(familyId, List.of(one))));
    assertEquals(before, rig.snapshot());
    Util.write(rig.root.resolve("config/mimeapps.list"), "");
  }
  @Test void aChangeRemovesTheChoicesForTheTypeOfAnotherFamilyIdThatLosesTheExtension(){
    rig.fa(true).setExtensions(Rig.otherFamilyId, List.of(rig.objective(one, "viewer", 2)), List.of());
    var list= rig.root.resolve("config/mimeapps.list");
    Util.write(list, "[Added Associations]\napplication/x-fileassociations-fassocother-fassocone=viewer.desktop;\ntext/plain=viewer.desktop;\n");
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    assertEquals("[Added Associations]\ntext/plain=viewer.desktop;\n", read(list));
  }
  @Test void anEntryByHandWhoseProgramPathHoldsSignsOfTheDeskIsFound(){
    var program= rig.executable(rig.root.resolve("programs/my pro%g\\ram"));
    var o= new Objective(one, program, rig.picture(1));
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var hand= home("applications/userapp-editor-A1B2C3.desktop");
    Util.write(hand, "[Desktop Entry]\nType=Application\nName=editor\nExec=\""+program.toString().replace("%", "%%").replace("\\", "\\\\\\\\")+"\" %f\nMimeType=text/x-fassocone;text/plain;\n");
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    Err.strCmp("[###]MimeType=text/plain;\n", read(hand));
  }
  @Test void anEntryByHandThatListsATypeOfTheLibraryForAnotherExtensionDoesNotBringThatExtensionIntoTheRelease(){
    Util.write(rig.root.resolve("sys/mime/globs2"), "50:text/x-fassocone:*.fassocone\n50:application/x-fassoc-fassoctwo:*.fassoctwo\n");
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    Util.write(home("applications/userapp-editor-A1B2C3.desktop"), "[Desktop Entry]\nType=Application\nName=editor\nExec=\""+o.program()+"\" %f\nMimeType=application/x-fileassociations-fassoctest-fassoctwo;\n");
    var system= rig.root.resolve("sys/applications/editor.desktop");
    Util.write(system, "[Desktop Entry]\nType=Application\nName=editor\nExec=\""+o.program()+"\" %f\nMimeType=application/x-fassoc-fassoctwo;\n");
    rig.fa(true).eradicateAll(familyId);
    assertEquals(List.of(), rig.fa(true).associations(familyId));
    Util.ofV(() -> Files.delete(system));
  }
  @Test void anEntryWithANameOfTheLibraryButWithoutItsMarkStays(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    var foreign= home("applications/fileassociations_fassoctest_0123456789abcdef.desktop");
    Util.write(foreign, "[Desktop Entry]\nType=Application\nName=foreign\nExec=foreign %f\n");
    rig.fa(true).eradicateAll(familyId);
    assertTrue(Files.exists(foreign));
  }
  @Test void theRefreshIsStillTheLatestAfterItEndedAProgramAndReadItsSidePane(){
    var functions= LinuxAssociations.refreshScript.substring(LinuxAssociations.refreshScript.indexOf('\n') + 1, LinuxAssociations.refreshScript.indexOf("\nqueue="));
    var script= functions+"\nsleep 100 & p=$!\nqueue='"+rig.root.resolve("queue")+"'; ticket='1 2'; echo \"$ticket\" > \"$queue\"\nquitted $p '' 'kill $p'; tree thunar; latest && echo latest\n";
    var p= Util.of(new ProcessBuilder("sh", "-c", script).redirectError(java.lang.ProcessBuilder.Redirect.DISCARD)::start);
    assertEquals("latest\n", new String(Util.of(() -> p.getInputStream().readAllBytes())));
  }
  private String script(String body, String... env){
    var functions= LinuxAssociations.refreshScript.substring(LinuxAssociations.refreshScript.indexOf('\n') + 1, LinuxAssociations.refreshScript.indexOf("\nqueue="));
    var pb= new ProcessBuilder("sh", "-c", functions+"\n"+body).redirectError(java.lang.ProcessBuilder.Redirect.DISCARD);
    for (var i= 0; i < env.length; i += 2){ pb.environment().put(env[i], env[i + 1]); }
    var p= Util.of(pb::start);
    return new String(Util.of(() -> p.getInputStream().readAllBytes()));
  }
  @Test void theSearchForTheFoldersOfAWindowStartsFromTheResolvedHome() throws Exception{
    var real= Files.createDirectories(tmp.resolve("realhome"));
    var link= Files.createSymbolicLink(tmp.resolve("linkhome"), real);
    var sub= Files.createDirectories(real.resolve("work/sub"));
    var bin= Files.createDirectories(tmp.resolve("bin"));
    Util.write(bin.resolve("find"), "#!/bin/sh\necho \"$1\" >> '"+tmp.resolve("searched")+"'\nexec /usr/bin/find \"$@\"\n");
    Files.setPosixFilePermissions(bin.resolve("find"), java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"));
    try (var w= real.getFileSystem().newWatchService()){
      real.register(w, java.nio.file.StandardWatchEventKinds.ENTRY_CREATE);
      sub.register(w, java.nio.file.StandardWatchEventKinds.ENTRY_CREATE);
      var out= script("folders "+ProcessHandle.current().pid(), "HOME", link.toString(), "XDG_CONFIG_HOME", tmp.resolve("config").toString(), "PATH", bin+":"+System.getenv("PATH"));
      assertEquals(sub.toRealPath()+"\n", out);
    }
    assertEquals(real.toRealPath()+"\n", read(tmp.resolve("searched")));
  }
  @Test void anEntryByHandWhoseExecHoldsANulByteIsSkipped(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    Util.write(home("applications/userapp-nul.desktop"), "[Desktop Entry]\nType=Application\nName=nul\nExec=/tmp/a\u0000b %f\nMimeType=text/plain;\n");
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(List.of(), rig.fa(true).associations(familyId));
    Util.ofV(() -> Files.delete(home("applications/userapp-nul.desktop")));
  }
  @Test void onlyRelativeNormalizedLinesOfTheMadeFileAreUsed() throws Exception{
    var outside= Files.createDirectories(tmp.resolve("outside"));
    var up= Files.createDirectories(rig.root.resolve("up"));
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    var made= home("fileassociations/made.txt");
    Util.write(made, read(made)+outside+"\n../../up\n");
    rig.fa(true).eradicateAll(familyId);
    assertTrue(Files.isDirectory(outside));
    assertTrue(Files.isDirectory(up));
  }
  @Test void aSetWhoseFilesAreInPlaceButNotInEffectIsAppliedAgain(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var globs= home("mime/globs2");
    var built= read(globs);
    Util.write(globs, "");
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(built, read(globs));
  }
  @Test void associationsWaitsForTheLock() throws Exception{
    var held= new java.util.concurrent.CountDownLatch(1);
    var release= new java.util.concurrent.CountDownLatch(1);
    var holder= new Thread(() -> FileAssociations.locked(() -> { held.countDown(); try{ return release.await(30, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException e){ throw new Error(e); } }));
    holder.start();
    held.await();
    var reader= new Thread(() -> rig.fa(true).associations(familyId));
    reader.start();
    reader.join(500);
    assertTrue(reader.isAlive());
    release.countDown();
    reader.join();
    holder.join();
  }
  @Test void eachWindowOfAFileManagerOpensAgainOnlyAfterEachOfItsProcessesEndedThroughItsCommandToQuit() throws Exception{
    var program= tmp.resolve("fakefm");
    Files.copy(Path.of("/bin/sh"), program);
    var out= script("for w in one two; do '"+program+"' -c 'while :; do sleep 1; done' $w & sleep 0.2; done; folders(){ arguments $1 | tail -n 1; }; started(){ mine -x fakefm >/dev/null && echo \"$1 started while running\" || echo \"$1 started $3\"; }; quit(){ echo quit; (sleep 6; kill $p) & }; reopened fakefm '' quit");
    assertEquals("quit\nquit\nfakefm started -c\nfakefm started one\ntwo\n", out);
  }
  @Test void aProgramThatTheSessionAlreadyStartedAgainIsNotStartedTwice() throws Exception{
    var program= tmp.resolve("fakedesk");
    Files.copy(Path.of("/bin/sh"), program);
    var out= script("exec 3>&1 >/dev/null; d(){ '"+program+"' -c 'while :; do sleep 1; done' & }; d; started(){ echo started >&3; }; bySession(){ d; sleep 0.5; kill $p; }; alone(){ kill $p; }; restarted fakedesk '' bySession; echo next >&3; restarted fakedesk '' alone");
    assertEquals("next\nstarted\n", out);
  }
  private String quitting(String body) throws Exception{
    var program= tmp.resolve("fakeprog");
    Files.copy(Path.of("/bin/sh"), program);
    var bin= Files.createDirectories(tmp.resolve("bin"));
    Util.write(bin.resolve("dbus-send"), "#!/bin/sh\necho \"   uint32 $(cat '"+tmp.resolve("owner")+"' 2>/dev/null)\"\n");
    Files.setPosixFilePermissions(bin.resolve("dbus-send"), java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"));
    return script("d='"+tmp+"'; '"+program+"' -c 'while :; do sleep 1; done' & p=$!\n"+body+"\nquitted $p org.example.Fake quit; cat \"$d/log\"", "PATH", bin+":"+System.getenv("PATH"));
  }
  @Test void aQuitIsSentOnlyOnceTheProgramOwnsItsBusName() throws Exception{
    var out= quitting("echo 0 > $d/step; quit(){ echo \"quit at step $(cat $d/step)\" >> $d/log; kill $p; }; (sleep 1; echo 1 > $d/step; echo $p > $d/owner) &");
    assertEquals("quit at step 1\n", out);
  }
  @Test void aQuitThatFailsIsSentAgainOnlyOnceTheProgramOwnsItsBusNameAgain() throws Exception{
    var out= quitting("echo $p > $d/owner; n=0; quit(){ n=$((n+1)); echo \"quit $n, owner $(cat $d/owner)\" >> $d/log; [ $n = 1 ] || { kill $p; return 0; }; : > $d/owner; (sleep 1; echo $p > $d/owner) & return 1; }");
    Err.strCmp("quit 1, owner [###]\nquit 2, owner [###]\n", out);
  }
  @Test void plasmashellStartsAgainAlsoAfterManyRefreshesCloseTogether(){
    var out= script("exec 3>&1 >/dev/null; nudge(){ :; }; reopened(){ :; }; restarted(){ :; }; forget(){ :; }; mine(){ [ \"$2\" = plasmashell ] && echo 4242; }; quitted(){ echo \"quit $1 $2\" >&3; }; systemctl(){ echo \"systemctl $*\" >&3; [ \"$2\" = is-active ] && echo active; }; refresh x");
    assertEquals("systemctl --user is-active plasma-plasmashell.service\nquit 4242 org.kde.StatusNotifierHost-4242\nsystemctl --user reset-failed plasma-plasmashell.service\nsystemctl --user start plasma-plasmashell.service\n", out);
  }
  @Test void onlyTheDeepestWatchedFoldersOpenAgain() throws Exception{
    var home= Files.createDirectories(tmp.resolve("home"));
    var outer= Files.createDirectories(home.resolve("fa"));
    var middle= Files.createDirectories(outer.resolve("sub"));
    var deepest= Files.createDirectories(middle.resolve("subsub"));
    var other= Files.createDirectories(home.resolve("fb"));
    try (var w= home.getFileSystem().newWatchService()){
      for (var d : List.of(outer, middle, deepest, other)){ d.register(w, java.nio.file.StandardWatchEventKinds.ENTRY_CREATE); }
      var out= script("folders "+ProcessHandle.current().pid(), "HOME", home.toString(), "XDG_CONFIG_HOME", tmp.resolve("config").toString());
      assertEquals(List.of(deepest.toRealPath().toString(), other.toRealPath().toString()), out.lines().sorted().toList());
    }
  }
  @Test void theRefreshLocksItsRuntimeFolderEvenWithAHomeThatCanNotBeOpened() throws Exception{
    var first= LinuxAssociations.refreshScript.substring(0, LinuxAssociations.refreshScript.indexOf('\n') + 1);
    var pb= new ProcessBuilder("sh", "-c", first+"flock 9 && touch '"+tmp.resolve("locked")+"'\n");
    pb.environment().put("HOME", tmp.resolve("missing").toString());
    pb.environment().put("XDG_RUNTIME_DIR", tmp.toString());
    Util.of(pb::start).waitFor();
    assertTrue(Files.exists(tmp.resolve("locked")));
  }
  @Test void theSearchStopsOnceEveryFolderIsFound() throws Exception{
    var root= Files.createDirectories(tmp.resolve("root/a/b"));
    var bin= Files.createDirectories(tmp.resolve("bin"));
    var inode= Files.getAttribute(root, "unix:ino").toString();
    var dev= Util.of(() -> new ProcessBuilder("stat", "-c", "%d", tmp.resolve("root").toString()).start().inputReader().readLine());
    Util.write(bin.resolve("find"), "#!/bin/sh\necho '"+inode+" "+dev+" "+root+"'\nexec sleep 100\n");
    Files.setPosixFilePermissions(bin.resolve("find"), java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"));
    var t0= System.nanoTime();
    var out= script("me=$(id -u); found '"+tmp.resolve("root")+"' x "+inode, "PATH", bin+":"+System.getenv("PATH"));
    assertEquals(inode+" "+dev+" "+root+"\n", out);
    assertTrue(System.nanoTime() - t0 < 30_000_000_000L);
  }
  @Test void eachSettingThatANudgeFlipsEndsAtTheValueOfThePerson(){
    var functions= LinuxAssociations.refreshScript.substring(LinuxAssociations.refreshScript.indexOf('\n') + 1, LinuxAssociations.refreshScript.indexOf("\nqueue="));
    var fakes= """
      D='%s'
      path(){ case "$1" in org.gtk.gtk4.Settings.FileChooser) echo /org/gtk/gtk4/settings/file-chooser/;; org.gtk.Settings.FileChooser) echo /org/gtk/settings/file-chooser/;; org.mate.caja.preferences) echo /org/mate/caja/preferences/;; org.gnome.shell.extensions.ding) echo /org/gnome/shell/extensions/ding/;; io.elementary.files.preferences) echo /io/elementary/files/preferences/;; *) return 1;; esac; }
      fallback(){ case "$1 $2" in "io.elementary.files.preferences show-local-thumbnails") echo true;; *" show-hidden"|*" show-backup-files"|*" show-link-emblem") echo false;; *) return 1;; esac; }
      stored(){ echo "$D/$(echo "$1" | tr / _)"; }
      gsettings(){
        case "$1" in
          list-schemas) for s in org.gtk.gtk4.Settings.FileChooser org.gtk.Settings.FileChooser org.mate.caja.preferences org.gnome.shell.extensions.ding io.elementary.files.preferences; do echo "$s $(path $s)"; done;;
          get) fallback "$2" "$3" >/dev/null || return 1; f=$(stored "$(path "$2")$3"); if [ -f "$f" ]; then cat "$f"; else fallback "$2" "$3"; fi;;
          set) echo "$4" > "$(stored "$(path "$2")$3")"; echo "set $2 $3" >> "$D/written";;
          reset) rm -f "$(stored "$(path "$2")$3")";;
        esac
      }
      dconf(){ f=$(stored "$2"); [ -f "$f" ] && cat "$f"; }
      sleep(){ :; }
      mkdir "$D/bin"; printf '#!/bin/sh\n' > "$D/bin/dbus-send"; chmod +x "$D/bin/dbus-send"; PATH="$D/bin:$PATH"
      gdbus(){ case "$1" in introspect) printf 'node /org/gnome/Nautilus/window {\n  node 1 {\n  };\n  node 3 {\n  };\n};\n';; call) echo "$*" >> "$D/written"; case "$*" in *Actions.List*) [ -n "$noreload" ] || echo "(['close', 'reload'],)";; *Actions.Activate*) [ -z "$writeback" ] || gsettings set org.mate.caja.preferences show-backup-files true;; esac;; esac; }
      """;
    var keys= List.of("org.gtk.gtk4.Settings.FileChooser show-hidden", "org.gtk.Settings.FileChooser show-hidden", "org.mate.caja.preferences show-backup-files", "org.gnome.shell.extensions.ding show-link-emblem", "io.elementary.files.preferences show-local-thumbnails");
    var report= String.join("", keys.stream().map(k -> "set -- "+k+"; echo \"$(gsettings get $1 $2) $([ -f \"$(stored \"$(path $1)$2\")\" ] && echo set || echo unset)\"\n").toList());
    for (var start: List.of("", "gsettings set org.gtk.gtk4.Settings.FileChooser show-hidden true; gsettings set org.gtk.Settings.FileChooser show-hidden true; gsettings set org.mate.caja.preferences show-backup-files true; gsettings set org.gnome.shell.extensions.ding show-link-emblem true; gsettings set io.elementary.files.preferences show-local-thumbnails false\n",
        "gsettings set org.gtk.gtk4.Settings.FileChooser show-hidden false; gsettings set org.gtk.Settings.FileChooser show-hidden false; gsettings set org.mate.caja.preferences show-backup-files false; gsettings set org.gnome.shell.extensions.ding show-link-emblem false; gsettings set io.elementary.files.preferences show-local-thumbnails true\n",
        "writeback=1\n", "noreload=1\n")){
      var dir= Util.of(() -> Files.createTempDirectory(rig.root, "dconf"));
      var script= functions+"\n"+fakes.formatted(dir)+start+report+"rm -f \"$D/written\"; nudge >/dev/null\n"+report+"cat \"$D/written\"\n";
      var p= Util.of(new ProcessBuilder("sh", "-c", script).redirectError(java.lang.ProcessBuilder.Redirect.DISCARD)::start);
      var lines= new String(Util.of(() -> p.getInputStream().readAllBytes())).lines().toList();
      assertEquals(lines.subList(0, 5), lines.subList(5, 10));
      var written= lines.subList(10, lines.size());
      var reload= !start.startsWith("noreload");
      assertEquals(reload ? List.of() : List.of("set org.gtk.gtk4.Settings.FileChooser show-hidden"), written.stream().filter(l -> l.contains("show-hidden")).toList());
      assertEquals(reload ? List.of(1, 3) : List.of(), written.stream().filter(l -> l.contains("org.gtk.Actions.Activate reload")).map(l -> Integer.parseInt(l.replaceAll(".*/window/([0-9]+) .*", "$1"))).toList());
    }
  }
  @Test void typeNamesInUppercaseInTheGlobsAndInTheChoicesAreTheSameTypes(){
    Util.write(rig.root.resolve("sys/mime/globs2"), "50:Text/X-FassocOne:*.fassocone\n");
    var list= rig.root.resolve("config/mimeapps.list");
    Util.write(list, "[Added Associations]\nApplication/X-FileAssociations-Fassoctest-Fassocone=viewer.desktop;\ntext/plain=viewer.desktop;\n");
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    assertEquals("[Added Associations]\ntext/plain=viewer.desktop;\n", read(list));
    Err.strCmp("[###]<sub-class-of type=\"text/x-fassocone\"/>[###]", read(pack()));
  }
  @Test void spacesAroundTheEqualSignOfAChoiceAreTheSameChoice(){
    var list= rig.root.resolve("config/mimeapps.list");
    Util.write(list, "[Added Associations]\napplication/x-fileassociations-fassoctest-fassocone = viewer.desktop;\ntext/plain=viewer.desktop;\n");
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    assertEquals("[Added Associations]\ntext/plain=viewer.desktop;\n", read(list));
  }
  @Test void aListOfChoicesNamedAfterTheDeskIsEdited(){
    rig.variables.put("XDG_CURRENT_DESKTOP", "X-Test");
    var list= rig.root.resolve("config/x-test-mimeapps.list");
    Util.write(list, "[Added Associations]\napplication/x-fileassociations-fassoctest-fassocone=viewer.desktop;\n");
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    assertEquals("[Added Associations]\n", read(list));
  }
  @Test void aTypeInUppercaseInAnEntryByHandIsRemovedByTheRelease(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var hand= home("applications/userapp-editor-A1B2C3.desktop");
    Util.write(hand, "[Desktop Entry]\nType=Application\nName=editor\nExec=\""+o.program()+"\" %f\nMimeType=Text/X-FassocOne;text/plain;\n");
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    Err.strCmp("[###]MimeType=text/plain;\n", read(hand));
  }
  @Test void aProgramWhosePathHoldsAQuoteStartsFromTheLauncher(){
    var program= rig.executable(rig.root.resolve("programs/it's"));
    var o= new Objective(one, program, rig.picture(1));
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(List.of("ran /tmp/a.fassocone"), rig.launched(home("applications/"+entry(program)), "/tmp/a.fassocone"));
  }
  @Test void theIconsOfAnotherFamilyIdStayWhenTheFamilyIdLosesAnotherExtension(){
    rig.fa(true).setExtensions(Rig.otherFamilyId, List.of(rig.objective(one, "viewer", 2), rig.objective(two, "viewer", 3)), List.of());
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    var kept= "fileassociations_fassocother_fassoctwo_"+Util.hash(Rig.png(3, 256));
    assertTrue(Files.isRegularFile(home("icons/hicolor/256x256/mimetypes/"+kept+".png")));
  }
  @Test void aPackageOfThePersonKeepsTheDatabaseOfTypesAfterTheLastFamilyIdLeft(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    Util.write(home("mime/packages/person.xml"), "<?xml version=\"1.0\"?>\n<mime-info xmlns=\"http://www.freedesktop.org/standards/shared-mime-info\"><mime-type type=\"text/x-person\"><glob pattern=\"*.person\"/></mime-type></mime-info>\n");
    rig.fa(true).eradicateAll(familyId);
    assertTrue(Files.isRegularFile(home("mime/globs2")));
  }
  @Test void aChoiceOfAnEntryOfTheFamilyIdThatIsNotInEffectLeavesWithEradicateAll(){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "viewer", 2);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    Util.ofV(() -> Files.delete(launcher(o2.program())));
    var list= rig.root.resolve("config/mimeapps.list");
    Util.write(list, "[Added Associations]\ntext/plain="+entry(o2.program())+";\n");
    rig.fa(true).eradicateAll(familyId);
    assertEquals("[Added Associations]\n", read(list));
  }
  @Test void aFolderIsNoProgram(){
    var folder= rig.root.resolve("programs/folder");
    Util.ofV(() -> Files.createDirectories(folder));
    assertEquals("NoProgram fassoctest "+folder, refused(() -> rig.fa(true).setExtensions(familyId, List.of(new Objective(one, folder, rig.picture(1))), List.of())));
  }
}
