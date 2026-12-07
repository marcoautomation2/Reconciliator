package fileassociations;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.regex.Pattern;
import java.util.stream.Stream;

final class Err{
  static final String hole= "[###]";
  static boolean strCmp(String expected, String actual){
    var regex= Util.join(Stream.of(expected.trim().split(Pattern.quote(hole), -1)).map(Pattern::quote), "", ".*", "");
    if (!Pattern.compile(regex, Pattern.DOTALL).matcher(actual.trim()).matches()){ assertEquals(expected.trim(), actual.trim()); }
    return true;
  }
  @SuppressWarnings("restricted")
  static boolean noProgramOpens(Path path){
    var name= path.getFileName().toString();
    var extension= name.contains(".") ? name.substring(name.lastIndexOf('.')) : ".";
    try (var arena= Arena.ofConfined()){
      var query= Linker.nativeLinker().downcallHandle(SymbolLookup.libraryLookup("shlwapi.dll", arena).findOrThrow("AssocQueryStringW"),
        FunctionDescriptor.of(JAVA_INT, JAVA_INT, JAVA_INT, ADDRESS, ADDRESS, ADDRESS, ADDRESS));
      var res= (int)query.invokeExact(0x400, 20, arena.allocateFrom(extension, StandardCharsets.UTF_16LE), MemorySegment.NULL, MemorySegment.NULL, arena.allocate(JAVA_INT));
      assert res == 1 || res == 0x80070483;
      return res == 0x80070483;
    }
    catch (Throwable e){ throw new AssertionError(e); }
  }
}
