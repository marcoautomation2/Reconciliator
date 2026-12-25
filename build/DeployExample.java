import java.io.File;
import java.nio.file.Path;
import java.util.List;

final class DeployExample{
  public static void main(String[] args) throws Exception{
    Build.library();
    var classes= Build.out.resolve("example");
    Build.fresh(classes);
    var modules= Build.libraryJar+File.pathSeparator+Build.svgJar;
    Build.tool("javac", Build.with(List.of("--release", "22", "-d", classes.toString(), "--module-path", modules), Build.sources(Path.of("csv_example", "src"))));
    Build.resources(Path.of("csv_example", "src"), classes);
    var jar= Build.out.resolve("csv_example.jar");
    Build.gone(jar);
    Build.tool("jar", List.of("--create", "--file", jar.toString(), "--main-class", "csvexample.Main", "-C", classes.toString(), "."));
    var icons= Build.out.resolve("icons");
    var made= Build.java(List.of("--module-path", jar+File.pathSeparator+modules, "--add-modules", "csv_example", Path.of("build", "IconFiles.java").toString(),
      Path.of("csv_example", "src", "csvexample", "spreadsheet.svg").toString(), icons.toString()));
    if (made != 0){ throw new Error(); }
    var icon= icons.resolve(Build.os.contains("win") ? "icon.ico" : Build.os.contains("mac") ? "icon.icns" : "icon.png");
    Build.gone(Build.out.resolve("csv_example"));
    Build.gone(Build.out.resolve("csv_example.app"));
    Build.tool("jpackage", List.of("--type", "app-image", "--name", "csv_example", "--dest", Build.out.toString(), "--icon", icon.toString(), "--java-options", "--enable-native-access=fileassociations,csv_example",
      "--java-options", "-Dcsvexample.pictures=$APPDIR", "--java-options", "-Dapple.eawt.quitStrategy=CLOSE_ALL_WINDOWS", "--input", Path.of("csv_example", "pictures").toString(),
      "--module-path", jar+File.pathSeparator+modules, "--module", "csv_example/csvexample.Main"));
  }
}
