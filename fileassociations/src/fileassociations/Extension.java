package fileassociations;

public record Extension(String name){
  public Extension{ Util.check(name.matches("[a-z0-9]{1,14}"), "The Extension \""+name+"\" is not valid: an Extension is 1 to 14 lowercase letters from a to z and digits, with no dot."); }
}
