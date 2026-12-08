package fileassociations;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class UtilTest{
  @Test void aToolOfTheDeskThatFailsIsABrokenEnvironment(){
    assertEquals("Broken Environment", assertThrows(Error.class, () -> Util.req(List.of("false"))).getMessage());
    assertEquals("Broken Environment", assertThrows(Error.class, () -> Util.req(List.of(Path.of("missing").toAbsolutePath().toString()))).getMessage());
  }
  @Test void storedBytesThatAreNotAnAbsolutePathAreNoPath(){
    assertEquals(Optional.empty(), Util.unhex("41"));
    assertEquals(Optional.empty(), Util.unhex("2f0061"));
    assertEquals(Optional.empty(), Util.path(new byte[0]));
    var p= Path.of("/tmp/a b").toAbsolutePath();
    assertEquals(Optional.of(p), Util.unhex(Util.hex(p)));
  }
  @Test void aWrittenFileKeepsItsPermissions(@TempDir Path tmp){
    if (Util.isWindows()){ return; }
    var file= tmp.resolve("shared.txt");
    Util.write(file, "a");
    var shared= PosixFilePermissions.fromString("rw-r--r--");
    Util.ofV(() -> Files.setPosixFilePermissions(file, shared));
    Util.write(file, "b");
    assertEquals(shared, Util.of(() -> Files.getPosixFilePermissions(file)));
  }
}
