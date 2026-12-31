/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.test.web;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

/**
 * Finds in a drawn page what a browser does not run because of {@code <carlos:scriptPolicy/>}.
 *
 * <p>The source of a page does not show everything: a part whose name is a value, a tag file, or HTML that Java makes. In
 * the drawn page all of it is there.</p>
 *
 * @since 2026-12-31
 */
final class RefusedScripts {

    private static final Set<String> ADDRESSES = Set.of("href", "xlink:href", "src", "action", "formaction", "data");
    private static final Set<String> OTHER_PROGRAMS = Set.of("", "module", "importmap", "speculationrules");
    private static final int SHOWN = 100;

    private RefusedScripts() {
    }

    static List<String> of(String html) {
        List<String> refused = new ArrayList<>();
        collect(Jsoup.parse(html), refused);
        return refused;
    }

    private static void collect(Document page, List<String> refused) {
        for (Element element : page.getAllElements()) {
            for (Attribute attribute : element.attributes()) {
                String name = attribute.getKey().toLowerCase(Locale.ROOT);
                if ("srcdoc".equals(name)) {
                    collect(Jsoup.parse(attribute.getValue()), refused);
                } else if (name.matches("on[a-z]+") || ADDRESSES.contains(name) && isScript(attribute.getValue())) {
                    refused.add(describe(element, name + "=\"" + attribute.getValue() + "\""));
                }
            }
            if ("script".equals(element.normalName())) {
                collectScript(element, refused);
            }
        }
    }

    private static void collectScript(Element script, List<String> refused) {
        String type = script.attr("type").strip().toLowerCase(Locale.ROOT);
        if (script.hasAttr("src")) {
            if (script.attr("src").strip().matches("(?:[A-Za-z][\\w+.-]*:|//).*")) {
                refused.add(describe(script, "src=\"" + script.attr("src") + "\" from another place"));
            }
        } else if (OTHER_PROGRAMS.contains(type) || type.contains("script")) {
            refused.add(describe(script, "in the page: " + script.data().strip()));
        }
    }

    private static boolean isScript(String address) {
        // A browser reads over a tab or the end of a line in an address.
        return address.replaceAll("[\\x00-\\x20]", "").toLowerCase(Locale.ROOT).startsWith("javascript:");
    }

    private static String describe(Element element, String what) {
        String line = element.normalName() + " " + what.replaceAll("\\s+", " ");
        return line.length() > SHOWN ? line.substring(0, SHOWN) + "…" : line;
    }
}
