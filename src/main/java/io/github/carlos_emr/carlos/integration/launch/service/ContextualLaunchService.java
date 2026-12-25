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
package io.github.carlos_emr.carlos.integration.launch.service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsAttempts;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsCallScope;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsEndpoint;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsEventResult;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsPatientContext;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsUserContext;
import io.github.carlos_emr.carlos.integration.cms.service.CmsEndpointResolver;
import io.github.carlos_emr.carlos.integration.cms.service.CmsUserContextLoader;
import io.github.carlos_emr.carlos.integration.cms.service.ContextManagementService;
import io.github.carlos_emr.carlos.integration.cms.support.CmsResourceIds;
import io.github.carlos_emr.carlos.integration.cms.support.OntarioHealthCards;
import io.github.carlos_emr.carlos.integration.launch.dto.ContextualLaunchRequest;
import io.github.carlos_emr.carlos.integration.launch.dto.ContextualLaunchResult;
import io.github.carlos_emr.carlos.integration.launch.dto.ContextualLaunchTarget;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchContext;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdDirectLoginService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdGrantEnforcementService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLaunchContextResolver;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartSecretHasher;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartOriginValidator;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuthorizationService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartEhrLaunchService;
import io.github.carlos_emr.carlos.integration.smart.web.SmartBrowser;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Calendar;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reusable OntarioMD Contextual Launch service implementing OntarioMD EHR Connectivity v2.6,
 * OntarioMD Contextual Launch IG v1.1, and EMR eConsult v2.3 (OTNhub Contextual Launch) over
 * CARLOS's ported ONE ID and Context Management Service (CMS) layers.
 *
 * <p>Guarantees:</p>
 * <ul>
 *   <li><strong>Zero SQL outside Ontario:</strong> checks {@code billregion=ON} before any DAO access.</li>
 *   <li><strong>Default-off:</strong> requires both {@code ereferral_config.enabled} and
 *       {@code contextual_launch_enabled}.</li>
 *   <li><strong>Fail-closed HTTPS origin allowlist:</strong> rejects non-HTTPS, private/loopback,
 *       or unlisted launch targets.</li>
 *   <li><strong>Zero PHI in browser URLs or logs:</strong> patient HIN (OID
 *       {@code 2.16.840.1.113883.4.59}) and practitioner CPSO/CNO/MINC identifiers flow exclusively
 *       over server-to-server CMS and FHIR channels, never in query parameters.</li>
 *   <li><strong>Step-up recovery:</strong> when no active ONE ID gateway grant exists, stages only
 *       non-PHI resume state in the session and returns {@link OneIdReturnDestination#ECONSULT_RESUME}.
 *       The same state is staged when the patient was not confirmed, for the reconnect that page offers.</li>
 * </ul>
 *
 * @since 2026-12-21
 */
@edu.umd.cs.findbugs.annotations.SuppressFBWarnings(
        value = "IMPROPER_UNICODE",
        justification = "ASCII FHIR gender and identifier code normalization using Locale.ROOT")
public class ContextualLaunchService {

    /** Ontario Health Card Number (OHIP HIN) HL7 OID. */
    public static final String ONTARIO_HIN_OID = "2.16.840.1.113883.4.59";

    /** Ontario CPSO physician licence naming system URI. */
    public static final String CPSO_SYSTEM = "https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-license-physician";

    /** Ontario CNO nursing licence naming system URI. */
    public static final String CNO_SYSTEM = "https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-license-nurse";

    /** Medical Identification Number for Canada (MINC) naming system URI. */
    public static final String MINC_SYSTEM = "https://fhir.infoway-inforoute.ca/NamingSystem/ca-minc";

    /** Session key holding non-PHI pending demographic id across ONE ID step-up reconnect. */
    public static final String SESSION_RESUME_DEMOGRAPHIC_NO =
            ContextualLaunchService.class.getName() + ".resumeDemographicNo";

    /** Session key holding non-PHI pending launch target code across ONE ID step-up reconnect. */
    public static final String SESSION_RESUME_TARGET =
            ContextualLaunchService.class.getName() + ".resumeTarget";

    /** Session key holding non-PHI pending encounter id across ONE ID step-up reconnect. */
    public static final String SESSION_RESUME_ENCOUNTER_ID =
            ContextualLaunchService.class.getName() + ".resumeEncounterId";

    /** Session key holding non-PHI pending ServiceRequest id across ONE ID step-up reconnect. */
    public static final String SESSION_RESUME_SERVICE_REQUEST_ID =
            ContextualLaunchService.class.getName() + ".resumeServiceRequestId";

    /** Session key holding validated HTTPS partner target override across ONE ID step-up reconnect. */
    public static final String SESSION_RESUME_TARGET_URL =
            ContextualLaunchService.class.getName() + ".resumeTargetUrl";

    private static final String DEFAULT_CMS_TOOLBAR_KEY = "hub.url";
    private static final Duration CMS_WHOLE_CALL = Duration.ofSeconds(5);
    private static final Duration CMS_REQUEST_BUDGET = Duration.ofSeconds(15);

    private final SmartFeatureAvailability availability;
    private final SmartPlatformConfigDao configDao;
    private final OneIdGrantEnforcementService oneIdGrantEnforcementService;
    private final OneIdLaunchContextResolver oneIdLaunchContextResolver;
    private final OneIdBrowserGrantDao oneIdBrowserGrantDao;
    private final ContextManagementService contextManagementService;
    private final CmsEndpointResolver cmsEndpointResolver;
    private final CmsUserContextLoader cmsUserContextLoader;
    private final SmartEhrLaunchService ehrLaunchService;
    private final SmartOriginValidator originValidator;
    private final DemographicDao demographicDao;
    private final ProviderDao providerDao;
    private final SecurityInfoManager securityInfoManager;
    private final SmartAuditService auditService;
    private final Clock clock;
    private SmartAuthorizationService authorizationService;

    /**
     * Constructs the OntarioMD Contextual Launch service (backward-compatible 14-arg constructor).
     */
    public ContextualLaunchService(
            SmartFeatureAvailability availability,
            SmartPlatformConfigDao configDao,
            OneIdGrantEnforcementService oneIdGrantEnforcementService,
            OneIdLaunchContextResolver oneIdLaunchContextResolver,
            ContextManagementService contextManagementService,
            CmsEndpointResolver cmsEndpointResolver,
            CmsUserContextLoader cmsUserContextLoader,
            SmartEhrLaunchService ehrLaunchService,
            SmartOriginValidator originValidator,
            DemographicDao demographicDao,
            ProviderDao providerDao,
            SecurityInfoManager securityInfoManager,
            SmartAuditService auditService,
            Clock clock) {
        this(
                availability,
                configDao,
                oneIdGrantEnforcementService,
                oneIdLaunchContextResolver,
                null,
                contextManagementService,
                cmsEndpointResolver,
                cmsUserContextLoader,
                ehrLaunchService,
                originValidator,
                demographicDao,
                providerDao,
                securityInfoManager,
                auditService,
                clock);
    }

    /**
     * Constructs the OntarioMD Contextual Launch service with Direct ONE ID primary grant lookup
     * support for hybrid Direct + Step-Up sessions.
     */
    public ContextualLaunchService(
            SmartFeatureAvailability availability,
            SmartPlatformConfigDao configDao,
            OneIdGrantEnforcementService oneIdGrantEnforcementService,
            OneIdLaunchContextResolver oneIdLaunchContextResolver,
            OneIdBrowserGrantDao oneIdBrowserGrantDao,
            ContextManagementService contextManagementService,
            CmsEndpointResolver cmsEndpointResolver,
            CmsUserContextLoader cmsUserContextLoader,
            SmartEhrLaunchService ehrLaunchService,
            SmartOriginValidator originValidator,
            DemographicDao demographicDao,
            ProviderDao providerDao,
            SecurityInfoManager securityInfoManager,
            SmartAuditService auditService,
            Clock clock) {
        this.availability = Objects.requireNonNull(availability, "availability");
        this.configDao = Objects.requireNonNull(configDao, "configDao");
        this.oneIdGrantEnforcementService = Objects.requireNonNull(
                oneIdGrantEnforcementService, "oneIdGrantEnforcementService");
        this.oneIdLaunchContextResolver = Objects.requireNonNull(
                oneIdLaunchContextResolver, "oneIdLaunchContextResolver");
        this.oneIdBrowserGrantDao = oneIdBrowserGrantDao;
        this.contextManagementService = contextManagementService;
        this.cmsEndpointResolver = cmsEndpointResolver;
        this.cmsUserContextLoader = cmsUserContextLoader;
        this.ehrLaunchService = Objects.requireNonNull(ehrLaunchService, "ehrLaunchService");
        this.originValidator = originValidator != null ? originValidator : new SmartOriginValidator();
        this.demographicDao = Objects.requireNonNull(demographicDao, "demographicDao");
        this.providerDao = Objects.requireNonNull(providerDao, "providerDao");
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.auditService = auditService;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    /**
     * Sets the SMART authorization server, which knows the applications that ask for the clinician's consent.
     *
     * @param authorizationService SmartAuthorizationService authorization server of this CARLOS
     */
    public void setAuthorizationService(SmartAuthorizationService authorizationService) {
        this.authorizationService = authorizationService;
    }

    /**
     * Prepares a contextual launch for the requested target and patient chart.
     *
     * <p>Runs in no transaction of its own: each read and write below has a short one. Provincial
     * calls are made on the way, and a surrounding transaction would hold a database connection
     * while they last and would not see the context topic that is stored for this connection
     * meanwhile.</p>
     *
     * @param httpRequest   HttpServletRequest current authenticated browser request
     * @param loggedInInfo  LoggedInInfo authenticated clinician session
     * @param launchRequest ContextualLaunchRequest target workflow and patient context
     * @return ContextualLaunchResult validated launch URL, step-up recovery directive, or refusal
     */
    public ContextualLaunchResult prepareLaunch(
            HttpServletRequest httpRequest,
            LoggedInInfo loggedInInfo,
            ContextualLaunchRequest launchRequest) {
        Objects.requireNonNull(launchRequest, "launchRequest");
        if (!availability.isOntarioBillingRegion()) {
            return ContextualLaunchResult.disabled("NON_ONTARIO_REGION");
        }
        Optional<SmartPlatformConfig> configOpt = configDao.findSingleton();
        if (configOpt.isEmpty() || !configOpt.get().isEnabled() || !configOpt.get().isContextualLaunchEnabled()) {
            return ContextualLaunchResult.disabled("CONTEXTUAL_LAUNCH_DISABLED");
        }
        SmartPlatformConfig config = configOpt.get();

        if (loggedInInfo == null || loggedInInfo.getLoggedInSecurity() == null
                || loggedInInfo.getLoggedInProviderNo() == null) {
            return ContextualLaunchResult.denied("UNAUTHENTICATED");
        }
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        int demographicNo = launchRequest.demographicNo();
        if (demographicNo <= 0) {
            return ContextualLaunchResult.unavailable("INVALID_PATIENT_CONTEXT");
        }

        boolean hasClinicalPriv = securityInfoManager.hasPrivilege(loggedInInfo, SmartPrivileges.EREFERRAL, "r", null)
                || securityInfoManager.hasPrivilege(loggedInInfo, "_con", "r", null);
        if (!hasClinicalPriv
                || !SmartPrivileges.hasPatientChartAccess(securityInfoManager, loggedInInfo, demographicNo)) {
            recordAudit(providerNo, demographicNo, "CONTEXTUAL_LAUNCH", "DENIED",
                    launchRequest.correlationId(), "INSUFFICIENT_PRIVILEGE");
            return ContextualLaunchResult.denied("INSUFFICIENT_PRIVILEGE");
        }

        String rawTargetUrl = resolveRawTargetUrl(config, launchRequest);
        if (rawTargetUrl == null || rawTargetUrl.isBlank()) {
            recordAudit(providerNo, demographicNo, "CONTEXTUAL_LAUNCH", "FAILED",
                    launchRequest.correlationId(), "TARGET_URL_UNCONFIGURED");
            return ContextualLaunchResult.unavailable("TARGET_URL_UNCONFIGURED");
        }
        URI validatedTarget;
        try {
            validatedTarget = originValidator.validateHttpsUri(rawTargetUrl, "launch_target");
        } catch (SmartProtocolException invalidUri) {
            recordAudit(providerNo, demographicNo, "CONTEXTUAL_LAUNCH", "DENIED",
                    launchRequest.correlationId(), "TARGET_URL_INVALID");
            return ContextualLaunchResult.unavailable("TARGET_URL_INVALID");
        }
        String canonicalOrigin = originValidator.canonicalOrigin(validatedTarget);
        Set<String> allowedOrigins = parseAllowedPartnerOrigins(config.getAllowedPartnerOrigins());
        if (!allowedOrigins.contains(canonicalOrigin)) {
            recordAudit(providerNo, demographicNo, "CONTEXTUAL_LAUNCH", "DENIED",
                    launchRequest.correlationId(), "TARGET_ORIGIN_NOT_ALLOWED");
            return ContextualLaunchResult.unavailable("TARGET_ORIGIN_NOT_ALLOWED");
        }

        // Resolve active ONE ID gateway grant; trigger step-up returning to /econsult/resume if absent.
        OneIdGrantEnforcementService.GatewayGrantDecision gatewayDecision =
                oneIdGrantEnforcementService.resolveGatewayGrant(httpRequest);
        if (gatewayDecision.isAuthoritySelectionPending()) {
            stageNonPhiResumeNote(httpRequest, launchRequest);
            recordAudit(providerNo, demographicNo, "CONTEXTUAL_LAUNCH", "PENDING",
                    launchRequest.correlationId(), "ONEID_AUTHORITY_PENDING");
            return ContextualLaunchResult.authorityPending(gatewayDecision.refusalReason());
        }
        if (!gatewayDecision.isVerified()) {
            stageNonPhiResumeNote(httpRequest, launchRequest);
            recordAudit(providerNo, demographicNo, "CONTEXTUAL_LAUNCH", "STEP_UP_REQUIRED",
                    launchRequest.correlationId(), gatewayDecision.refusalReason());
            return ContextualLaunchResult.stepUpRequired(
                    OneIdReturnDestination.ECONSULT_RESUME, gatewayDecision.refusalReason());
        }

        OneIdGrantEnforcementService.VerifiedGatewayGrant verified = gatewayDecision.verified();
        Optional<OneIdLaunchContext> launchContextOpt = oneIdLaunchContextResolver.resolve(verified);
        if (launchContextOpt.isEmpty()) {
            stageNonPhiResumeNote(httpRequest, launchRequest);
            recordAudit(providerNo, demographicNo, "CONTEXTUAL_LAUNCH", "STEP_UP_REQUIRED",
                    launchRequest.correlationId(), "ONEID_LAUNCH_CONTEXT_UNREADABLE");
            return ContextualLaunchResult.stepUpRequired(
                    OneIdReturnDestination.ECONSULT_RESUME, "ONEID_LAUNCH_CONTEXT_UNREADABLE");
        }
        OneIdLaunchContext oneIdContext = launchContextOpt.get();

        // The SMART launch token below is bound to the Direct ONE ID primary browser grant whenever the primary
        // session is Direct ONE ID (including hybrid Direct ONE ID + Step-Up gateway sessions).
        DirectGrantResolution grantResolution = resolveDirectOneIdGrantId(httpRequest, verified);
        if (grantResolution.unresolved()) {
            stageNonPhiResumeNote(httpRequest, launchRequest);
            recordAudit(providerNo, demographicNo, "CONTEXTUAL_LAUNCH", "STEP_UP_REQUIRED",
                    launchRequest.correlationId(), "ONEID_PRIMARY_GRANT_UNRESOLVED");
            return ContextualLaunchResult.stepUpRequired(
                    OneIdReturnDestination.ECONSULT_RESUME, "ONEID_PRIMARY_GRANT_UNRESOLVED");
        }
        if (grantResolution.grantId() == null && !SmartBrowser.isNativeMfaVerified(loggedInInfo)
                && authorizationService != null
                && authorizationService.resolveRegisteredCorsOrigins().contains(canonicalOrigin)) {
            // This application comes back for the consent of a clinician who signed in with MFA. Say so now,
            // before the patient is sent anywhere. Other launch targets never ask for that consent.
            recordAudit(providerNo, demographicNo, "CONTEXTUAL_LAUNCH", "DENIED",
                    launchRequest.correlationId(), ContextualLaunchResult.MFA_REQUIRED);
            return ContextualLaunchResult.unavailable(ContextualLaunchResult.MFA_REQUIRED);
        }

        // Synchronize OntarioMD CMS user + patient context when CMS toolbar endpoint is available.
        CmsContextOutcome cmsContext = synchronizeCmsContext(
                httpRequest, loggedInInfo, demographicNo, verified, oneIdContext, launchRequest.correlationId());
        if (cmsContext.refusal() != null) {
            if (ContextualLaunchResult.PATIENT_CONTEXT_NOT_CONFIRMED.equals(cmsContext.refusal().errorCategory())) {
                // The page offers to connect ONE ID again, and that return must be to this patient.
                stageNonPhiResumeNote(httpRequest, launchRequest);
            }
            return cmsContext.refusal();
        }
        String cmsHubTopic = cmsContext.hubTopic();

        // Mint short-lived opaque SMART EHR launch token bound to clinician, patient and that grant.
        SmartEhrLaunchService.IssuedLaunch issuedLaunch = ehrLaunchService.createEhrLaunch(
                loggedInInfo,
                demographicNo,
                launchRequest.encounterId(),
                launchRequest.serviceRequestId(),
                grantResolution.grantId(),
                launchRequest.correlationId());

        String fhirIssuer = resolveFhirIssuer(config, httpRequest);
        String launchUrl = buildLaunchUrl(
                validatedTarget.toString(),
                fhirIssuer,
                issuedLaunch.launchToken(),
                oneIdContext.uaoUpi(),
                cmsHubTopic);

        clearResumeNote(httpRequest);
        recordAudit(providerNo, demographicNo, "CONTEXTUAL_LAUNCH", "SUCCESS",
                launchRequest.correlationId(), null);
        return ContextualLaunchResult.ready(
                launchUrl, issuedLaunch.launchToken(), issuedLaunch.expiresAt(), cmsHubTopic, oneIdContext.uaoUpi());
    }

    private record DirectGrantResolution(Long grantId, boolean unresolved) {
    }

    private DirectGrantResolution resolveDirectOneIdGrantId(
            HttpServletRequest httpRequest,
            OneIdGrantEnforcementService.VerifiedGatewayGrant verified) {
        HttpSession session = httpRequest != null ? httpRequest.getSession(false) : null;
        Object primaryHandleObj = session != null
                ? session.getAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE)
                : null;
        String primaryDirectHandle = (primaryHandleObj instanceof String s && !s.isBlank()) ? s : null;
        if (primaryDirectHandle != null) {
            if (OneIdDirectLoginService.FLOW_MODE_DIRECT.equals(verified.grant().getFlowMode())
                    && verified.grant().getId() != null) {
                return new DirectGrantResolution(verified.grant().getId(), false);
            }
            Optional<OneIdBrowserGrant> primaryGrantOpt = oneIdBrowserGrantDao != null
                    ? oneIdBrowserGrantDao.findByGrantHandleSha256(SmartSecretHasher.sha256Hex(primaryDirectHandle))
                    : Optional.empty();
            if (primaryGrantOpt.isEmpty() || primaryGrantOpt.get().getId() == null) {
                return new DirectGrantResolution(null, true);
            }
            return new DirectGrantResolution(primaryGrantOpt.get().getId(), false);
        }
        if (OneIdDirectLoginService.FLOW_MODE_DIRECT.equals(verified.grant().getFlowMode())) {
            if (verified.grant().getId() == null) {
                return new DirectGrantResolution(null, true);
            }
            return new DirectGrantResolution(verified.grant().getId(), false);
        }
        return new DirectGrantResolution(null, false);
    }

    /**
     * Checks whether the OntarioMD Contextual Launch feature is currently enabled (zero SQL outside ON).
     *
     * @return boolean {@code true} only in Ontario when both {@code enabled} and {@code contextualLaunchEnabled} are true
     */
    @Transactional(readOnly = true)
    public boolean isEnabled() {
        if (!availability.isOntarioBillingRegion()) {
            return false;
        }
        return configDao.findSingleton()
                .map(c -> c.isEnabled() && c.isContextualLaunchEnabled())
                .orElse(false);
    }

    /**
     * Reads any non-PHI pending resume target previously stored in the session before ONE ID step-up.
     *
     * @param request HttpServletRequest resumed request on {@code /econsult/resume}
     * @return Optional&lt;ContextualLaunchRequest&gt; pending launch request without PHI
     */
    public Optional<ContextualLaunchRequest> readPendingResumeRequest(HttpServletRequest request, String correlationId) {
        if (request == null) {
            return Optional.empty();
        }
        HttpSession session = request.getSession(false);
        if (session == null) {
            return Optional.empty();
        }
        Object demObj = session.getAttribute(SESSION_RESUME_DEMOGRAPHIC_NO);
        if (!(demObj instanceof Integer demographicNo) || demographicNo <= 0) {
            return Optional.empty();
        }
        Object targetObj = session.getAttribute(SESSION_RESUME_TARGET);
        ContextualLaunchTarget target = targetObj instanceof String raw
                ? ContextualLaunchTarget.parseOrDefault(raw)
                : ContextualLaunchTarget.OTNHUB_ECONSULT;
        String encounterId = session.getAttribute(SESSION_RESUME_ENCOUNTER_ID) instanceof String s && !s.isBlank()
                ? s : null;
        String serviceRequestId = session.getAttribute(SESSION_RESUME_SERVICE_REQUEST_ID) instanceof String s && !s.isBlank()
                ? s : null;
        String targetUrlOverride = session.getAttribute(SESSION_RESUME_TARGET_URL) instanceof String s && !s.isBlank()
                ? s : null;
        return Optional.of(new ContextualLaunchRequest(
                target, demographicNo, encounterId, serviceRequestId, targetUrlOverride, correlationId));
    }

    /**
     * Resolves the canonical Ontario practitioner identifier system URI for a CARLOS {@link Provider}.
     *
     * @param provider Provider CARLOS practitioner entity
     * @return Optional&lt;String&gt; CPSO, CNO, or MINC naming system URI when recognized
     */
    public static Optional<String> resolvePractitionerIdentifierSystem(Provider provider) {
        if (provider == null || provider.getPractitionerNo() == null || provider.getPractitionerNo().isBlank()) {
            return Optional.empty();
        }
        String type = provider.getPractitionerNoType();
        if (type == null || type.isBlank()) {
            return Optional.empty();
        }
        return switch (type.trim().toUpperCase(Locale.ROOT)) {
            case "CPSO", "MD", "PHYSICIAN" -> Optional.of(CPSO_SYSTEM);
            case "CNO", "RN", "NP", "RPN" -> Optional.of(CNO_SYSTEM);
            case "MINC" -> Optional.of(MINC_SYSTEM);
            default -> Optional.empty();
        };
    }

    /**
     * Builds a CMS-compliant {@link CmsPatientContext} from a CARLOS {@link Demographic} using the
     * 10-digit Ontario HIN (OID {@value #ONTARIO_HIN_OID}) and a hashed non-sequential resource id.
     * A number whose card type is not Ontario counts as missing.
     *
     * @param demographic Demographic CARLOS patient record
     * @return CmsPatientContext validated patient context
     */
    public static CmsPatientContext buildCmsPatientContext(Demographic demographic) {
        Objects.requireNonNull(demographic, "demographic");
        String resourceId = CmsResourceIds.of("patient", String.valueOf(demographic.getDemographicNo()));
        List<String> givenNames = demographic.getFirstName() != null && !demographic.getFirstName().isBlank()
                ? List.of(demographic.getFirstName().trim())
                : List.of();
        String gender = mapFhirGender(demographic.getSex());
        LocalDate birthDate = extractBirthDate(demographic);
        return new CmsPatientContext(
                resourceId,
                OntarioHealthCards.numberOf(demographic),
                givenNames,
                demographic.getLastName(),
                gender,
                birthDate);
    }

    /**
     * What the context service knows before the launch.
     *
     * @param hubTopic String the topic that holds this patient, or {@code null} to launch without one
     * @param refusal  ContextualLaunchResult why the launch must stop, or {@code null} when it may go on
     */
    private record CmsContextOutcome(String hubTopic, ContextualLaunchResult refusal) {

        private static final CmsContextOutcome WITHOUT_TOPIC = new CmsContextOutcome(null, null);

        private static CmsContextOutcome refused(ContextualLaunchResult refusal) {
            return new CmsContextOutcome(null, refusal);
        }

        /** Connecting to ONE ID again can help against a missing answer, but not against a missing setting. */
        private static CmsContextOutcome notConfirmed(CmsEventResult event) {
            return refused(event.outcome() == CmsEventResult.Outcome.NOT_SET_UP
                    ? ContextualLaunchResult.contextServiceNotSetUp(ContextualLaunchResult.GATEWAY_SETTINGS)
                    : ContextualLaunchResult.unavailable(ContextualLaunchResult.PATIENT_CONTEXT_NOT_CONFIRMED));
        }
    }

    /**
     * Sends the user and the patient to the context service. Once a topic exists the launched
     * application shows the patient it holds, which may be the one of an earlier launch, so the
     * topic is handed over only when the service has confirmed this patient on it. When the service
     * does not confirm the user or the patient, or cannot be called, the launch stops and the user is
     * told why (CM08.02). It goes on without a topic only when the connection names no context service.
     */
    private CmsContextOutcome synchronizeCmsContext(
            HttpServletRequest httpRequest,
            LoggedInInfo loggedInInfo,
            int demographicNo,
            OneIdGrantEnforcementService.VerifiedGatewayGrant verified,
            OneIdLaunchContext oneIdContext,
            String correlationId) {
        if (httpRequest == null || cmsEndpointResolver == null
                || contextManagementService == null || cmsUserContextLoader == null) {
            return CmsContextOutcome.WITHOUT_TOPIC;
        }
        CmsEndpoint endpoint = cmsEndpointResolver.resolve(DEFAULT_CMS_TOOLBAR_KEY, oneIdContext.parameters());
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        if (!endpoint.isUsable()) {
            if (endpoint.problem() == CmsEndpoint.Problem.ADDRESS_MISSING) {
                return CmsContextOutcome.WITHOUT_TOPIC;
            }
            recordAudit(providerNo, demographicNo, "CMS_ENDPOINT", "FAILED",
                    correlationId, endpoint.problem().name());
            return CmsContextOutcome.refused(
                    ContextualLaunchResult.contextServiceNotSetUp(endpoint.problem().name()));
        }
        // The gateway checks one right for every call: the one this user is launching under.
        String clinicalObject = securityInfoManager.hasPrivilege(loggedInInfo, SmartPrivileges.EREFERRAL, "r", null)
                ? SmartPrivileges.EREFERRAL : "_con";
        Instant now = clock.instant();
        CmsCallScope scope = new CmsCallScope(
                httpRequest,
                oneIdContext,
                verified.profile().getGatewayClientId(),
                CMS_WHOLE_CALL,
                providerNo,
                clinicalObject,
                "r",
                endpoint,
                now.plus(CMS_REQUEST_BUDGET),
                0);
        Locale locale = LocaleUtils.resolveBundleLocale(httpRequest);
        CmsUserContext userCtx = cmsUserContextLoader.load(providerNo, oneIdContext, locale);
        CmsEventResult userResult = contextManagementService.establishUserContext(scope, userCtx);
        if (!userResult.isAcknowledged() || userResult.hubTopic() == null) {
            recordAudit(providerNo, demographicNo, "CMS_ESTABLISH_USER", "FAILED",
                    correlationId, userResult.outcome().name());
            return userResult.outcome() == CmsEventResult.Outcome.MISSING_DATA
                    ? CmsContextOutcome.refused(ContextualLaunchResult.userContextIncomplete(userResult.missingItems()))
                    : CmsContextOutcome.notConfirmed(userResult);
        }
        String hubTopic = userResult.hubTopic();
        Demographic demographic = demographicDao.getDemographicById(demographicNo);
        if (demographic == null) {
            recordAudit(providerNo, demographicNo, "CONTEXTUAL_LAUNCH", "FAILED",
                    correlationId, "INVALID_PATIENT_CONTEXT");
            return new CmsContextOutcome(null, ContextualLaunchResult.unavailable("INVALID_PATIENT_CONTEXT"));
        }
        CmsPatientContext patientCtx = buildCmsPatientContext(demographic);
        if (!patientCtx.missingItems().isEmpty()) {
            // This patient cannot take the place of the one of an earlier launch, who must not stay open.
            contextManagementService.closeOpenPatient(scope, hubTopic, CmsAttempts.STANDARD);
            recordAudit(providerNo, demographicNo, "CONTEXTUAL_LAUNCH", "FAILED",
                    correlationId, ContextualLaunchResult.PATIENT_CONTEXT_INCOMPLETE);
            return new CmsContextOutcome(null, ContextualLaunchResult.patientContextIncomplete(
                    patientCtx.missingItems().stream().map(Enum::name).toList()));
        }
        CmsEventResult openResult = contextManagementService.switchPatient(scope, hubTopic, patientCtx, demographicNo);
        if (!openResult.isAcknowledged()) {
            recordAudit(providerNo, demographicNo, "CMS_PATIENT_OPEN", "FAILED",
                    correlationId, openResult.outcome().name());
            return CmsContextOutcome.notConfirmed(openResult);
        }
        // Touch provider lookup only for non-PHI verification if needed by CMS user context.
        Provider provider = providerDao.getProvider(providerNo);
        resolvePractitionerIdentifierSystem(provider);
        return new CmsContextOutcome(hubTopic, null);
    }

    private String resolveRawTargetUrl(SmartPlatformConfig config, ContextualLaunchRequest req) {
        if (req.targetUrlOverride() != null && !req.targetUrlOverride().isBlank()) {
            return req.targetUrlOverride().trim();
        }
        // Both OTNHUB_ECONSULT and SMART_EREFERRAL are browser launches; never target the
        // server-to-server PCCG messaging endpoint (pccgEndpointUrl) for browser launches.
        if (config.getOtnhubLaunchUrl() != null && !config.getOtnhubLaunchUrl().isBlank()) {
            return config.getOtnhubLaunchUrl().trim();
        }
        if (req.target() == ContextualLaunchTarget.SMART_EREFERRAL) {
            Set<String> allowed = parseAllowedPartnerOrigins(config.getAllowedPartnerOrigins());
            if (!allowed.isEmpty()) {
                return allowed.iterator().next();
            }
        }
        return null;
    }

    private Set<String> parseAllowedPartnerOrigins(String raw) {
        if (raw == null || raw.isBlank()) {
            return Collections.emptySet();
        }
        Set<String> origins = new LinkedHashSet<>();
        for (String token : raw.split("[,\\s]+")) {
            if (token == null || token.isBlank()) {
                continue;
            }
            try {
                origins.add(originValidator.canonicalOrigin(originValidator.validateHttpsUri(token, "allowed_origin")));
            } catch (SmartProtocolException ignored) {
                // Ignore invalid configured entries fail-closed.
            }
        }
        return Collections.unmodifiableSet(origins);
    }

    private static String buildLaunchUrl(
            String baseTargetUrl,
            String fhirIssuer,
            String launchToken,
            String uaoUpi,
            String cmsHubTopic) {
        StringBuilder sb = new StringBuilder(baseTargetUrl);
        sb.append(baseTargetUrl.contains("?") ? '&' : '?');
        sb.append("iss=").append(encode(fhirIssuer));
        sb.append("&launch=").append(encode(launchToken));
        if (uaoUpi != null && !uaoUpi.isBlank()) {
            sb.append("&uao=").append(encode(uaoUpi));
        }
        if (cmsHubTopic != null && !cmsHubTopic.isBlank()) {
            sb.append("&cms_topic=").append(encode(cmsHubTopic));
        }
        return sb.toString();
    }

    private static String resolveFhirIssuer(SmartPlatformConfig config, HttpServletRequest request) {
        if (config.getFhirBaseUrl() != null && !config.getFhirBaseUrl().isBlank()) {
            String trimmed = config.getFhirBaseUrl().trim();
            return trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
        }
        if (request == null) {
            return "https://localhost/carlos/fhir/r4";
        }
        return io.github.carlos_emr.carlos.integration.smart.web.FhirSmartProtocolFilter
                .deriveValidatedRequestFhirBaseUrl(request);
    }

    private static void stageNonPhiResumeNote(
            HttpServletRequest request, ContextualLaunchRequest launchRequest) {
        if (request == null || launchRequest == null) {
            return;
        }
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.setAttribute(SESSION_RESUME_DEMOGRAPHIC_NO, Integer.valueOf(launchRequest.demographicNo()));
            session.setAttribute(SESSION_RESUME_TARGET, launchRequest.target().getCode());
            if (launchRequest.encounterId() != null && !launchRequest.encounterId().isBlank()) {
                session.setAttribute(SESSION_RESUME_ENCOUNTER_ID, launchRequest.encounterId());
            } else {
                session.removeAttribute(SESSION_RESUME_ENCOUNTER_ID);
            }
            if (launchRequest.serviceRequestId() != null && !launchRequest.serviceRequestId().isBlank()) {
                session.setAttribute(SESSION_RESUME_SERVICE_REQUEST_ID, launchRequest.serviceRequestId());
            } else {
                session.removeAttribute(SESSION_RESUME_SERVICE_REQUEST_ID);
            }
            if (launchRequest.targetUrlOverride() != null && !launchRequest.targetUrlOverride().isBlank()) {
                session.setAttribute(SESSION_RESUME_TARGET_URL, launchRequest.targetUrlOverride());
            } else {
                session.removeAttribute(SESSION_RESUME_TARGET_URL);
            }
        }
    }

    private static void clearResumeNote(HttpServletRequest request) {
        if (request == null) {
            return;
        }
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.removeAttribute(SESSION_RESUME_DEMOGRAPHIC_NO);
            session.removeAttribute(SESSION_RESUME_TARGET);
            session.removeAttribute(SESSION_RESUME_ENCOUNTER_ID);
            session.removeAttribute(SESSION_RESUME_SERVICE_REQUEST_ID);
            session.removeAttribute(SESSION_RESUME_TARGET_URL);
        }
    }

    private static String mapFhirGender(String sex) {
        if (sex == null || sex.isBlank()) {
            return "unknown";
        }
        return switch (sex.trim().toUpperCase(Locale.ROOT)) {
            case "M", "MALE" -> "male";
            case "F", "FEMALE" -> "female";
            case "O", "OTHER", "X" -> "other";
            default -> "unknown";
        };
    }

    private static LocalDate extractBirthDate(Demographic demographic) {
        Calendar cal = demographic.getBirthDay();
        if (cal != null) {
            return LocalDate.of(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH));
        }
        try {
            if (demographic.getYearOfBirth() != null && demographic.getMonthOfBirth() != null
                    && demographic.getDateOfBirth() != null) {
                return LocalDate.of(
                        Integer.parseInt(demographic.getYearOfBirth().trim()),
                        Integer.parseInt(demographic.getMonthOfBirth().trim()),
                        Integer.parseInt(demographic.getDateOfBirth().trim()));
            }
        } catch (RuntimeException ignored) {
            return null;
        }
        return null;
    }

    private static String encode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private void recordAudit(
            String providerNo,
            Integer demographicNo,
            String operation,
            String outcome,
            String correlationId,
            String errorCategory) {
        if (auditService != null) {
            auditService.record(providerNo, demographicNo, operation, "CLINICIAN", null,
                    outcome, correlationId, errorCategory);
        }
    }
}
