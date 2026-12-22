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
    /** Dose, frequency and length were read, but something else in the directions keeps them from being counted. */
    UNCLEAR
}
