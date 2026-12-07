package fileassociations;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.regex.Pattern;
import java.util.stream.Stream;

final class Err{
  static final String hole= "[###]";
  static void strCmp(String expected, String actual){
    var regex= Util.join(Stream.of(expected.trim().split(Pattern.quote(hole), -1)).map(Pattern::quote), "", ".*", "");
    if (!Pattern.compile(regex, Pattern.DOTALL).matcher(actual.trim()).matches()){ assertEquals(expected.trim(), actual.trim()); }
  }
}
