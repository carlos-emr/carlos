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
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;
import io.github.carlos_emr.carlos.integration.olis.consent.OlisConsentOverrideCoordinator;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryProfile;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryRequest;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConsentOverrideLog;
import io.github.carlos_emr.carlos.integration.olis.model.OlisTransactionLog;
import io.github.carlos_emr.carlos.integration.olis.service.OlisQueryGateway;
import io.github.carlos_emr.carlos.integration.olis.web.OlisRequestResolver.ClinicalRequest;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiConsentCodes;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Records that a clinician does not override a block of OLIS. When OLIS may still hold an override of this clinician
 * for the patient, a refusal also tells OLIS that it has ended.
 *
 * @since 2026-12-20
 */
@Service
@Lazy
public class OlisConsentDecisionService {

    private static final Logger LOGGER = MiscUtils.getLogger();

    private final OlisFeatureAvailability availability;
    private final DemographicDao patients;
    // Both need the key of the ONE ID store, so each is created with the first request that uses it.
    private final ObjectProvider<OlisConsentOverrideCoordinator> consents;
    private final ObjectProvider<OlisQueryGateway> gateway;

    public OlisConsentDecisionService(OlisFeatureAvailability availability, DemographicDao patients,
            ObjectProvider<OlisConsentOverrideCoordinator> consents, ObjectProvider<OlisQueryGateway> gateway) {
        this.availability = availability;
        this.patients = patients;
        this.consents = consents;
        this.gateway = gateway;
    }

    /**
     * Records the decision.
     *
     * @return what was recorded, for the script of the search page
     * @throws OlisRefusedException if this is not a decision that can be recorded here
     */
    Map<String, Object> record(ClinicalRequest asked, OlisConsentDecisionForm form, Locale locale) {
        int demographicNo = asked.requiredPatient();
        PcoiConsentCodes.Decision decision = PcoiConsentCodes.Decision.fromCode(form.decision())
                .orElseThrow(() -> new OlisRefusedException(HttpStatus.BAD_REQUEST, "INVALID_DECISION",
                        "Only REFUSE or CANCEL decisions may be recorded via consentDecision."));
        if (decision == PcoiConsentCodes.Decision.CONTINUE) {
            throw new OlisRefusedException(HttpStatus.BAD_REQUEST, "OVERRIDE_DECISION_NOT_ALLOWED",
                    "Consent overrides must be completed through the PCOI viewlet session.");
        }
        PcoiConsentCodes.ConsentBasis basis = PcoiConsentCodes.ConsentBasis.fromCode(form.consentBasis())
                .orElse(PcoiConsentCodes.ConsentBasis.PATIENT_EXPRESS);
        boolean overHl7 = "HL7_SOAP".equals(StringUtils.trimToEmpty(form.transport()).toUpperCase(Locale.ROOT));
        PcoiConsentCodes.BlockType blockType = blockTypeOf(form, overHl7);
        OlisConsentOverrideCoordinator consent = consents.getObject();
        boolean heldByOlis = decision == PcoiConsentCodes.Decision.REFUSE
                && consent.mayOlisHoldHl7Override(asked.providerNo(), demographicNo);
        OlisConsentOverrideLog saved;
        try {
            saved = consent.recordConsentDecision(asked.providerNo(), demographicNo,
                    overHl7 ? OlisTransactionLog.Transport.HL7_SOAP : OlisTransactionLog.Transport.FHIR_R4,
                    blockType, decision, basis, form.reason(), positive(form.transactionLogId()));
        } catch (OlisValidationException invalid) {
            throw new OlisRefusedException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", invalid.getMessage());
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", true);
        body.put("overrideId", saved != null ? saved.getId() : null);
        body.put("decision", decision.name());
        body.put("consentBasis", basis.name());
        body.put("blockType", blockType.name());
        if (heldByOlis) {
            boolean withdrawn = withdrawInOlis(asked, demographicNo, saved, locale);
            body.put("withdrawn", withdrawn);
            body.put("message", LocaleUtils.getMessage(locale,
                    withdrawn ? "olis.search.consent.withdrawn" : "olis.search.consent.notWithdrawn"));
        }
        return body;
    }

    private static PcoiConsentCodes.BlockType blockTypeOf(OlisConsentDecisionForm form, boolean overHl7) {
        if (StringUtils.isBlank(form.blockType())) {
            return overHl7 ? PcoiConsentCodes.BlockType.HL7_BLOCKED : PcoiConsentCodes.BlockType.TEST_REQUEST_320;
        }
        return PcoiConsentCodes.BlockType.fromCode(form.blockType())
                .orElseThrow(() -> new OlisRefusedException(HttpStatus.BAD_REQUEST, "INVALID_BLOCK_TYPE",
                        "Invalid consent block type."));
    }

    /** The number of an entry in the transaction log, or {@code null} where the page has none. */
    static Long positive(Long transactionLogId) {
        return transactionLogId != null && transactionLogId > 0 ? transactionLogId : null;
    }

    /** Tells OLIS that the override has ended, and adds to the refusal what OLIS said to that. */
    private boolean withdrawInOlis(ClinicalRequest asked, int demographicNo, OlisConsentOverrideLog refusal,
            Locale locale) {
        OlisHl7QueryRequest withdrawal = null;
        if (availability.isHl7TransportOffered() && asked.config().isHl7SoapEnabled()) {
            try {
                // OLIS takes a withdrawal only with a query, so this one asks for as little as possible.
                withdrawal = OlisPatientQuery.about(OlisHl7QueryProfile.Z01, null, demographicNo,
                                patients.getDemographicById(demographicNo), locale)
                        .startTimestamp(Instant.now().minus(Duration.ofHours(1)))
                        .maxQuantity(1)
                        .withdrawConsentOverride()
                        .build();
            } catch (OlisValidationException _) {
                LOGGER.warn("The patient record lacks what OLIS needs to end a consent override");
            }
        }
        if (withdrawal == null) {
            consents.getObject().recordHl7Result(refusal, OlisConsentOverrideLog.Hl7Result.HL7_NOT_SENT, null);
            return false;
        }
        return gateway.getObject().withdrawHl7Override(asked.user(), withdrawal, refusal);
    }
}
