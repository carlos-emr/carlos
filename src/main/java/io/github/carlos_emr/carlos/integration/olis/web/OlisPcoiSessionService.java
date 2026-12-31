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

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsCallScope;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsPatientContext;
import io.github.carlos_emr.carlos.integration.cms.support.CmsResourceIds;
import io.github.carlos_emr.carlos.integration.cms.support.OntarioHealthCards;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentCodes;
import io.github.carlos_emr.carlos.integration.dhdr.dto.PcoiViewletLaunch;
import io.github.carlos_emr.carlos.integration.olis.config.OlisPrivileges;
import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;
import io.github.carlos_emr.carlos.integration.olis.consent.OlisConsentOverrideCoordinator;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConsentOverrideLog;
import io.github.carlos_emr.carlos.integration.olis.model.OlisTransactionLog;
import io.github.carlos_emr.carlos.integration.olis.service.OlisAuditLogService;
import io.github.carlos_emr.carlos.integration.olis.web.OlisRequestResolver.ClinicalRequest;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiConsentCodes;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import jakarta.servlet.http.HttpServletRequest;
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
import java.util.stream.Collectors;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Leads a clinician through the consent viewlet of the province (PCOI), which overrides a block of OLIS over FHIR. The
 * decision is recorded first. Then the context management service of the province learns which clinician looks at which
 * patient, and the page may show the viewlet. When the step ends, the patient is closed there and the outcome is
 * recorded.
 *
 * @since 2026-12-20
 */
@Service
@Lazy
public class OlisPcoiSessionService {

    private final DemographicDao patients;
    private final OlisAuditLogService auditLog;
    private final Clock clock;
    private final OlisCmsAccessResolver cms;
    // Needs the key of the ONE ID store, so it is created with the first request that uses it.
    private final ObjectProvider<OlisConsentOverrideCoordinator> consents;

    public OlisPcoiSessionService(DemographicDao patients, OlisAuditLogService auditLog,
            @Qualifier("olisClock") Clock clock, OlisCmsAccessResolver cms,
            ObjectProvider<OlisConsentOverrideCoordinator> consents) {
        this.patients = patients;
        this.auditLog = auditLog;
        this.clock = clock;
        this.cms = cms;
        this.consents = consents;
    }

    /**
     * Records the decision and opens the patient in the context management service. Whatever is missing for that is
     * added to the decision, and nothing opens.
     *
     * @return the address of the viewlet, for the script of the search page
     * @throws OlisRefusedException if the viewlet cannot be shown
     */
    Map<String, Object> open(ClinicalRequest asked, OlisConsentContextForm form, HttpServletRequest request,
            Locale locale) {
        int demographicNo = asked.requiredPatient();
        PcoiConsentCodes.BlockType blockType = PcoiConsentCodes.BlockType.fromCode(form.blockType())
                .orElse(PcoiConsentCodes.BlockType.TEST_REQUEST_320);
        PcoiConsentCodes.ConsentBasis basis = PcoiConsentCodes.ConsentBasis.fromCode(form.consentBasis())
                .orElse(PcoiConsentCodes.ConsentBasis.PATIENT_EXPRESS);
        String providerNo = asked.providerNo();
        OlisConsentOverrideCoordinator consent = consents.getObject();
        OlisConsentOverrideLog decision = recordDecision(consent, form, providerNo, demographicNo, blockType, basis);
        OlisCmsAccessResolver.Access access =
                cms.resolve(request, providerNo, step -> consent.recordProgress(decision, step));
        OlisConfig config = asked.config();
        Duration wholeCall = Duration.ofSeconds(
                Math.max(1L, (long) config.getConnectTimeoutSeconds() + config.getReadTimeoutSeconds()));
        Instant now = clock.instant();
        CmsCallScope scope = new CmsCallScope(request, access.launchContext(), access.gatewayClientId(), wholeCall,
                providerNo, OlisPrivileges.LAB, "r", access.endpoint(), now.plus(wholeCall.multipliedBy(4L)), 0);

        Demographic patient = patients.getDemographicById(demographicNo);
        CmsPatientContext patientContext = buildPatientContext(patient, demographicNo, providerNo);
        if (patientContext == null || !patientContext.missingItems().isEmpty()) {
            consent.recordProgress(decision, "PATIENT_CONTEXT_INCOMPLETE");
            consent.closeEarlierPatient(scope, access.userContext());
            throw new OlisRefusedException(HttpStatus.BAD_REQUEST, "PATIENT_CONTEXT_INCOMPLETE",
                    patientContext == null ? LocaleUtils.getMessage(locale, "olis.search.noChart")
                            : missingItemsMessage(locale, patientContext));
        }

        OlisConsentOverrideCoordinator.PcoiSessionLaunchResult launch = consent.initiateFhirPcoiOverride(
                scope, access.userContext(), patientContext, decision, config, access.launchContext().parameters());
        PcoiViewletLaunch viewlet = launch.viewletLaunch();
        if (!launch.ready() || viewlet == null || !viewlet.isUsable()) {
            throw new OlisRefusedException(HttpStatus.BAD_GATEWAY,
                    viewlet != null && viewlet.problem() != null
                            ? viewlet.problem().name() : "CMS_OR_VIEWLET_UNAVAILABLE",
                    "Unable to initialize the Ontario Health PCOI consent viewlet.");
        }
        OlisSearchSessionStore.storePcoiSession(request.getSession(false),
                new OlisSearchSessionStore.StoredPcoiSession(providerNo, demographicNo, launch.hubTopic(),
                        launch.hubTopicHash(), patientContext, access.endpoint(), access.launchContext(),
                        access.gatewayClientId(), wholeCall,
                        blockType, basis, StringUtils.trimToEmpty(form.reason()),
                        OlisConsentDecisionService.positive(form.transactionLogId()),
                        now.plus(OlisSearchSessionStore.PCOI_TTL)));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", true);
        body.put("consentTarget", PcoiConsentCodes.OLIS_CONSENT_TARGET);
        body.put("hubTopicHash", launch.hubTopicHash());
        body.put("viewletUrl", viewlet.launchUrl());
        body.put("viewletOrigin", viewlet.origin());
        body.put("frameOrigins", launch.frameOrigins());
        body.put("overrideId", decision.getId());
        return body;
    }

