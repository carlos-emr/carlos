/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.test.support;

import java.util.List;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

/** Finds the fields of a page that a screen reader cannot name. */
public final class FieldNames {

    private FieldNames() { }

    /** @return each field without a label and without an {@code aria-label}, by its {@code name} */
    public static List<String> missingOn(Document page) {
        return page.select("select, textarea, input:not([type=hidden], [type=submit], [type=button], [type=reset], [type=image])")
                .stream().filter(field -> nameOf(page, field).isBlank()).map(field -> field.attr("name")).toList();
    }

    private static String nameOf(Document page, Element field) {
        if (field.hasAttr("aria-label")) {
            return field.attr("aria-label");
        }
        String own = field.id().isEmpty() ? ""
                : page.select("label").stream().filter(label -> label.attr("for").equals(field.id())).map(Element::text)
                        .reduce("", String::concat);
        Element around = field.closest("label");
        return around == null ? own : own + around.text();
    }
}
