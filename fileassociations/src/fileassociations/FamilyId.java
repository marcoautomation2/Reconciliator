package fileassociations;

import java.util.Optional;

public record FamilyId(String name){
  private static final String rule= "[a-z]{1,24}";
  public FamilyId{ Util.check(name.matches(rule), "The FamilyId \""+name+"\" is not valid: a FamilyId is 1 to 24 lowercase letters from a to z."); }
  static Optional<FamilyId> read(String desk){ return Optional.of(desk).filter(n -> n.matches(rule)).map(FamilyId::new); }
}
