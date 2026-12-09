package fileassociations;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

interface Desk{
  record Obstacles(List<Path> notWritable, List<Extension> blocked){
    boolean none(){ return notWritable.isEmpty() && blocked.isEmpty(); }
  }
  List<Objective> inEffect(FamilyId familyId);
  byte[] icon(FamilyId familyId, Objective objective);
  Optional<List<byte[]>> madeIcon(FileAssociations fa, Path picture);
  List<Objective> stored(FamilyId familyId);
  List<FamilyId> families();
  Obstacles obstacles(FamilyId familyId, Map<Objective,List<byte[]>> icons, List<Objective> inEffect);
  Obstacles commit(FamilyId familyId, Map<Objective,List<byte[]>> icons, List<Objective> inEffect);
  Obstacles release(FamilyId familyId, Predicate<Extension> gone, Set<Path> programs);
}
