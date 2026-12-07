package fileassociations;

public record FamilyId(String name){
  public FamilyId{ Util.check(name.matches("[a-z]{1,24}"), "The FamilyId \""+name+"\" is not valid: a FamilyId is 1 to 24 lowercase letters from a to z."); }
}
