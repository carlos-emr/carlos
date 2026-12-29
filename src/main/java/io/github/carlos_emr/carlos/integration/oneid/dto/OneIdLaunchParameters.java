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
package io.github.carlos_emr.carlos.integration.oneid.dto;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * What a ONE ID sign-in returns for launching provincial services, beyond the tokens themselves:
 * the toolbar addresses, the inheritance identifier and the user's professional designations.
 *
 * <p>The toolbar and {@code authzid} come from the token response and {@code rid} from the
 * validated ID token. None of it is a credential, but the addresses and the identifier decide
 * where a later call goes and whose authority a viewlet inherits, so the values are kept only
 * sealed on the browser grant and {@link #toString()} shows none of them.</p>
 *
 * @param toolbarValues Map&lt;String, String&gt; toolbar entries by the key Ontario Health sent, in
 *                      the order received; empty when the response carried no usable toolbar
 * @param authzid       String the inheritance identifier a viewlet is launched with, or {@code null}
 * @param rid           List&lt;String&gt; the ID token's {@code rid} values; empty when it had none
 * @since 2026-12-08
 */
public record OneIdLaunchParameters(Map<String, String> toolbarValues, String authzid, List<String> rid) {

    /** No toolbar entry, no inheritance identifier and no professional designation. */
    public static final OneIdLaunchParameters EMPTY = new OneIdLaunchParameters(Map.of(), null, List.of());

    /** Copies the collections and treats a blank inheritance identifier as absent. */
    public OneIdLaunchParameters {
        toolbarValues = toolbarValues == null || toolbarValues.isEmpty()
                ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(toolbarValues));
        authzid = authzid == null || authzid.isBlank() ? null : authzid;
        rid = rid == null ? List.of() : List.copyOf(rid);
    }

    /**
     * @return boolean {@code true} when there is nothing worth storing
     */
    public boolean isEmpty() {
        return toolbarValues.isEmpty() && authzid == null && rid.isEmpty();
    }

    /**
     * Looks a toolbar value up by the key an administrator configured.
     *
     * <p>Ontario Health's own documents spell the same key in more than one way
     * ({@code PCOI_url} and {@code pcoi_url}), so a key that matches exactly wins and otherwise
     * the match ignores case. Two entries that differ only by case and hold different values
     * leave no way to tell which was meant, and the answer is then empty.</p>
     *
     * @param key String the configured toolbar key
     * @return Optional&lt;String&gt; the value, or empty when absent or ambiguous
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public Optional<String> toolbarValue(String key) {
        if (key == null || key.isBlank()) {
            return Optional.empty();
        }
        String wanted = key.trim();
        String exact = toolbarValues.get(wanted);
        if (exact != null) {
            return Optional.of(exact);
        }
        String found = null;
        for (Map.Entry<String, String> entry : toolbarValues.entrySet()) {
            if (!entry.getKey().equalsIgnoreCase(wanted)) {
                continue;
            }
            if (found != null && !found.equals(entry.getValue())) {
                return Optional.empty();
            }
            found = entry.getValue();
        }
        return Optional.ofNullable(found);
    }

    /**
     * @param ridValues List&lt;String&gt; the validated ID token's {@code rid} values
     * @return OneIdLaunchParameters these parameters with those designations
     */
    public OneIdLaunchParameters withRid(List<String> ridValues) {
        return new OneIdLaunchParameters(toolbarValues, authzid, ridValues);
    }

    /**
     * @param fallbackAuthzid String an inheritance identifier from another source, or {@code null}
     * @return OneIdLaunchParameters these parameters, with the fallback only when none was set
     */
    public OneIdLaunchParameters withAuthzidIfAbsent(String fallbackAuthzid) {
        return authzid != null ? this : new OneIdLaunchParameters(toolbarValues, fallbackAuthzid, rid);
    }

    @Override
    public String toString() {
        return "OneIdLaunchParameters[toolbarEntries=" + toolbarValues.size()
                + ", hasAuthzid=" + (authzid != null)
                + ", ridCount=" + rid.size() + "]";
    }
}
