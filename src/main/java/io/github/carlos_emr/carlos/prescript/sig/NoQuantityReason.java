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
 * Why directions suggest no dispensing quantity. The prescribing card shows it, so that a number the
 * directions do not support is never left in place without a word (#7327).
 *
 * <p>There is one constant for each sentence a prescriber can see. The sentences are translated, so they are
 * in the {@code oscarResources} bundles ({@code WriteScript.noQuantity.*}) and not here. A reason never blocks
 * saving; the questions that do are {@link SigClarification}.
 *
 * @since 2026-12-22
 */
public enum NoQuantityReason {
    /** The directions are longer than {@link SigText#MAX_LENGTH} and were not read. */
    TOO_LONG,
    /** No dose was read. */
    NO_DOSE,
    /** No single administration frequency was read. */
    NO_FREQUENCY,
    /** Dose and frequency were read, but the directions give no length of treatment. */
    NO_LENGTH,
    /** A word or a number in the dosing part was not understood. */
    UNREAD_TEXT,
    /** The dose or the schedule can be read more than one way. */
    TWO_READINGS,
    /** The dose changes, repeats or depends on a condition. */
    MAY_CHANGE,
    /** The schedule comes to more than the written maximum. */
    OVER_MAXIMUM,
    /** The written maximum cannot be compared with the dose. */
    MAXIMUM_UNCLEAR,
    /** Two different lengths of treatment are written, or one that is left open. */
    LENGTH_UNCLEAR,
    /** The time between two doses is longer than the treatment. */
    TOO_SHORT,
    /** Days without a dose are written in a way that cannot be counted. */
    DAYS_OFF,
    /** It is not clear how many eyes, ears or nostrils are treated. */
    SITES_UNCLEAR,
    /** The strength of the dose does not fit the product. */
    STRENGTH,
    /** The dose is in a unit that this kind of product does not have, such as puffs of a tablet. */
    DOSE_FORM,
    /** The dose is an amount of drug, and the strength of the product is not known. */
    STRENGTH_UNKNOWN,
    /** Doses in different units, such as puffs and tablets, cannot be added up. */
    UNITS_DIFFER,
    /** The dose is in units, which are not turned into a volume (issue 7335). */
    DOSE_IN_UNITS,
    /** The amount is larger than anyone takes. */
    IMPLAUSIBLE,
    /** One step of a course has no dose, frequency or length. */
    STEP_INCOMPLETE,
    /** The count written for the pharmacy differs from the course. */
    DISPENSED_DIFFERS,
    /** Something else in the directions keeps them from being counted. */
    UNCLEAR
}
