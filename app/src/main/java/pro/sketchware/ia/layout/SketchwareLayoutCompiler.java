package pro.sketchware.ia.layout;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/** Compiles the structured AI contract into Android XML accepted by ViewBeanParser. */
public final class SketchwareLayoutCompiler {
    public static final int MAX_RESPONSE_CHARS = 262_144;
    static final int MAX_VIEW_COUNT = 200;
    static final int MAX_LAYOUT_DEPTH = 40;
    private static final int MAX_ATTRIBUTES_PER_VIEW = 64;
    private static final int MAX_ATTRIBUTE_VALUE_CHARS = 4_096;
    private static final Pattern VIEW_TYPE = Pattern.compile(
            "[A-Za-z_$][A-Za-z0-9_$]*(\\.[A-Za-z_$][A-Za-z0-9_$]*)*");
    private static final Pattern VIEW_ID = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
    private static final Pattern ATTRIBUTE_NAME = Pattern.compile(
            "(android|app):[A-Za-z_][A-Za-z0-9_]*");

    public String compile(String response) throws Exception {
        String clean = stripFences(response);
        if (clean.isEmpty()) throw new IllegalArgumentException("Empty layout response");
        if (clean.length() > MAX_RESPONSE_CHARS) {
            throw new IllegalArgumentException("Layout response exceeds the maximum size");
        }
        if (clean.startsWith("<")) return clean;
        JSONObject document = new JSONObject(clean);
        JSONObject root = document.optJSONObject("root");
        if (root == null) throw new IllegalArgumentException("Missing root object");

        String rootType = checkedViewType(root.optString("type", "LinearLayout"));
        Node rootNode = new Node("root", rootType,
                checkedAttributes(root.optJSONObject("attributes")), 0);
        JSONArray views = document.optJSONArray("views");
        if (views == null) throw new IllegalArgumentException("Missing views array");
        if (views.length() > MAX_VIEW_COUNT) {
            throw new IllegalArgumentException("Layout contains too many views");
        }
        Map<String, Node> nodes = new LinkedHashMap<>();
        nodes.put("root", rootNode);
        for (int i = 0; i < views.length(); i++) {
            JSONObject item = views.optJSONObject(i);
            if (item == null) throw new IllegalArgumentException("View entry " + i + " is not an object");
            String id = nonEmpty(item.optString("id"), "view_" + (i + 1));
            if (!VIEW_ID.matcher(id).matches() || "root".equals(id)) {
                throw new IllegalArgumentException("Invalid view id: " + id);
            }
            if (nodes.containsKey(id)) throw new IllegalArgumentException("Duplicate view id: " + id);
            String type = checkedViewType(item.optString("type", "TextView"));
            String parentId = nonEmpty(item.optString("parent"), "root");
            Node parent = nodes.get(parentId);
            if (parent == null) {
                throw new IllegalArgumentException("Parent must be root or an earlier view: " + parentId);
            }
            int depth = parent.depth + 1;
            if (depth > MAX_LAYOUT_DEPTH) {
                throw new IllegalArgumentException("Layout nesting exceeds " + MAX_LAYOUT_DEPTH + " levels");
            }
            Node node = new Node(id, type, checkedAttributes(item.optJSONObject("attributes")), depth);
            parent.children.put(node.id, node);
            nodes.put(id, node);
        }
        StringBuilder xml = new StringBuilder();
        appendNode(xml, rootNode, 0, true);
        return xml.toString();
    }

    private static String checkedViewType(String type) {
        String value = nonEmpty(type, "LinearLayout");
        if (!VIEW_TYPE.matcher(value).matches()) {
            throw new IllegalArgumentException("Invalid view type: " + value);
        }
        return value;
    }

