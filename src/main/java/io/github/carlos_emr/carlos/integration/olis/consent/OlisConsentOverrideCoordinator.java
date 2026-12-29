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
package io.github.carlos_emr.carlos.integration.olis.consent;

import io.github.carlos_emr.carlos.integration.cms.dto.CmsAttempts;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsCallScope;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsEventResult;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsPatientContext;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsUserContext;
import io.github.carlos_emr.carlos.integration.cms.service.ContextManagementService;
import io.github.carlos_emr.carlos.integration.cms.support.CmsEvents;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentCodes;
import io.github.carlos_emr.carlos.integration.dhdr.dto.PcoiViewletLaunch;
import io.github.carlos_emr.carlos.integration.dhdr.dto.PcoiViewletMessage;
import io.github.carlos_emr.carlos.integration.dhdr.service.PcoiViewletLaunchResolver;
import io.github.carlos_emr.carlos.integration.dhdr.service.PcoiViewletMessageParser;
import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConsentOverrideLog;
import io.github.carlos_emr.carlos.integration.olis.model.OlisTransactionLog;
import io.github.carlos_emr.carlos.integration.olis.service.OlisAuditLogService;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchParameters;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiConsentCodes;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiFramePolicyResolver;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiViewletSettings;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Qualifier;

/**
 * Coordinates OLIS consent-block override workflows across both provincial transports:
 * <ul>
 *   <li><strong>FHIR R4 ({@code 320}/{@code 920}):</strong> integrates with
 *       {@link ContextManagementService} ({@code establishUserContext}, {@code ensureHubTopic},
 *       {@code patientOpen}, {@code consentTargetChange}, {@code patientClose}) and the shared
 *       PCOI seam ({@link PcoiFramePolicyResolver}, {@link PcoiViewletLaunchResolver},
 *       {@link PcoiViewletMessageParser}).</li>
 *   <li><strong>HL7 SOAP ({@code Z01}/{@code Z02}):</strong> validates and audits inline
 *       consent overrides in {@code olis_consent_override_log}.</li>
 * </ul>
 *
 * @since 2026-12-20
 */
public class OlisConsentOverrideCoordinator {

    private static final Logger LOGGER = MiscUtils.getLogger();

    /** Maximum freshness window for a server-recorded consent override to authorize query/import/PDF. */
    public static final Duration DEFAULT_OVERRIDE_FRESHNESS = Duration.ofMinutes(60);

    private static final int MAX_REASON_LENGTH = 500;

    private final ContextManagementService contextManagementService;
    private final PcoiFramePolicyResolver framePolicyResolver;
    private final PcoiViewletLaunchResolver viewletLaunchResolver;
    private final PcoiViewletMessageParser viewletMessageParser;
    private final OlisAuditLogService auditLogService;

    /**
     * Constructs the OLIS consent override coordinator.
     *
     * @param contextManagementService ContextManagementService CMS event client
     * @param framePolicyResolver      PcoiFramePolicyResolver shared CSP frame-src resolver
     * @param viewletLaunchResolver    PcoiViewletLaunchResolver shared PCOI launch URL builder
     * @param viewletMessageParser     PcoiViewletMessageParser shared PCOI postMessage classifier
     * @param auditLogService          OlisAuditLogService REQUIRES_NEW PHIPA audit persister
     */
    public OlisConsentOverrideCoordinator(
            ContextManagementService contextManagementService,
            @Qualifier("pcoiFramePolicyResolver") PcoiFramePolicyResolver framePolicyResolver,
            PcoiViewletLaunchResolver viewletLaunchResolver,
            PcoiViewletMessageParser viewletMessageParser,
            OlisAuditLogService auditLogService) {
        this.contextManagementService = Objects.requireNonNull(contextManagementService, "contextManagementService");
        this.framePolicyResolver = Objects.requireNonNull(framePolicyResolver, "framePolicyResolver");
        this.viewletLaunchResolver = Objects.requireNonNull(viewletLaunchResolver, "viewletLaunchResolver");
        this.viewletMessageParser = Objects.requireNonNull(viewletMessageParser, "viewletMessageParser");
        this.auditLogService = Objects.requireNonNull(auditLogService, "auditLogService");
    }

