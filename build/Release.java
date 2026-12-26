import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

final class Release{
  static final boolean win= Build.os.contains("win");
  static final boolean mac= Build.os.contains("mac");
  static final String name= "fileassociations_"+(win ? "windows" : mac ? "mac" : "linux");
  static final Path home= Build.out.resolve("release").resolve(name);
  static final Path guide= Path.of("..", "ZeroToHero", "designs", "file_associations", "release_guide.txt");
  public static void main(String[] args) throws Exception{
    Build.fresh(home.getParent());
    DeployExample.main(args);
    DeployManager.main(args);
    var doc= home.resolve("doc");
    Files.createDirectories(doc);
    Files.copy(guide, doc.resolve("guide.txt"));
    Build.tool("javadoc", Build.with(List.of("-quiet", "-Xdoclint:none", "-d", doc.resolve("javadoc").toString()), Build.sources(Path.of("fileassociations", "src"))));
    Files.copy(Build.libraryJar, home.resolve("fileassociations.jar"));
    for (var demo : List.of("csv_example", "file_association_manager")){
      var app= demo+(mac ? ".app" : "");
      Files.move(Build.out.resolve(app), Files.createDirectories(mac ? home.resolve(demo) : home).resolve(app), StandardCopyOption.ATOMIC_MOVE);
    }
    viewers();
    zip();
  }
  static void viewers() throws Exception{
    var crate= Path.of("viewers");
    run(crate, "cargo", "build", "--release", "--locked");
    var viewers= Files.createDirectories(home.resolve("test_programs"));
    var end= win ? ".exe" : "";
    for (var viewer : List.of("text_viewer", "byte_viewer")){
      for (var version : List.of("_v1", "_v2", "_v3")){ Files.copy(crate.resolve("target", "release", viewer+end), viewers.resolve(viewer+version+end), StandardCopyOption.COPY_ATTRIBUTES); }
    }
  }
  static void zip() throws Exception{
    var zip= name+".zip";
    if (win){ Build.tool("jar", List.of("--create", "--no-manifest", "--file", home.resolveSibling(zip).toString(), "-C", home.getParent().toString(), name)); return; }
    if (mac){ run(home.getParent(), "ditto", "-c", "-k", "--keepParent", name, zip); return; }
    run(home.getParent(), "zip", "-qry", zip, name);
  }
  static void run(Path dir, String... command) throws Exception{
    if (new ProcessBuilder(command).directory(dir.toFile()).inheritIO().start().waitFor() != 0){ throw new Error(String.join(" ", command)); }
  }
}
