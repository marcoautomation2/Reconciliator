package fileassociations;

import java.nio.file.Path;
import java.util.List;
import java.util.function.Predicate;

interface Desk{
  record Obstacles(List<Path> notWritable, List<Extension> blocked){
    boolean none(){ return notWritable.isEmpty() && blocked.isEmpty(); }
  }
  List<Objective> associations(FamilyId familyId, FileAssociations fa);
  boolean ableToMakeIcon(Path picture, FileAssociations fa);
  Obstacles obstacles(FamilyId familyId, List<Objective> objectives, FileAssociations fa);
  void commit(FamilyId familyId, List<Objective> objectives, FileAssociations fa);
  Obstacles obstaclesToRelease(FamilyId familyId, Predicate<Extension> gone);
  void release(FamilyId familyId, Predicate<Extension> gone, List<Objective> inEffect);
}
