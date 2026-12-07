package fileassociations;

import static fileassociations.Rig.family;
import static fileassociations.Rig.one;
import static fileassociations.Rig.three;
import static fileassociations.Rig.two;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class LinuxTest{
  @TempDir Path tmp;
  Rig rig;
  @BeforeEach void desk(){ rig = new Rig(tmp); }
  @AfterEach void restored(){ rig.close(); }
  private Path home(String file){ return rig.root.resolve("home").resolve(file); }
  private static String hex(Path p){ return HexFormat.of().formatHex(p.toString().getBytes(StandardCharsets.UTF_8)); }
  private static String hash(Path program){ return Util.hash(program.toString().getBytes(StandardCharsets.UTF_8)); }
  private String read(Path file){ return Util.of(() -> Files.readString(file)); }
  private List<String> icons(){
    return LinuxAssociations.sizes.stream().flatMap(s -> Util.entries(home("icons/hicolor/"+s+"x"+s+"/mimetypes")).stream()).map(p -> rig.root.relativize(p).toString()).sorted().toList();
  }
  private String refused(Runnable call){ return assertThrows(IllegalStateException.class, call::run).getMessage(); }
  @Test void oneHiddenEntryForEachProgramNamedAfterTheFamilyId(){
    if (!Util.isLinux()){ return; }
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "editor", 2);
    var o3= rig.objective(three, "my viewer", 3);
    rig.fa(true).setExtensions(family, List.of(o1, o2, o3), List.of());
    assertEquals("""
[Desktop Entry]
Type=Application
Name=fassoctest
NoDisplay=true
Exec="%s" %%f
Terminal=false
MimeType=application/x-fassoctest-fassocone;application/x-fassoctest-fassoctwo;
X-FileAssociations-Program=%s
X-FileAssociations-Picture-fassocone=%s
X-FileAssociations-Picture-fassoctwo=%s
""".formatted(home("fileassociations/fassoctest-"+hash(o1.program())), hex(o1.program()), hex(o1.picture()), hex(o2.picture())), read(home("applications/fassoctest-"+hash(o1.program())+".desktop")));
    assertEquals("#!/bin/sh\nexec '"+o1.program()+"' \"$@\"\n", read(home("fileassociations/fassoctest-"+hash(o1.program()))));
    Err.strCmp("[###]MimeType=application/x-fassoctest-fassocthree;\n[###]", read(home("applications/fassoctest-"+hash(o3.program())+".desktop")));
    assertEquals(List.of("ran /tmp/it's here.fassocthree"), rig.launched(home("applications/fassoctest-"+hash(o3.program())+".desktop"), "/tmp/it's here.fassocthree"));
  }
  @Test void theTypeOfAnExtensionWeighsMoreThanTheTypesOfTheDeskAndInheritsFromThem(){
    if (!Util.isLinux()){ return; }
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(family, List.of(o), List.of());
    var icon= "fassoctest-fassocone-"+Util.hash(Rig.png(1, 256));
    assertEquals("""
<?xml version="1.0" encoding="UTF-8"?>
<mime-info xmlns="http://www.freedesktop.org/standards/shared-mime-info">
  <mime-type type="application/x-fassoctest-fassocone"><glob pattern="*.fassocone" weight="51"/><sub-class-of type="text/x-fassocone"/><icon name="%s"/><generic-icon name="%s"/></mime-type>
</mime-info>
""".formatted(icon, icon), read(home("mime/packages/fassoctest.xml")));
    assertTrue(read(home("mime/globs2")).contains("51:application/x-fassoctest-fassocone:*.fassocone\n"));
  }
  @Test void theIconIsInEachSizeAndAChangedPictureKeepsTheEarlierNameUntilTheNextChange(){
    if (!Util.isLinux()){ return; }
    var first= "fassoctest-fassocone-"+Util.hash(Rig.png(1, 256));
    var second= "fassoctest-fassocone-"+Util.hash(Rig.png(2, 256));
    var third= "fassoctest-fassocone-"+Util.hash(Rig.png(3, 256));
    rig.fa(true).setExtensions(family, List.of(rig.objective(one, "editor", 1)), List.of());
    assertEquals(names(first), icons());
    LinuxAssociations.sizes.forEach(s -> assertArrayEquals(Rig.png(1, s), Util.of(() -> Files.readAllBytes(home("icons/hicolor/"+s+"x"+s+"/mimetypes/"+first+".png")))));
    rig.fa(true).setExtensions(family, List.of(rig.objective(one, "editor", 2)), List.of());
    assertEquals(names(first, second), icons());
    assertArrayEquals(Rig.png(2, 48), Util.of(() -> Files.readAllBytes(home("icons/hicolor/48x48/mimetypes/"+first+".png"))));
    rig.fa(true).setExtensions(family, List.of(rig.objective(one, "editor", 3)), List.of());
    assertEquals(names(second, third), icons());
  }
  private static List<String> names(String... icons){
    return LinuxAssociations.sizes.stream().flatMap(s -> List.of(icons).stream().map(n -> "home/icons/hicolor/"+s+"x"+s+"/mimetypes/"+n+".png")).sorted().toList();
  }
  @Test void aChoiceForTheTypeOfTheFamilyThatNamesAnotherProgramIsRemoved(){
    if (!Util.isLinux()){ return; }
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(family, List.of(o), List.of());
    var entry= "fassoctest-"+hash(o.program())+".desktop";
    var config= rig.root.resolve("config/mimeapps.list");
    Util.write(config, "[Default Applications]\ntext/plain=viewer.desktop\napplication/x-fassoctest-fassocone=viewer.desktop\n[Added Associations]\napplication/x-fassoctest-fassocone="+entry+";\n");
    assertEquals(List.of(), rig.fa(true).associations(family));
    rig.fa(true).setExtensions(family, List.of(o), List.of());
    assertEquals("[Default Applications]\ntext/plain=viewer.desktop\n[Added Associations]\napplication/x-fassoctest-fassocone="+entry+";\n", read(config));
    assertEquals(List.of(o), rig.fa(true).associations(family));
  }
  @Test void aChoiceThatCanNotBeChangedIsNotAble(){
    if (!Util.isLinux()){ return; }
    var etc= rig.root.resolve("etc/mimeapps.list");
    Util.write(etc, "[Default Applications]\napplication/x-fassoctest-fassocone=viewer.desktop\n");
    var before= rig.snapshot();
    withReadOnly(etc, () -> assertEquals("NotAble fassoctest [fassocone] ["+etc+"] []", refused(() -> rig.fa(true).setExtensions(family, List.of(), List.of(rig.objective(one, "editor", 1))))));
    assertEquals(before, rig.snapshot());
    assertEquals(List.of(), rig.asked);
  }
  @Test void aTypeOfTheHighestWeightIsNotAble(){
    if (!Util.isLinux()){ return; }
    Util.write(rig.root.resolve("sys/mime/globs2"), "100:text/x-top:*.fassocthree\n");
    assertEquals("NotAble fassoctest [fassocthree] [] [fassocthree]", refused(() -> rig.fa(true).setExtensions(family, List.of(rig.objective(three, "editor", 1)), List.of())));
  }
  @Test void aFolderThatCanNotBeWrittenIsNotAble(){
    if (!Util.isLinux()){ return; }
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(family, List.of(o), List.of());
    var apps= home("applications");
    var before= rig.snapshot();
    withReadOnly(apps, () -> {
      assertEquals("NotAble fassoctest [fassoctwo] ["+apps+"] []", refused(() -> rig.fa(true).setExtensions(family, List.of(rig.objective(two, "editor", 2)), List.of())));
      assertEquals("NotAble fassoctest [fassocone] ["+apps+"] []", refused(() -> rig.fa(true).eradicateAll(family)));
    });
    assertEquals(before, rig.snapshot());
  }
  private static void withReadOnly(Path p, Runnable body){
    assertTrue(p.toFile().setWritable(false));
    try{
      assertFalse(Files.isWritable(p), "This test needs a user that the permission denies: run the tests as a normal user, not as root.");
      body.run();
    }
    finally{ p.toFile().setWritable(true); }
  }
  @Test void releasingRemovesTheChoicesOfThePersonForTheProgramsOfTheFamilyId(){
    if (!Util.isLinux()){ return; }
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "viewer", 2);
    rig.fa(true).setExtensions(family, List.of(o1, o2), List.of());
    var editor= "fassoctest-"+hash(o1.program())+".desktop";
    var viewer= "fassoctest-"+hash(o2.program())+".desktop";
    var config= rig.root.resolve("config/mimeapps.list");
    Util.write(config, "[Default Applications]\ntext/x-fassocone="+editor+"\ntext/plain="+editor+";"+viewer+";other.desktop;\n[Added Associations]\ntext/x-fassocone="+viewer+";other.desktop;\n");
    rig.fa(true).releaseExtensions(family, List.of(one));
    assertEquals("[Default Applications]\ntext/plain="+viewer+";other.desktop;\n[Added Associations]\ntext/x-fassocone=other.desktop;\n", read(config));
    rig.fa(true).eradicateAll(family);
    assertEquals("[Default Applications]\ntext/plain=other.desktop;\n[Added Associations]\ntext/x-fassocone=other.desktop;\n", read(config));
  }
  @Test void aDeclarationInUppercaseIsKeptByACommitAndRemovedByItsRelease(){
    if (!Util.isLinux()){ return; }
    var o2= rig.objective(two, "editor", 2);
    rig.fa(true).setExtensions(family, List.of(o2), List.of());
    var entry= home("applications/fassoctest-"+hash(o2.program())+".desktop");
    var pack= home("mime/packages/fassoctest.xml");
    var upper= "  <mime-type type=\"application/x-fassoctest-FASSOCONE\"><glob pattern=\"*.FASSOCONE\" weight=\"60\" case-sensitive=\"true\"/><icon name=\"fassoctest-FASSOCONE-0123456789abcdef\"/></mime-type>\n";
    Util.write(pack, read(pack).replace("</mime-info>", upper+"</mime-info>"));
    Util.write(entry, read(entry).replace("MimeType=", "MimeType=application/x-fassoctest-FASSOCONE;")+"X-FileAssociations-Picture-FASSOCONE="+hex(rig.picture(1))+"\n");
    var o3= rig.objective(three, "editor", 3);
    rig.fa(true).setExtensions(family, List.of(o3), List.of());
    Err.strCmp("[###]"+upper+"[###]", read(pack));
    Err.strCmp("[###]MimeType=application/x-fassoctest-FASSOCONE;application/x-fassoctest-fassocthree;application/x-fassoctest-fassoctwo;\n[###]", read(entry));
    rig.fa(true).releaseExtensions(family, List.of(one));
    assertFalse(read(pack).contains("FASSOCONE"));
    assertFalse(read(entry).toLowerCase().contains("fassocone"));
    assertEquals(List.of(o3, o2), rig.fa(true).associations(family));
  }
  @Test void releasingRemovesTheChoicesForADeskTypeOfTheExtensionInUppercase(){
    if (!Util.isLinux()){ return; }
    Util.write(rig.root.resolve("sys/mime/globs2"), "50:text/x-fassocone:*.fassocone\n50:text/x-upper:*.FASSOCONE:cs\n50:text/plain:*.txt\n");
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(family, List.of(o), List.of());
    Err.strCmp("[###]<sub-class-of type=\"text/x-fassocone\"/><sub-class-of type=\"text/x-upper\"/>[###]", read(home("mime/packages/fassoctest.xml")));
    var config= rig.root.resolve("config/mimeapps.list");
    Util.write(config, "[Added Associations]\ntext/x-upper=fassoctest-"+hash(o.program())+".desktop;\ntext/plain=other.desktop;\n");
    rig.fa(true).releaseExtensions(family, List.of(one));
    assertEquals("[Added Associations]\ntext/plain=other.desktop;\n", read(config));
  }
  @Test void releasingRemovesTheEntriesThePersonMadeByHandForAProgramOfTheFamilyId(){
    if (!Util.isLinux()){ return; }
    var o1= rig.objective(one, "my editor", 1);
    rig.fa(true).setExtensions(family, List.of(o1, rig.objective(two, "my editor", 2)), List.of());
    var exec= "Exec=\""+o1.program()+"\" %f\n";
    var both= home("applications/userapp-editor-A1B2C3.desktop");
    var only= home("applications/userapp-editor-D4E5F6.desktop");
    var other= home("applications/userapp-viewer-G7H8I9.desktop");
    Util.write(both, "[Desktop Entry]\nType=Application\nName=editor\n"+exec+"MimeType=text/x-fassocone;text/plain;\nNoDisplay=true\n");
    Util.write(only, "[Desktop Entry]\nType=Application\nName=editor\n"+exec+"MimeType=text/x-fassocone;\nNoDisplay=true\n");
    Util.write(other, "[Desktop Entry]\nType=Application\nName=viewer\nExec=/usr/bin/viewer %f\nMimeType=text/x-fassocone;\n");
    var config= rig.root.resolve("config/mimeapps.list");
    Util.write(config, "[Default Applications]\ntext/x-fassocone=userapp-editor-D4E5F6.desktop\ntext/plain=userapp-editor-A1B2C3.desktop\n");
    rig.fa(true).releaseExtensions(family, List.of(one));
    assertFalse(Files.exists(only));
    assertEquals("[Desktop Entry]\nType=Application\nName=editor\n"+exec+"MimeType=text/plain;\nNoDisplay=true\n", read(both));
    assertTrue(Files.exists(other));
    assertEquals("[Default Applications]\ntext/plain=userapp-editor-A1B2C3.desktop\n", read(config));
    rig.fa(true).eradicateAll(family);
    assertFalse(Files.exists(both));
    assertTrue(Files.exists(other));
    assertEquals("[Default Applications]\n", read(config));
  }
  @Test void onKdeEachChangeRebuildsTheDatabaseOfProgramsOfThatPlasma(){
    if (!Util.isLinux()){ return; }
    var desk= LinuxAssociations.env;
    var real= LinuxAssociations.run;
    var ran= new java.util.ArrayList<String>();
    try{
      for (var version : List.of("5", "6")){
        LinuxAssociations.env = k -> k.equals("XDG_CURRENT_DESKTOP") ? "KDE" : k.equals("KDE_SESSION_VERSION") ? version : desk.apply(k);
        LinuxAssociations.run = c -> { ran.add(c.getFirst()); if (c.getFirst().equals("update-mime-database")){ real.accept(c); } };
        var o= rig.objective(one, "editor", Integer.parseInt(version));
        rig.fa(true).setExtensions(family, List.of(o), List.of());
        assertEquals(List.of(o), rig.fa(true).associations(family));
        rig.fa(true).releaseExtensions(family, List.of(one));
        rig.fa(true).setExtensions(family, List.of(o), List.of());
        rig.fa(true).eradicateAll(family);
      }
      assertEquals(List.of("update-mime-database", "update-mime-database", "kbuildsycoca5", "update-mime-database", "kbuildsycoca5",
        "update-mime-database", "update-mime-database", "kbuildsycoca5", "update-mime-database", "kbuildsycoca5",
        "update-mime-database", "update-mime-database", "kbuildsycoca6", "update-mime-database", "kbuildsycoca6",
        "update-mime-database", "update-mime-database", "kbuildsycoca6", "update-mime-database", "kbuildsycoca6"), ran);
      ran.clear();
      rig.fa(true).eradicateAll(family);
      assertEquals(List.of(), ran);
    }
    finally{
      LinuxAssociations.env = desk;
      LinuxAssociations.run = real;
    }
  }
  @Test void onDesksOtherThanKdeNoDatabaseOfProgramsIsRebuilt(){
    if (!Util.isLinux()){ return; }
    var real= LinuxAssociations.run;
    var ran= new java.util.ArrayList<String>();
    try{
      LinuxAssociations.run = c -> { ran.add(c.getFirst()); real.accept(c); };
      rig.fa(true).setExtensions(family, List.of(rig.objective(one, "editor", 1)), List.of());
      rig.fa(true).eradicateAll(family);
      assertEquals(List.of("update-mime-database", "update-mime-database", "update-mime-database"), ran);
    }
    finally{ LinuxAssociations.run = real; }
  }
  @Test void aToolOfTheDeskThatFailsIsABrokenEnvironment(){
    if (!Util.isLinux()){ return; }
    assertEquals("Broken Environment", assertThrows(Error.class, () -> LinuxAssociations.req(List.of("false"))).getMessage());
    assertEquals("Broken Environment", assertThrows(Error.class, () -> LinuxAssociations.req(List.of(rig.root.resolve("missing").toString()))).getMessage());
  }
  @Test void theIndexOfProgramsGetsAndLosesOnlyTheLinesOfTheLibrary(){
    if (!Util.isLinux()){ return; }
    var o= rig.objective(two, "editor", 1);
    var cache= home("applications/mimeinfo.cache");
    var line= "application/x-fassoctest-fassoctwo=fassoctest-"+hash(o.program())+".desktop;\n";
    Util.write(home("applications/other.desktop"), "[Desktop Entry]\nMimeType=text/x-other;\n");
    rig.fa(true).setExtensions(family, List.of(o), List.of());
    assertEquals("[MIME Cache]\n"+line+"text/x-other=other.desktop;\n", read(cache));
    rig.fa(true).eradicateAll(family);
    assertFalse(Files.exists(cache));
    Util.write(cache, "[MIME Cache]\ntext/x-other=other.desktop;\n");
    rig.fa(true).setExtensions(family, List.of(o), List.of());
    assertEquals("[MIME Cache]\n"+line+"text/x-other=other.desktop;\n", read(cache));
    rig.fa(true).eradicateAll(family);
    assertEquals("[MIME Cache]\ntext/x-other=other.desktop;\n", read(cache));
  }
  @Test void whatTheDeskHadBeforeIsThereAfterTheLastFamilyIdLeft(){
    if (!Util.isLinux()){ return; }
    var files= List.of(home("mime/mime.cache"), home("mime/globs2"), home("applications/mimeinfo.cache"));
    files.forEach(f -> Util.write(f, ""));
    var folders= List.of(home("mime/packages"), home("mime/application"), home("icons/hicolor"));
    folders.forEach(Util::dirs);
    rig.fa(true).setExtensions(family, List.of(rig.objective(two, "editor", 1)), List.of());
    assertTrue(Files.exists(home("fileassociations.made")));
    rig.fa(true).eradicateAll(family);
    files.forEach(f -> assertTrue(Files.isRegularFile(f), f.toString()));
    folders.forEach(d -> assertTrue(Files.isDirectory(d), d.toString()));
    assertEquals(List.of(), Util.entries(home("icons/hicolor")));
    assertFalse(Files.exists(home("fileassociations.made")));
  }
}
