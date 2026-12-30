package pro.sketchware.ia;

import android.content.Context;
import android.util.Log;

import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;

import pro.sketchware.SketchApplication;
import pro.sketchware.ia.layout.LayoutComponentRegistry;
import pro.sketchware.ia.layout.LayoutGenerationValidator;
import pro.sketchware.ia.layout.LayoutProjectContext;
import pro.sketchware.ia.layout.LayoutVisionSupport;
import pro.sketchware.ia.layout.SketchwareLayoutCompiler;
import pro.sketchware.network.AiProviderService;

/** Structured, validated Sketchware layout generation pipeline. */
public final class GeradorDeLayout {
    private static final String TAG = "GeradorDeLayout";
    private static final int MAX_REPAIR_ATTEMPTS = 2;

    public static final class Result {
        public final String xml;
        public final String spec;

        public Result(String xml, String spec) {
            this.xml = xml;
            this.spec = spec;
        }
    }

    private final String request;
    private final boolean editing;
    private final String rootPreference;
    private final List<LayoutHistoryManager.HistoryEntry> history;
    private final LayoutProjectContext projectContext;
    private final LayoutComponentRegistry componentRegistry;
    private final SketchwareLayoutCompiler compiler = new SketchwareLayoutCompiler();

    public GeradorDeLayout(String texto) {
        this(texto, false, "",
                new LayoutProjectContext("", new ArrayList<>(), "", new ArrayList<>()),
                new LayoutComponentRegistry(), new ArrayList<>());
    }

    public GeradorDeLayout(String prompt, boolean editing, String rootPreference,
                           LayoutProjectContext projectContext,
                           LayoutComponentRegistry componentRegistry,
                           List<LayoutHistoryManager.HistoryEntry> history) {
        this.request = prompt == null ? "" : prompt.trim();
        this.editing = editing;
        this.rootPreference = rootPreference == null ? "" : rootPreference.trim();
        this.projectContext = projectContext == null
                ? new LayoutProjectContext("", new ArrayList<>(), "", new ArrayList<>())
                : projectContext;
        this.componentRegistry = componentRegistry == null
                ? new LayoutComponentRegistry()
                : componentRegistry;
        this.history = history == null ? new ArrayList<>() : history;
    }

    public Result generate() throws IOException {
        Context context = SketchApplication.getContext();
        LayoutGeneratorModelSelector.SelectedModel selectedModel =
                LayoutGeneratorModelSelector.getCurrentChatModel(context);
        boolean visionEnabled = LayoutVisionSupport.supports(selectedModel.providerId, selectedModel.modelName);
        List<String> images = visionEnabled ? projectContext.referenceImages : new ArrayList<>();

        Log.d(TAG, "Layout generation using model: " + selectedModel
                + ", editing=" + editing + ", rootPref=" + rootPreference
                + ", vision=" + visionEnabled + ", images=" + images.size());

        String systemPrompt = "You are the Sketchware native layout planner. "
                + "Follow the supplied component catalog and defaults exactly. "
                + SketchwareLayoutCompiler.contractPrompt();
        String userPrompt = buildPrompt(visionEnabled);

        String response = AiProviderService.getInstance().sendTextMessage(
                selectedModel.providerId,
                selectedModel.modelName,
                systemPrompt,
                userPrompt,
                images
        );

        LayoutGenerationValidator validator =
                new LayoutGenerationValidator(componentRegistry, projectContext.drawables);
        String lastErrors = "";
        String lastSpec = "";

        for (int attempt = 0; attempt <= MAX_REPAIR_ATTEMPTS; attempt++) {
            if (response != null && response.length() > SketchwareLayoutCompiler.MAX_RESPONSE_CHARS) {
                throw new IOException("AI layout response exceeds the maximum size");
            }
            try {
                lastSpec = extractSpecJson(response);
                String xml = compiler.compile(response);
                LayoutGenerationValidator.Result validation = validator.validate(xml);
                if (validation.isValid()) {
                    return new Result(xml, lastSpec);
                }
                lastErrors = validation.repairPrompt();
            } catch (Exception e) {
                lastErrors = "Invalid structured response: "
                        + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            }
            if (attempt >= MAX_REPAIR_ATTEMPTS) break;
            String repairPrompt = "Repair the previous structured layout.\n"
                    + "Original request:\n" + request + "\n\n"
                    + "Validation errors:\n- " + lastErrors + "\n\n"
                    + "Previous response excerpt:\n" + excerpt(response, 12_000) + "\n\n"
                    + SketchwareLayoutCompiler.contractPrompt();
            response = AiProviderService.getInstance().sendTextMessage(
                    selectedModel.providerId, selectedModel.modelName,
                    systemPrompt, repairPrompt, images);
        }
        throw new IOException("Layout incompatible with Sketchware: " + lastErrors);
    }

    private String buildPrompt(boolean visionEnabled) {
        StringJoiner prompt = new StringJoiner("\n");
        prompt.add(projectContext.toPrompt(componentRegistry));
        prompt.add("Mode: " + (editing ? "EDIT_EXISTING_LAYOUT" : "CREATE_NEW_LAYOUT"));
        if (!rootPreference.isEmpty()) {
            prompt.add("Preferred root container: " + rootPreference);
        }
        if (!projectContext.referenceImages.isEmpty() && !visionEnabled) {
            prompt.add("Reference images were selected, but the configured model is not vision-capable. "
                    + "Use only the written reference notes and do not claim to have inspected the images.");
        }
        appendHistorySummary(prompt);
        prompt.add("User intent:");
        prompt.add(request);
        prompt.add("");
        prompt.add(SketchwareLayoutCompiler.contractPrompt());
        return prompt.toString();
    }

    private void appendHistorySummary(StringJoiner prompt) {
        if (history.isEmpty()) return;
        prompt.add("Recent accepted intent examples (do not copy obsolete hierarchy):");
        int chars = 0;
        for (int i = history.size() - 1; i >= 0 && chars < 4000; i--) {
            LayoutHistoryManager.HistoryEntry entry = history.get(i);
            String line = "- " + safe(entry.userPrompt);
            prompt.add(line);
            chars += line.length();
        }
        prompt.add("");
    }

    private static String extractSpecJson(String response) {
        if (response == null) return "";
        String trimmed = response.trim();
        if (trimmed.startsWith("```")) {
            int firstNewline = trimmed.indexOf('\n');
            int lastFence = trimmed.lastIndexOf("```");
            if (firstNewline >= 0 && lastFence > firstNewline) {
                trimmed = trimmed.substring(firstNewline + 1, lastFence).trim();
            }
        }
        try {
            new JSONObject(trimmed);
            return trimmed;
        } catch (Exception ignored) {
            return "";
        }
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }

    private static String excerpt(String value, int maxChars) {
        if (value == null || value.length() <= maxChars) return safe(value);
        return value.substring(0, maxChars) + "\n[response excerpt truncated]";
    }
}
