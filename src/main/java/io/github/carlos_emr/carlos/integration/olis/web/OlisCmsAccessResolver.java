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
package io.github.carlos_emr.carlos.integration.olis.web;

import io.github.carlos_emr.carlos.integration.cms.dto.CmsEndpoint;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsUserContext;
import io.github.carlos_emr.carlos.integration.cms.service.CmsEndpointResolver;
import io.github.carlos_emr.carlos.integration.cms.service.CmsUserContextLoader;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchContext;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdGrantEnforcementService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdGrantEnforcementService.GatewayGrantDecision;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLaunchContextResolver;
import jakarta.servlet.http.HttpServletRequest;
import java.util.function.Consumer;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Finds what a clinician needs to open a patient in the context management service: the grant of ONE ID, where the
 * service is, and who the clinician is there.
 *
 * @since 2026-12-31
 */
@Component
@Lazy
public class OlisCmsAccessResolver {

    private static final String DEFAULT_CMS_TOOLBAR_KEY = "hub.url";
    private static final String SIGN_IN_REQUIRED = "ONE_ID_SIGN_IN_REQUIRED";

    // These need the settings or the key of the ONE ID store, so each is created with the first request that uses it.
    private final ObjectProvider<OneIdGrantEnforcementService> grants;
    private final ObjectProvider<OneIdLaunchContextResolver> launchContexts;
    private final ObjectProvider<CmsEndpointResolver> endpoints;
    private final ObjectProvider<CmsUserContextLoader> userContexts;

    public OlisCmsAccessResolver(ObjectProvider<OneIdGrantEnforcementService> grants,
            ObjectProvider<OneIdLaunchContextResolver> launchContexts, ObjectProvider<CmsEndpointResolver> endpoints,
            ObjectProvider<CmsUserContextLoader> userContexts) {
        this.grants = grants;
        this.launchContexts = launchContexts;
        this.endpoints = endpoints;
        this.userContexts = userContexts;
    }

    /** @param gatewayClientId the client that the grant was given to, or {@code null} if its profile is gone */
    record Access(OneIdLaunchContext launchContext, String gatewayClientId, CmsEndpoint endpoint,
            CmsUserContext userContext) {
    }

    /**
     * Finds all of it.
     *
     * @param progress records what is missing, before the refusal
     * @throws OlisRefusedException if something is missing
     */
    Access resolve(HttpServletRequest request, String providerNo, Consumer<String> progress) {
        GatewayGrantDecision grant = grants.getObject().resolveGatewayGrant(request);
        if (grant == null || !grant.isVerified()) {
            progress.accept(SIGN_IN_REQUIRED);
            throw new OlisRefusedException(HttpStatus.UNAUTHORIZED,
                    grant != null ? grant.refusalReason() : "NO_ACTIVE_GATEWAY_GRANT",
                    "ONE ID authentication is required before launching the PCOI consent viewlet.")
                    .with("reauthRequired", true);
        }
        OneIdLaunchContext launchContext = launchContexts.getObject().resolve(grant.verified()).orElse(null);
        if (launchContext == null) {
            progress.accept(SIGN_IN_REQUIRED);
            throw new OlisRefusedException(HttpStatus.UNAUTHORIZED, "LAUNCH_CONTEXT_UNAVAILABLE",
                    "ONE ID launch context is unavailable; please reconnect ONE ID.").with("reauthRequired", true);
        }
        CmsEndpoint endpoint = endpoints.getObject().resolve(DEFAULT_CMS_TOOLBAR_KEY, launchContext.parameters());
        if (endpoint == null || !endpoint.isUsable()) {
            progress.accept("CMS_NOT_CONFIGURED");
            throw new OlisRefusedException(HttpStatus.SERVICE_UNAVAILABLE, "CMS_NOT_CONFIGURED",
                    "Ontario Health Context Management Service endpoint is not configured.");
        }
        CmsUserContext userContext = userContexts.getObject().load(providerNo, launchContext, request.getLocale());
        if (userContext == null || !userContext.missingItems().isEmpty()) {
            progress.accept("USER_CONTEXT_INCOMPLETE");
            throw new OlisRefusedException(HttpStatus.BAD_REQUEST, "USER_CONTEXT_INCOMPLETE",
                    "Clinician profile is missing required CMS identity fields.");
        }
        String gatewayClientId = grant.verified().profile() != null
                ? grant.verified().profile().getGatewayClientId() : null;
        return new Access(launchContext, gatewayClientId, endpoint, userContext);
    }
}
