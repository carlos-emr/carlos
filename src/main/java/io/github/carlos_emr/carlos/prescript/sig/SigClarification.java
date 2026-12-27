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
package io.github.carlos_emr.carlos.prescript.sig;

/**
 * A question the prescriber must answer before the directions are saved or a quantity is
 * calculated. Each constant carries the message shown on the prescription card; {@code RxUtil}
 * adds {@link #message()} to the save's policy violations.
 *
 * @since 2026-12-20
 */
public enum SigClarification {

    /** {@code OD} could be the right eye or once daily. */
    OD("OD can mean right eye or once daily. Write the intended site and frequency before calculating the quantity."),
    /** Different doses or sites are written for the two eyes in one direction. */
    SEPARATE_EYES("Enter separate directions for different doses or sites. For equal eye doses, write the number of"
            + " drops per eye."),
    /** A total drop count does not agree with the per-eye doses. */
    ALLOCATION("Check that the total drop count equals the sum of the doses for both eyes."),
    /** No single supported frequency can be read for a dosing step. */
    FREQUENCY("Write one supported administration frequency for each dosing step."),
    /** A step of a multi-step course lacks a dose, frequency or duration. */
    TAPER("Write the dose, frequency and duration for every dosing step before calculating the quantity."),
    /** A written total drop count does not agree with the dose and course. */
    COURSE("Check that the total drop count agrees with the dose and course duration."),
    /** A written dispensing quantity does not agree with the dose and course. */
    DISPENSING("Check the written dispensing quantity against the dose and course duration."),
    /** A written dose range has its maximum below its minimum. */
    REVERSED_BOUNDS("The entered maximum dose is below the minimum. Review the written range.");

    private final String message;

    SigClarification(String message) {
        this.message = message;
    }

    /**
     * Returns the prompt shown to the prescriber.
     *
     * @return String clarification message
     */
    public String message() {
        return message;
    }
}
