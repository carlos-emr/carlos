/*
 * SPDX-License-Identifier: AGPL-3.0-or-later AND GPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * The draft revision, sequence and calculation window logic in this record
 * comes from RxPrescriptionData.Prescription in RxPrescriptionData.java,
 * including canCalculateFrom and the windowStart calculation in withWindowCalculation.
 * These portions retain GPL-3.0-or-later and the notice below.
 * The remaining original CARLOS code is AGPL-3.0-or-later.
 *
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 */
package io.github.carlos_emr.carlos.prescript.data;

import java.io.Serial;
import java.io.Serializable;
import java.util.UUID;

/**
 * Optimistic draft-version and calculation-window state for concurrent staged prescription card edits.
 *
 * @param draftRevision          String unique UUID for the current draft version
 * @param calculationSequence    int monotonic clinical/calculation edit counter
 * @param calculationWindow      String browser window id owning the current calculation burst, or {@code null}
 * @param calculationWindowStart int sequence at which {@code calculationWindow} began
 * @since 2026-12-25
 */
public record RxDraftVersion(
        String draftRevision,
        int calculationSequence,
        String calculationWindow,
        int calculationWindowStart) implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Creates a fresh draft version with a new random UUID and sequence zero.
     *
     * @return RxDraftVersion fresh draft version
     */
    public static RxDraftVersion fresh() {
        return new RxDraftVersion(UUID.randomUUID().toString(), 0, null, 0);
    }

    /**
     * Consumes the current draft revision, resetting sequence and active calculation window.
     *
     * @return RxDraftVersion next draft version
     */
    public RxDraftVersion advanceRevision() {
        return new RxDraftVersion(UUID.randomUUID().toString(), 0, null, calculationWindowStart);
    }

    /**
     * Advances the calculation sequence by one and closes any active window burst.
     *
     * @return RxDraftVersion incremented draft version
     */
    public RxDraftVersion advanceSequence() {
        return new RxDraftVersion(draftRevision, calculationSequence + 1, null, calculationWindowStart);
    }

    /**
     * Records a specific calculation sequence and closes any active window burst.
     *
     * @param sequence int recorded sequence
     * @return RxDraftVersion updated draft version
     */
    public RxDraftVersion withSequence(int sequence) {
        return new RxDraftVersion(draftRevision, sequence, null, calculationWindowStart);
    }

    /**
     * Returns whether a calculation acknowledged at {@code acknowledged} by {@code window} may proceed.
     *
     * @param acknowledged int last sequence observed by the caller
     * @param window       String requesting browser window id, or {@code null}
     * @return boolean {@code true} when the calculation is still current
     */
    public boolean canCalculateFrom(int acknowledged, String window) {
        return acknowledged == calculationSequence
                || (window != null && window.equals(calculationWindow)
                        && acknowledged >= calculationWindowStart && acknowledged < calculationSequence);
    }

    /**
     * Records a published window calculation.
     *
     * @param sequence     int new sequence
     * @param acknowledged int sequence observed by the requesting window
     * @param window       String requesting browser window id, or {@code null}
     * @return RxDraftVersion updated draft version
     */
    public RxDraftVersion withWindowCalculation(int sequence, int acknowledged, String window) {
        int windowStart = window != null && window.equals(calculationWindow) ? calculationWindowStart : acknowledged;
        return new RxDraftVersion(draftRevision, sequence, window, windowStart);
    }
}
