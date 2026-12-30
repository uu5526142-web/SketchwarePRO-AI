package pro.sketchware.activities.projects;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import pro.sketchware.R;
import pro.sketchware.beans.BlockBean;
import pro.sketchware.beans.EventBean;
import pro.sketchware.beans.ViewBean;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.core.project.ProjectDataStore;
import pro.sketchware.core.project.ProjectFileManager;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.tools.ViewBeanParser;

/** Built-in offline project starters for newly created Sketchware projects. */
public final class ProjectStarterTemplates {
    public static final String BLANK = "blank";

    private static final List<Template> TEMPLATES = Collections.unmodifiableList(Arrays.asList(
            new Template(BLANK, R.string.project_template_blank_title,
                    R.string.project_template_blank_description, "", new Action[0]),
            new Template("calculator", R.string.project_template_calculator_title,
                    R.string.project_template_calculator_description,
                    screen(text("calculator_title", "Simple calculator", 26)
                            + input("input_first_number", "First number", "numberDecimal|numberSigned")
                            + input("input_second_number", "Second number", "numberDecimal|numberSigned")
                            + "<LinearLayout android:layout_width=\"match_parent\" "
                            + "android:layout_height=\"wrap_content\" android:orientation=\"horizontal\">"
                            + rowButton("button_add", "+")
                            + rowButton("button_subtract", "-")
                            + rowButton("button_multiply", "×")
                            + rowButton("button_divide", "÷")
                            + "</LinearLayout>"
                            + output("result_text", "Enter two numbers to calculate.")),
                    click("button_add", calculatorCode("+", false)),
                    click("button_subtract", calculatorCode("-", false)),
                    click("button_multiply", calculatorCode("*", false)),
                    click("button_divide", calculatorCode("/", true))),
            new Template("temperature", R.string.project_template_temperature_title,
                    R.string.project_template_temperature_description,
                    screen(text("temperature_title", "Temperature converter", 26)
                            + input("input_temperature", "Temperature", "numberDecimal|numberSigned")
                            + button("button_c_to_f", "Convert C to F")
                            + button("button_f_to_c", "Convert F to C")
                            + output("result_text", "Choose a conversion.")),
                    click("button_c_to_f", temperatureCode(true)),
                    click("button_f_to_c", temperatureCode(false))),
            new Template("character_counter", R.string.project_template_character_title,
                    R.string.project_template_character_description,
                    screen(text("counter_title", "Character counter", 26)
                            + input("input_text", "Type or paste text", "textCapSentences|textMultiLine")
                            + button("button_count", "Count characters")
                            + output("result_text", "0 characters")),
                    click("button_count", characterCounterCode())),
            new Template("tasks", R.string.project_template_tasks_title,
                    R.string.project_template_tasks_description,
                    screen(text("tasks_title", "My tasks", 26)
                            + input("input_task", "Add a task", "textCapSentences")
                            + button("button_add_task", "Add task")
                            + button("button_clear_tasks", "Clear tasks")
                            + "<TextView android:id=\"@+id/task_list\" "
                            + "android:layout_width=\"match_parent\" android:layout_height=\"wrap_content\" "
                            + "android:minHeight=\"120dp\" android:padding=\"12dp\" "
                            + "android:textSize=\"16sp\" />"),
                    initialize("onCreate", tasksInitializeCode()),
                    click("button_add_task", tasksAddCode()),
                    click("button_clear_tasks", tasksClearCode()))
    ));

    private ProjectStarterTemplates() {
    }

    public static List<Template> all() {
        return TEMPLATES;
    }

    public static Template find(String id) {
        if (id == null) return TEMPLATES.get(0);
        for (Template template : TEMPLATES) {
            if (template.id.equals(id)) return template;
        }
        throw new IllegalArgumentException("Unknown starter template: " + id);
    }

