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
 */
package io.github.carlos_emr.carlos.billings.ca.on.viewmodel;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Pattern;

import org.springframework.web.util.HtmlUtils;

/**
 * What the page of the service codes ({@code addEditServiceCode.jsp}) shows.
 *
 * @param searchedCode the code of the last search, which can be saved; null when a code has to be searched first
 * @param prop         the values of the fields under the names of the fields
 * @param codes        the entries of the searched code, newest first: number and issue date. Empty for a new code
 * @since 2026-04-26
 */
public record AddEditServiceCodeViewModel(String alert, String message, String searchedCode, Properties prop,
                                          Map<String, String> codes, List<CssStyleEntry> cssStyles) {

    private static final Pattern BREAK_MARKER = Pattern.compile("(?i)<br\\s*/?>");

    /**
     * Splits {@link #message()} at literal {@code <br>} separators and unescapes HTML entities
     * previously applied by the producer so the JSP can encode each line once with
     * {@code <carlos:encode>}.
     *
     * @return immutable list of plain-text message lines
     */
    public List<String> messageLines() {
        if (message == null || message.isEmpty()) {
            return List.of();
        }
        String[] parts = BREAK_MARKER.split(message, -1);
        List<String> lines = new ArrayList<>(parts.length);
        for (String part : parts) {
            lines.add(HtmlUtils.htmlUnescape(part));
        }
        return List.copyOf(lines);
    }

    public record CssStyleEntry(String id, String name, String style) {
    }
}
