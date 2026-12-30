package pro.sketchware.activities.projects;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import pro.sketchware.beans.BlockBean;
import pro.sketchware.beans.EventBean;
import pro.sketchware.core.codegen.BlockInterpreter;

public class ProjectStarterTemplatesTest {
    @Test
    public void functionalTemplatesHaveValidLayoutsAndWireActionsToViews() throws Exception {
        for (ProjectStarterTemplates.Template template : ProjectStarterTemplates.all()) {
            if (ProjectStarterTemplates.BLANK.equals(template.id)) continue;

            Set<String> viewIds = new HashSet<>();
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            Document document = factory.newDocumentBuilder()
                    .parse(new InputSource(new java.io.StringReader(template.layoutXml)));
            NodeList elements = document.getElementsByTagName("*");
            for (int i = 0; i < elements.getLength(); i++) {
                String id = ((Element) elements.item(i))
                        .getAttributeNS("http://schemas.android.com/apk/res/android", "id");
                if (id.startsWith("@+id/")) {
                    assertTrue("Duplicate view id " + id + " in " + template.id,
                            viewIds.add(id.substring("@+id/".length())));
                }
            }
            assertFalse("Template has no views: " + template.id, viewIds.isEmpty());
            assertTrue("Template has no behavior: " + template.id, template.actions.length > 0);

            for (ProjectStarterTemplates.Action action : template.actions) {
                assertFalse("Empty action code in " + template.id, action.code.trim().isEmpty());
                if (action.eventType == EventBean.EVENT_TYPE_ACTIVITY) {
                    assertEquals("onCreate", action.targetId);
                    assertEquals("initializeLogic", action.eventName);
                } else {
                    assertTrue("Missing action target " + action.targetId + " in " + template.id,
                            viewIds.contains(action.targetId));
                    assertEquals("onClick", action.eventName);
                }
            }
        }
    }

    @Test
    public void sourceActionBlockGeneratesItsJavaCodeUnchanged() {
        String code = "((android.widget.TextView) findViewById(R.id.result_text)).setText(\"ready\");";
        BlockBean block = ProjectStarterTemplates.createSourceBlock(code);
        String generated = new BlockInterpreter(
                "MainActivity", null, new ArrayList<>(java.util.Collections.singletonList(block)), false)
                .interpretBlocks();

        assertEquals(code, generated);
    }
}