    public static void apply(String projectId, String templateId) throws Exception {
        Template template = find(templateId);
        if (BLANK.equals(template.id)) return;

        ViewBeanParser parser = new ViewBeanParser(template.layoutXml);
        parser.setSkipRoot(true);
        List<ViewBean> views = parser.parse();
        if (views.isEmpty()) throw new IOException("Starter template contains no views: " + template.id);

        ProjectFileManager fileManager = ProjectDataManager.getFileManager(projectId);
        if (fileManager.getActivities().isEmpty()) {
            throw new IOException("New project has no main activity");
        }
        String xmlName = fileManager.getActivities().get(0).getXmlName();
        String javaName = fileManager.getActivities().get(0).getJavaName();
        ProjectDataStore dataStore = ProjectDataManager.getProjectDataManager(projectId);
        if (!dataStore.getViews(xmlName).isEmpty()) {
            throw new IOException("Cannot apply a starter template to a non-empty layout");
        }

        for (ViewBean view : views) {
            dataStore.addView(xmlName, view);
        }
        for (Action action : template.actions) {
            int targetType = action.eventType == EventBean.EVENT_TYPE_ACTIVITY
                    ? -1 : findViewType(views, action.targetId);
            if (action.eventType != EventBean.EVENT_TYPE_ACTIVITY && targetType < 0) {
                throw new IOException("Starter template action has no target view: " + action.targetId);
            }
            dataStore.addEvent(javaName, action.eventType, targetType, action.targetId, action.eventName);
            ArrayList<BlockBean> blocks = new ArrayList<>();
            blocks.add(createSourceBlock(action.code));
            dataStore.putBlocks(javaName, action.targetId + "_" + action.eventName, blocks);
        }

        String dataPath = SketchwarePaths.getDataPath(projectId);
        if (!dataStore.saveAllData()) {
            dataStore.viewMap.remove(xmlName);
            dataStore.eventMap.remove(javaName);
            dataStore.blockMap.remove(javaName);
            dataStore.fileUtil.deleteFileByPath(dataPath + File.separator + "view");
            dataStore.fileUtil.deleteFileByPath(dataPath + File.separator + "logic");
            throw new IOException("Failed to save starter project " + projectId);
        }
    }

    static BlockBean createSourceBlock(String code) {
        BlockBean block = new BlockBean("1", "%s.inputOnly", " ", "", "addSourceDirectly");
        block.parameters.add(code);
        return block;
    }

    private static int findViewType(List<ViewBean> views, String id) {
        for (ViewBean view : views) {
            if (view.id.equals(id)) return view.type;
        }
        return -1;
    }

    private static String screen(String content) {
        return "<LinearLayout xmlns:android=\"http://schemas.android.com/apk/res/android\" "
                + "android:layout_width=\"match_parent\" android:layout_height=\"match_parent\" "
                + "android:orientation=\"vertical\">"
                + "<ScrollView android:id=\"@+id/starter_scroll\" "
                + "android:layout_width=\"match_parent\" android:layout_height=\"match_parent\">"
                + "<LinearLayout android:id=\"@+id/starter_content\" "
                + "android:layout_width=\"match_parent\" android:layout_height=\"wrap_content\" "
                + "android:orientation=\"vertical\" android:padding=\"20dp\">"
                + content
                + "</LinearLayout></ScrollView></LinearLayout>";
    }

    private static String text(String id, String value, int size) {
        return "<TextView android:id=\"@+id/" + id + "\" "
                + "android:layout_width=\"match_parent\" android:layout_height=\"wrap_content\" "
                + "android:layout_marginBottom=\"12dp\" android:text=\"" + value + "\" "
                + "android:textSize=\"" + size + "sp\" android:textStyle=\"bold\" />";
    }

    private static String input(String id, String hint, String inputType) {
        return "<EditText android:id=\"@+id/" + id + "\" "
                + "android:layout_width=\"match_parent\" android:layout_height=\"wrap_content\" "
                + "android:layout_marginBottom=\"8dp\" android:hint=\"" + hint + "\" "
                + "android:inputType=\"" + inputType + "\" />";
    }

    private static String button(String id, String label) {
        return "<Button android:id=\"@+id/" + id + "\" "
                + "android:layout_width=\"match_parent\" android:layout_height=\"wrap_content\" "
                + "android:layout_marginTop=\"4dp\" android:text=\"" + label + "\" />";
    }

    private static String rowButton(String id, String label) {
        return "<Button android:id=\"@+id/" + id + "\" "
                + "android:layout_width=\"0dp\" android:layout_height=\"wrap_content\" "
                + "android:layout_weight=\"1\" android:text=\"" + label + "\" />";
    }

    private static String output(String id, String initialText) {
        return "<TextView android:id=\"@+id/" + id + "\" "
                + "android:layout_width=\"match_parent\" android:layout_height=\"wrap_content\" "
                + "android:layout_marginTop=\"12dp\" android:padding=\"12dp\" "
                + "android:text=\"" + initialText + "\" android:textSize=\"18sp\" />";
    }

    private static Action click(String targetId, String code) {
        return new Action(EventBean.EVENT_TYPE_VIEW, targetId, "onClick", code);
    }

    private static Action initialize(String targetId, String code) {
        return new Action(EventBean.EVENT_TYPE_ACTIVITY, targetId, "initializeLogic", code);
    }

