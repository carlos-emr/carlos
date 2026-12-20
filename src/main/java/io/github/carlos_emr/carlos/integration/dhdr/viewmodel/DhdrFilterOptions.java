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
 * The values each filter of one list of events offers (DHDR04.03, DHDR07.03), taken from the
 * events returned and sorted. An empty string stands for events that carry no value, which the
 * page lists as "(none)".
 *
 * @param genericNames   List&lt;String&gt; the generic names
 * @param prescribers    List&lt;String&gt; the prescribers, as "Last, First"
 * @param dispensedDates List&lt;String&gt; the dispensed dates, most recent first
 * @since 2026-12-08
 */
public record DhdrFilterOptions(List<String> genericNames, List<String> prescribers, List<String> dispensedDates) {

    /** Copies the lists. */
    public DhdrFilterOptions {
        genericNames = genericNames == null ? List.of() : List.copyOf(genericNames);
        prescribers = prescribers == null ? List.of() : List.copyOf(prescribers);
        dispensedDates = dispensedDates == null ? List.of() : List.copyOf(dispensedDates);
    }
}
