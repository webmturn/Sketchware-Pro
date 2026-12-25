package pro.sketchware.core.block;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class MoreblockSpecUtilsTest {
    @Test
    public void listReturnTypeKeepsItsLabelAndJavaType() {
        String spec = MoreblockSpecUtils.injectMbType("items %s.key", "items", "l|List Map");
        String name = MoreblockSpecUtils.getMbNameWithTypeFromSpec(spec);

        assertEquals("items[l|List Map] %s.key", spec);
        assertEquals("items", MoreblockSpecUtils.getMbName(name));
        assertEquals("items %s.key", MoreblockSpecUtils.getMbName(spec));
        assertEquals("l", MoreblockSpecUtils.getMoreblockType(spec));
        assertEquals("List Map", MoreblockSpecUtils.getMbTypeList(name));
        assertEquals("ArrayList<HashMap<String, Object>>", MoreblockSpecUtils.getMbTypeCode(name));
    }

    @Test
    public void statementBlockKeepsAnUnannotatedName() {
        String spec = MoreblockSpecUtils.injectMbType("save %s.value", "save", " ");
        assertEquals("save", MoreblockSpecUtils.getMbNameWithTypeFromSpec(spec));
        assertEquals("void", MoreblockSpecUtils.getMbTypeCode(spec));
        assertEquals(";", MoreblockSpecUtils.getMbEnd(MoreblockSpecUtils.getMoreblockType(spec)));
    }
}
