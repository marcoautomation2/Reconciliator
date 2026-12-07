package fileassociations;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import fileassociations.WindowsAssociations.Entry;

final class AssociationTextTest{
  private static final String linuxLauncher= "/home/me/sampleProgram0_001/bin/sampleProgram0_001";
  private static final Path winLauncher= Path.of("C:\\sampleProgram0_001\\sampleProgram0_001.exe");
  private static final Path proof= Path.of("C:\\sampleProgram0_001\\proof.ico");
  private static final String identity= "sampleProgram0_001";
  private static final String name= "Sample Program";
  private static final String classes= "HKEY_CURRENT_USER\\Software\\Classes\\";
  @Test void theOneDesktopEntryHandsEveryKindToTheRunningLauncher(){
    assertEquals("""
[Desktop Entry]
Type=Application
Name=Sample Program
Exec="/home/me/sampleProgram0_001/bin/sampleProgram0_001" %f
TryExec=/home/me/sampleProgram0_001/bin/sampleProgram0_001
Icon=sampleProgram0_001
StartupWMClass=controller-Main
Terminal=false
MimeType=application/x-sample;application/x-fproof;
X-FileAssociations=true
""", LinuxAssociations.desktopEntry(identity, name, linuxLauncher, "controller-Main", List.of("application/x-sample", "application/x-fproof")));
  }
  private static String exec(String launcher){
    var entry= LinuxAssociations.desktopEntry(identity, name, launcher, "controller-Main", List.of("application/x-sample"));
    return entry.lines().filter(l -> l.startsWith("Exec=")).reduce((_, _) -> { throw new AssertionError(); }).orElseThrow();
  }
  @Test void theLauncherIsOneArgumentEvenWithSpaces(){
    assertEquals("Exec=\"/opt/my apps/sample/bin/sample\" %f", exec("/opt/my apps/sample/bin/sample"));
  }
  @Test void aPercentInTheLauncherIsNotAFieldCode(){
    assertEquals("Exec=\"/opt/100%%/sample/bin/sample\" %f", exec("/opt/100%/sample/bin/sample"));
  }
  @Test void aDollarInTheLauncherIsEscapedForBothTheQuoteAndTheString(){
    assertEquals("Exec=\"/opt/\\\\$apps/sample/bin/sample\" %f", exec("/opt/$apps/sample/bin/sample"));
  }
  @Test void theWindowClassIsTheMainClassTheWayTheToolkitNamesIt(){
    assertEquals("controller-Main", LinuxAssociations.windowClass("Controller/controller.Main"));
    assertEquals("mainCoordinator-Main", LinuxAssociations.windowClass("mainCoordinator.Main /some/project"));
  }
  @Test void thePictureNameFollowsWhatIsInsideItSoTheSameOneIsFiledOnce(){
    assertEquals(Util.hash(png(48)), Util.hash(png(48)));
    assertNotEquals(Util.hash(png(48)), Util.hash(png(32)));
  }
  @Test void theRegistryGivesEveryExtensionATypeOfItsOwnWithItsPictureAndTheOneSharedCommandAndListsThisSampleAsAnApp(){
    var capabilities= "HKEY_CURRENT_USER\\Software\\sampleProgram0_001\\Capabilities";
    var opened= "\"C:\\sampleProgram0_001\\sampleProgram0_001.exe\" \"%1\"";
    assertEquals(List.of(
      new Entry(capabilities, "ApplicationName", "Sample Program"),
      new Entry(capabilities, "ApplicationIcon", ico(png(64))),
      new Entry(classes+"sampleProgram0_001.sample\\DefaultIcon", "", ico(png(48))),
      new Entry(classes+"sampleProgram0_001.sample\\shell\\open\\command", "", opened),
      new Entry(classes+".sample", "", "sampleProgram0_001.sample"),
      new Entry(classes+".sample\\OpenWithProgids", "sampleProgram0_001.sample", ""),
      new Entry(capabilities+"\\FileAssociations", ".sample", "sampleProgram0_001.sample"),
      new Entry(classes+"sampleProgram0_001.fproof\\DefaultIcon", "", ico(png(32))),
      new Entry(classes+"sampleProgram0_001.fproof\\shell\\open\\command", "", opened),
      new Entry(classes+".fproof", "", "sampleProgram0_001.fproof"),
      new Entry(classes+".fproof\\OpenWithProgids", "sampleProgram0_001.fproof", ""),
      new Entry(capabilities+"\\FileAssociations", ".fproof", "sampleProgram0_001.fproof"),
      new Entry("HKEY_CURRENT_USER\\Software\\RegisteredApplications", "sampleProgram0_001", "Software\\sampleProgram0_001\\Capabilities")), setup());
  }
  @Test void theChoiceWindowsRemembersIsLookedForWhereWindowsKeepsIt(){
    assertEquals("HKEY_CURRENT_USER\\Software\\Microsoft\\Windows\\CurrentVersion\\Explorer\\FileExts\\.sample\\UserChoice", WindowsAssociations.userChoiceKey(".sample"));
  }
  @Test void theRegistryKeepsTheDefaultOfAnExtensionTakenFromAnotherProgram(){
    var entries= WindowsAssociations.setup(identity, name, winLauncher, winIcons(), png(64), Map.of(".fproof", "SomeApp.fproof"));
    assertEquals(List.of(new Entry("HKEY_CURRENT_USER\\Software\\sampleProgram0_001\\PreviousDefaults", ".fproof", "SomeApp.fproof")), entries.stream().filter(e -> !setup().contains(e)).toList());
    assertEquals(setup().size()+1, entries.size());
  }
  private static List<Icon> winIcons(){ return List.of(new Icon(".sample", png(48)), new Icon(".fproof", png(32))); }
  private static String ico(byte[] png){ return FileAssociations.lockFolder.resolve(identity+"_icons").resolve(Util.hash(png)+".ico")+",0"; }
  private static List<Entry> setup(){ return WindowsAssociations.setup(identity, name, winLauncher, winIcons(), png(64), Map.of()); }
  private static byte[] png(int side){
    var res= new byte[24];
    write(res, 16, side);
    write(res, 20, side);
    return res;
  }
  private static void write(byte[] res, int at, int v){
    res[at] = (byte)(v>>>24); res[at+1] = (byte)(v>>>16); res[at+2] = (byte)(v>>>8); res[at+3] = (byte)v;
  }
}