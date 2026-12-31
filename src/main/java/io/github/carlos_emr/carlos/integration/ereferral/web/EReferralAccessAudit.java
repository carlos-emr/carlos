/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.integration.ereferral.web;

import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * The entries in the clinic's log about who opened, printed or answered an eReferral, and who was refused.
 *
 * <p>Every entry is stored before the caller answers, in a transaction of its own. An entry that cannot be stored is
 * reported in the application log and does not keep the clinician from the referral.</p>
 *
 * @since 2026-12-25
 */
final class EReferralAccessAudit {

    static final String WORKQUEUE = "workqueue";
    static final String DETAILS = "details";
    static final String PDF_PACKET = "pdf packet";
    static final String MESSAGE = "message";
    static final String REVOCATION = "revocation";
    static final String CONVERSION = "conversion to a referral";
    static final String CORRECTION = "correction";

    /** The size of the column; a longer value would lose the entry. */
    private static final int MAX_CONTENT_ID = 80;

    private EReferralAccessAudit() {
    }

    /** One entry for a page of the workqueue: the recently opened patients of the clinician come from this log. */
    static void listed(LoggedInInfo user, Integer patient, List<EReferralRequest> shown) {
        String referrals = shown.isEmpty() ? "no referrals" : shown.stream()
                .map(row -> row.getFhirServiceRequestId() + " (patient " + row.getDemographicNo() + ")")
                .collect(Collectors.joining(", "));
        write(user, LogConst.READ, null, patient, WORKQUEUE + ": " + referrals);
    }

    /**
     * The user did something with a referral.
     *
     * @param action String {@link LogConst#READ} or {@link LogConst#ADD}
     * @param what   String the page, the PDF or the message
     */
    static void done(LoggedInInfo user, String action, EReferralRequest referral, String what) {
        write(user, action, referral.getFhirServiceRequestId(), referral.getDemographicNo(), what);
    }

    /** The user has no right to what was asked for. The referral is not looked up for that. */
    static void noRight(LoggedInInfo user, String serviceRequestId, String what, String securityObject) {
        boolean isId = serviceRequestId != null && serviceRequestId.matches("^[A-Za-z0-9._-]{1,128}$");
        write(user, LogConst.NORIGHT, isId ? serviceRequestId : null, null, what + ": " + securityObject);
    }

    /** The user may not open the chart of the patient whose referral or referrals were asked for. */
    static void chartClosed(LoggedInInfo user, String serviceRequestId, Integer patient, String what) {
        write(user, LogConst.NORIGHT, serviceRequestId, patient, what + ": _demographic");
    }

    /** The referral was revoked, so there is nothing to print or answer. */
    static void revoked(LoggedInInfo user, EReferralRequest referral, String what) {
        write(user, LogConst.REFUSED, referral.getFhirServiceRequestId(), referral.getDemographicNo(),
                what + ": revoked");
    }

    private static void write(LoggedInInfo user, String action, String serviceRequestId, Integer patient, String data) {
        if (user == null) {
            return;
        }
        String contentId = serviceRequestId != null && serviceRequestId.length() > MAX_CONTENT_ID
                ? serviceRequestId.substring(0, MAX_CONTENT_ID) : serviceRequestId;
        LogAction.addLogSynchronousInNewTransaction(user, action, LogConst.CON_EREFERRAL, contentId,
                Objects.toString(patient, null), data);
    }
}
