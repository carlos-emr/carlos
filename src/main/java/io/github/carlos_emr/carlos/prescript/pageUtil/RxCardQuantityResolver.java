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
package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription;
import jakarta.servlet.ServletRequest;

/**
 * Facade delegating prescribing-card quantity settlement and localized notice rendering to
 * {@link StagedSigCalculator}.
 *
 * @since 2026-12-22
 */
public final class RxCardQuantityResolver {

    private RxCardQuantityResolver() {
    }

    /**
     * Settles the quantity of a card whose directions were just parsed.
     *
     * @param before     Prescription the card before the parse
     * @param calculated Prescription the parsed copy; its dispensing fields and notice state are updated
     */
    static void settle(Prescription before, Prescription calculated) {
        StagedSigCalculator.settle(before, calculated);
    }

    /**
     * Returns the line a card shows when its quantity needs explanation or review. It is worked out from
     * the card alone, so a card that is drawn again says the same.
     *
     * @param card    Prescription staged card
     * @param request ServletRequest whose language the line is written in
     * @return String the line, or an empty string when the quantity was calculated and needs no explanation
     */
    public static String notice(Prescription card, ServletRequest request) {
        return StagedSigCalculator.notice(card, request);
    }
}