    private static JSONObject checkedAttributes(JSONObject attributes) {
        JSONObject safeAttributes = attributes == null ? new JSONObject() : attributes;
        if (safeAttributes.length() > MAX_ATTRIBUTES_PER_VIEW) {
            throw new IllegalArgumentException("A view contains too many attributes");
        }
        JSONArray names = safeAttributes.names();
        for (int i = 0; names != null && i < names.length(); i++) {
            String name = names.optString(i);
            if (name.startsWith("xmlns") || "android:id".equals(name)) continue;
            if (!ATTRIBUTE_NAME.matcher(name).matches()) {
                throw new IllegalArgumentException("Invalid layout attribute: " + name);
            }
            Object value = safeAttributes.opt(name);
            if (!(value instanceof String || value instanceof Number || value instanceof Boolean)) {
                throw new IllegalArgumentException("Layout attribute must be a scalar: " + name);
            }
            if (String.valueOf(value).length() > MAX_ATTRIBUTE_VALUE_CHARS) {
                throw new IllegalArgumentException("Layout attribute value is too long: " + name);
            }
        }
        return safeAttributes;
    }

    public static String contractPrompt() {
        return "Return one JSON object only with this schema: "
                + "{\"root\":{\"type\":\"LinearLayout\",\"attributes\":{}},"
                + "\"views\":[{\"type\":\"TextView\",\"id\":\"text_title\","
                + "\"parent\":\"root\",\"attributes\":{\"android:text\":\"Title\"}}]}. "
                + "Use only components from the supplied Sketchware catalog. Views are flat and "
                + "parent references root or an earlier view id. Use unique snake_case ids, "
                + "android:/app: attributes only, and string/number/boolean attribute values. "
                + "Prefer a clear, usable mobile hierarchy, consistent spacing, and the project's "
                + "available resources. Do not invent drawable resources or add behavior/code. "
                + "Do not emit XML, markdown, comments or unknown fields.";
    }

    private void appendNode(StringBuilder out, Node node, int depth, boolean root) {
        String indent = "    ".repeat(Math.max(0, depth));
        out.append(indent).append('<').append(node.type);
        if (root) {
            out.append(" xmlns:android=\"http://schemas.android.com/apk/res/android\"")
                    .append(" xmlns:app=\"http://schemas.android.com/apk/res-auto\"");
        } else {
            out.append(" android:id=\"@+id/").append(xml(node.id)).append("\"");
        }
        if (!node.attributes.has("android:layout_width")) {
            out.append(" android:layout_width=\"").append(root ? "match_parent" : "wrap_content").append("\"");
        }
        if (!node.attributes.has("android:layout_height")) {
            out.append(" android:layout_height=\"").append(root ? "match_parent" : "wrap_content").append("\"");
        }
        JSONArray names = node.attributes.names();
        for (int i = 0; names != null && i < names.length(); i++) {
            String name = names.optString(i);
            if (name.startsWith("xmlns") || "android:id".equals(name)) continue;
            out.append(' ').append(name).append("=\"").append(xml(node.attributes.optString(name))).append("\"");
        }
        if (node.children.isEmpty()) {
            out.append(" />\n");
            return;
        }
        out.append(">\n");
        for (Node child : node.children.values()) appendNode(out, child, depth + 1, false);
        out.append(indent).append("</").append(node.type).append(">\n");
    }

    private static String stripFences(String value) {
        String clean = value == null ? "" : value.trim();
        if (clean.startsWith("```")) {
            int firstNewline = clean.indexOf('\n');
            int lastFence = clean.lastIndexOf("```");
            if (firstNewline >= 0 && lastFence > firstNewline) clean = clean.substring(firstNewline + 1, lastFence).trim();
        }
        return clean;
    }

    private static String nonEmpty(String value, String fallback) {
        return value == null || value.trim().isEmpty() ? fallback : value.trim();
    }

    private static String xml(String value) {
        return (value == null ? "" : value).replace("&", "&amp;").replace("\"", "&quot;")
                .replace("<", "&lt;").replace(">", "&gt;");
    }

    private static final class Node {
        final String id;
        final String type;
        final JSONObject attributes;
        final int depth;
        final Map<String, Node> children = new LinkedHashMap<>();
        Node(String id, String type, JSONObject attributes, int depth) {
            this.id = id; this.type = type;
            this.attributes = attributes == null ? new JSONObject() : attributes;
            this.depth = depth;
        }
    }
}
