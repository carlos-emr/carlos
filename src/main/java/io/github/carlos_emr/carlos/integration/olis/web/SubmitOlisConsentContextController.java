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
package io.github.carlos_emr.carlos.integration.olis.web;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsCallScope;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsEndpoint;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsPatientContext;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsUserContext;
import io.github.carlos_emr.carlos.integration.cms.service.CmsEndpointResolver;
import io.github.carlos_emr.carlos.integration.cms.service.CmsUserContextLoader;
import io.github.carlos_emr.carlos.integration.cms.support.CmsResourceIds;
import io.github.carlos_emr.carlos.integration.cms.support.OntarioHealthCards;
import io.github.carlos_emr.carlos.integration.dhdr.dto.PcoiViewletLaunch;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisPrivileges;
import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;
import io.github.carlos_emr.carlos.integration.olis.consent.OlisConsentOverrideCoordinator;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConsentOverrideLog;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchContext;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdGrantEnforcementService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLaunchContextResolver;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiConsentCodes;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * {@code POST olis/consentContext}: records the clinician's decision to override, resolves the active
 * ONE ID launch context, establishes CMS user and patient context with
 * {@link PcoiConsentCodes#OLIS_CONSENT_TARGET} via
 * {@link OlisConsentOverrideCoordinator#initiateFhirPcoiOverride}, stores the real CMS hub topic
 * and patient context in the server session for {@code Patient-close}, and returns the validated
 * PCOI {@code viewletUrl} and {@code viewletOrigin} ({@code _lab r}, POST-only).
 *
 * @since 2026-12-20
 */
@PageController
public class SubmitOlisConsentContextController extends PageSupport {

    private static final long serialVersionUID = 1L;

    /** Session attribute storing the active OLIS CMS hub topic token per session. */
    public static final String SESSION_HUB_TOPIC_ATTR = "olis.pcoi.hubTopic";

    private static final String DEFAULT_CMS_TOOLBAR_KEY = "hub.url";

    private final transient SecurityInfoManager securityInfoManager;
    private final transient OlisFeatureAvailability featureAvailability;
    private final ObjectProvider<OlisConfigDao> configDao;
    private final transient DemographicDao demographicDao;
    private final ObjectProvider<OneIdGrantEnforcementService> grantEnforcementService;
    private final ObjectProvider<OneIdLaunchContextResolver> launchContextResolver;
    private final ObjectProvider<CmsEndpointResolver> cmsEndpointResolver;
    private final ObjectProvider<CmsUserContextLoader> cmsUserContextLoader;
    private final ObjectProvider<OlisConsentOverrideCoordinator> consentCoordinator;
    private final transient Clock clock;

    /**
     * Constructs the consent context submission action.
     *
     * @param securityInfoManager   SecurityInfoManager RBAC privilege evaluator
     * @param featureAvailability   OlisFeatureAvailability Ontario-region guard
     * @param configDao             OlisConfigDao singleton OLIS config DAO
     * @param demographicDao        DemographicDao patient chart DAO
     * @param grantEnforcementService OneIdGrantEnforcementService active ONE ID grant verifier
     * @param launchContextResolver OneIdLaunchContextResolver sealed launch parameter unsealer
     * @param cmsEndpointResolver   CmsEndpointResolver CMS hub URL allowlist resolver
     * @param cmsUserContextLoader  CmsUserContextLoader clinician CMS user context builder
     * @param consentCoordinator    OlisConsentOverrideCoordinator PCOI/CMS consent coordinator
     * @param clock                 Clock UTC clock
     */
    public SubmitOlisConsentContextController(
            SecurityInfoManager securityInfoManager,
            OlisFeatureAvailability featureAvailability,
            ObjectProvider<OlisConfigDao> configDao,
            DemographicDao demographicDao,
            ObjectProvider<OneIdGrantEnforcementService> grantEnforcementService,
            ObjectProvider<OneIdLaunchContextResolver> launchContextResolver,
            ObjectProvider<CmsEndpointResolver> cmsEndpointResolver,
            ObjectProvider<CmsUserContextLoader> cmsUserContextLoader,
            ObjectProvider<OlisConsentOverrideCoordinator> consentCoordinator,
            @Qualifier("olisClock") Clock clock) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.featureAvailability = Objects.requireNonNull(featureAvailability, "featureAvailability");
        this.configDao = Objects.requireNonNull(configDao, "configDao");
        this.demographicDao = Objects.requireNonNull(demographicDao, "demographicDao");
        this.grantEnforcementService = Objects.requireNonNull(grantEnforcementService, "grantEnforcementService");
        this.launchContextResolver = Objects.requireNonNull(launchContextResolver, "launchContextResolver");
        this.cmsEndpointResolver = Objects.requireNonNull(cmsEndpointResolver, "cmsEndpointResolver");
        this.cmsUserContextLoader = Objects.requireNonNull(cmsUserContextLoader, "cmsUserContextLoader");
        this.consentCoordinator = Objects.requireNonNull(consentCoordinator, "consentCoordinator");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Establishes the real CMS user/patient/consent-target context and returns the validated PCOI
     * viewlet launch URL and origin, failing closed if CMS or PCOI cannot be initialized.
     *
     * @return String {@link #NONE}
     * @throws IOException if writing the JSON response fails
     */
    @RequestMapping(path = "/olis/consentContext", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        Integer demographicNo = OlisWebReplies.parsePositiveInt(request.getParameter("demographicNo"));
        OlisPrivileges.requireClinicalAccess(securityInfoManager, loggedInInfo, "r", demographicNo);
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            OlisWebReplies.sendError(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (!featureAvailability.isAvailable()) {
            OlisWebReplies.sendError(response, HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        OlisConfig config = configDao.getObject().findSingleton().orElse(null);
        if (config == null || !config.isEnabled()) {
            OlisWebReplies.sendError(response, HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        if (demographicNo == null) {
            OlisWebReplies.writeJson(response, HttpServletResponse.SC_BAD_REQUEST,
                    Map.of("ok", false, "errorCode", "MISSING_DEMOGRAPHIC", "message", "demographicNo is required."));
            return NONE;
        }

        PcoiConsentCodes.BlockType blockType = PcoiConsentCodes.BlockType
                .fromCode(request.getParameter("blockType"))
                .orElse(PcoiConsentCodes.BlockType.TEST_REQUEST_320);
        PcoiConsentCodes.ConsentBasis consentBasis = PcoiConsentCodes.ConsentBasis
                .fromCode(request.getParameter("consentBasis"))
                .orElse(PcoiConsentCodes.ConsentBasis.PATIENT_EXPRESS);
        String reason = request.getParameter("reason");
        Long txId = parseOptionalLong(request.getParameter("transactionLogId"));

        String providerNo = loggedInInfo.getLoggedInProviderNo();
        OlisConsentOverrideLog decision;
        try {
            decision = consentCoordinator.getObject().recordPcoiDecision(
                    providerNo, demographicNo, blockType, consentBasis, reason, txId);
        } catch (OlisValidationException invalid) {
            OlisWebReplies.writeJson(response, HttpServletResponse.SC_BAD_REQUEST,
                    Map.of("ok", false, "errorCode", "VALIDATION_ERROR", "message", invalid.getMessage()));
            return NONE;
        }

        OneIdGrantEnforcementService.GatewayGrantDecision grantDecision =
                grantEnforcementService.getObject().resolveGatewayGrant(request);
        if (grantDecision == null || !grantDecision.isVerified()) {
            consentCoordinator.getObject().recordProgress(decision, "ONE_ID_SIGN_IN_REQUIRED");
            Map<String, Object> unauth = new LinkedHashMap<>();
            unauth.put("ok", false);
            unauth.put("reauthRequired", true);
            unauth.put("errorCode", grantDecision != null ? grantDecision.refusalReason() : "NO_ACTIVE_GATEWAY_GRANT");
            unauth.put("message", "ONE ID authentication is required before launching the PCOI consent viewlet.");
            OlisWebReplies.writeJson(response, HttpServletResponse.SC_UNAUTHORIZED, unauth);
            return NONE;
        }

        Optional<OneIdLaunchContext> launchContextOpt = launchContextResolver.getObject().resolve(grantDecision.verified());
        if (launchContextOpt.isEmpty()) {
            consentCoordinator.getObject().recordProgress(decision, "ONE_ID_SIGN_IN_REQUIRED");
            Map<String, Object> unauth = new LinkedHashMap<>();
            unauth.put("ok", false);
            unauth.put("reauthRequired", true);
            unauth.put("errorCode", "LAUNCH_CONTEXT_UNAVAILABLE");
            unauth.put("message", "ONE ID launch context is unavailable; please reconnect ONE ID.");
            OlisWebReplies.writeJson(response, HttpServletResponse.SC_UNAUTHORIZED, unauth);
            return NONE;
        }
        OneIdLaunchContext launchContext = launchContextOpt.get();

        CmsEndpoint cmsEndpoint = cmsEndpointResolver.getObject().resolve(DEFAULT_CMS_TOOLBAR_KEY, launchContext.parameters());
        if (cmsEndpoint == null || !cmsEndpoint.isUsable()) {
            consentCoordinator.getObject().recordProgress(decision, "CMS_NOT_CONFIGURED");
            OlisWebReplies.writeJson(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                    Map.of("ok", false,
                            "errorCode", "CMS_NOT_CONFIGURED",
                            "message", "Ontario Health Context Management Service endpoint is not configured."));
            return NONE;
        }

        CmsUserContext userContext = cmsUserContextLoader.getObject().load(providerNo, launchContext, request.getLocale());
        if (userContext == null || !userContext.missingItems().isEmpty()) {
            consentCoordinator.getObject().recordProgress(decision, "USER_CONTEXT_INCOMPLETE");
            OlisWebReplies.writeJson(response, HttpServletResponse.SC_BAD_REQUEST,
                    Map.of("ok", false,
                            "errorCode", "USER_CONTEXT_INCOMPLETE",
                            "message", "Clinician profile is missing required CMS identity fields."));
            return NONE;
        }

        Duration wholeCall = Duration.ofSeconds(
                Math.max(1L, (long) config.getConnectTimeoutSeconds() + config.getReadTimeoutSeconds()));
        Instant now = clock.instant();
        String gatewayClientId = grantDecision.verified().profile() != null
                ? grantDecision.verified().profile().getGatewayClientId() : null;
        CmsCallScope scope = new CmsCallScope(
                request,
                launchContext,
                gatewayClientId,
                wholeCall,
                providerNo,
                OlisPrivileges.LAB,
                "r",
                cmsEndpoint,
                now.plus(wholeCall.multipliedBy(4L)),
                0);

        Demographic patient = demographicDao.getDemographicById(demographicNo);
        CmsPatientContext patientContext = buildPatientContext(patient, demographicNo, providerNo);
        if (patientContext == null || !patientContext.missingItems().isEmpty()) {
            consentCoordinator.getObject().recordProgress(decision, "PATIENT_CONTEXT_INCOMPLETE");
            consentCoordinator.getObject().closeEarlierPatient(scope, userContext);
            OlisWebReplies.writeJson(response, HttpServletResponse.SC_BAD_REQUEST,
                    Map.of("ok", false,
                            "errorCode", "PATIENT_CONTEXT_INCOMPLETE",
                            "message", patientContext == null
                                    ? LocaleUtils.getMessage(request, "olis.search.noChart")
                                    : missingItemsMessage(request, patientContext)));
            return NONE;
        }

        OlisConsentOverrideCoordinator.PcoiSessionLaunchResult launchResult =
                consentCoordinator.getObject().initiateFhirPcoiOverride(
                        scope,
                        userContext,
                        patientContext,
                        decision,
                        config,
                        launchContext.parameters());
        PcoiViewletLaunch viewletLaunch = launchResult.viewletLaunch();
        if (!launchResult.ready() || viewletLaunch == null || !viewletLaunch.isUsable()) {
            String problemCode = viewletLaunch != null && viewletLaunch.problem() != null
                    ? viewletLaunch.problem().name()
                    : "CMS_OR_VIEWLET_UNAVAILABLE";
            OlisWebReplies.writeJson(response, HttpServletResponse.SC_BAD_GATEWAY,
                    Map.of("ok", false,
                            "errorCode", problemCode,
                            "message", "Unable to initialize the Ontario Health PCOI consent viewlet."));
            return NONE;
        }

        OlisSearchSessionStore.storePcoiSession(
                request.getSession(false),
                new OlisSearchSessionStore.StoredPcoiSession(
                        providerNo,
                        demographicNo,
                        launchResult.hubTopic(),
                        launchResult.hubTopicHash(),
                        patientContext,
                        cmsEndpoint,
                        launchContext,
                        gatewayClientId,
                        wholeCall,
                        blockType,
                        consentBasis,
                        reason == null ? "" : reason.trim(),
                        txId,
                        now.plus(OlisSearchSessionStore.PCOI_TTL)));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", true);
        body.put("consentTarget", PcoiConsentCodes.OLIS_CONSENT_TARGET);
        body.put("hubTopicHash", launchResult.hubTopicHash());
        body.put("viewletUrl", viewletLaunch.launchUrl());
        body.put("viewletOrigin", viewletLaunch.origin());
        body.put("frameOrigins", launchResult.frameOrigins());
        body.put("overrideId", decision.getId());
        OlisWebReplies.writeJson(response, HttpServletResponse.SC_OK, body);
        return NONE;
    }

    private static CmsPatientContext buildPatientContext(
            Demographic patient, int demographicNo, String providerNo) {
        if (patient == null) {
            return null;
        }
        String resourceId = CmsResourceIds.of("patient", demographicNo + ":" + (providerNo == null ? "" : providerNo));
        String hin = OntarioHealthCards.numberOf(patient);
        List<String> given = new ArrayList<>();
        if (patient.getFirstName() != null && !patient.getFirstName().isBlank()) {
            given.add(patient.getFirstName().trim());
        }
        String family = patient.getLastName() == null ? null : patient.getLastName().trim();
        String gender = mapFhirGender(patient.getSex());
        LocalDate birthDate = parseBirthDate(patient);
        return new CmsPatientContext(resourceId, hin, given, family, gender, birthDate);
    }

    private static String missingItemsMessage(HttpServletRequest request, CmsPatientContext patientContext) {
        return LocaleUtils.getMessage(request, "olis.search.consent.patientIncomplete") + " "
                + patientContext.missingItems().stream()
                        .map(item -> LocaleUtils.getMessage(request, "smart.launch.patient.item." + item.name()))
                        .collect(Collectors.joining("; "));
    }

    private static String mapFhirGender(String sex) {
        if (sex == null || sex.isBlank()) {
            return null;
        }
        return switch (sex.trim().toUpperCase(Locale.ROOT)) {
            case "M", "MALE" -> "male";
            case "F", "FEMALE" -> "female";
            case "O", "OTHER" -> "other";
            case "U", "UNKNOWN" -> "unknown";
            default -> "unknown";
        };
    }

    private static LocalDate parseBirthDate(Demographic patient) {
        if (patient.getYearOfBirth() == null || patient.getMonthOfBirth() == null || patient.getDateOfBirth() == null) {
            return null;
        }
        String y = patient.getYearOfBirth().trim();
        String m = patient.getMonthOfBirth().trim();
        String d = patient.getDateOfBirth().trim();
        if (y.length() != 4 || m.isEmpty() || d.isEmpty()) {
            return null;
        }
        String iso = y + "-" + (m.length() == 1 ? "0" + m : m) + "-" + (d.length() == 1 ? "0" + d : d);
        try {
            return LocalDate.parse(iso);
        } catch (DateTimeParseException ignored) {
            return null;
        }
    }

    private static Long parseOptionalLong(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            long parsed = Long.parseLong(raw.trim());
            return parsed > 0 ? parsed : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
