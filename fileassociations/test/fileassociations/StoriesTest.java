package fileassociations;

import static fileassociations.Rig.familyId;
import static fileassociations.Rig.one;
import static fileassociations.Rig.otherFamilyId;
import static fileassociations.Rig.three;
import static fileassociations.Rig.two;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.fail;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import fileassociations.MacAssociations.SystemType;

final class StoriesTest{
  @TempDir Path tmp;
  Rig rig;
  @BeforeEach void desk(){ rig = new Rig(tmp); }
  @AfterEach void restored(){ rig.close(); }
  private String refused(FileAssociations fa, List<Objective> silent, List<Objective> asked){
    return assertThrows(IllegalStateException.class, () -> fa.setExtensions(familyId, silent, asked)).getMessage();
  }
  @Test void aRefusedQuestionChangesNothing(){
    var o1= rig.objective(one, "editor", 0x112233);
    var o2= rig.objective(two, "editor", 0x445566);
    var before= rig.snapshot();
    assertEquals("Refused fassoctest [fassoctwo]", refused(rig.fa(false), List.of(o1), List.of(o2)));
    assertEquals(List.of(List.of(o2)), rig.asked);
    assertEquals(before, rig.snapshot());
    assertEquals(List.of(), rig.fa(false).associations(familyId));
  }
  @Test void aGivenPermissionAppliesBothLists(){
    var o1= rig.objective(one, "editor", 0x112233);
    var o2= rig.objective(two, "editor", 0x445566);
    rig.fa(true).setExtensions(familyId, List.of(o1), List.of(o2));
    assertEquals(List.of(List.of(o2)), rig.asked);
    assertEquals(List.of(o1, o2), rig.fa(true).associations(familyId));
  }
  @Test void anObjectiveThatHoldsIsNotAsked(){
    var o1= rig.objective(one, "editor", 0x112233);
    var o2= rig.objective(two, "editor", 0x445566);
    rig.fa(true).setExtensions(familyId, List.of(o2), List.of());
    rig.fa(false).setExtensions(familyId, List.of(o1), List.of(o2));
    assertEquals(List.of(), rig.asked);
    assertEquals(List.of(o1, o2), rig.fa(true).associations(familyId));
  }
  @Test void aSecondEqualCallChangesNothingAndRefreshesNothing(){
    var o1= rig.objective(one, "editor", 0x112233);
    rig.fa(true).setExtensions(familyId, List.of(), List.of(o1));
    var before= rig.snapshot();
    var refreshes= refreshes();
    rig.fa(false).setExtensions(familyId, List.of(), List.of(o1));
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
    var unreadable= tmp.resolve("unreadable.png");
    var before= rig.snapshot();
    assertEquals("NoPicture fassoctest picture.txt is neither an SVG file nor a PNG file", refused(rig.fa(true), List.of(), List.of(new Objective(one, rig.program("editor"), text))));
    assertEquals("NoPicture fassoctest missing.png is not a file", refused(rig.fa(true), List.of(), List.of(new Objective(one, rig.program("editor"), tmp.resolve("missing.png")))));
    Util.write(unreadable, "not an image");
    assertEquals("NoPicture fassoctest unreadable.png is a PNG file that can not be read", refused(rig.fa(true), List.of(), List.of(new Objective(one, rig.program("editor"), unreadable))));
    assertEquals(List.of(), rig.asked);
    assertEquals(before, rig.snapshot());
  }
  @Test void anExtensionTwiceInOneCallIsABugOfTheCaller(){
    var o1= rig.objective(one, "editor", 1);
    var e= assertThrows(IllegalArgumentException.class, () -> rig.fa(true).setExtensions(familyId, List.of(o1), List.of(rig.objective(one, "viewer", 2))));
    assertEquals("The extension \"fassocone\" is twice in the Objectives or the Extensions of one call: a call names each extension at most once.", e.getMessage());
    assertThrows(IllegalArgumentException.class, () -> rig.fa(true).releaseExtensions(familyId, List.of(one, one)));
  }
  @Test void oneSettingOfTheDeskForTwoExtensionsIsNotAbleOnMacOsAndHoldsOnLinux(){
    if (Util.isWindows()){ fail("check on Windows: whether one setting of Windows covers two extensions; if it does, write here the setting and the NotAble that setExtensions must end with"); }
    if (Util.isLinux()){
      Util.write(rig.root.resolve("sys/mime/globs2"), "50:text/x-pair:*.fassocone\n50:text/x-pair:*.fassoctwo\n");
      var o= rig.objective(one, "editor", 1);
      rig.fa(true).setExtensions(familyId, List.of(), List.of(o));
      assertEquals(List.of(o), rig.fa(true).associations(familyId));
      return;
    }
    rig.systemTypes.put(one.name(), List.of(new SystemType("com.example.both", Path.of("/Applications/Other.app"))));
    rig.systemTypes.put(two.name(), List.of(new SystemType("com.example.both", Path.of("/Applications/Other.app"))));
    rig.tags.put("com.example.both", List.of(one.name(), two.name()));
    var before= rig.snapshot();
    assertEquals("NotAble fassoctest [fassocone] [] [fassocone]", refused(rig.fa(true), List.of(), List.of(rig.objective(one, "editor", 1))));
    assertEquals(List.of(), rig.asked);
    assertEquals(before, rig.snapshot());
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(), List.of(o1, o2));
    assertEquals(List.of(List.of(o1, o2)), rig.asked);
    assertEquals(List.of(o1, o2), rig.fa(true).associations(familyId));
  }
  @Test void aClickStartsTheProgramWithTheFile(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    if (Util.isWindows()){ Err.strCmp("[###]\""+o.program()+"\" \"%1\"[###]", Rig.reg("query", Rig.hkcu+"Classes\\fassoctest.fassocone\\shell\\open\\command", "/ve")); return; }
    if (Rig.isMac()){
      var bundle= rig.registered.getLast();
      assertEquals("#!/bin/sh\nexec '"+o.program()+"' OpenedByDesk\n", Util.of(() -> Files.readString(bundle.resolve("Contents/MacOS/fassoctest"))));
      return;
    }
    assertEquals(List.of("ran /tmp/x y.fassocone"), rig.launched(rig.entry(familyId, o.program()), "/tmp/x y.fassocone"));
  }
  @Test void aProgramWhosePathHoldsTheSignsOfTheArgumentsOfTheDesk(){
    if (Util.isWindows()){ fail("check on Windows: a program whose path holds %1, %L and %*; setExtensions, then a double click starts that program with the clicked file"); }
    var o= new Objective(one, rig.executable(rig.root.resolve("programs/a%1b%Lc%*d")), rig.picture(1));
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(List.of(o), rig.fa(true).associations(familyId));
    if (Util.isLinux()){ assertEquals(List.of("ran /tmp/a.fassocone"), rig.launched(rig.entry(familyId, o.program()), "/tmp/a.fassocone")); }
  }
  @Test void aProgramAndAPictureWhosePathsAreNotUnicode(){
    if (Util.isWindows()){ fail("check on Windows: a program and a picture whose file names are not valid UTF-16; setExtensions, a double click, the icon, releaseExtensions and eradicateAll"); }
    if (Rig.isMac()){ fail("check on macOS: whether a file system of macOS keeps a file name that is not valid UTF-8; if it does, setExtensions, a double click, the icon, releaseExtensions and eradicateAll"); }
    var before= rig.snapshot();
    var program= rig.executable(rig.raw("programs/ed%FFitor"));
    var picture= rig.raw("pictures/p%FE.png");
    Util.write(picture, Rig.png(0x445566, 64));
    var o= new Objective(one, program, picture);
    var o2= new Objective(two, o.program(), picture);
    rig.fa(true).setExtensions(familyId, List.of(o, o2), List.of());
    assertEquals(List.of(o, o2), rig.fa(true).associations(familyId));
    if (Util.isLinux()){ assertEquals(List.of("ran /tmp/a.fassocone"), rig.launched(rig.entry(familyId, program), "/tmp/a.fassocone")); }
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(List.of(o2), rig.fa(true).associations(familyId));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(before, rig.snapshot());
  }
  @Test void storedDataOfTheFamilyIdThatCanNotBeReadLeavesWithEradicateAll(){
    if (Util.isWindows()){ fail("check on Windows: the stored program of each Objective of F made unreadable (the ProgId command of each program changed by hand); then eradicateAll gives back the desk"); }
    if (Rig.isMac()){ fail("check on macOS: the program line of objectives.txt of each bundle of F changed by hand; then eradicateAll gives back the desk"); }
    var before= rig.snapshot();
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "viewer", 2);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    for (var o : List.of(o1, o2)){
      var e= rig.entry(familyId, o.program());
      Util.write(e, Util.of(() -> Files.readString(e)).replaceFirst("X-FileAssociations-Program=.*", "X-FileAssociations-Program=41"));
    }
    assertEquals(List.of(), rig.fa(true).associations(familyId));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(before, rig.snapshot());
  }
  @Test void storedDataEditedByHandEndsNoCallWithAnError(){
    if (Util.isWindows()){ fail("check on Windows: the stored program of an Objective of F changed by hand to the program of another Objective; then associations, setExtensions and eradicateAll end with no error and eradicateAll gives back the desk"); }
    var before= rig.snapshot();
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "viewer", 2);
    rig.fa(true).setExtensions(familyId, List.of(o1), List.of());
    var stored= Rig.isMac() ? MacAssociations.own().resolve("fileassociations_fassoctest_"+Util.hash(Util.bytes(o1.program()))+".app/Contents/Resources/objectives.txt") : rig.entry(familyId, o1.program());
    var text= Util.of(() -> Files.readString(stored)).replace(Util.hex(o1.program()), Util.hex(o2.program()));
    var last= text.strip().lines().reduce((a, b) -> b).orElseThrow();
    Util.write(stored, text+last+"\n");
    rig.fa(true).associations(familyId);
    rig.fa(true).setExtensions(familyId, List.of(o1), List.of());
    rig.fa(true).eradicateAll(familyId);
    assertEquals(before, rig.snapshot());
  }
  @Test void setThenReleaseGivesBackTheDesk(){
    if (Rig.isMac()){ fail("check on macOS: the Story of setThenReleaseGivesBackTheDesk is //unsure on macOS; check it on a Mac, then write here what this test checks"); }
    var before= rig.snapshot();
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(before, rig.snapshot());
  }
  @Test void setThenEradicateAllGivesBackTheDesk(){
    if (Rig.isMac()){ fail("check on macOS: the Story of setThenEradicateAllGivesBackTheDesk is //unsure on macOS; check it on a Mac, then write here what this test checks"); }
    var before= rig.snapshot();
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1), rig.objective(two, "viewer", 2)), List.of());
    assertEquals(2, rig.fa(true).associations(familyId).size());
    rig.fa(true).eradicateAll(familyId);
    assertEquals(before, rig.snapshot());
    assertEquals(List.of(), rig.fa(true).associations(familyId));
  }
  @Test void aChoiceOfThePersonComesBackOnLinuxAndIsGoneElsewhere(){
    rig.chosen(one, "otherProgram");
    var before= rig.snapshot();
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(List.of(o), rig.fa(true).associations(familyId));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    if (Util.isLinux()){ assertEquals(before, rig.snapshot()); return; }
    if (Util.isWindows()){ fail("check on Windows: after the release, a double click on a file .fassocone makes the desk ask which program to start; write here what this test can check of that"); }
    fail("check on macOS: after the release, a double click on a file .fassocone makes the desk ask which program to start; write here what this test can check of that");
  }
  @Test void aChoiceOfThePersonComesBackOnLinuxAndIsGoneElsewhereAfterEradicateAll(){
    rig.chosen(one, "otherProgram");
    var before= rig.snapshot();
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    rig.fa(true).eradicateAll(familyId);
    if (Util.isLinux()){ assertEquals(before, rig.snapshot()); return; }
    if (Util.isWindows()){ fail("check on Windows: after eradicateAll, a double click on a file .fassocone makes the desk ask which program to start; write here what this test can check of that"); }
    fail("check on macOS: after eradicateAll, a double click on a file .fassocone makes the desk ask which program to start; write here what this test can check of that");
  }
  @Test void anotherProgramThatOpensTheExtensionOpensItAgainAfterTheRelease(){
    if (Util.isWindows()){ fail("check on Windows: the Story of anotherProgramThatOpensTheExtensionOpensItAgainAfterTheRelease is //unsure on Windows and macOS; check it on Windows, then write here what this test checks"); }
    if (Rig.isMac()){ fail("check on macOS: the Story of anotherProgramThatOpensTheExtensionOpensItAgainAfterTheRelease is //unsure on Windows and macOS; check it on a Mac, then write here what this test checks"); }
    rig.opened(one, "otherProgram");
    var before= rig.snapshot();
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(before, rig.snapshot());
  }
  @Test void aSecondFamilyIdForTheSameExtensionEndsTheFirst(){
    if (Util.isWindows()){ fail("check on Windows: the Story of two FamilyIds for the same extension is //unsure on Windows and macOS; check it on Windows, then write here what this test checks"); }
    if (Rig.isMac()){ fail("check on macOS: the Story of two FamilyIds for the same extension is //unsure on Windows and macOS; check it on a Mac, then write here what this test checks"); }
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var other= rig.objective(one, "viewer", 2);
    rig.fa(true).setExtensions(otherFamilyId, List.of(), List.of(other));
    assertEquals(List.of(other), rig.fa(true).associations(otherFamilyId));
    assertEquals(List.of(), rig.fa(true).associations(familyId));
    rig.fa(true).releaseExtensions(otherFamilyId, List.of(one));
    assertEquals(List.of(), rig.fa(true).associations(otherFamilyId));
    assertEquals(List.of(), rig.fa(true).associations(familyId));
  }
  @Test void twoFamilyIdsSetInTurnHoldOneAssociationAtATime(){
    var before= rig.snapshot();
    var o= rig.objective(one, "editor", 1);
    var other= rig.objective(one, "viewer", 2);
    for (var i= 0; i < 6; i += 1){
      rig.fa(true).setExtensions(familyId, List.of(o), List.of());
      assertEquals(List.of(o), rig.fa(true).associations(familyId));
      assertEquals(List.of(), rig.fa(true).associations(otherFamilyId));
      rig.fa(true).setExtensions(otherFamilyId, List.of(other), List.of());
      assertEquals(List.of(other), rig.fa(true).associations(otherFamilyId));
      assertEquals(List.of(), rig.fa(true).associations(familyId));
    }
    rig.fa(true).eradicateAll(otherFamilyId);
    assertEquals(before, rig.snapshot());
  }
  @Test void aReleaseRemovesTheAssociationsOfItsProgramsUnderAnotherFamilyId(){
    var mine= rig.objective(one, "editor", 1);
    var shared= rig.objective(two, "editor", 2);
    var kept= rig.objective(three, "viewer", 3);
    rig.fa(true).setExtensions(familyId, List.of(mine), List.of());
    rig.fa(true).setExtensions(otherFamilyId, List.of(shared, kept), List.of());
    rig.fa(true).releaseExtensions(familyId, List.of(two));
    assertEquals(List.of(mine), rig.fa(true).associations(familyId));
    assertEquals(List.of(kept), rig.fa(true).associations(otherFamilyId));
    rig.fa(true).setExtensions(otherFamilyId, List.of(shared), List.of());
    rig.fa(true).eradicateAll(familyId);
    assertEquals(List.of(), rig.fa(true).associations(familyId));
    assertEquals(List.of(kept), rig.fa(true).associations(otherFamilyId));
  }
  @Test void releasingOneOfTwoExtensionsOfOneProgramKeepsTheOther(){
    if (Rig.isMac()){ fail("check on macOS: the Story of releasingOneOfTwoExtensionsOfOneProgramKeepsTheOther is //unsure on macOS; check it on a Mac, then write here what this test checks"); }
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "editor", 2);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(List.of(o2), rig.fa(true).associations(familyId));
    assertNotEquals(Optional.of(o1.program()), rig.opener(one));
    assertEquals(Optional.of(o2.program()), rig.opener(two));
  }
  @Test void twoProgramsOfOneFamilyIdLeaveWithEradicateAll(){
    if (Rig.isMac()){ fail("check on macOS: the Story of twoProgramsOfOneFamilyIdLeaveWithEradicateAll is //unsure on macOS; check it on a Mac, then write here what this test checks"); }
    var before= rig.snapshot();
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "viewer", 2);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    assertEquals(List.of(o1, o2), rig.fa(true).associations(familyId));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(before, rig.snapshot());
  }
  @Test void aReplacedPictureMakesSetExtensionsAskAgainAndStoreTheNewIcon(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(), List.of(o));
    Util.write(o.picture(), Rig.png(2, 64));
    assertEquals(List.of(o), rig.fa(true).associations(familyId));
    rig.fa(true).setExtensions(familyId, List.of(), List.of(o));
    assertEquals(List.of(List.of(o), List.of(o)), rig.asked);
    assertTrue(Arrays.equals(Util.joined(FileAssociations.desk.madeIcon(rig.fa(true), o.picture()).orElseThrow()), FileAssociations.desk.icon(familyId, o)));
  }
  @Test void aPictureThatCanNotBeReadIsNoPicture(){
    var picture= rig.picture(0x123456);
    assertTrue(picture.toFile().setReadable(false));
    try{
      assertFalse(Files.isReadable(picture), "This test needs a user that the permission denies: run the tests as a normal user, not as root.");
      assertEquals("NoPicture fassoctest "+picture.getFileName()+" can not be read", refused(rig.fa(true), List.of(), List.of(new Objective(one, rig.program("editor"), picture))));
    }
    finally{ picture.toFile().setReadable(true); }
  }
  @Test void anSvgPictureTheLambdaCanNotConvertIsNoPicture(){
    var broken= rig.root.resolve("pictures/broken.svg");
    Util.write(broken, "<svg/>");
    assertEquals("NoPicture fassoctest broken.svg can not be turned into an icon", refused(rig.fa(true), List.of(), List.of(new Objective(one, rig.program("editor"), broken))));
    assertEquals(List.of(), rig.asked);
  }
  @Test void aPictureThatCanNotBeReadAnyMoreKeepsTheAssociationAndSetExtensionsEndsWithNoPicture(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    Util.write(o.picture(), Arrays.copyOf(Rig.png(1, 64), 60));
    assertEquals(List.of(o), rig.fa(true).associations(familyId));
    assertEquals("NoPicture fassoctest 1.png is a PNG file that can not be read", refused(rig.fa(true), List.of(o), List.of()));
  }
  @Test void associationsReadsNoPicture(){
    if (Util.isWindows()){ fail("check on Windows: an SVG picture that the person can not read any more; associations must end with the Objective and with no call of the lambdas"); }
    var o= new Objective(one, rig.program("editor"), rig.svg(0x123456));
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertTrue(o.picture().toFile().setReadable(false));
    try{ assertEquals(List.of(o), rig.fa(_ -> fail("no question")).associations(familyId)); }
    finally{ o.picture().toFile().setReadable(true); }
  }
  @Test void twoThreadsOfOneProgramCallOneAfterTheOther() throws InterruptedException{
    var errors= new CopyOnWriteArrayList<Throwable>();
    var objectives= List.of(one, two).stream().map(e -> rig.objective(e, "editor", 1)).toList();
    var threads= objectives.stream().map(o -> new Thread(() -> rig.fa(true).setExtensions(familyId, List.of(o), List.of()))).toList();
    threads.forEach(t -> t.setUncaughtExceptionHandler((_, x) -> errors.add(x)));
    threads.forEach(Thread::start);
    for (var t : threads){ t.join(); }
    assertEquals(List.of(), errors);
    assertEquals(List.of(one, two), rig.fa(true).associations(familyId).stream().map(Objective::extension).toList());
  }
  @Test void anSvgPictureIsMadeThroughTheLambdasOfTheCaller(){
    var o= new Objective(one, rig.program("editor"), rig.svg(0x123456));
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(List.of(o), rig.fa(true).associations(familyId));
  }
  @Test void aMovedExtensionLeavesTheEntryOfItsFormerProgram(){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(one, "viewer", 1);
    rig.fa(true).setExtensions(familyId, List.of(o1, rig.objective(two, "editor", 2)), List.of());
    rig.fa(true).setExtensions(familyId, List.of(o2), List.of());
    assertEquals(List.of(o2, rig.objective(two, "editor", 2)), rig.fa(true).associations(familyId));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(List.of(), rig.fa(true).associations(familyId));
  }
  @Test void aDeletedBundleOnMacOsIsMadeAgainWithNoQuestion(){
    if (!Rig.isMac()){ return; }
    fail("check on macOS: the Story of the person deleting the bundle is //unsure; delete the bundle, then associations must not hold the Objective, and setExtensions must make the bundle again with no question");
  }
  @Test void theFirstOpeningOfAFileOnWindowsAsksNothing(){
    if (!Util.isWindows()){ return; }
    fail("check on Windows: the person never chose a program for .fassocone; after setExtensions, the first double click on a file .fassocone starts the program with no question");
  }
  @Test void aProtectedChoiceOnWindowsIsNotAble(){
    if (!Util.isWindows()){ return; }
    fail("check on Windows: deny the deletion of the key UserChoice of .fassocone; setExtensions must end with NotAble with the blocked extension fassocone, with no question and no change");
  }
  @Test void aReleaseTheDeskDoesNotAllowEndsWithNotAbleAndChangesNothing(){
    if (Util.isWindows()){ fail("check on Windows: deny the deletion of the key UserChoice of .fassocone that names the ProgId fassoctest.fassocone; releaseExtensions must end with NotAble with the blocked extension fassocone, and the desk must not change"); }
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var locked= Rig.isMac() ? Rig.macOwn() : rig.root.resolve("etc/mimeapps.list");
    if (Util.isLinux()){ Util.write(locked, "[Added Associations]\ntext/x-fassocone="+rig.entry(familyId, o.program()).getFileName()+";\n"); }
    var before= rig.snapshot();
    assertTrue(locked.toFile().setWritable(false));
    try{
      assertFalse(Files.isWritable(locked), "This test needs a user that the permission denies: run the tests as a normal user, not as root.");
      var e= assertThrows(IllegalStateException.class, () -> rig.fa(true).releaseExtensions(familyId, List.of(one)));
      assertEquals("NotAble fassoctest [fassocone] ["+locked+"] []", e.getMessage());
    }
    finally{ locked.toFile().setWritable(true); }
    assertEquals(before, rig.snapshot());
    assertEquals(List.of(o), rig.fa(true).associations(familyId));
  }
  private Path readOnlyPlace(){
    if (Util.isWindows()){
      var p= Path.of(System.getenv("LOCALAPPDATA"), "fileassociations", "fileassociations_fassoctest_0000000000000000.ico");
      Util.write(p, "x");
      return p;
    }
    var p= Rig.isMac() ? Rig.macOwn() : rig.root.resolve("home/applications");
    Util.ofV(() -> Files.createDirectories(p));
    return p;
  }
  private void released(){
    rig.fa(true).releaseExtensions(familyId, List.of(one, three));
    rig.fa(true).eradicateAll(familyId);
  }
  @Test void releasingWhatIsNotThereChangesNothingAndRefreshesNothing(){
    var place= readOnlyPlace();
    var before= rig.snapshot();
    Rig.withReadOnly(place, this::released);
    if (Util.isWindows()){ Util.ofV(() -> Files.delete(place)); }
    assertEquals(before, rig.snapshot());
    assertEquals(0, refreshes());
  }
  @Test void aReleaseOfExtensionsWithNoAssociationOfTheProgramsChangesNothingAndRefreshesNothing(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    var place= Util.isWindows() ? Util.entries(Path.of(System.getenv("LOCALAPPDATA"), "fileassociations")).getFirst() : readOnlyPlace();
    var before= rig.snapshot();
    var refreshes= refreshes();
    Rig.withReadOnly(place, () -> rig.fa(true).releaseExtensions(familyId, List.of(two, three)));
    assertEquals(before, rig.snapshot());
    assertEquals(refreshes, refreshes());
  }
  @Test void aDeletedPictureThenEradicateAllRemovesTheAssociation(){
    var before= rig.snapshot();
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    Util.ofV(() -> Files.delete(o.picture()));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(List.of(), rig.fa(true).associations(familyId));
    assertNotEquals(Optional.of(o.program()), rig.opener(one));
    if (Rig.isMac()){ fail("check on macOS: whether the desk keeps nothing of the Association after the call; write here the comparison of the snapshots"); }
    assertEquals(before, rig.snapshot());
  }
  @Test void aReplacedPictureThenReleaseExtensionsRemovesTheAssociation(){
    var o= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "editor", 2);
    rig.fa(true).setExtensions(familyId, List.of(o, o2), List.of());
    Util.write(o.picture(), Rig.png(3, 64));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(List.of(o2), rig.fa(true).associations(familyId));
    assertNotEquals(Optional.of(o.program()), rig.opener(one));
  }
  @Test void aDeskThatChangesWhileThePersonIsAskedEndsWithNotAbleAndChangesNothing(){
    if (Util.isWindows()){ fail("check on Windows: deny the writing of the key .fassocone while the person is asked; setExtensions must end with NotAble and the desk must not change"); }
    var place= readOnlyPlace();
    var o= rig.objective(one, "editor", 1);
    var before= rig.snapshot();
    try{
      var e= assertThrows(IllegalStateException.class, () -> rig.fa(_ -> place.toFile().setWritable(false)).setExtensions(familyId, List.of(), List.of(o)));
      Err.strCmp("NotAble fassoctest [fassocone] [[###]"+place+"[###]] []", e.getMessage());
    }
    finally{ place.toFile().setWritable(true); }
    assertEquals(before, rig.snapshot());
  }
  @Test void anotherCallDoesNotWaitWhileThePersonIsAsked(){
    var o= rig.objective(one, "editor", 1);
    var other= rig.objective(two, "viewer", 2);
    rig.fa(_ -> answered(() -> rig.fa(true).setExtensions(otherFamilyId, List.of(other), List.of()))).setExtensions(familyId, List.of(), List.of(o));
    assertEquals(List.of(o), rig.fa(true).associations(familyId));
    assertEquals(List.of(other), rig.fa(true).associations(otherFamilyId));
  }
  private static boolean answered(Runnable call){
    var t= new Thread(call);
    t.start();
    try{ t.join(60_000); }
    catch (InterruptedException e){ throw new AssertionError(e); }
    return !t.isAlive();
  }
  @Test void aFileWithANameOfTheLibraryButWithoutItsMarkIsNotAbleAndIsNeverTouched(){
    var o= rig.objective(one, "editor", 1);
    if (Util.isWindows()){ rig.importReg(Rig.regKey(Rig.hkcu+"Classes\\fassoctest.fassocone", "", "foreign")); }
    if (Rig.isMac()){ Util.write(Rig.macOwn().resolve("fileassociations_fassoctest_"+Util.hash(Util.bytes(o.program()))+".app/Contents/Info.plist"), "foreign"); }
    if (Util.isLinux()){ Util.write(rig.root.resolve("home/mime/packages/fileassociations_fassoctest.xml"), "<mime-info><mime-type type=\"text/x-foreign\"/></mime-info>\n"); }
    var before= rig.snapshot();
    assertEquals("NotAble fassoctest [fassocone] [] [fassocone]", refused(rig.fa(true), List.of(), List.of(o)));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(before, rig.snapshot());
    assertEquals(List.of(), rig.asked);
  }
  @Test void eachChangeRefreshesTheDesk(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    if (Util.isWindows()){ fail("check on Windows: whether SHChangeNotify after each change makes Explorer show the new icon and start the new program; then write here what this test checks"); }
    if (Rig.isMac()){ fail("check on macOS: whether registering the bundles and restarting lsd after each change makes Finder show the new icon and start the new program; then write here what this test checks"); }
    assertEquals(2, rig.started.size());
    assertEquals(List.of("setsid", "sh", "-c", LinuxAssociations.refreshScript, "sh", ""), rig.started.getFirst());
    assertEquals(List.of("setsid", "sh", "-c", LinuxAssociations.refreshScript, "sh", rig.entry(familyId, rig.program("editor")).getFileName().toString()), rig.started.getLast());
  }
  @Test void aProgramThatIsNotAnExecutableFileIsNoProgramAndItsAssociationLeavesWithEradicateAll(){
    if (Util.isWindows()){ fail("check on Windows: which file Windows does not start as a program; then write here a NoProgram for that file"); }
    var plain= tmp.resolve("programs/plain");
    Util.write(plain, "#!/bin/sh\n");
    assertEquals("NoProgram fassoctest "+plain, refused(rig.fa(true), List.of(), List.of(new Objective(one, plain, rig.picture(1)))));
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertTrue(o.program().toFile().setExecutable(false));
    assertEquals(List.of(o), rig.fa(true).associations(familyId));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(List.of(), rig.fa(true).associations(familyId));
    assertTrue(o.program().toFile().setExecutable(true));
  }
  @Test void aPictureOrAProgramThatChangesWhileThePersonIsAskedIsCheckedAgain(){
    var o= rig.objective(one, "editor", 1);
    var before= rig.snapshot();
    assertEquals("NoPicture fassoctest 1.png is not a file", refused(rig.fa(_ -> deleted(o.picture())), List.of(), List.of(o)));
    assertEquals(before, rig.snapshot());
    if (Util.isWindows()){ fail("check on Windows: which file Windows does not start as a program, made so while the person is asked; setExtensions must end with NoProgram and the desk must not change"); }
    var o2= rig.objective(one, "editor", 1);
    assertEquals("NoProgram fassoctest "+o2.program(), refused(rig.fa(_ -> o2.program().toFile().setExecutable(false)), List.of(), List.of(o2)));
    assertEquals(before, rig.snapshot());
    assertTrue(o2.program().toFile().setExecutable(true));
  }
  private static boolean deleted(Path file){
    Util.ofV(() -> Files.delete(file));
    return true;
  }
  @Test void anObjectiveSetByAnotherCallWhileThePersonIsAskedIsNotSetAgain(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(_ -> set(o)).setExtensions(familyId, List.of(), List.of(o));
    assertEquals(1, refreshes());
    assertEquals(List.of(o), rig.fa(true).associations(familyId));
  }
  private boolean set(Objective o){
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    return true;
  }
  @Test void aSecondFamilyIdThatSetsTheSameObjectiveKeepsItForBothFamilyIds(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(otherFamilyId, List.of(o), List.of());
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(List.of(o), rig.fa(true).associations(otherFamilyId));
    assertEquals(List.of(o), rig.fa(true).associations(familyId));
  }
  @Test void anExtensionInUppercaseOnWindowsAndMacOs(){
    if (Util.isWindows()){ fail("check on Windows: after a set of fassocone, a double click on a file whose name ends with .FASSOCONE starts the program, and the screen shows its icon"); }
    if (Rig.isMac()){ fail("check on macOS: after a set of fassocone, a double click on a file whose name ends with .FASSOCONE starts the program, and the screen shows its icon"); }
  }
  @Test void aReplacedPictureThenEradicateAllRemovesTheAssociation(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    Util.write(o.picture(), Rig.png(3, 64));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(List.of(), rig.fa(true).associations(familyId));
    assertNotEquals(Optional.of(o.program()), rig.opener(one));
  }
  @Test void aDeletedPictureThenReleaseExtensionsRemovesTheAssociation(){
    var o= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "editor", 2);
    rig.fa(true).setExtensions(familyId, List.of(o, o2), List.of());
    Util.ofV(() -> Files.delete(o.picture()));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(List.of(o2), rig.fa(true).associations(familyId));
    assertNotEquals(Optional.of(o.program()), rig.opener(one));
  }
  @Test void aRefusedQuestionAfterThePictureWasReplacedChangesNothing(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(), List.of(o));
    Util.write(o.picture(), Rig.png(3, 64));
    var before= rig.snapshot();
    assertEquals("Refused fassoctest [fassocone]", refused(rig.fa(false), List.of(), List.of(o)));
    assertEquals(before, rig.snapshot());
    assertEquals(List.of(o), rig.fa(true).associations(familyId));
  }
  @Test void aDeletedProgramThenEradicateAllRemovesTheAssociation(){
    var before= rig.snapshot();
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    Util.ofV(() -> Files.delete(o.program()));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(List.of(), rig.fa(true).associations(familyId));
    if (Rig.isMac()){ fail("check on macOS: whether the desk keeps nothing of the Association after the call; write here the comparison of the snapshots"); }
    assertEquals(before, rig.snapshot());
  }
  @Test void aProgramThatWinsTheExtensionThenEradicateAllAndItsUninstallLeaveNoStartOfTheProgram(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var winner= rig.root.resolve("sys/applications/winner.desktop");
    if (Util.isWindows()){ rig.opened(one, "otherProgram"); }
    if (Rig.isMac()){ rig.holders.put(one.name(), Path.of("/Applications/Winner.app")); }
    if (Util.isLinux()){
      Util.write(rig.root.resolve("sys/mime/globs2"), "90:text/x-winner:*.fassocone\n50:text/x-fassocone:*.fassocone\n");
      Util.write(winner, "[Desktop Entry]\nType=Application\nName=winner\nExec=winner %f\nMimeType=text/x-winner;\n");
    }
    assertNotEquals(Optional.of(o.program()), rig.opener(one));
    rig.fa(true).eradicateAll(familyId);
    if (Util.isWindows()){ Rig.reg("delete", Rig.hkcu+"Classes\\.fassocone", "/f"); }
    if (Rig.isMac()){ rig.holders.remove(one.name()); }
    if (Util.isLinux()){
      Util.write(rig.root.resolve("sys/mime/globs2"), "50:text/x-fassocone:*.fassocone\n50:text/plain:*.txt\n");
      Util.ofV(() -> Files.delete(winner));
    }
    assertEquals(List.of(), rig.fa(true).associations(familyId));
    assertNotEquals(Optional.of(o.program()), rig.opener(one));
  }
  @Test void eradicateAllLeavesNothingOfTheFamilyIdFromADirtyDesk(){
    if (Util.isLinux()){ Util.write(rig.root.resolve("home/applications/userapp-editor-A1B2C3.desktop"), "[Desktop Entry]\nType=Application\nName=editor\nExec=\""+rig.program("editor")+"\" %f\nMimeType=text/plain;\n"); }
    var before= rig.snapshot();
    for (var i= 1; i < 6; i += 1){
      rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", i)), List.of());
      rig.fa(true).releaseExtensions(familyId, List.of(one));
    }
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "viewer", 2);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    rig.fa(true).setExtensions(otherFamilyId, List.of(rig.objective(three, "editor", 3)), List.of());
    Util.write(o1.picture(), Rig.png(9, 64));
    Util.ofV(() -> Files.delete(o2.program()));
    if (Util.isLinux()){
      var e= rig.entry(familyId, o2.program());
      Util.write(e, Util.content(e).length == 0 ? new byte[]{(byte)0xff} : Arrays.copyOf(Util.content(e), Util.content(e).length + 1));
      Util.write(rig.root.resolve("sys/mime/globs2"), "90:text/x-winner:*.fassocone\n50:text/x-fassocone:*.fassocone\n50:text/plain:*.txt\n");
      Util.write(rig.root.resolve("sys/applications/winner.desktop"), "[Desktop Entry]\nType=Application\nName=winner\nExec=winner %f\nMimeType=text/x-winner;\n");
    }
    if (Util.isWindows()){ rig.opened(one, "otherProgram"); }
    if (Rig.isMac()){ rig.holders.put(one.name(), Path.of("/Applications/Winner.app")); }
    rig.fa(true).eradicateAll(familyId);
    if (Util.isLinux()){
      Util.write(rig.root.resolve("sys/mime/globs2"), "50:text/x-fassocone:*.fassocone\n50:text/plain:*.txt\n");
      Util.ofV(() -> Files.delete(rig.root.resolve("sys/applications/winner.desktop")));
    }
    if (Util.isWindows()){ Rig.reg("delete", Rig.hkcu+"Classes\\.fassocone", "/f"); }
    if (Rig.isMac()){ rig.holders.remove(one.name()); }
    assertEquals(List.of(), rig.fa(true).associations(familyId));
    assertEquals(List.of(), rig.fa(true).associations(otherFamilyId));
    assertEquals(before, rig.snapshot(), "the snapshot holds the names and contents of the files and the keys; the folder times, the time of the hicolor folder and the lock file are not in it");
  }
  @Test void releaseExtensionsLeavesNothingOfTheReleasedExtensionsFromADirtyDesk(){
    if (Util.isLinux()){ Util.write(rig.root.resolve("home/applications/userapp-editor-A1B2C3.desktop"), "[Desktop Entry]\nType=Application\nName=editor\nExec=\""+rig.program("editor")+"\" %f\nMimeType=text/plain;\n"); }
    var b= rig.objective(two, "editor", 2);
    var c= rig.objective(three, "editor", 3);
    rig.fa(true).setExtensions(familyId, List.of(b), List.of());
    rig.fa(true).setExtensions(otherFamilyId, List.of(c), List.of());
    var expected= rig.snapshot();
    rig.fa(true).eradicateAll(familyId);
    rig.fa(true).eradicateAll(otherFamilyId);
    for (var i= 4; i < 9; i += 1){
      rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", i)), List.of());
      rig.fa(true).releaseExtensions(familyId, List.of(one));
    }
    var a= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(a, b), List.of());
    rig.fa(true).setExtensions(otherFamilyId, List.of(c), List.of());
    Util.write(a.picture(), Rig.png(9, 64));
    if (Util.isLinux()){
      Util.write(rig.root.resolve("sys/mime/globs2"), "90:text/x-winner:*.fassocone\n50:text/x-fassocone:*.fassocone\n50:text/plain:*.txt\n");
      Util.write(rig.root.resolve("sys/applications/winner.desktop"), "[Desktop Entry]\nType=Application\nName=winner\nExec=winner %f\nMimeType=text/x-winner;\n");
    }
    if (Util.isWindows()){ rig.opened(one, "otherProgram"); }
    if (Rig.isMac()){ rig.holders.put(one.name(), Path.of("/Applications/Winner.app")); }
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    if (Util.isLinux()){
      Util.write(rig.root.resolve("sys/mime/globs2"), "50:text/x-fassocone:*.fassocone\n50:text/plain:*.txt\n");
      Util.ofV(() -> Files.delete(rig.root.resolve("sys/applications/winner.desktop")));
    }
    if (Util.isWindows()){ Rig.reg("delete", Rig.hkcu+"Classes\\.fassocone", "/f"); }
    if (Rig.isMac()){ rig.holders.remove(one.name()); }
    assertEquals(List.of(b), rig.fa(true).associations(familyId));
    assertEquals(expected, rig.snapshot(), "the snapshot holds the names and contents of the files and the keys; the folder times, the time of the hicolor folder and the lock file are not in it");
  }
}
