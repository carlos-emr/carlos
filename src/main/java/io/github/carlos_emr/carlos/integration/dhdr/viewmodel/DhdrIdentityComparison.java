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
package io.github.carlos_emr.carlos.integration.dhdr.viewmodel;

import java.util.List;

/**
 * The patient as CARLOS records them beside the patient DHDR returned (DHDR03.02). CARLOS never
 * changes its own record from DHDR; a difference is only shown.
 *
 * @param items   List&lt;Item&gt; first name, last name, health card number, gender and date of birth, in that order
 * @param emrAge  String the age in years from the CARLOS date of birth, or empty
 * @param dhdrAge String the age in years from the DHDR date of birth, or empty
 * @since 2026-12-08
 */
public record DhdrIdentityComparison(List<Item> items, String emrAge, String dhdrAge) {

    /** Copies the list. */
    public DhdrIdentityComparison {
        items = items == null ? List.of() : List.copyOf(items);
    }

    /**
     * @return boolean whether any item differs or is missing on one side
     */
    public boolean hasDifference() {
        return items.stream().anyMatch(item -> item.state() == State.MISMATCH || item.state() == State.MISSING);
    }

    /** How the two values of one item compare. */
    public enum State {
        /** The two values are the same. */
        MATCH,
        /** Both sides have a value and they differ. */
        MISMATCH,
        /** One side, or both, has no value. */
        MISSING,
        /** DHDR has not been searched yet, or returned no patient. */
        NOT_SEARCHED
    }

    /**
     * One item of the identity.
     *
     * @param name  String FIRST_NAME, LAST_NAME, HEALTH_CARD_NUMBER, GENDER or BIRTH_DATE
     * @param emr   String the CARLOS value as shown, or empty
     * @param dhdr  String the DHDR value as shown, or empty
     * @param state State how they compare
     */
    public record Item(String name, String emr, String dhdr, State state) {
    }
}
