/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.structured.assembler;

import com.fasterxml.jackson.core.JsonPointer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.MissingResourceException;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Resolves the package's explicit label locations against the existing CARLOS bundles.
 * Locations address display text only. They cannot rewrite a binding, stored answer,
 * control type, operation, or route. Only the per-request display copy is translated.
 */
public final class NativeFormLabels {
    private static final String FORMAT = "format";
    private static final String LAYOUT = "layout";
    private static final String LABELS = "labels";
    private static final String SEQUENTIAL = "sequential";
    private static final String BOTTOM = "bottom";
    private static final String STEP_TABLE = "stepTable";

    private static final String BUNDLE = "oscarResources";
    private static final ResourceBundle ENGLISH = ResourceBundle.getBundle(BUNDLE, Locale.ENGLISH);
    private static final Set<String> PROPERTIES = Set.of(FORMAT, LAYOUT, LABELS, "buttons");
    private static final String INDEX = "(?:0|[1-9]\\d{0,4})";
    private static final Pattern LOCATION = Pattern.compile("/title|/fields/[A-Za-z0-9_.-]{1,128}/invalidMessage"
            + "|/pages/" + INDEX + "(?:/label|(?:/items/" + INDEX + "){1,48})");
    private static final Pattern RESOURCE = Pattern.compile("(?:global\\.(?:yes|no|na)|(?:colcamex\\.formBPMH|form)\\.[A-Za-z0-9_.-]{1,128})");
    private static final Pattern PUNCTUATION = Pattern.compile("[ :;,.!?()<>-]{1,16}");
    private final ResourceBundle resources;

    NativeFormLabels(Locale locale) {
        resources = bundle(locale);
    }

