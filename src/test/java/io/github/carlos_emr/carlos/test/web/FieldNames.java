/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.test.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

/** The names by which a screen reader announces the fields of a rendered page. */
public final class FieldNames {

    private FieldNames() {
    }

    /**
     * Reads the name of every field that a selector finds: its {@code aria-label}, else the text of its label.
     *
     * @param page   Document the rendered page
     * @param fields String CSS selector of the fields
     * @return List of names in the order of the page, with an empty text for a field without a name
     */
    public static List<String> of(Document page, String fields) {
        return page.select(fields).stream().map(field -> nameOf(page, field)).toList();
    }

    private static String nameOf(Document page, Element field) {
        if (field.hasAttr("aria-label")) {
            return field.attr("aria-label").strip();
        }
        if (field.id().isEmpty()) {
            return "";
        }
        // A label belongs to the first element with its id only.
        assertThat(page.getElementsByAttributeValue("id", field.id())).as("elements with the id " + field.id()).hasSize(1);
        return page.getElementsByAttributeValue("for", field.id()).text();
    }
}
