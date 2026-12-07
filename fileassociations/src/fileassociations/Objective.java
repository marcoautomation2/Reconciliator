package fileassociations;

import java.nio.file.Path;

public record Objective(Extension extension, Path program, Path picture){
  public Objective{ assert program.isAbsolute() && picture.isAbsolute(); }
}
