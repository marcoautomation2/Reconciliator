import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

final class DeployExample{
  public static void main(String[] args){
    Build.library();
    var classes= Build.out.resolve("example");
    Build.fresh(classes);
    var modules= Build.libraryJar+File.pathSeparator+Build.svgJar;
    Build.tool("javac", Build.with(List.of("--release", "22", "-d", classes.toString(), "--module-path", modules), Build.sources(Path.of("csv_example", "src"))));
    try{ Files.copy(Path.of("csv_example", "src", "csvexample", "spreadsheet.svg"), classes.resolve("csvexample").resolve("spreadsheet.svg")); }
    catch (IOException e){ throw new UncheckedIOException(e); }
    var jar= Build.out.resolve("csv_example.jar");
    jar.toFile().delete();
    Build.tool("jar", List.of("--create", "--file", jar.toString(), "--main-class", "csvexample.Main", "-C", classes.toString(), "."));
    var icons= Build.out.resolve("icons");
    var made= Build.java(List.of("--module-path", jar+File.pathSeparator+modules, "--add-modules", "csv_example", Path.of("build", "IconFiles.java").toString(),
      Path.of("csv_example", "src", "csvexample", "spreadsheet.svg").toString(), icons.toString()));
    if (made != 0){ throw new Error("build/IconFiles.java ended with "+made); }
    var os= System.getProperty("os.name");
    var icon= icons.resolve(os.startsWith("Windows") ? "icon.ico" : os.startsWith("Mac") ? "icon.icns" : "icon.png");
    Build.fresh(Build.out.resolve("csv_example"));
    Build.out.resolve("csv_example").toFile().delete();
    Build.tool("jpackage", List.of("--type", "app-image", "--name", "csv_example", "--dest", Build.out.toString(), "--icon", icon.toString(), "--java-options", "--enable-native-access=fileassociations",
      "--java-options", "-Dcsvexample.pictures=$APPDIR", "--input", Path.of("csv_example", "pictures").toString(),
      "--module-path", jar+File.pathSeparator+modules, "--module", "csv_example/csvexample.Main"));
  }
}
