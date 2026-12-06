import com.authmebia.dialog.shared.ButtonPosition;

import java.util.Arrays;
import java.util.List;

/**
 * Self-check for the button ordering logic. No framework: compile the class with
 * the plugin on the classpath and run it.
 *
 * <pre>
 * javac -d /tmp/bp src/main/java/com/authmebia/dialog/shared/ButtonPosition.java tools/ButtonPositionCheck.java
 * java -ea -cp /tmp/bp ButtonPositionCheck
 * </pre>
 */
public final class ButtonPositionCheck {

    private static String join(List<String> list) {
        return String.join(",", list);
    }

    private static void expect(String what, String expected, List<String> actual) {
        String got = join(actual);
        if (!expected.equals(got)) {
            throw new AssertionError(what + ": expected [" + expected + "] got [" + got + "]");
        }
    }

    public static void main(String[] args) {
        List<String> main = List.of("login", "register", "logout");
        List<String> extras = List.of("discord", "rules", "help");

        // Existing behaviour: no positions at all -> appended in config order.
        expect("no positions", "login,register,logout,discord,rules,help",
                ButtonPosition.merge(main, extras, List.of()));

        // top goes above the cluster; bottom stays last even after unpositioned ones.
        expect("top+bottom", "discord,login,register,logout,rules,help",
                ButtonPosition.merge(main, extras, Arrays.asList(
                        ButtonPosition.parse("top"), null, ButtonPosition.parse("bottom"))));

        // A 1-based index is a slot in the list built so far.
        expect("index 2", "login,discord,register,logout,rules,help",
                ButtonPosition.merge(main, extras, Arrays.asList(
                        ButtonPosition.parse("2"), null, null)));

        // Out of range is clamped, never an error.
        expect("index 99", "login,register,logout,discord,rules,help",
                ButtonPosition.merge(main, extras, Arrays.asList(
                        ButtonPosition.parse("99"), null, null)));

        // Reordering a screen's own buttons: top first, bottom truly last.
        expect("reorder", "c,b,a",
                ButtonPosition.merge(List.of(), List.of("a", "b", "c"), Arrays.asList(
                        ButtonPosition.parse("bottom"), null, ButtonPosition.parse("top"))));

        if (ButtonPosition.parse("middle") != null) throw new AssertionError("garbage accepted");
        if (ButtonPosition.parse("0") != null) throw new AssertionError("0 accepted");
        if (ButtonPosition.parse("") != null) throw new AssertionError("empty accepted");
        if (ButtonPosition.parse(null) != null) throw new AssertionError("null accepted");
        if (ButtonPosition.parse(" TOP ").kind() != ButtonPosition.Kind.TOP) {
            throw new AssertionError("case/space not trimmed");
        }
        System.out.println("ButtonPositionCheck OK");
    }
}
