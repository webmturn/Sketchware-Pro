package pro.sketchware.core.codegen;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class BlockReturnAnalyzerTest {
    @Test
    public void conditionalBreakNeedsAFallbackReturn() {
        String code =
                """
                switch (value) {
                    case 1:
                        if (finished) { break; }
                        return 1;
                    default:
                        return 2;
                }
                """;
        assertEquals(code + "\r\nreturn -1;", generate(code));
    }

    @Test
    public void adjacentCasesCanShareAReturn() {
        String code =
                """
                switch (value) {
                    case 0:
                    case 1:
                        if (finished) return 1;
                    case 2:
                        return 2;
                    default:
                        return 3;
                }
                """;
        assertEquals(code, generate(code));
    }

    @Test
    public void breakInTheInnerSwitchDoesNotExitTheOuterSwitch() {
        String code =
                """
                switch (value) {
                    case 1:
                        switch (other) {
                            default: break;
                        }
                        return 1;
                    default:
                        return 2;
                }
                """;
        assertEquals(code, generate(code));
    }

    @Test
    public void matchingNoCaseNeedsAFallbackReturn() {
        String code = "switch (value) { case 0: case 1: return 1; }";
        assertEquals(code + "\r\nreturn -1;", generate(code));
    }

    private static String generate(String code) {
        return ManageEvent.buildMethodWithFallbackReturn("%s", code, "-1");
    }
}
