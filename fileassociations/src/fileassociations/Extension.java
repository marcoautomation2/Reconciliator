package fileassociations;

import java.util.Optional;

public record Extension(String name) implements Comparable<Extension>{
  public Extension{ Util.check(name.matches("[a-z0-9]{1,14}"), "The Extension \""+name+"\" is not valid: an Extension is 1 to 14 lowercase letters from a to z and digits, with no dot."); }
  public int compareTo(Extension other){ return name.compareTo(other.name); }
  static Optional<Extension> read(String desk){ return Optional.of(Util.lower(desk)).filter(n -> n.matches("[a-z0-9]{1,14}")).map(Extension::new); }
}
