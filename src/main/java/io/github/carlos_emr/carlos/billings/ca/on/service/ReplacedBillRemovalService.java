/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Marks the claim as deleted that a new bill replaces.
 *
 * <p>A bill that the form names is a claim, a {@code billing_on_cheader1} id.
 * {@link BillingCorrectionRecordService#unbillClaim(int, String)} reads the stored status under a row lock and refuses a
 * claim that is billed or settled. Where the form names no claim, there is nothing to replace.</p>
 *
 * @since 2026-04-08
 */
@Service
public class ReplacedBillRemovalService {

    private static final Logger LOGGER = MiscUtils.getLogger();

    /** What became of the replaced bill. */
    public enum Outcome {
        /** It is deleted, was deleted before, or the new bill replaces none. */
        GONE,
        /** It is billed or settled, so it stays. */
        REFUSED,
        /** It was not found, or its number cannot be read. */
        FAILED
    }

    private final BillingCorrectionRecordService claims;

    public ReplacedBillRemovalService(BillingCorrectionRecordService claims) {
        this.claims = claims;
    }

    /**
     * Deletes the replaced claim, in the transaction of the new bill if there is one.
     *
     * @param claimNo       the claim as the form names it; missing or empty when the form names none
     * @param appointmentNo the appointment of the new bill; retained for callers, unused once legacy billing is retired
     * @param providerNo    who replaces the bill, for the record of the change
     */
    @Transactional
    public Outcome remove(String claimNo, String appointmentNo, String providerNo) {
        if (StringUtils.isNotEmpty(claimNo) && !"null".equals(claimNo)) {
            return removeClaim(claimNo, providerNo);
        }
        return Outcome.GONE;
    }

    private Outcome removeClaim(String claimNo, String providerNo) {
        int headerId;
        try {
            headerId = Integer.parseInt(claimNo);
        } catch (NumberFormatException _) {
            // Not the exception: its message repeats the value from the request.
            LOGGER.error("Invalid billNo: {}", LogSafe.sanitize(claimNo));
            return Outcome.FAILED;
        }
        // The stored status decides, not the one that the form was opened with. A billed or settled claim was sent to the
        // Ministry, so replacing it would send the service a second time. A claim that somebody has deleted since the form
        // was opened leaves nothing to replace.
        return switch (claims.unbillClaim(headerId, providerNo)) {
            case DELETED, ALREADY_DELETED -> Outcome.GONE;
            case REFUSED_BILLED_OR_SETTLED -> Outcome.REFUSED;
            case NOT_FOUND -> Outcome.FAILED;
        };
    }
}