    private static String calculatorCode(String operator, boolean division) {
        String calculation = switch (operator) {
            case "+" -> "first + second";
            case "-" -> "first - second";
            case "*" -> "first * second";
            default -> "first / second";
        };
        String divideGuard = division
                ? "if (second == 0.0d) {\n"
                        + "    ((android.widget.TextView) findViewById(R.id.result_text)).setText(\"Cannot divide by zero\");\n"
                        + "    return;\n"
                        + "}\n"
                : "";
        return "try {\n"
                + "    String firstText = ((android.widget.EditText) findViewById(R.id.input_first_number)).getText().toString().trim();\n"
                + "    String secondText = ((android.widget.EditText) findViewById(R.id.input_second_number)).getText().toString().trim();\n"
                + "    double first = Double.parseDouble(firstText);\n"
                + "    double second = Double.parseDouble(secondText);\n"
                + divideGuard
                + "    double result = " + calculation + ";\n"
                + "    ((android.widget.TextView) findViewById(R.id.result_text)).setText(String.format(java.util.Locale.getDefault(), \"%.2f\", result));\n"
                + "} catch (NumberFormatException error) {\n"
                + "    ((android.widget.TextView) findViewById(R.id.result_text)).setText(\"Enter two valid numbers\");\n"
                + "}";
    }

    private static String temperatureCode(boolean celsiusToFahrenheit) {
        String value = celsiusToFahrenheit ? "input * 9.0d / 5.0d + 32.0d"
                : "(input - 32.0d) * 5.0d / 9.0d";
        return "try {\n"
                + "    String raw = ((android.widget.EditText) findViewById(R.id.input_temperature)).getText().toString().trim();\n"
                + "    double input = Double.parseDouble(raw);\n"
                + "    double converted = " + value + ";\n"
                + "    ((android.widget.TextView) findViewById(R.id.result_text)).setText(String.format(java.util.Locale.getDefault(), \"%.2f\", converted));\n"
                + "} catch (NumberFormatException error) {\n"
                + "    ((android.widget.TextView) findViewById(R.id.result_text)).setText(\"Enter a valid temperature\");\n"
                + "}";
    }

    private static String characterCounterCode() {
        return "String text = ((android.widget.EditText) findViewById(R.id.input_text)).getText().toString();\n"
                + "int count = text.codePointCount(0, text.length());\n"
                + "((android.widget.TextView) findViewById(R.id.result_text)).setText(count + \" characters\");";
    }

    private static String tasksInitializeCode() {
        return "android.content.SharedPreferences taskPrefs = getPreferences(android.content.Context.MODE_PRIVATE);\n"
                + "((android.widget.TextView) findViewById(R.id.task_list)).setText(taskPrefs.getString(\"tasks\", \"\"));";
    }

    private static String tasksAddCode() {
        return "android.widget.EditText taskInput = findViewById(R.id.input_task);\n"
                + "String task = taskInput.getText().toString().trim();\n"
                + "if (task.isEmpty()) {\n"
                + "    taskInput.setError(\"Enter a task\");\n"
                + "    return;\n"
                + "}\n"
                + "android.content.SharedPreferences taskPrefs = getPreferences(android.content.Context.MODE_PRIVATE);\n"
                + "String currentTasks = taskPrefs.getString(\"tasks\", \"\");\n"
                + "String updatedTasks = currentTasks.isEmpty() ? \"- \" + task : currentTasks + \"\\n- \" + task;\n"
                + "taskPrefs.edit().putString(\"tasks\", updatedTasks).apply();\n"
                + "((android.widget.TextView) findViewById(R.id.task_list)).setText(updatedTasks);\n"
                + "taskInput.setText(\"\");";
    }

    private static String tasksClearCode() {
        return "getPreferences(android.content.Context.MODE_PRIVATE).edit().remove(\"tasks\").apply();\n"
                + "((android.widget.TextView) findViewById(R.id.task_list)).setText(\"\");";
    }

    public static final class Template {
        public final String id;
        public final int titleResId;
        public final int descriptionResId;
        final String layoutXml;
        final Action[] actions;

        private Template(String id, int titleResId, int descriptionResId,
                         String layoutXml, Action... actions) {
            this.id = id;
            this.titleResId = titleResId;
            this.descriptionResId = descriptionResId;
            this.layoutXml = layoutXml;
            this.actions = actions;
        }
    }

    static final class Action {
        final int eventType;
        final String targetId;
        final String eventName;
        final String code;

        Action(int eventType, String targetId, String eventName, String code) {
            this.eventType = eventType;
            this.targetId = targetId;
            this.eventName = eventName;
            this.code = code;
        }
    }
}
