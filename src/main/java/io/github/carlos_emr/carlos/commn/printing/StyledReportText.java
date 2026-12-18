/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.commn.printing;

/**
 * Prepares stored text for a JasperReports text field with {@code markup="styled"}.
 *
 * <p>Jasper parses styled text as XML. A bare {@code &} makes the parse fail, and Jasper then
 * prints the raw value, separators and all; a stored {@code <style ...>} tag would be applied as
 * formatting. The Ontario invoice template's item columns receive values joined by
 * {@code <br/>} (the {@code bill_item_*} fields in {@code oscar/eform/apconfig.xml}), so this
 * escapes everything except that one separator.</p>
 *
 * @since 2026-12-10
 */
public final class StyledReportText {

    private static final String BREAK = "<br/>";
    private static final String ESCAPED_BREAK = "&lt;br/&gt;";

    private StyledReportText() {
    }

    /**
     * Escapes {@code &}, {@code <} and {@code >} and keeps each {@code <br/>} as a line break.
     *
     * <p>{@code &} is escaped first, so text that already holds the entity {@code &lt;br/&gt;}
     * prints literally rather than becoming a break.</p>
     *
     * @param value stored text, possibly {@code null}
     * @return the escaped text; {@code ""} for {@code null}
     */
    public static String escapeKeepingBreaks(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace(ESCAPED_BREAK, BREAK);
    }
}
