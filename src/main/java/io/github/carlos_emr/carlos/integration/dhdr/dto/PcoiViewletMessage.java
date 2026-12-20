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
package io.github.carlos_emr.carlos.integration.dhdr.dto;

import java.util.ArrayList;
import java.util.List;

/**
 * The return codes the page read from the PCOI viewlet's message, kept apart as the message keeps
 * them (plan section 6.3). Only codes are sent to CARLOS: the viewlet's free text stays in the
 * browser. Every code has already passed {@code PcoiViewletMessageParser.CODE}.
 *
 * @param successes List&lt;String&gt; the codes of the {@code successes} entries
 * @param errors    List&lt;String&gt; the codes of the {@code errors} entries
 * @param utility   List&lt;String&gt; the codes of the {@code utility} object
 * @param dropped   int how many posted codes were not accepted, by the page or the server
 * @since 2026-12-08
 */
public record PcoiViewletMessage(List<String> successes, List<String> errors, List<String> utility, int dropped) {

    /** A message with no codes. */
    public static final PcoiViewletMessage NONE = new PcoiViewletMessage(List.of(), List.of(), List.of(), 0);

    /** Copies the lists. */
    public PcoiViewletMessage {
        successes = successes == null ? List.of() : List.copyOf(successes);
        errors = errors == null ? List.of() : List.copyOf(errors);
        utility = utility == null ? List.of() : List.copyOf(utility);
        dropped = Math.max(0, dropped);
    }

    /**
     * @return boolean whether the message carries no code at all
     */
    public boolean isEmpty() {
        return successes.isEmpty() && errors.isEmpty() && utility.isEmpty();
    }

    /**
     * @return String the codes as one attempt row records them: {@code S:} successes, {@code E:}
     *         errors and {@code U:} utility codes, each list comma-separated, the lists joined by
     *         {@code ;}; empty when there are none
     */
    public String recorded() {
        List<String> parts = new ArrayList<>();
        if (!successes.isEmpty()) {
            parts.add("S:" + String.join(",", successes));
        }
        if (!errors.isEmpty()) {
            parts.add("E:" + String.join(",", errors));
        }
        if (!utility.isEmpty()) {
            parts.add("U:" + String.join(",", utility));
        }
        return String.join(";", parts);
    }
}
