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
package io.github.carlos_emr.carlos.prescript.sig;

import java.util.List;

/**
 * Immutable classified clause segmented from a prescription instruction by {@link SigClauseSplitter}.
 *
 * @param kind          ClauseKind semantic role of the clause
 * @param text          String source slice covered by this clause
 * @param tokens        List&lt;SigToken&gt; tokens belonging to this clause
 * @param start         int inclusive character start offset in the source text
 * @param end           int exclusive character end offset in the source text
 * @param parenthesized boolean {@code true} when the clause originated from a balanced parenthetical aside
 * @param negated       boolean {@code true} when an active hold or modification phrase was negated
 * @since 2026-12-15
 */
public record SigClause(
        ClauseKind kind,
        String text,
        List<SigToken> tokens,
        int start,
        int end,
        boolean parenthesized,
        boolean negated) {

    /**
     * Semantic categories assigned to prescription direction clauses.
     *
     * @since 2026-12-15
     */
    public enum ClauseKind {
        /** Primary medication administration step (dose, route, schedule, duration). */
        ADMINISTRATION,
        /** Closing taper marker without a new dose ({@code then stop}, {@code then discontinue}, {@code then d/c}). */
        TAPER_END_MARKER,
        /** Active hold/skip/withhold instruction that prevents automated dispense calculation. */
        HOLD,
        /** Active dose modification or extra-dose instruction ({@code double the dose}, {@code increase to 2 tabs}). */
        MODIFICATION,
        /** Clinical vital-sign or laboratory threshold condition ({@code if SBP < 100}, {@code HR < 55}). */
        CONDITIONAL_THRESHOLD,
        /** Monitoring, laboratory follow-up, return, or storage instruction ({@code check BP daily}, {@code discard after 28 days}). */
        MONITORING_FOLLOWUP,
        /** Explicit dispensing or supply note ({@code dispense 30 tablets}, {@code qty 30}, {@code mitte 30}). */
        SUPPLY,
        /** Attached test-supply usage clause ({@code use 1 lancet}, {@code use blood glucose strip}). */
        TEST_SUPPLY,
        /** Daily dose ceiling clause ({@code max 8 tablets daily}, {@code not to exceed 4 per 24h}). */
        DAILY_LIMIT,
        /** Non-dosing counseling or safety advice ({@code take with food}, {@code do not double the dose}). */
        COUNSELING
    }

    /**
     * Ensures immutable defensive defaults.
     */
    public SigClause {
        kind = kind == null ? ClauseKind.COUNSELING : kind;
        text = text == null ? "" : text;
        tokens = tokens == null ? List.of() : List.copyOf(tokens);
    }

    /**
     * Returns {@code true} when this clause blocks automated dispense calculation on its own.
     *
     * @return boolean {@code true} for active {@link ClauseKind#HOLD} or {@link ClauseKind#MODIFICATION}
     */
    public boolean blocksAutoCalculation() {
        return !negated && (kind == ClauseKind.HOLD || kind == ClauseKind.MODIFICATION);
    }
}
