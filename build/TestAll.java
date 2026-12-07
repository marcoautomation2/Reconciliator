import java.io.File;
import java.nio.file.Path;
import java.util.List;

final class TestAll{
  public static void main(String[] args){
    Build.library();
    var classes= Build.out.resolve("test");
    Build.fresh(classes);
    Build.tool("javac", Build.with(List.of("--release", "22", "-d", classes.toString(), "-cp", Build.testJar.toString()),
      Build.sources(Path.of("fileassociations", "src", "fileassociations"), Path.of("fileassociations", "test"))));
    var path= classes+File.pathSeparator+Build.testJar;
    System.exit(Build.java(List.of("-ea", "--enable-native-access=ALL-UNNAMED", "-cp", path, "org.junit.platform.console.ConsoleLauncher",
      "execute", "--scan-class-path", classes.toString(), "--details=tree", "--disable-banner")));
  }
}