    private static OlisConsentOverrideLog recordDecision(OlisConsentOverrideCoordinator consent,
            OlisConsentContextForm form, String providerNo, int demographicNo, PcoiConsentCodes.BlockType blockType,
            PcoiConsentCodes.ConsentBasis basis) {
        try {
            return consent.recordPcoiDecision(providerNo, demographicNo, blockType, basis, form.reason(),
                    OlisConsentDecisionService.positive(form.transactionLogId()));
        } catch (OlisValidationException invalid) {
            throw new OlisRefusedException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", invalid.getMessage());
        }
    }

    /**
     * Ends the step: closes the patient in the context management service and records what the viewlet has said.
     * Without a patient in the request it ends whichever step this session has open.
     *
     * @return whether to search again, for the script of the search page
     * @throws OlisRefusedException if this session has no such step open
     */
    Map<String, Object> end(ClinicalRequest asked, OlisViewletOutcomeForm form, HttpServletRequest request) {
        String providerNo = asked.providerNo();
        Instant now = clock.instant();
        var open = OlisSearchSessionStore.consumePcoiSession(
                request.getSession(false), providerNo, asked.demographicNo(), now)
                .orElseThrow(() -> new OlisRefusedException(HttpStatus.BAD_REQUEST, "NO_ACTIVE_PCOI_SESSION",
                        "No active PCOI consent viewlet session was found for this patient.")
                        .with("overrideGranted", false));
        CmsCallScope scope = null;
        if (open.cmsEndpoint() != null && open.cmsEndpoint().isUsable() && open.launchContext() != null) {
            scope = new CmsCallScope(request, open.launchContext(), open.gatewayClientId(), open.wholeCall(),
                    providerNo, OlisPrivileges.LAB, "r", open.cmsEndpoint(),
                    now.plus(open.wholeCall().multipliedBy(2L)), 0);
        }
        OlisConsentOverrideCoordinator consent = consents.getObject();
        int dropped = form.dropped() == null ? 0 : Math.max(0, form.dropped());
        DhdrConsentCodes.FinalOutcome outcome = consent.completeFhirPcoiSession(scope, open.hubTopic(),
                open.patientContext(), open.demographicNo(), parseEnding(form.ending()), form.success(), form.error(),
                form.utility(), dropped);
        boolean overrideGranted = outcome == DhdrConsentCodes.FinalOutcome.OVERRIDE_REPORTED;
        consent.recordPcoiViewletOutcome(providerNo, open.demographicNo(), open.blockType(), open.consentBasis(),
                open.reasonText(), outcome, open.hubTopicHash(), open.transactionLogId());
        recordInLog(asked, open.demographicNo(), "PCOI_VIEWLET_OUTCOME", overrideGranted, overrideGranted,
                outcome.name());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", true);
        body.put("finalOutcome", outcome.name());
        body.put("retrySearch", outcome.isViewletResult());
        body.put("overrideGranted", overrideGranted);
        return body;
    }

    /** Records whether the viewlet has appeared on the page. */
    void recordAttempt(ClinicalRequest asked, DhdrConsentCodes.AttemptStatus status) {
        recordInLog(asked, asked.demographicNo(), "PCOI_VIEWLET_ATTEMPT",
                status == DhdrConsentCodes.AttemptStatus.LOADED, false, status.name());
    }

    private void recordInLog(ClinicalRequest asked, Integer demographicNo, String what, boolean succeeded,
            boolean overrideGranted, String detail) {
        auditLog.recordTransaction(asked.providerNo(), demographicNo, OlisTransactionLog.Transport.FHIR_R4, what,
                succeeded ? OlisTransactionLog.Outcome.SUCCESS : OlisTransactionLog.Outcome.CLIENT_ERROR,
                null, null, null, null, null, null, overrideGranted, 0, 0L, detail, detail);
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

    private static String missingItemsMessage(Locale locale, CmsPatientContext patientContext) {
        return LocaleUtils.getMessage(locale, "olis.search.consent.patientIncomplete") + " "
                + patientContext.missingItems().stream()
                        .map(item -> LocaleUtils.getMessage(locale, "smart.launch.patient.item." + item.name()))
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
        } catch (DateTimeParseException _) {
            return null;
        }
    }

    private static DhdrConsentCodes.Ending parseEnding(String raw) {
        if (raw == null || raw.isBlank()) {
            return DhdrConsentCodes.Ending.MESSAGE;
        }
        try {
            return DhdrConsentCodes.Ending.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException _) {
            return DhdrConsentCodes.Ending.MESSAGE;
        }
    }
}
