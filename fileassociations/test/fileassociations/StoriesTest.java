package fileassociations;

import static fileassociations.Rig.family;
import static fileassociations.Rig.one;
import static fileassociations.Rig.otherFamily;
import static fileassociations.Rig.three;
import static fileassociations.Rig.two;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.fail;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import fileassociations.MacAssociations.Declared;

final class StoriesTest{
  @TempDir Path tmp;
  Rig rig;
  @BeforeEach void desk(){ rig = new Rig(tmp); }
  @AfterEach void restored(){ rig.close(); }
  private String refused(FileAssociations fa, List<Objective> silent, List<Objective> asked){
    return assertThrows(IllegalStateException.class, () -> fa.setExtensions(family, silent, asked)).getMessage();
  }
  @Test void aRefusedQuestionChangesNothing(){
    var o1= rig.objective(one, "editor", 0x112233);
    var o2= rig.objective(two, "editor", 0x445566);
    var before= rig.snapshot();
    assertEquals("Refused fassoctest [fassoctwo]", refused(rig.fa(false), List.of(o1), List.of(o2)));
    assertEquals(List.of(List.of(o2)), rig.asked);
    assertEquals(before, rig.snapshot());
    assertEquals(List.of(), rig.fa(false).associations(family));
  }
  @Test void aGivenPermissionAppliesBothLists(){
    var o1= rig.objective(one, "editor", 0x112233);
    var o2= rig.objective(two, "editor", 0x445566);
    rig.fa(true).setExtensions(family, List.of(o1), List.of(o2));
    assertEquals(List.of(List.of(o2)), rig.asked);
    assertEquals(List.of(o1, o2), rig.fa(true).associations(family));
  }
  @Test void anObjectiveThatHoldsIsNotAsked(){
    var o1= rig.objective(one, "editor", 0x112233);
    var o2= rig.objective(two, "editor", 0x445566);
    rig.fa(true).setExtensions(family, List.of(o2), List.of());
    rig.fa(false).setExtensions(family, List.of(o1), List.of(o2));
    assertEquals(List.of(), rig.asked);
    assertEquals(List.of(o1, o2), rig.fa(true).associations(family));
  }
  @Test void aSecondEqualCallChangesNothingAndRefreshesNothing(){
    var o1= rig.objective(one, "editor", 0x112233);
    rig.fa(true).setExtensions(family, List.of(), List.of(o1));
    var before= rig.snapshot();
    var refreshes= refreshes();
    rig.fa(false).setExtensions(family, List.of(), List.of(o1));
    assertEquals(before, rig.snapshot());
    assertEquals(refreshes, refreshes());
    assertEquals(List.of(List.of(o1)), rig.asked);
  }
  private int refreshes(){ return rig.started.size() + rig.shellNotified.size() + rig.registered.size(); }
  @Test void noProgramIsReportedBeforeAnyQuestion(){
    var missing= new Objective(one, tmp.resolve("missing"), rig.picture(0x112233));
    var before= rig.snapshot();
    assertEquals("NoProgram fassoctest "+tmp.resolve("missing"), refused(rig.fa(true), List.of(rig.objective(two, "editor", 1)), List.of(missing)));
    assertEquals(List.of(), rig.asked);
    assertEquals(before, rig.snapshot());
  }
  @Test void aReservedExtensionIsReportedBeforeAnyQuestion(){
    var before= rig.snapshot();
    assertEquals("ReservedExtension fassoctest pdf", refused(rig.fa(true), List.of(rig.objective(one, "editor", 1)), List.of(rig.objective(new Extension("pdf"), "editor", 2))));
    assertEquals(List.of(), rig.asked);
    assertEquals(before, rig.snapshot());
  }
  @Test void noPictureIsReportedBeforeAnyQuestion(){
    var text= tmp.resolve("picture.txt");
    Util.write(text, "x");
    var notSquare= tmp.resolve("wide.png");
    Util.write(notSquare, Rig.png(0, 4));
    var before= rig.snapshot();
    assertEquals("NoPicture fassoctest picture.txt is neither an SVG file nor a PNG file", refused(rig.fa(true), List.of(), List.of(new Objective(one, rig.program("editor"), text))));
    assertEquals("NoPicture fassoctest missing.png is not a file", refused(rig.fa(true), List.of(), List.of(new Objective(one, rig.program("editor"), tmp.resolve("missing.png")))));
    Util.write(notSquare, "not an image");
    assertEquals("NoPicture fassoctest wide.png is a PNG file that can not be read", refused(rig.fa(true), List.of(), List.of(new Objective(one, rig.program("editor"), notSquare))));
    assertEquals(List.of(), rig.asked);
    assertEquals(before, rig.snapshot());
  }
  @Test void anExtensionTwiceInOneCallIsABugOfTheCaller(){
    var o1= rig.objective(one, "editor", 1);
    var e= assertThrows(IllegalArgumentException.class, () -> rig.fa(true).setExtensions(family, List.of(o1), List.of(rig.objective(one, "viewer", 2))));
    assertEquals("The extension \"fassocone\" is twice in the Objectives or the Extensions of one call: a call names each extension at most once.", e.getMessage());
    assertThrows(IllegalArgumentException.class, () -> rig.fa(true).releaseExtensions(family, List.of(one, one)));
  }
  @Test void oneSettingForTwoExtensionsIsNotAbleWithOnlyOneOfThem(){
    if (Util.isWindows()){ fail("check on Windows: whether one setting of Windows covers two extensions; if it does, write here the setting and the NotAble that setExtensions must end with"); }
    if (Util.isLinux()){ return; }
    rig.declared.put(one.name(), List.of(new Declared("com.example.both", Path.of("/Applications/Other.app"))));
    rig.declared.put(two.name(), List.of(new Declared("com.example.both", Path.of("/Applications/Other.app"))));
    rig.tags.put("com.example.both", List.of(one.name(), two.name()));
    var before= rig.snapshot();
    assertEquals("NotAble fassoctest [fassocone] [] [fassocone]", refused(rig.fa(true), List.of(), List.of(rig.objective(one, "editor", 1))));
    assertEquals(List.of(), rig.asked);
    assertEquals(before, rig.snapshot());
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "editor", 1);
    rig.fa(true).setExtensions(family, List.of(), List.of(o1, o2));
    assertEquals(List.of(List.of(o1, o2)), rig.asked);
    assertEquals(List.of(o1, o2), rig.fa(true).associations(family));
  }
  @Test void aClickStartsTheProgramWithTheFile(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(family, List.of(o), List.of());
    if (Util.isWindows()){ Err.strCmp("[###]\""+o.program()+"\" \"%1\"[###]", Rig.reg("query", Rig.hkcu+"Classes\\fassoctest.fassocone\\shell\\open\\command", "/ve")); return; }
    if (Util.isMac()){
      var bundle= rig.registered.getLast();
      assertEquals("#!/bin/sh\nexec '"+o.program()+"' OpenedByDesk\n", Util.of(() -> Files.readString(bundle.resolve("Contents/MacOS/fassoctest"))));
      return;
    }
    assertEquals(List.of("ran /tmp/x y.fassocone"), rig.launched(entry(o.program()), "/tmp/x y.fassocone"));
  }
  private Path entry(Path program){ return rig.root.resolve("home/applications/fassoctest-"+Util.hash(Util.bytes(program))+".desktop"); }
  @Test void aProgramAndAPictureWhosePathsAreNotUnicode(){
    if (Util.isWindows()){ fail("check on Windows: a program and a picture whose file names are not valid UTF-16; setExtensions, a double click, the icon, releaseExtensions and eradicateAll"); }
    if (Util.isMac()){ fail("check on macOS: whether a file system of macOS keeps a file name that is not valid UTF-8; if it does, setExtensions, a double click, the icon, releaseExtensions and eradicateAll"); }
    var before= rig.snapshot();
    var program= rig.executable(rig.raw("programs/ed%FFitor"));
    var picture= rig.raw("pictures/p%FE.png");
    Util.write(picture, Rig.png(0x445566, 64));
    var o= new Objective(one, program, picture);
    var o2= new Objective(two, o.program(), picture);
    rig.fa(true).setExtensions(family, List.of(o, o2), List.of());
    assertEquals(List.of(o, o2), rig.fa(true).associations(family));
    if (Util.isLinux()){ assertEquals(List.of("ran /tmp/a.fassocone"), rig.launched(entry(program), "/tmp/a.fassocone")); }
    rig.fa(true).releaseExtensions(family, List.of(one));
    assertEquals(List.of(o2), rig.fa(true).associations(family));
    rig.fa(true).eradicateAll(family);
    assertEquals(before, rig.snapshot());
  }
  @Test void setThenReleaseGivesBackTheDesk(){
    var before= rig.snapshot();
    rig.fa(true).setExtensions(family, List.of(rig.objective(one, "editor", 1)), List.of());
    rig.fa(true).releaseExtensions(family, List.of(one));
    assertEquals(before, rig.snapshot());
  }
  @Test void setThenEradicateAllGivesBackTheDesk(){
    var before= rig.snapshot();
    rig.fa(true).setExtensions(family, List.of(rig.objective(one, "editor", 1), rig.objective(two, "viewer", 2)), List.of());
    assertEquals(2, rig.fa(true).associations(family).size());
    rig.fa(true).eradicateAll(family);
    assertEquals(before, rig.snapshot());
    assertEquals(List.of(), rig.fa(true).associations(family));
  }
  @Test void aChoiceOfThePersonComesBackOnLinuxAndIsGoneElsewhere(){
    rig.chosen(one, "otherProgram");
    var before= rig.snapshot();
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(family, List.of(o), List.of());
    assertEquals(List.of(o), rig.fa(true).associations(family));
    rig.fa(true).releaseExtensions(family, List.of(one));
    if (Util.isLinux()){ assertEquals(before, rig.snapshot()); return; }
    if (Util.isWindows()){ assertEquals("", Rig.reg("query", Rig.fileExts+".fassocone\\UserChoice")); return; }
    fail("check on macOS: after the release, a double click on a file .fassocone makes the desk ask which program to start; write here what this test can check of that");
  }
  @Test void aChoiceOfThePersonComesBackOnLinuxAndIsGoneElsewhereAfterEradicateAll(){
    rig.chosen(one, "otherProgram");
    var before= rig.snapshot();
    rig.fa(true).setExtensions(family, List.of(rig.objective(one, "editor", 1)), List.of());
    rig.fa(true).eradicateAll(family);
    if (Util.isLinux()){ assertEquals(before, rig.snapshot()); return; }
    if (Util.isWindows()){ assertEquals("", Rig.reg("query", Rig.fileExts+".fassocone\\UserChoice")); return; }
    fail("check on macOS: after eradicateAll, a double click on a file .fassocone makes the desk ask which program to start; write here what this test can check of that");
  }
  @Test void anotherProgramThatOpensTheExtensionOpensItAgainAfterTheRelease(){
    rig.opened(one, "otherProgram");
    var before= rig.snapshot();
    rig.fa(true).setExtensions(family, List.of(rig.objective(one, "editor", 1)), List.of());
    rig.fa(true).releaseExtensions(family, List.of(one));
    assertEquals(before, rig.snapshot());
  }
  @Test void twoFamilyIdsForTheSameExtension(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(family, List.of(o), List.of());
    var before= rig.snapshot();
    var other= rig.objective(one, "viewer", 2);
    rig.fa(true).setExtensions(otherFamily, List.of(), List.of(other));
    assertEquals(List.of(other), rig.fa(true).associations(otherFamily));
    assertEquals(List.of(), rig.fa(true).associations(family));
    rig.fa(true).releaseExtensions(otherFamily, List.of(one));
    assertEquals(before, rig.snapshot());
    assertEquals(List.of(o), rig.fa(true).associations(family));
  }
  @Test void releasingOneOfTwoExtensionsOfOneProgramKeepsTheOther(){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "editor", 2);
    rig.fa(true).setExtensions(family, List.of(o1, o2), List.of());
    rig.fa(true).releaseExtensions(family, List.of(one));
    assertEquals(List.of(o2), rig.fa(true).associations(family));
  }
  @Test void twoProgramsOfOneFamilyIdLeaveWithEradicateAll(){
    var before= rig.snapshot();
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "viewer", 2);
    rig.fa(true).setExtensions(family, List.of(o1, o2), List.of());
    assertEquals(List.of(o1, o2), rig.fa(true).associations(family));
    rig.fa(true).eradicateAll(family);
    assertEquals(before, rig.snapshot());
  }
  @Test void aChangedPictureIsAnObjectiveThatDoesNotHold(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(family, List.of(), List.of(o));
    Util.write(o.picture(), Rig.png(2, 64));
    assertEquals(List.of(), rig.fa(true).associations(family));
    rig.fa(true).setExtensions(family, List.of(), List.of(o));
    assertEquals(List.of(List.of(o), List.of(o)), rig.asked);
    assertEquals(List.of(o), rig.fa(true).associations(family));
  }
  @Test void anSvgPictureIsMadeThroughTheLambdasOfTheCaller(){
    var o= new Objective(one, rig.program("editor"), rig.svg(0x123456));
    rig.fa(true).setExtensions(family, List.of(o), List.of());
    assertEquals(List.of(o), rig.fa(true).associations(family));
  }
  @Test void aMovedExtensionLeavesTheEntryOfItsFormerProgram(){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(one, "viewer", 1);
    rig.fa(true).setExtensions(family, List.of(o1, rig.objective(two, "editor", 2)), List.of());
    rig.fa(true).setExtensions(family, List.of(o2), List.of());
    assertEquals(List.of(o2, rig.objective(two, "editor", 2)), rig.fa(true).associations(family).stream().sorted((a, b) -> a.extension().name().compareTo(b.extension().name())).toList());
    rig.fa(true).eradicateAll(family);
    assertEquals(List.of(), rig.fa(true).associations(family));
  }
  @Test void aDeletedBundleOnMacOsIsMadeAgainWithNoQuestion(){
    if (!Util.isMac()){ return; }
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(family, List.of(o), List.of());
    Util.rmTree(rig.registered.getLast());
    assertEquals(List.of(), rig.fa(true).associations(family));
    rig.fa(true).setExtensions(family, List.of(o), List.of());
    assertEquals(List.of(), rig.asked);
    assertEquals(List.of(o), rig.fa(true).associations(family));
  }
  @Test void aProtectedChoiceOnWindowsIsNotAble(){
    if (!Util.isWindows()){ return; }
    fail("check on Windows: deny the deletion of the key UserChoice of .fassocone; setExtensions must end with NotAble with the blocked extension fassocone, with no question and no change");
  }
  @Test void aReleaseTheDeskDoesNotAllowEndsWithNotAbleAndChangesNothing(){
    if (Util.isWindows()){ fail("check on Windows: deny the deletion of the key UserChoice of .fassocone that names the ProgId fassoctest.fassocone; releaseExtensions must end with NotAble with the blocked extension fassocone, and the desk must not change"); }
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(family, List.of(o), List.of());
    var locked= Util.isMac() ? MacAssociations.home : rig.root.resolve("etc/mimeapps.list");
    if (Util.isLinux()){ Util.write(locked, "[Added Associations]\ntext/x-fassocone="+entry(o.program()).getFileName()+";\n"); }
    var before= rig.snapshot();
    assertTrue(locked.toFile().setWritable(false));
    try{
      assertFalse(Files.isWritable(locked), "This test needs a user that the permission denies: run the tests as a normal user, not as root.");
      var e= assertThrows(IllegalStateException.class, () -> rig.fa(true).releaseExtensions(family, List.of(one)));
      assertEquals("NotAble fassoctest [fassocone] ["+locked+"] []", e.getMessage());
    }
    finally{ locked.toFile().setWritable(true); }
    assertEquals(before, rig.snapshot());
    assertEquals(List.of(o), rig.fa(true).associations(family));
  }
  @Test void releasingWhatIsNotThereChangesNothingAndRefreshesNothing(){
    var before= rig.snapshot();
    rig.fa(true).releaseExtensions(family, List.of(one, three));
    rig.fa(true).eradicateAll(family);
    assertEquals(before, rig.snapshot());
    assertEquals(0, refreshes());
  }
  @Test void aReleaseWithNoAssociationInEffectRemovesWhatTheDeskKeepsAndRefreshesNothing(){
    var before= rig.snapshot();
    for (var eradicate : List.of(false, true)){
      var o= rig.objective(one, "editor", 1);
      rig.fa(true).setExtensions(family, List.of(o, rig.objective(two, "editor", 2)), List.of());
      Util.write(o.picture(), Rig.png(3, 64));
      rig.fa(true).releaseExtensions(family, List.of(two));
      var refreshes= refreshes();
      if (eradicate){ rig.fa(true).eradicateAll(family); }
      else{ rig.fa(true).releaseExtensions(family, List.of(one)); }
      assertEquals(refreshes, refreshes());
      assertEquals(before, rig.snapshot());
    }
  }
  @Test void eachChangeRefreshesTheDesk(){
    rig.fa(true).setExtensions(family, List.of(rig.objective(one, "editor", 1)), List.of());
    rig.fa(true).releaseExtensions(family, List.of(one));
    if (Util.isWindows()){ assertEquals(List.of("SHChangeNotify", "SHChangeNotify"), rig.shellNotified); return; }
    if (Util.isMac()){ assertEquals(2, rig.registered.size()); return; }
    assertEquals(2, rig.started.size());
    assertEquals(List.of("sh", "-c", LinuxAssociations.nudges, "sh", "([.]fassocone)$", ""), rig.started.getFirst());
    assertEquals(List.of("sh", "-c", LinuxAssociations.nudges, "sh", "([.]fassocone)$", entry(rig.program("editor")).getFileName().toString()), rig.started.getLast());
  }
}
