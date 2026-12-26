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

import java.time.LocalDate;

/**
 * One of the patient's prescriptions in CARLOS, in the items DHDR05.02 lists for the EMR side of
 * the comparative views (a to j). Each text item is already written as it is shown; an item the
 * prescription does not hold is {@code null}.
 *
 * @param prescribedDate  LocalDate a: the written date, else the start date
 * @param din             String b: the DIN
 * @param name            String c: the brand name, else the generic name, else the custom name
 * @param genericName     String the generic name, for sorting and filtering, or {@code null}
 * @param strength        String d: the strength with its unit
 * @param dose            String e: the amount taken, with the dosage form as what is taken; with no
 *                        numeric amount, the imported dose text or the written directions
 * @param frequency       String f: the frequency, with PRN
 * @param duration        String g: the duration with its unit
 * @param quantity        String g: the quantity with its dispensing unit
 * @param repeats         Integer h: the repeats
 * @param refillDuration  Integer i: the refill duration in days
 * @param refillQuantity  String i: the refill quantity with its dispensing unit
 * @param prescriber      String j: the recorded outside prescriber, else the provider's name
 * @param current         boolean whether the prescription is current
 * @param archived        boolean whether the prescription is archived
 * @since 2026-12-08
 */
public record EmrMedicationRecord(
        LocalDate prescribedDate,
        String din,
        String name,
        String genericName,
        String strength,
        String dose,
        String frequency,
        String duration,
        String quantity,
        Integer repeats,
        Integer refillDuration,
        String refillQuantity,
        String prescriber,
        boolean current,
        boolean archived) {
}
