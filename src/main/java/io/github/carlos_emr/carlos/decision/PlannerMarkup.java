/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.decision;

import org.xml.sax.Attributes;

import io.github.carlos_emr.carlos.utility.SafeEncode;

/** Format only the presentation attributes recognized by the planner. */
final class PlannerMarkup {
    private PlannerMarkup() {
    }

    static boolean isFontAttribute(String name) {
        return "color".equals(name) || "face".equals(name) || "size".equals(name);
    }

    static String font(Attributes attributes) {
        StringBuilder tag = new StringBuilder("<font");
        for (int i = 0; i < attributes.getLength(); i++) {
            String name = attributes.getQName(i);
            if (isFontAttribute(name)) {
                tag.append(' ').append(name).append("='")
                        .append(SafeEncode.forHtmlAttribute(attributes.getValue(i))).append("'");
            }
        }
        return tag.append('>').toString();
    }

    static String link(String href) {
        if (!AntenatalRiskLink.isSafe(href)) {
            return "<a>";
        }
        return "<a href='" + SafeEncode.forHtmlAttribute(href)
                + "' onclick=\"popupPage(400,500,this.href);return false;\">";
    }
}
