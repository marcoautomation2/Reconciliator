package fileassociations;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

final class HeadlessTest{
  static void main(String[] args){ new FileAssociations(null, null, null, null, null, null, null, null, null); }
  @Test void aHeadlessJavaRuntimeCanNotMakeFileAssociations(){
    var java= Path.of(System.getProperty("java.home"), "bin", "java").toString();
    var p= Util.of(new ProcessBuilder(java, "-ea", "-Djava.awt.headless=true", "-cp", System.getProperty("java.class.path"), HeadlessTest.class.getName()).redirectErrorStream(true)::start);
    var out= new String(Util.of(() -> p.getInputStream().readAllBytes()), StandardCharsets.UTF_8);
    assertEquals(1, p.onExit().join().exitValue());
    Err.strCmp("Exception in thread \"main\" java.lang.Error: FileAssociations needs a desk with a screen, and this Java runtime is headless.[###]", out);
  }
}
