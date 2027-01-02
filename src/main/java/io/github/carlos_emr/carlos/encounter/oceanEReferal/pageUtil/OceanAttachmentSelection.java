/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oceanEReferal.pageUtil;

import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The attachments that the consultation form has chosen for Ocean, each one once and in the order of the form.
 *
 * <p>The form sends them as one text, for example {@code D10|LHL7:45|H33|}: a letter for the kind and the number, and a
 * lab may name its source between them. {@code |} alone is an empty selection. A form ({@code F}) is passed over,
 * because Ocean cannot take one.</p>
 *
 * @param namesLabOfAnotherSource whether a lab names a source other than HL7. The queue of Ocean has no room for the
 *                                source of a lab, so it takes labs of this source only.
 */
record OceanAttachmentSelection(List<Attachment> attachments, boolean namesLabOfAnotherSource) {
    private static final Pattern TOKEN = Pattern.compile("([A-Za-z])(?:([A-Za-z][A-Za-z0-9]{0,19}):)?(\\d{1,10})");
    private static final Pattern NUMBER = Pattern.compile("\\d{1,10}");
    private static final String LAB_SOURCE = "HL7";

    /** @param selected the attachment as the consultation form names it: a number, or {@code HL7:45} for a lab */
    record Attachment(DocumentType type, Integer number, String selected) {
    }

    /** @return {@code null} if a part of the text names no attachment */
    static OceanAttachmentSelection read(String documents) {
        Map<String, Attachment> attachments = new LinkedHashMap<>();
        boolean otherSource = false;
        for (String part : documents.split("\\|", -1)) {
            if (part.isEmpty()) {
                continue;
            }
            Matcher token = TOKEN.matcher(part);
            DocumentType type = token.matches() ? type(token.group(1)) : null;
            Integer number = type == null ? null : number(token.group(3));
            String source = number == null ? null : token.group(2);
            if (number == null || source != null && type != DocumentType.LAB) {
                return null;
            }
            otherSource |= source != null && !LAB_SOURCE.equals(source);
            if (type != DocumentType.FORM) {
                // Labs of several sources can share a number, so a named source goes along.
                attachments.putIfAbsent(type + " " + number,
                        new Attachment(type, number, source == null ? number.toString() : source + ":" + number));
            }
        }
        return new OceanAttachmentSelection(List.copyOf(attachments.values()), otherSource);
    }

    /** @return {@code null} if the text is not a number from 0 to the largest one of a record */
    static Integer number(String text) {
        String digits = text.trim();
        if (!NUMBER.matcher(digits).matches()) {
            return null;
        }
        long number = Long.parseLong(digits);
        return number > Integer.MAX_VALUE ? null : (int) number;
    }

    private static DocumentType type(String letter) {
        return switch (letter.toUpperCase(Locale.ROOT)) {
            case "D" -> DocumentType.DOC;
            case "L" -> DocumentType.LAB;
            case "E" -> DocumentType.EFORM;
            case "H" -> DocumentType.HRM;
            case "F" -> DocumentType.FORM;
            default -> null;
        };
    }

    boolean isEmpty() {
        return attachments.isEmpty();
    }

    Map<DocumentType, List<Integer>> numbersByType() {
        Map<DocumentType, List<Integer>> numbers = new EnumMap<>(DocumentType.class);
        attachments.forEach(attachment ->
                numbers.computeIfAbsent(attachment.type(), _ -> new ArrayList<>()).add(attachment.number()));
        return numbers;
    }

    /** The attachments of one kind as the consultation form names them. */
    String[] selected(DocumentType type) {
        return attachments.stream().filter(attachment -> attachment.type() == type).map(Attachment::selected)
                .toArray(String[]::new);
    }
}
