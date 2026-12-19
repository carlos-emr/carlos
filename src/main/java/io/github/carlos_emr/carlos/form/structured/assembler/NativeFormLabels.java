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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

/**
 * Compatibility with the labels used by the old fmt:message tags. Only the host chooses
 * resource keys. Localize display text in a per-request copy, never bindings, tokens, raw
 * patient values, hard-coded clinical prompts, or the reviewed release bytes.
 */
final class NativeFormLabels {
    private static final String INTERNET = "form.internetAccess.";
    private static final List<String> INTERNET_ITEMS = List.of("title", "q1", "q2", "q3", "q4", "q5", "home", "work", "hours");
    private static final String WALK = "form.2MinWalk.";
    private static final List<String> WALK_ITEMS = List.of("heading", "section.walk", "distance", "unitMeter",
            "section.lowerExtremityFunctionTest", "balance", "triedButUnable", "fullTandem3To9Secs",
            "sideBySide10Secs", "fullTandem10Secs", "semiTandem10Secs", "comments", "walkPrompt",
            "beginTiming", "recordSeconds", "standPrompt", "recordUnsafe", "unableToStand");
    private static final ResourceBundle ENGLISH = ResourceBundle.getBundle("oscarResources", Locale.ENGLISH);

    private final ResourceBundle resources;

    NativeFormLabels(Locale locale) {
        resources = bundle(locale);
    }

    private static ResourceBundle bundle(Locale locale) {
        if (locale == null) return ENGLISH;
        try {
            return ResourceBundle.getBundle("oscarResources", locale,
                    ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES));
        } catch (MissingResourceException unsupportedLocale) {
            return ENGLISH;
        }
    }

    private String message(String key) {
        return (resources.containsKey(key) ? resources : ENGLISH).getString(key);
    }

    String language() {
        return resources.getLocale().toLanguageTag();
    }

    Map<String, String> buttons(String packageId) {
        return Map.of("save", message("global.save"), "saveExit", message("global.saveExit"),
                "exit", message("global.btnExit"), "browserPrint", message("global.btnPrint"),
                "studyId", "2minwalk".equals(packageId) ? message("form.common.studyId") : "Study ID");
    }

    void localize(ObjectNode display) {
        switch (display.required("id").textValue()) {
            case "2minwalk" -> localizeWalk(display);
            case "internet-access" -> localizeInternet(display);
            case "treatment-preference" -> { /* Only footer actions used resource keys. */ }
            default -> throw new IllegalArgumentException("Unsupported form localization");
        }
    }

    private void localizeInternet(ObjectNode display) {
        String title = message(INTERNET + "title");
        display.put("title", title);
        ((ObjectNode) display.requiredAt("/pages/0")).put("label", title);
        var translations = new HashMap<String, String>();
        for (String suffix : INTERNET_ITEMS) {
            String key = INTERNET + suffix;
            translations.put(ENGLISH.getString(key), message(key));
        }
        translations.put(ENGLISH.getString("global.yes"), message("global.yes"));
        translations.put(ENGLISH.getString("global.no"), message("global.no"));
        translations.put(ENGLISH.getString(INTERNET + "other") + "; " + ENGLISH.getString(INTERNET + "specifyWhere"),
                message(INTERNET + "other") + "; " + message(INTERNET + "specifyWhere"));
        translateItems(display.requiredAt("/pages/0"), translations);
    }

    private void localizeWalk(ObjectNode display) {
        display.put("title", message(WALK + "title"));
        ((ObjectNode) display.requiredAt("/pages/0")).put("label", message(WALK + "heading"));
        ((ObjectNode) display.requiredAt("/fields/distance")).put("invalidMessage", message(WALK + "msgDistanceFormat"));
        var translations = new HashMap<String, String>();
        for (String suffix : WALK_ITEMS) {
            String key = WALK + suffix;
            translations.put(ENGLISH.getString(key), message(key));
        }
        translateItems(display.requiredAt("/pages/0"), translations);
    }

    private static void translateItems(JsonNode parent, Map<String, String> translations) {
        if (!(parent.path("items") instanceof ArrayNode items)) return;
        for (int index = 0; index < items.size(); index++) {
            var item = items.get(index);
            if (item.isTextual()) {
                String original = item.textValue();
                String label = original.strip();
                if (label.endsWith(":")) label = label.substring(0, label.length() - 1);
                String translated = translations.get(label);
                if (translated != null) items.set(index, original.replace(label, translated));
            } else {
                translateItems(item, translations);
            }
        }
    }
}
