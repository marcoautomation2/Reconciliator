package fileassociations;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

interface Desk{
  record Obstacles(List<Path> notWritable, List<Extension> blocked){
    boolean none(){ return notWritable.isEmpty() && blocked.isEmpty(); }
  }
  List<Objective> associations(FamilyId familyId);
  byte[] icon(FamilyId familyId, Objective objective);
  Optional<byte[]> madeIcon(Path picture, FileAssociations fa);
  Optional<Path> opener(Extension extension);
  Obstacles obstacles(FamilyId familyId, List<Objective> objectives, FileAssociations fa);
  void commit(FamilyId familyId, List<Objective> objectives, FileAssociations fa);
  Obstacles obstaclesToRelease(FamilyId familyId, Predicate<Extension> gone, Set<Path> programs);
  void release(FamilyId familyId, Predicate<Extension> gone, Set<Path> programs);
}
