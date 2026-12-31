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
package io.github.carlos_emr.carlos.integration.ereferral.pdf;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralQuestionnaireResponseDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCommunication;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.sdc.SdcQuestionnaireService;
import io.github.carlos_emr.carlos.integration.ereferral.sdc.SdcQuestionnaireService.ExtractedAnswer;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralClinicalDetailLoader;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralClinicalDetailLoader.ClinicalDetails;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

/**
 * Gathers what the PDF of one referral says: the patient, the clinical details, the answers of its forms and its
 * messages. {@link EReferralPdfComposer} sets the pages.
 *
 * @since 2026-12-31
 */
@Component
@Lazy
public class EReferralPacketComposer {

    private static final Logger LOG = MiscUtils.getLogger();

    private final EReferralQuestionnaireResponseDao forms;
    private final SdcQuestionnaireService questionnaires;
    private final EReferralCommunicationDao messages;
    private final DemographicDao patients;
    private final ConsultationRequestDao consultations;
    private final EReferralPdfComposer pages;

    public EReferralPacketComposer(EReferralQuestionnaireResponseDao forms, SdcQuestionnaireService questionnaires,
            EReferralCommunicationDao messages, DemographicDao patients, ConsultationRequestDao consultations,
            EReferralPdfComposer pages) {
        this.forms = forms;
        this.questionnaires = questionnaires;
        this.messages = messages;
        this.patients = patients;
        this.consultations = consultations;
        this.pages = pages;
    }

    /** @return the PDF, or empty when a stored form cannot be shown to be complete and about this patient */
    public Optional<byte[]> compose(EReferralRequest referral) {
        Optional<List<ExtractedAnswer>> answers = questionnaires.extractStoredAnswers(
                forms.findByEReferralRequestId(referral.getId()), referral.getDemographicNo());
        if (answers.isEmpty()) {
            LOG.warn("Referral PDF withheld because a stored form could not be verified");
            return Optional.empty();
        }
        ClinicalDetails details = new EReferralClinicalDetailLoader(consultations).load(referral);
        List<EReferralCommunication> written = referral.getId() == null
                ? List.of() : messages.findByEReferralRequestId(referral.getId());
        // No attachments: the ones that wait for Ocean name only the patient and can belong to another referral.
        return Optional.of(pages.compose(
                referral, patientLabel(referral.getDemographicNo()), details, answers.get(), written, List.of()));
    }

    private String patientLabel(Integer demographicNo) {
        Demographic patient = demographicNo == null || demographicNo <= 0 ? null : patients.getDemographicById(demographicNo);
        if (patient == null) {
            return null;
        }
        StringBuilder label = new StringBuilder(Stream.of(patient.getLastName(), patient.getFirstName())
                .filter(StringUtils::isNotBlank).map(String::trim).collect(Collectors.joining(", ")));
        String born = patient.getFormattedDob();
        if (StringUtils.isNotBlank(born)) {
            label.append(" (DOB: ").append(born.trim()).append(')');
        }
        if (StringUtils.isNotBlank(patient.getHin())) {
            label.append(" | HCN: ").append(masked(patient.getHin().replaceAll("\\s+", "")));
        }
        return label.isEmpty() ? null : label.toString();
    }

    /** The last four characters of a health card number, if it has more. */
    private static String masked(String number) {
        return "****" + (number.length() > 4 ? number.substring(number.length() - 4) : "");
    }
}
