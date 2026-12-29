/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.support;

import java.util.MissingResourceException;
import java.util.ResourceBundle;

/**
 * Reads DHDR wording from the language bundle. A placeholder {@code {0}}, {@code {1}} and so on
 * is replaced by its value as plain text, not through {@code MessageFormat}, so an apostrophe in a
 * translation needs no escaping and a number is never regrouped. A key the bundle lacks reads as
 * the key itself, so a missing translation shows up instead of hiding the message.
 *
 * @since 2026-12-08
 */
public final class DhdrText {

    /** The CARLOS language bundle. */
    public static final String BUNDLE = "oscarResources";

    private DhdrText() {
    }

    /**
     * @param bundle ResourceBundle the page's language bundle
     * @param key    String the key
     * @param values String the values of {@code {0}}, {@code {1}}, ...; a {@code null} value reads as empty
     * @return String the wording with its values in place
     */
    public static String get(ResourceBundle bundle, String key, String... values) {
        String text;
        try {
            text = bundle == null ? key : bundle.getString(key);
        } catch (MissingResourceException missing) {
            text = key;
        }
        if (values.length == 0) {
            return text;
        }
        // One pass, so a value that itself contains "{1}" is never read as a placeholder.
        StringBuilder out = new StringBuilder(text.length() + 16);
        int i = 0;
        while (i < text.length()) {
            char c = text.charAt(i);
            if (c == '{' && i + 2 < text.length() && Character.isDigit(text.charAt(i + 1))
                    && text.charAt(i + 2) == '}') {
                int index = text.charAt(i + 1) - '0';
                if (index < values.length) {
                    out.append(values[index] == null ? "" : values[index]);
                    i += 3;
                    continue;
                }
            }
            out.append(c);
            i++;
        }
        return out.toString();
    }

    /**
     * @param bundle ResourceBundle the page's language bundle
     * @param key    String the key
     * @return boolean whether the bundle has the key
     */
    public static boolean has(ResourceBundle bundle, String key) {
        return bundle != null && bundle.containsKey(key);
    }
}