    private static ResourceBundle bundle(Locale locale) {
        if (locale == null) return ENGLISH;
        try {
            return ResourceBundle.getBundle(BUNDLE, locale,
                    ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES));
        } catch (MissingResourceException _) {
            return ENGLISH;
        }
    }

    private String message(String key) {
        return (resources.containsKey(key) ? resources : ENGLISH).getString(key);
    }

    String language() {
        return resources.getLocale().toLanguageTag();
    }

    /** Check a release before activating its routes, without modifying the verified definition. */
    public static void validate(ObjectNode display, JsonNode presentation) {
        if (presentation == null) return;
        var labels = new NativeFormLabels(Locale.ENGLISH);
        labels.localize(display.deepCopy(), presentation);
        labels.buttons(presentation);
        layout(presentation);
    }

    Map<String, String> buttons(JsonNode presentation) {
        // Keep action semantics host-owned. PDF buttons may use either of the historical captions.
        var result = new HashMap<>(Map.of("save", message("global.save"), "saveExit", message("global.saveExit"),
                "exit", message("global.btnExit"), "browserPrint", message("global.btnPrint"),
                "studyId", ENGLISH.getString("form.common.studyId")));
        if (presentation != null) {
            var buttons = presentation.required("buttons");
            boolean sequential = presentation.path(LAYOUT).has(SEQUENTIAL);
            if (!buttons.isObject() || buttons.has("previous") != sequential || buttons.has("next") != sequential) {
                throw new IllegalArgumentException("Missing or unexpected native form navigation");
            }
            buttons.properties().forEach(entry -> addButton(result, entry.getKey(), entry.getValue()));
        }
        return Map.copyOf(result);
    }

    private void addButton(Map<String, String> result, String name, JsonNode value) {
        switch (name) {
            case "browserPrint" -> {
                if (!value.isTextual() || !Set.of("Print Pdf", "Print PDF", "Print").contains(value.textValue())) {
                    throw new IllegalArgumentException("Invalid native report caption");
                }
                result.put(name, value.textValue());
            }
            case "studyId" -> {
                String key = value.textValue();
                if (key == null || !RESOURCE.matcher(key).matches() || !key.endsWith(".studyId")
                        || !ENGLISH.containsKey(key)) {
                    throw new IllegalArgumentException("Invalid native form study label");
                }
                // The footer supplies the colon for all editions.
                String label = message(key);
                result.put(name, label.endsWith(":") ? label.substring(0, label.length() - 1) : label);
            }
            case "previous", "next" -> result.put(name, navigation(name, value));
            default -> throw new IllegalArgumentException("Unsupported native form button");
        }
    }

    private String navigation(String name, JsonNode value) {
        if (value.isObject() && value.size() == 1 && value.path("text").isTextual()) {
            String text = value.get("text").textValue();
            if (!text.isBlank() && text.length() <= 100 && text.chars().noneMatch(Character::isISOControl)) {
                return text;
            }
        }
        if (value.isArray() && value.size() <= 3) {
            for (var item : value) {
                if (!item.isTextual() || (!PUNCTUATION.matcher(item.textValue()).matches()
                        && !item.textValue().endsWith("." + name + "Page"))) {
                    throw new IllegalArgumentException("Invalid native form navigation token");
                }
            }
            return translate(value);
        }
        throw new IllegalArgumentException("Invalid native form navigation label");
    }

    /** Only bounded metrics and enumerated tokens can reach the host stylesheet. */
    static Map<String, Object> layout(JsonNode presentation) {
        if (presentation == null) return Map.of();
        JsonNode layout = presentation.required(LAYOUT);
        if (!layout.isObject()) throw new IllegalArgumentException("Expected native form layout object");
        var result = new HashMap<String, Object>();
        layout.properties().forEach(entry -> {
            String name = entry.getKey();
            JsonNode value = entry.getValue();
            if (value.isTextual()) result.put(name, layoutToken(name, value));
            else result.put(name, layoutMetric(name, value));
        });
        if (result.containsKey(STEP_TABLE) && !result.containsKey(SEQUENTIAL)) {
            throw new IllegalArgumentException("Step table requires sequential navigation");
        }
        if (result.containsKey(STEP_TABLE) && !BOTTOM.equals(result.getOrDefault("actionPosition", BOTTOM))) {
            throw new IllegalArgumentException("Step table requires a single footer");
        }
        return Map.copyOf(result);
    }

    private static String layoutToken(String name, JsonNode value) {
        String token = value.textValue();
        boolean supported = switch (name) {
            case "actionPosition" -> Set.of("top", BOTTOM, "both").contains(token);
            case "actionWidth" -> "auto".equals(token);
            case "fontFamily" -> Set.of("arial", "helvetica", "verdana").contains(token);
            default -> false;
        };
        if (!supported) throw new IllegalArgumentException("Invalid native form layout token");
        return token;
    }

    private static int layoutMetric(String name, JsonNode value) {
        if (!value.isIntegralNumber() || !value.canConvertToInt()) {
            throw new IllegalArgumentException("Expected integer native form layout hint");
        }
        int n = value.intValue();
        boolean supported = switch (name) {
            case "sheetWidth", "minWidth" -> n >= 240 && n <= 2400; // px
            case "fontSizePt" -> n >= 8 && n <= 24;
            case "actionWidth" -> n >= 48 && n <= 320; // px
            case "actionGap" -> n >= 0 && n <= 3200; // hundredths of px
            case "sheetHeight" -> n >= 100 && n <= 1200; // px
            case "subjectHeight" -> n >= 10 && n <= 120;   // px
            case "answerHeight" -> n >= 3000 && n <= 10000; // hundredths of vh
            case "nestedHeight" -> n >= 16 && n <= 640;   // px
            case "studyOffset" -> n >= -4 && n <= 4;      // px
            case "fluidWidth", "staticText", "inset", SEQUENTIAL, STEP_TABLE, "directSave" -> n == 1;
            default -> false;
        };
        if (!supported) throw new IllegalArgumentException("Invalid native form layout hint");
        return n;
    }

    void localize(ObjectNode display, JsonNode presentation) {
        if (presentation == null) return;
        if (!presentation.isObject() || presentation.size() != PROPERTIES.size()
                || !PROPERTIES.stream().allMatch(presentation::has) || !presentation.get(FORMAT).isInt()
                || presentation.get(FORMAT).intValue() != 1 || !presentation.get(LABELS).isObject()) {
            throw new IllegalArgumentException("Malformed native form presentation");
        }
        presentation.get(LABELS).properties().forEach(entry -> {
            var location = entry.getKey();
            if (!LOCATION.matcher(location).matches()) {
                throw new IllegalArgumentException("Invalid native form label target");
            }
            var pointer = JsonPointer.compile(location);
            if (!display.at(pointer).isTextual()) {
                throw new IllegalArgumentException("Missing native form label target");
            }
            var text = translate(entry.getValue());
            var parent = display.at(pointer.head());
            switch (parent) {
                case ObjectNode object -> object.put(pointer.last().getMatchingProperty(), text);
                case ArrayNode array -> array.set(pointer.last().getMatchingIndex(), TextNode.valueOf(text));
                default -> throw new IllegalArgumentException("Invalid native form label container");
            }
        });
    }

    private String labelText(String value) {
        // Legacy translations may carry only the date hint's small-text wrapper. The
        // host recreates the hint as an element and never emits translation markup.
        var text = message(value);
        if ("colcamex.formBPMH.patient.dob".equals(value)) {
            text = text.replace("<span class=\"smallText\">", "").replace("</span>", "");
        }
        return text;
    }

    private String translate(JsonNode tokens) {
        if (!tokens.isArray() || tokens.isEmpty() || tokens.size() > 16) {
            throw new IllegalArgumentException("Expected a bounded list of label tokens");
        }
        var translated = new StringBuilder();
        boolean hasKey = false;
        for (var token : tokens) {
            if (!token.isTextual()) throw new IllegalArgumentException("Expected a native form label token");
            String value = token.textValue();
            if (PUNCTUATION.matcher(value).matches()) {
                translated.append(value);
            } else {
                if (!RESOURCE.matcher(value).matches() || !ENGLISH.containsKey(value)) {
                    throw new IllegalArgumentException("Unknown native form message key");
                }
                hasKey = true;
                translated.append(labelText(value));
            }
        }
        if (!hasKey || translated.toString().isBlank()) throw new IllegalArgumentException("Missing native form message");
        return translated.toString();
    }
}
