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
 * The inline lab PDF display is adapted from open-osp/Open-O commits
 * 4b5a3d62e6 and b63af33e90 (GPL); this CARLOS implementation adds the
 * per-OBX detection, PDF signature check and size handling below.
 */
package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import java.util.regex.Pattern;

/**
 * The place of a document inside a laboratory report in HL7.
 *
 * @param labNo   the number of the report ({@code hl7TextMessage})
 * @param segment the group of results (OBR), counted from 0
 * @param group   the result in it (OBX), counted from 0
 * @param legacy  {@code true} in older links to a report of the kind PATHL7
 * @since 2026-12-31
 */
public record EmbeddedLabDocumentForm(String labNo, String segment, String group, String legacy) {

    /** With nine digits at most, every number fits. */
    private static final Pattern NUMBER = Pattern.compile("\\d{1,9}");

    /** Whether the address can name a document at all. */
    boolean isReadable() {
        return isNumber(labNo) && report() > 0 && isNumber(segment) && isNumber(group)
                && (legacy == null || isSaidToBeLegacy() || "false".equals(legacy));
    }

    int report() {
        return Integer.parseInt(labNo);
    }

    int segmentIndex() {
        return Integer.parseInt(segment);
    }

    int groupIndex() {
        return Integer.parseInt(group);
    }

    boolean isSaidToBeLegacy() {
        return "true".equals(legacy);
    }

    private static boolean isNumber(String text) {
        return text != null && NUMBER.matcher(text).matches();
    }
}
