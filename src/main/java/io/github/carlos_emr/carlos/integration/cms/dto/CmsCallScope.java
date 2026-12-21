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
package io.github.carlos_emr.carlos.integration.cms.dto;

import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchContext;
import jakarta.servlet.http.HttpServletRequest;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * Everything the CMS calls of one user request share: the request, the ONE ID grant they are all
 * bound to (read once when the action began), where CMS is, the clinical privilege the gateway
 * checks for each call, and the request's time budget.
 *
 * <p>The scope counts the gateway calls the request has made, including any the caller made
 * before it handed the scope over. The request's first call always runs; a later one starts only
 * while the time left covers it and the whole calls reserved for what follows it.</p>
 *
 * <p>One scope belongs to one request thread and is not shared.</p>
 *
 * @since 2026-12-08
 */
public final class CmsCallScope {

    private final HttpServletRequest request;
    private final OneIdLaunchContext context;
    private final String gatewayClientId;
    private final Duration wholeCall;
    private final String providerNo;
    private final String clinicalObject;
    private final String clinicalRights;
    private final CmsEndpoint endpoint;
    private final Instant budgetEndsAt;
    private int callsMade;

    /**
     * @param request         HttpServletRequest the user's request
     * @param context         OneIdLaunchContext the grant every call is bound to
     * @param gatewayClientId String the active profile's gateway client identifier, for the log
     * @param wholeCall       Duration the longest one gateway call can take
     * @param providerNo      String the signed-in user
     * @param clinicalObject  String the clinical security object the gateway checks for each call
     * @param clinicalRights  String the rights on it, for example {@code r}
     * @param endpoint        CmsEndpoint where CMS is; must be usable
     * @param budgetEndsAt    Instant when the request's time for gateway calls runs out
     * @param callsMade       int gateway calls the request has already made
     */
    public CmsCallScope(
            HttpServletRequest request,
            OneIdLaunchContext context,
            String gatewayClientId,
            Duration wholeCall,
            String providerNo,
            String clinicalObject,
            String clinicalRights,
            CmsEndpoint endpoint,
            Instant budgetEndsAt,
            int callsMade) {
        this.request = Objects.requireNonNull(request, "request");
        this.context = Objects.requireNonNull(context, "context");
        this.gatewayClientId = gatewayClientId;
        this.wholeCall = Objects.requireNonNull(wholeCall, "wholeCall");
        this.providerNo = Objects.requireNonNull(providerNo, "providerNo");
        this.clinicalObject = Objects.requireNonNull(clinicalObject, "clinicalObject");
        this.clinicalRights = Objects.requireNonNull(clinicalRights, "clinicalRights");
        this.endpoint = Objects.requireNonNull(endpoint, "endpoint");
        if (!endpoint.isUsable()) {
            throw new IllegalArgumentException("CMS calls need a usable address");
        }
        this.budgetEndsAt = Objects.requireNonNull(budgetEndsAt, "budgetEndsAt");
        if (callsMade < 0) {
            throw new IllegalArgumentException("callsMade");
        }
        this.callsMade = callsMade;
    }

    /**
     * @param now          Instant the current time
     * @param reserveCalls int how many whole calls must still fit after this one
     * @return boolean whether a call may start now
     */
    public boolean mayStartCall(Instant now, int reserveCalls) {
        return callsMade == 0 || !now.plus(wholeCall.multipliedBy(1L + reserveCalls)).isAfter(budgetEndsAt);
    }

    /** Counts a call that was handed to the gateway client. */
    public void recordCall() {
        callsMade++;
    }

    /**
     * @return int the gateway calls the request has made so far
     */
    public int callsMade() {
        return callsMade;
    }

    /** @return HttpServletRequest the user's request */
    public HttpServletRequest request() {
        return request;
    }

    /** @return OneIdLaunchContext the grant every call is bound to */
    public OneIdLaunchContext context() {
        return context;
    }

    /** @return String the gateway client identifier, or {@code null} */
    public String gatewayClientId() {
        return gatewayClientId;
    }

    /** @return Duration the longest one gateway call can take */
    public Duration wholeCall() {
        return wholeCall;
    }

    /** @return String the signed-in user */
    public String providerNo() {
        return providerNo;
    }

    /** @return String the clinical security object the gateway checks */
    public String clinicalObject() {
        return clinicalObject;
    }

    /** @return String the rights on it */
    public String clinicalRights() {
        return clinicalRights;
    }

    /** @return CmsEndpoint where CMS is */
    public CmsEndpoint endpoint() {
        return endpoint;
    }

    /** @return Instant when the request's time for gateway calls runs out */
    public Instant budgetEndsAt() {
        return budgetEndsAt;
    }
}
