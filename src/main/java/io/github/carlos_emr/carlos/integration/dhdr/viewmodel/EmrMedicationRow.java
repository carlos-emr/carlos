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

/**
 * One CARLOS prescription in the comparative views (DHDR05.02 a to j). Text fields are empty,
 * never {@code null}, when the prescription does not hold the item.
 *
 * @param prescribedDate String a: the written date, else the start date
 * @param dateSort       long that date for ordering; {@link Long#MIN_VALUE} when absent
 * @param din            String b: the DIN
 * @param name           String c: the brand, generic or custom name
 * @param genericSort    String the generic name, else the name shown, in lower case
 * @param strength       String d
 * @param dose           String e
 * @param frequency      String f
 * @param duration       String g: the duration
 * @param quantity       String g: the quantity
 * @param repeats        String h
 * @param refillDuration String i: the refill duration, in days
 * @param refillQuantity String i: the refill quantity
 * @param prescriber     String j
 * @param current        boolean whether the prescription is current
 * @param archived       boolean whether it is archived
 * @since 2026-12-08
 */
public record EmrMedicationRow(
        String prescribedDate,
        long dateSort,
        String din,
        String name,
        String genericSort,
        String strength,
        String dose,
        String frequency,
        String duration,
        String quantity,
        String repeats,
        String refillDuration,
        String refillQuantity,
        String prescriber,
        boolean current,
        boolean archived) {
}
