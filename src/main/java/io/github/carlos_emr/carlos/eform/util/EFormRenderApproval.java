/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 */
package io.github.carlos_emr.carlos.eform.util;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Server-issued capability accepting one exact incomplete eForm render.
 *
 * <p>Instances can only be created by {@link EFormRenderApprovalService}. Web request parameters
 * are never interpreted directly as approval.</p>
 */
public final class EFormRenderApproval {

    private final String providerNo;
    private final String demographicNo;
    private final EFormRenderApprovalService.Operation operation;
    private final Map<Integer, String> issueDigests;
    private final Instant expiresAt;
    private final boolean stagedPreview;
    private final String consumedSessionId;
    private final int consumedRequestFdid;
    private final AtomicBoolean retryIssued = new AtomicBoolean();

    /**
     * @param demographicNo the patient the ticket was consumed for
     * @param operation the operation the clinician approved — an approval given for a preview is
     *        not consent to fax
     */
    EFormRenderApproval(String providerNo, String demographicNo,
            EFormRenderApprovalService.Operation operation,
            Map<Integer, String> issueDigests, Instant expiresAt) {
        this(providerNo, demographicNo, operation, issueDigests, expiresAt, null, -1);
    }

    EFormRenderApproval(String providerNo, String demographicNo,
            EFormRenderApprovalService.Operation operation,
            Map<Integer, String> issueDigests, Instant expiresAt,
            String consumedSessionId, int consumedRequestFdid) {
        this.providerNo = Objects.requireNonNull(providerNo, "providerNo must not be null");
        this.demographicNo = Objects.requireNonNull(demographicNo, "demographicNo must not be null");
        this.operation = Objects.requireNonNull(operation, "operation must not be null");
        this.issueDigests = Map.copyOf(
                Objects.requireNonNull(issueDigests, "issueDigests must not be null"));
        this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt must not be null");
        this.stagedPreview = false;
        this.consumedSessionId = consumedSessionId;
        this.consumedRequestFdid = consumedRequestFdid;
    }

    private EFormRenderApproval() {
        providerNo = "";
        demographicNo = "";
        operation = EFormRenderApprovalService.Operation.FAX;
        issueDigests = Map.of();
        expiresAt = Instant.EPOCH;
        stagedPreview = true;
        consumedSessionId = null;
        consumedRequestFdid = -1;
    }

    /** Claims one replacement ticket only for the original consumed scope and lifetime. */
    boolean claimCapacityRetry(String sessionId, String expectedProviderNo, int requestFdid,
            String expectedDemographicNo, EFormRenderApprovalService.Operation expectedOperation,
            Instant now) {
        return !stagedPreview
                && consumedSessionId != null && consumedSessionId.equals(sessionId)
                && consumedRequestFdid == requestFdid
                && belongsTo(expectedProviderNo)
                && coversSameScope(expectedDemographicNo, expectedOperation)
                && now.isBefore(expiresAt)
                && retryIssued.compareAndSet(false, true);
    }

    Instant expiresAt() {
        return expiresAt;
    }

    /** Internal capability for generating a non-deliverable, short-lived fax preview artifact. */
    static EFormRenderApproval forStagedFaxPreview() {
        return new EFormRenderApproval();
    }

    /**
     * Checks the identity, expiry, and exact issue set observed during the rerender.
     */
    public boolean permits(int renderedFdid, String renderedProviderNo,
            EFormRenderCompletenessReport report) {
        if (stagedPreview) {
            return true;
        }
        return providerNo.equals(renderedProviderNo)
                && Instant.now().isBefore(expiresAt)
                && report != null
                && report.digest().equals(issueDigests.get(renderedFdid));
    }

    Map<Integer, String> issueDigests() {
        return issueDigests;
    }

    boolean belongsTo(String expectedProviderNo) {
        return providerNo.equals(expectedProviderNo);
    }

    /**
     * Whether this approval was given for the same patient and operation as the one now being asked
     * for.
     *
     * <p>The service binds all of this at {@code consume} time, but the approval object used to
     * discard the operation and patient immediately afterwards — so when one is carried forward as
     * a {@code previousApproval} to seed a composite document's next ticket, nothing could check
     * that a PREVIEW approval was not being promoted into a FAX, or that digests approved for one
     * patient were not being attached to another's ticket. It held only because both carry-forward
     * call sites happen to pass their own operation consistently, which is a property of those call
     * sites rather than of this type.</p>
     */
    boolean coversSameScope(String expectedDemographicNo,
            EFormRenderApprovalService.Operation expectedOperation) {
        return demographicNo.equals(expectedDemographicNo) && operation == expectedOperation;
    }

    @Override
    public String toString() {
        return "[eform-render-approval]";
    }
}