    /**
     * Result of initiating a FHIR R4 CMS + PCOI consent-override session.
     *
     * @param ready           boolean {@code true} if CMS context succeeded and a PCOI launch URL was built
     * @param hubTopic        String CMS hub topic (never logged verbatim)
     * @param hubTopicHash    String SHA-256 hex digest of {@code hubTopic} for audit storage
     * @param viewletLaunch   PcoiViewletLaunch resolved viewlet launch or refusal problem
     * @param frameOrigins    List&lt;String&gt; sorted CSP {@code frame-src} allowlist origins
     * @param cmsResult       CmsEventResult last CMS event outcome
     */
    public record PcoiSessionLaunchResult(
            boolean ready,
            String hubTopic,
            String hubTopicHash,
            PcoiViewletLaunch viewletLaunch,
            List<String> frameOrigins,
            CmsEventResult cmsResult) {
    }

    /**
     * Returns the sorted CSP {@code frame-src} origins allowed to host the PCOI consent viewlet.
     *
     * @return List&lt;String&gt; sorted canonical HTTPS origins
     */
    public List<String> allowedFrameOrigins() {
        return framePolicyResolver.frameOrigins();
    }

    /**
     * Records that the clinician decided to override a consent block, with who consented and why. It is
     * called before anything is asked of the context service, so that the decision is on record also when
     * the consent step cannot start (OLIS03.06). How the step went on is added with {@link #recordProgress}.
     *
     * @param providerNo       String acting clinician provider number
     * @param demographicNo    int chart demographic ID
     * @param blockType        PcoiConsentCodes.BlockType {@code TEST_REQUEST_320} or {@code PATIENT_920}
     * @param consentBasis     PcoiConsentCodes.ConsentBasis PHIPA basis
     * @param reasonText       String clinician justification (required, 1..500 chars)
     * @param transactionLogId Long optional blocked search transaction log ID
     * @return OlisConsentOverrideLog persisted audit row
     */
    public OlisConsentOverrideLog recordPcoiDecision(
            String providerNo,
            int demographicNo,
            PcoiConsentCodes.BlockType blockType,
            PcoiConsentCodes.ConsentBasis consentBasis,
            String reasonText,
            Long transactionLogId) {
        return persistOverrideAudit(
                providerNo,
                demographicNo,
                OlisTransactionLog.Transport.FHIR_R4,
                Objects.requireNonNull(blockType, "blockType"),
                PcoiConsentCodes.Decision.CONTINUE,
                Objects.requireNonNull(consentBasis, "consentBasis"),
                validateReason(PcoiConsentCodes.Decision.CONTINUE, reasonText),
                "VIEWLET_REQUESTED",
                null,
                transactionLogId);
    }

    /**
     * Adds to a recorded decision how far the consent step came.
     *
     * @param decision    OlisConsentOverrideLog row of {@link #recordPcoiDecision}
     * @param outcomeCode String fixed non-PHI outcome code
     */
    public void recordProgress(OlisConsentOverrideLog decision, String outcomeCode) {
        decision.setPcoiOutcomeCode(outcomeCode);
        auditLogService.updateConsentOverride(decision);
    }

    /**
     * Establishes CMS user context, opens the patient context, sets the OLIS consent target, and
     * builds the PCOI viewlet launch URL for a recorded FHIR R4 {@code 320}/{@code 920} consent override.
     * Another patient still open on the topic is closed first. When the viewlet cannot be opened
     * after all, this patient is closed again, because no viewlet window will report its ending.
     *
     * @param scope            CmsCallScope grant-bound CMS call scope
     * @param userContext      CmsUserContext clinician context
     * @param patientContext   CmsPatientContext patient context
     * @param decision         OlisConsentOverrideLog row of {@link #recordPcoiDecision}; receives the outcome
     * @param config           OlisConfig active OLIS config providing toolbar keys
     * @param launchParameters OneIdLaunchParameters ONE ID grant toolbar and authzid
     * @return PcoiSessionLaunchResult launch readiness and viewlet URL
     */
    public PcoiSessionLaunchResult initiateFhirPcoiOverride(
            CmsCallScope scope,
            CmsUserContext userContext,
            CmsPatientContext patientContext,
            OlisConsentOverrideLog decision,
            OlisConfig config,
            OneIdLaunchParameters launchParameters) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(userContext, "userContext");
        Objects.requireNonNull(patientContext, "patientContext");
        Objects.requireNonNull(decision, "decision");

