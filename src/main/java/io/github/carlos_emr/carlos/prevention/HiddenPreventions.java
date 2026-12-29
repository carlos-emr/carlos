/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.prevention;

/**
 * The names of the preventions that the clinic has hidden, as the setting stores them.
 *
 * @since 2026-12-29
 */
public final class HiddenPreventions {

    private HiddenPreventions() {
    }

    /** Shared with ChartSpace. Strip only whitespace next to commas, as PreventionManager.hideItem does. */
    public static java.util.Set<String> parseHiddenPreventionNames(String stored) {
        java.util.Set<String> names = new java.util.HashSet<>();
        if (stored == null || stored.isEmpty()) {
            return names;
        }
        String[] parts = stored.split(",", -1);
        for (int i = 0; i < parts.length; i++) {
            String part = parts[i];
            int start = 0;
            int end = part.length();
            if (i > 0) {
                while (start < end && isPatternSpace(part.charAt(start))) {
                    start++;
                }
            }
            if (i < parts.length - 1) {
                while (end > start && isPatternSpace(part.charAt(end - 1))) {
                    end--;
                }
            }
            if (end > start) {
                names.add(part.substring(start, end));
            }
        }
        return names;
    }

    private static boolean isPatternSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == 0x0B || c == '\f' || c == '\r';
    }
}
