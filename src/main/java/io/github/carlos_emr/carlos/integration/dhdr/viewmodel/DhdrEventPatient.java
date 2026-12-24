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
 * What is wrong with the patient of one event (DHDR03.02): DHDR sent it for a patient whose details
 * are not those CARLOS records, or for no patient at all. An event of the chart's own patient has
 * none of these. Every text is written as it is shown.
 *
 * @param level String {@link DhdrNotice#DANGER} when the health card number or the date of birth is
 *              another, so the event may be another person's; else {@link DhdrNotice#WARNING}
 * @param text  String what the user must know
 * @param items List&lt;Item&gt; first name, last name, health card number, gender and date of birth as DHDR
 *              sent them with the event; empty when it sent no patient
 * @since 2026-12-24
 */
public record DhdrEventPatient(String level, String text, List<Item> items) {

    /** Copies the list. */
    public DhdrEventPatient {
        items = items == null ? List.of() : List.copyOf(items);
    }

    /**
     * One item of the event's patient.
     *
     * @param label String the item's name
     * @param value String the DHDR value, or empty
     * @param mark  String "Does not match" or "Missing" in the page's language, or empty when it is
     *              the chart's value
     */
    public record Item(String label, String value, String mark) {
    }
}
