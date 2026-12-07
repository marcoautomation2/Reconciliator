package fileassociations;

import java.util.List;
import java.util.function.Predicate;

interface Desk{
  List<Objective> associations(FamilyId familyId, FileAssociations fa);
  List<String> notAble(FamilyId familyId, List<Objective> objectives, FileAssociations fa);
  void commit(FamilyId familyId, List<Objective> objectives, FileAssociations fa);
  List<String> notAbleToRelease(FamilyId familyId, Predicate<Extension> released);
  void release(FamilyId familyId, Predicate<Extension> released, boolean refresh);
}
