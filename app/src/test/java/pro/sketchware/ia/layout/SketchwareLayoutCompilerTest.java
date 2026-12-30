package pro.sketchware.ia.layout;

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

public class SketchwareLayoutCompilerTest {

    private final SketchwareLayoutCompiler compiler = new SketchwareLayoutCompiler();

    @Test
    public void compilesNestedViewsAndEscapesAttributeValues() throws Exception {
        String xml = compiler.compile("{\"root\":{\"type\":\"LinearLayout\"},\"views\":["
                + "{\"type\":\"TextView\",\"id\":\"title\",\"parent\":\"root\","
                + "\"attributes\":{\"android:text\":\"A & B <C>\"}},"
                + "{\"type\":\"Button\",\"id\":\"action\",\"parent\":\"title\"}]}");

        assertTrue(xml.contains("android:text=\"A &amp; B &lt;C&gt;\""));
        assertTrue(xml.contains("<Button android:id=\"@+id/action\""));
    }

    @Test
    public void rejectsDuplicateIdsAndInvalidParentReferences() {
        assertRejected("{\"root\":{\"type\":\"LinearLayout\"},\"views\":["
                + "{\"type\":\"TextView\",\"id\":\"same\",\"parent\":\"root\"},"
                + "{\"type\":\"Button\",\"id\":\"same\",\"parent\":\"root\"}]}");
        assertRejected("{\"root\":{\"type\":\"LinearLayout\"},\"views\":["
                + "{\"type\":\"TextView\",\"id\":\"child\",\"parent\":\"missing\"}]}");
    }

    @Test
    public void rejectsUnsafeTypeAttributeAndExcessiveDepth() {
        assertRejected("{\"root\":{\"type\":\"LinearLayout><script\"},\"views\":[]}");
        assertRejected("{\"root\":{\"type\":\"LinearLayout\"},\"views\":["
                + "{\"type\":\"TextView\",\"id\":\"child\",\"parent\":\"root\","
                + "\"attributes\":{\"onClick\":\"unsafe\"}}]}");

        StringBuilder spec = new StringBuilder("{\"root\":{\"type\":\"LinearLayout\"},\"views\":[");
        String parent = "root";
        for (int i = 0; i <= 40; i++) {
            if (i > 0) spec.append(',');
            String id = "view_" + i;
            spec.append("{\"type\":\"LinearLayout\",\"id\":\"").append(id)
                    .append("\",\"parent\":\"").append(parent).append("\"}");
            parent = id;
        }
        spec.append("]}");
        assertRejected(spec.toString());
    }

    private void assertRejected(String spec) {
        try {
            compiler.compile(spec);
            fail("Expected invalid layout spec to be rejected");
        } catch (Exception expected) {
            assertTrue(expected.getMessage() != null && !expected.getMessage().isEmpty());
        }
    }
}
