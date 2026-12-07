package fileassociations;

import java.nio.file.Path;
import java.util.List;
import java.util.function.Predicate;

interface Desk{
  record Refusal(List<Path> notWritable, List<Extension> blocked){
    boolean none(){ return notWritable.isEmpty() && blocked.isEmpty(); }
  }
  List<Objective> associations(FamilyId familyId, FileAssociations fa);
  Refusal notAble(FamilyId familyId, List<Objective> objectives, FileAssociations fa);
  void commit(FamilyId familyId, List<Objective> objectives, FileAssociations fa);
  Refusal notAbleToRelease(FamilyId familyId, Predicate<Extension> released);
  void release(FamilyId familyId, Predicate<Extension> released, boolean refresh);
}
