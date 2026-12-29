/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.chartspace;

import java.util.List;

/**
 * JSON of the ChartSpace Medications block:
 * {@code {"status":"OK"|"EMPTY"|"NO_ACCESS","items":[...]}}.
 *
 * <p>Items are in the legacy eChart's order: active medications first, then the rest, each group in
 * the order the prescription list keeps them. {@code items} is empty unless the status is
 * {@link BlockStatus#OK}.</p>
 *
 * @param status the block's load status
 * @param items  the medications, empty unless {@code status} is OK
 * @since 2026-11-30
 */
public record MedicationBlockDto(BlockStatus status, List<Item> items) implements ChartSpaceBlockData {

    public MedicationBlockDto {
        items = status == BlockStatus.OK && items != null ? List.copyOf(items) : List.of();
    }

    /**
     * One medication, with the flags the legacy eChart turns into its colours. Text is the stored
     * text, never markup; the page writes it as text.
     *
     * @param name          the custom name, else the brand name; empty when neither is recorded
     * @param instructions  the prescription outline (drug, dose and directions), as the legacy box shows it
     * @param longTerm      a long-term medication
     * @param current       current: not expired, or long-term and not discontinued
     * @param expiringSoon  a current, non-long-term medication ending within 30 days
     * @param external      prescribed by an outside provider
     * @param discontinued  discontinued
     * @param dates         the start and end dates the provider's CPP preferences add after the name,
     *                      as the legacy box writes them ("Start Date:... End Date:..."); empty when
     *                      the preferences add none
     */
    public record Item(String name, String instructions, boolean longTerm, boolean current,
                       boolean expiringSoon, boolean external, boolean discontinued, String dates) {

        public Item {
            name = name == null ? "" : name;
            instructions = instructions == null ? "" : instructions;
            dates = dates == null ? "" : dates;
        }

        /** An item with no preference dates. */
        public Item(String name, String instructions, boolean longTerm, boolean current,
                    boolean expiringSoon, boolean external, boolean discontinued) {
            this(name, instructions, longTerm, current, expiringSoon, external, discontinued, "");
        }
    }
}
