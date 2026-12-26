import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

final class Release{
  static final boolean win= Build.os.contains("win");
  static final boolean mac= Build.os.contains("mac");
  static final Path out= Build.out.resolve("release");
  static final Path root= out.resolve("root");
  static final Path home= root.resolve("fileassociations");
  static final Path doc= home.resolve("doc");
  static final Path texts= Path.of("..", "ZeroToHero", "designs", "file_associations");
  public static void main(String[] args) throws Exception{
    Build.fresh(out);
    library();
    if (mac){ zip("fileassociations_portable.zip"); }
    Files.copy(texts.resolve("release_guide.txt"), doc.resolve("guide.txt"));
    Files.copy(texts.resolve("release_licences.txt"), doc.resolve("licences.txt"));
    Files.writeString(home.resolve("hello.mytest"), "hello\n");
    DeployExample.main(args);
    DeployManager.main(args);
    for (var demo : List.of("csv_example", "file_association_manager")){
      var app= demo+(mac ? ".app" : "");
      Files.move(Build.out.resolve(app), Files.createDirectories(mac ? home.resolve(demo) : home).resolve(app), StandardCopyOption.ATOMIC_MOVE);
    }
    viewers();
    if (mac){ pkg(); return; }
    zip("fileassociations_"+(win ? "windows" : "linux")+".zip");
  }
  static void library() throws Exception{
    Files.createDirectories(doc);
    Build.library();
    Files.copy(Build.libraryJar, home.resolve("fileassociations.jar"));
    Files.copy(texts.resolve("release_library.txt"), doc.resolve("library.txt"));
    Files.copy(Path.of("LICENSE"), home.resolve("LICENSE"));
    Build.tool("javadoc", Build.with(List.of("-quiet", "-Xdoclint:none", "-d", doc.resolve("javadoc").toString()), Build.sources(Path.of("fileassociations", "src"))));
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
  static void zip(String name) throws Exception{
    if (win){ Build.tool("jar", List.of("--create", "--no-manifest", "--file", out.resolve(name).toString(), "-C", root.toString(), home.getFileName().toString())); return; }
    run(root, "zip", "-qry", Path.of("..", name).toString(), home.getFileName().toString());
  }
  static void pkg() throws Exception{
    run(root, "chmod", "-R", "u+w", ".");
    run(out, "pkgbuild", "--analyze", "--root", "root", "components.plist");
    var components= out.resolve("components.plist");
    Files.writeString(components, Files.readString(components).replaceAll("(<key>BundleIsRelocatable</key>\\s*)<true/>", "$1<false/>"));
    run(out, "pkgbuild", "--root", "root", "--component-plist", "components.plist", "--identifier", "fileassociations", "--version", "1", "--install-location", "/", "content.pkg");
    run(out, "productbuild", "--distribution", Path.of("build", "distribution.xml").toAbsolutePath().toString(), "--package-path", ".", "fileassociations_mac.pkg");
  }
  static void run(Path dir, String... command) throws Exception{
    if (new ProcessBuilder(command).directory(dir.toFile()).inheritIO().start().waitFor() != 0){ throw new Error(String.join(" ", command)); }
  }
}
