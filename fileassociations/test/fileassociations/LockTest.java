package fileassociations;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class LockTest{
  @TempDir Path tmp;
  private final Path lockFile= FileAssociations.lockFile;
  @AfterEach void restore(){ FileAssociations.lockFile = lockFile; }
  static void main(String[] args){
    var folder= Path.of(args[0]);
    FileAssociations.lockFile = folder.resolve("fileassociations.lock");
    FileAssociations.locked(() -> heldUntilReleased(folder));
  }
  private static Path heldUntilReleased(Path folder){
    Util.ofV(() -> Files.createFile(folder.resolve("held")));
    until(() -> Files.exists(folder.resolve("release")));
    return folder;
  }
  private static void until(BooleanSupplier ok){
    try{ for (var i= 0; !ok.getAsBoolean(); i += 1){ assertTrue(i < 1500); Thread.sleep(20); } }
    catch (InterruptedException e){ throw new AssertionError(e); }
  }
  @Test void theLockOfOneProcessExcludesAnotherProcessUntilTheEndAndTheLockFileStays() throws Exception{
    var file= tmp.resolve("fileassociations.lock");
    FileAssociations.lockFile = file;
    var java= Path.of(System.getProperty("java.home"), "bin", "java").toString();
    var first= new ProcessBuilder(java, "-ea", "-cp", System.getProperty("java.class.path"), LockTest.class.getName(), tmp.toString()).inheritIO().start();
    until(() -> Files.exists(tmp.resolve("held")));
    try (var ch= FileChannel.open(file, StandardOpenOption.WRITE)){ assertNull(ch.tryLock()); }
    var ran= new ArrayList<String>();
    Files.createFile(tmp.resolve("release"));
    FileAssociations.locked(() -> ran.add("second"));
    assertEquals(0, first.waitFor());
    assertEquals(List.of("second"), ran);
    assertTrue(Files.exists(file));
  }
}
