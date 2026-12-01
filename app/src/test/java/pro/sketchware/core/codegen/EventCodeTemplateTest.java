package pro.sketchware.core.codegen;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class EventCodeTemplateTest {
    @Test
    public void leavesJavaRemainderOperatorsAndPercentTextIntact() {
        assertEquals(
                "timer.post(() -> { int a = value % 2; int b = value%size; int c = value%n; log(\"100%\"); });",
                EventCodeTemplate.expand(
                        "###.post(() -> { int a = value % 2; int b = value%size; int c = value%n; %s });",
                        "timer", "log(\"100%\");"));
    }

    @Test
    public void keepsOldPlaceholdersAndEscapedPercents() {
        String template = "log(\"%%s\"); %s%n%1$s %<s";
        String body = "update(###);";
        assertEquals(
                String.format(template, body), EventCodeTemplate.expand(template, "button", body));
    }
}
