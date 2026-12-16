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
package io.github.carlos_emr.carlos.clinical.summary;

import com.fasterxml.jackson.core.JsonProcessingException;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Numbers about how one summary was made (points kept, repaired and left out, pre-screen counts, rule hits), stored
 * in the clear beside the sealed text. Names and whole numbers only: the shape itself makes it impossible to store a
 * word of the document or the summary here.
 *
 * @param counts rule or step name ({@code [a-z][a-z0-9_]*}, at most 40 characters) to a count from 0 to 1,000,000
 * @since 2026-12-03
 */
public record TraceCounts(Map<String, Integer> counts) {
    private static final Pattern NAME = Pattern.compile("[a-z][a-z0-9_]{0,39}");
    /** At most this many names in one row. */
    public static final int MAX_NAMES = 64;

    /** No counts. */
    public static final TraceCounts NONE = new TraceCounts(Map.of());

    /** Copies and checks the counts. */
    public TraceCounts {
        if (counts == null) throw new IllegalArgumentException("Trace counts are required (use NONE)");
        if (counts.size() > MAX_NAMES) throw new IllegalArgumentException("Too many trace counts");
        TreeMap<String, Integer> copy = new TreeMap<>();
        counts.forEach((name, count) -> {
            if (name == null || !NAME.matcher(name).matches()) {
                throw new IllegalArgumentException("A trace count name is not a lower-case identifier");
            }
            if (count == null || count < 0 || count > 1_000_000) {
                throw new IllegalArgumentException("A trace count is out of range");
            }
            copy.put(name, count);
        });
        counts = Collections.unmodifiableMap(copy);
    }

    /** @return the counts as a JSON object, for the {@code trace_counts} column */
    public String toJson() {
        try {
            return ClinicalSummaryAgentProtocol.JSON.writeValueAsString(counts);
        } catch (JsonProcessingException impossible) {
            throw new IllegalStateException("Trace counts could not be written", impossible);
        }
    }

    /** @return the counts read back from the column; anything that is not names and numbers is refused */
    public static TraceCounts fromJson(String json) {
        if (json == null || json.isBlank()) return NONE;
        try {
            Map<String, Integer> read = ClinicalSummaryAgentProtocol.JSON.readValue(json,
                    new com.fasterxml.jackson.core.type.TypeReference<Map<String, Integer>>() { });
            return new TraceCounts(read);
        } catch (JsonProcessingException unreadable) {
            throw new IllegalArgumentException("Stored trace counts are not names and numbers");
        }
    }
}