        PcoiViewletSettings viewletSettings = PcoiViewletSettings.of(
                config != null ? config.getPcoiToolbarKey() : OlisConfig.DEFAULT_PCOI_TOOLBAR_KEY,
                config != null ? config.getFhirIssuerToolbarKey() : OlisConfig.DEFAULT_FHIR_ISSUER_TOOLBAR_KEY);

        CmsEventResult userResult = contextManagementService.establishUserContext(scope, userContext);
        String hubTopic = userResult.hubTopic();
        if (!userResult.isAcknowledged() || hubTopic == null) {
            return finishStep(decision, null, null, userResult);
        }
        decision.setCmsHubTopicHash(sha256Hex(hubTopic));
        PcoiSessionLaunchResult result = null;
        boolean[] patientOpened = new boolean[] {false};
        try {
            result = openViewletForPatient(
                    scope, hubTopic, patientContext, decision, viewletSettings, launchParameters, patientOpened);
            return result;
        } finally {
            if (patientOpened[0] && (result == null || !result.ready())) {
                try {
                    contextManagementService.patientClose(
                            scope, hubTopic, patientContext, decision.getDemographicNo(), CmsAttempts.once(0));
                } catch (RuntimeException cleanupFailed) {
                    LOGGER.warn("Failed to close CMS patient context after aborted PCOI override launch ({})",
                            cleanupFailed.getClass().getSimpleName());
                }
            }
        }
    }

    /**
     * Closes the patient still open in the context service when the consent step of another patient
     * cannot start, because Ontario Health must not go on showing a patient the clinician has left.
     *
     * @param scope       CmsCallScope grant-bound CMS call scope
     * @param userContext CmsUserContext clinician context
     */
    public void closeEarlierPatient(CmsCallScope scope, CmsUserContext userContext) {
        CmsEventResult userResult = contextManagementService.establishUserContext(scope, userContext);
        if (userResult.isAcknowledged() && userResult.hubTopic() != null) {
            contextManagementService.closeOpenPatient(scope, userResult.hubTopic(), CmsAttempts.STANDARD);
        }
    }

    private PcoiSessionLaunchResult openViewletForPatient(
            CmsCallScope scope,
            String hubTopic,
            CmsPatientContext patientContext,
            OlisConsentOverrideLog decision,
            PcoiViewletSettings viewletSettings,
            OneIdLaunchParameters launchParameters,
            boolean[] patientOpened) {
        CmsEventResult openResult = contextManagementService.switchPatient(
                scope, hubTopic, patientContext, decision.getDemographicNo());
        patientOpened[0] = mayHaveOpenedPatient(openResult);
        if (!openResult.isAcknowledged()) {
            return finishStep(decision, hubTopic, null, openResult);
        }
        CmsEventResult targetResult = contextManagementService.consentTargetChange(
                scope, hubTopic, PcoiConsentCodes.OLIS_CONSENT_TARGET, decision.getDemographicNo());
        if (!targetResult.isAcknowledged()) {
            return finishStep(decision, hubTopic, null, targetResult);
        }
        return finishStep(decision, hubTopic,
                viewletLaunchResolver.resolve(viewletSettings, launchParameters, hubTopic), targetResult);
    }

    /**
     * Returns {@code true} when {@link ContextManagementService#switchPatient} either acknowledged
     * opening this patient or sent a {@code Patient-open} whose outcome leaves it possible CMS
     * acted on it (for example an unanswered attempt, unlike a first-attempt refusal or an earlier
     * {@code Patient-close} failure that stopped before {@code Patient-open} was sent).
     */
    private static boolean mayHaveOpenedPatient(CmsEventResult openResult) {
        if (openResult == null) {
            return false;
        }
        if (openResult.isAcknowledged()) {
            return true;
        }
        if (!CmsEvents.PATIENT_OPEN.equals(openResult.event()) || !openResult.wasSent()) {
            return false;
        }
        return !(openResult.attempts() == 1
                && (openResult.outcome() == CmsEventResult.Outcome.REFUSED
                        || openResult.outcome() == CmsEventResult.Outcome.UNAUTHORIZED));
    }

    /** Adds to the record how the consent step ended, or that the viewlet can open, and tells the caller. */
    private PcoiSessionLaunchResult finishStep(
            OlisConsentOverrideLog decision, String hubTopic, PcoiViewletLaunch launch, CmsEventResult cmsResult) {
        boolean ready = launch != null && launch.isUsable();
        if (ready) {
            recordProgress(decision, "VIEWLET_LAUNCHED");
        } else {
            recordProgress(decision, launch != null ? launch.problem().name() : "CMS_" + cmsResult.outcome().name());
        }
        return new PcoiSessionLaunchResult(ready, hubTopic, decision.getCmsHubTopicHash(), launch,
                framePolicyResolver.frameOrigins(), cmsResult);
    }

    /**
     * Classifies a PCOI viewlet postMessage outcome via the shared {@link PcoiViewletMessageParser}
     * and closes the CMS patient context cleanly.
     *
     * @param scope          CmsCallScope grant-bound CMS call scope
     * @param hubTopic       String CMS hub topic to close
     * @param patientContext CmsPatientContext patient context matching the open event
     * @param demographicNo  int chart demographic ID
     * @param ending         DhdrConsentCodes.Ending how the viewlet session ended
     * @param successes      String[] success return codes posted by the viewlet
     * @param errors         String[] error return codes posted by the viewlet
     * @param utility        String[] utility return codes posted by the viewlet
     * @param droppedOnPage  int codes dropped client-side
     * @return DhdrConsentCodes.FinalOutcome classified viewlet outcome
     */
    public DhdrConsentCodes.FinalOutcome completeFhirPcoiSession(
            CmsCallScope scope,
            String hubTopic,
            CmsPatientContext patientContext,
            int demographicNo,
            DhdrConsentCodes.Ending ending,
            String[] successes,
            String[] errors,
            String[] utility,
            int droppedOnPage) {
        PcoiViewletMessage parsed = viewletMessageParser.read(successes, errors, utility, droppedOnPage);
        DhdrConsentCodes.FinalOutcome outcome = viewletMessageParser.classify(ending, parsed);
        if (scope != null && hubTopic != null && !hubTopic.isBlank() && patientContext != null) {
            contextManagementService.patientClose(
                    scope, hubTopic, patientContext, demographicNo, CmsAttempts.BEFORE_SEARCH);
        }
        return outcome;
    }

    /**
     * Records a clinician's non-override decision ({@code REFUSE} or {@code CANCEL}) at a consent
     * prompt in {@code olis_consent_override_log}. A refusal also ends an earlier override of this
     * clinician for the patient.
     *
     * @param providerNo       String acting clinician provider number
     * @param demographicNo    int chart demographic ID
     * @param transport        OlisTransactionLog.Transport transport encountering the block
     * @param blockType        PcoiConsentCodes.BlockType block type
     * @param decision         PcoiConsentCodes.Decision {@code REFUSE} or {@code CANCEL}
     * @param consentBasis     PcoiConsentCodes.ConsentBasis PHIPA basis (defaults to {@code PATIENT_EXPRESS} if null)
     * @param reasonText       String optional note (max 500 chars)
     * @param transactionLogId Long optional originating transaction log ID
     * @return OlisConsentOverrideLog persisted audit row
     */
    public OlisConsentOverrideLog recordConsentDecision(
            String providerNo,
            int demographicNo,
            OlisTransactionLog.Transport transport,
            PcoiConsentCodes.BlockType blockType,
            PcoiConsentCodes.Decision decision,
            PcoiConsentCodes.ConsentBasis consentBasis,
            String reasonText,
            Long transactionLogId) {
        Objects.requireNonNull(transport, "transport");
        Objects.requireNonNull(blockType, "blockType");
        Objects.requireNonNull(decision, "decision");
        if (decision == PcoiConsentCodes.Decision.CONTINUE) {
            throw new OlisValidationException(
                    "CONTINUE decisions cannot be recorded directly; use HL7 inline override or PCOI viewlet completion");
        }
        String validatedReason = validateReason(decision, reasonText);
        PcoiConsentCodes.ConsentBasis basis = consentBasis != null
                ? consentBasis : PcoiConsentCodes.ConsentBasis.PATIENT_EXPRESS;
        return persistOverrideAudit(
                providerNo,
                demographicNo,
                transport,
                blockType,
                decision,
                basis,
                validatedReason,
                decision.name(),
                null,
                transactionLogId);
    }

    /**
     * Records an HL7 ({@code Z01}/{@code Z02}) inline consent override in
     * {@code olis_consent_override_log}. It is called before the query is sent, so that the override is on record
     * whatever happens to the query (OLIS03.06); {@link #recordHl7Result} adds what became of it.
     *
     * @param providerNo       String overriding clinician provider number
     * @param demographicNo    int chart demographic ID
     * @param consentBasis     PcoiConsentCodes.ConsentBasis PHIPA legal basis
     * @param reasonText       String validated clinician justification (1..500 chars)
     * @return OlisConsentOverrideLog persisted audit row
     */
    public OlisConsentOverrideLog recordHl7InlineOverride(
            String providerNo,
            int demographicNo,
            PcoiConsentCodes.ConsentBasis consentBasis,
            String reasonText) {
        Objects.requireNonNull(consentBasis, "consentBasis");
        String validatedReason = validateReason(PcoiConsentCodes.Decision.CONTINUE, reasonText);
        return persistOverrideAudit(
                providerNo,
                demographicNo,
                OlisTransactionLog.Transport.HL7_SOAP,
                PcoiConsentCodes.BlockType.HL7_BLOCKED,
                PcoiConsentCodes.Decision.CONTINUE,
                consentBasis,
                validatedReason,
                OlisConsentOverrideLog.Hl7Result.HL7_UNKNOWN.name(),
                null,
                null);
    }

    /**
     * Adds to a recorded HL7 override, or to the refusal that ends one, what became of it in OLIS.
     *
     * @param override         OlisConsentOverrideLog row of {@link #recordHl7InlineOverride} or
     *                         {@link #recordConsentDecision}
     * @param result           OlisConsentOverrideLog.Hl7Result what became of it
     * @param transactionLogId Long associated OLIS transaction log ID, or {@code null} when nothing was sent
     */
    public void recordHl7Result(
            OlisConsentOverrideLog override, OlisConsentOverrideLog.Hl7Result result, Long transactionLogId) {
        if (transactionLogId != null) {
            override.setTransactionLogId(transactionLogId);
        }
        recordProgress(override, result.name());
    }

    /**
     * Records the terminal outcome of a FHIR R4 PCOI consent viewlet session in
     * {@code olis_consent_override_log}. Only {@link DhdrConsentCodes.FinalOutcome#OVERRIDE_REPORTED}
     * persists {@code decision = CONTINUE} with {@code pcoiOutcomeCode = OVERRIDE_REPORTED};
     * all other outcomes persist {@code decision = CANCEL}.
     *
     * @param providerNo       String acting clinician provider number
     * @param demographicNo    int chart demographic ID
     * @param blockType        PcoiConsentCodes.BlockType block type encountered
     * @param consentBasis     PcoiConsentCodes.ConsentBasis PHIPA legal basis
     * @param reasonText       String clinician justification recorded when opening the viewlet
     * @param outcome          DhdrConsentCodes.FinalOutcome classified viewlet outcome
     * @param hubTopicHash     String SHA-256 hex digest of the closed CMS hub topic (nullable)
     * @param transactionLogId Long associated OLIS transaction log ID (nullable)
     * @return OlisConsentOverrideLog persisted audit row
     */
    public OlisConsentOverrideLog recordPcoiViewletOutcome(
            String providerNo,
            int demographicNo,
            PcoiConsentCodes.BlockType blockType,
            PcoiConsentCodes.ConsentBasis consentBasis,
            String reasonText,
            DhdrConsentCodes.FinalOutcome outcome,
            String hubTopicHash,
            Long transactionLogId) {
        Objects.requireNonNull(outcome, "outcome");
        PcoiConsentCodes.BlockType safeBlockType = blockType != null
                ? blockType : PcoiConsentCodes.BlockType.TEST_REQUEST_320;
        PcoiConsentCodes.ConsentBasis safeBasis = consentBasis != null
                ? consentBasis : PcoiConsentCodes.ConsentBasis.PATIENT_EXPRESS;
        boolean overrideGranted = outcome == DhdrConsentCodes.FinalOutcome.OVERRIDE_REPORTED;
        PcoiConsentCodes.Decision decision = overrideGranted
                ? PcoiConsentCodes.Decision.CONTINUE
                : PcoiConsentCodes.Decision.CANCEL;
        String safeReason = validateReason(decision, reasonText);
        return persistOverrideAudit(
                providerNo,
                demographicNo,
                OlisTransactionLog.Transport.FHIR_R4,
                safeBlockType,
                decision,
                safeBasis,
                safeReason,
                outcome.name(),
                hubTopicHash,
                transactionLogId);
    }

    /**
     * Verifies server-side that the acting clinician has a fresh, persisted {@code CONTINUE}
     * override entry in {@code olis_consent_override_log} for the given patient and transport
     * (requiring {@code pcoiOutcomeCode = OVERRIDE_REPORTED} for FHIR R4, and the acceptance of OLIS for HL7).
     *
     * @param providerNo    String acting clinician provider number
     * @param demographicNo Integer chart demographic ID
     * @param transport     OlisTransactionLog.Transport transport to verify, or {@code null} for either
     * @return boolean {@code true} only when a verified active server override exists
     */
    public boolean hasVerifiedActiveOverride(
            String providerNo,
            Integer demographicNo,
            OlisTransactionLog.Transport transport) {
        return auditLogService.hasActiveConsentOverride(
                providerNo, demographicNo, transport, DEFAULT_OVERRIDE_FRESHNESS);
    }

    /**
     * Tells whether a refusal of the clinician has to be told to OLIS, because OLIS may still hold an HL7 override
     * of this clinician for the patient.
     *
     * @param providerNo    String acting clinician provider number
     * @param demographicNo int chart demographic ID
     * @return boolean {@code true} when there is an override to withdraw
     */
    public boolean mayOlisHoldHl7Override(String providerNo, int demographicNo) {
        return auditLogService.mayOlisHoldHl7Override(providerNo, demographicNo);
    }

    /**
     * Computes the lowercase SHA-256 hex digest of a CMS hub topic so raw topic tokens are never
     * stored in {@code olis_consent_override_log}.
     *
     * @param hubTopic String raw CMS hub topic
     * @return String 64-character lowercase SHA-256 hex digest
     */
    public static String sha256Hex(String hubTopic) {
        Objects.requireNonNull(hubTopic, "hubTopic");
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(hubTopic.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private OlisConsentOverrideLog persistOverrideAudit(
            String providerNo,
            int demographicNo,
            OlisTransactionLog.Transport transport,
            PcoiConsentCodes.BlockType blockType,
            PcoiConsentCodes.Decision decision,
            PcoiConsentCodes.ConsentBasis consentBasis,
            String reasonText,
            String outcomeCode,
            String hubTopicHash,
            Long transactionLogId) {
        if (demographicNo <= 0) {
            throw new OlisValidationException("demographicNo must be positive for consent override audit");
        }
        String actor = (providerNo == null || providerNo.isBlank()) ? "SYSTEM" : providerNo.trim();
        OlisConsentOverrideLog row = new OlisConsentOverrideLog();
        row.setProviderNo(actor);
        row.setDemographicNo(demographicNo);
        row.setTransport(transport.name());
        row.setBlockType(blockType.name());
        row.setDecision(decision.name());
        row.setConsentBasis(consentBasis.name());
        row.setReasonText(reasonText);
        row.setPcoiOutcomeCode(outcomeCode);
        row.setCmsHubTopicHash(hubTopicHash);
        row.setTransactionLogId(transactionLogId);
        row.setLastUpdateUser(actor);
        return auditLogService.recordConsentOverride(row);
    }

    private static String validateReason(PcoiConsentCodes.Decision decision, String rawReason) {
        String cleaned = stripControls(rawReason);
        if (decision == PcoiConsentCodes.Decision.CONTINUE && cleaned.isEmpty()) {
            throw new OlisValidationException(
                    "Clinician justification reason is required when overriding a consent block");
        }
        if (cleaned.length() > MAX_REASON_LENGTH) {
            throw new OlisValidationException(
                    "Consent override justification must not exceed " + MAX_REASON_LENGTH + " characters");
        }
        return cleaned.isEmpty() ? null : cleaned;
    }

    private static String stripControls(String raw) {
        if (raw == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            if (ch >= 0x20 && ch != 0x7F) {
                sb.append(ch);
            }
        }
        return sb.toString().trim();
    }
}
