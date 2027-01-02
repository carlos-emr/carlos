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

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralQuestionnaireResponseDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralQuestionnaireResponse;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.sdc.SdcQuestionnaireService;
import io.github.carlos_emr.carlos.integration.ereferral.sdc.SdcQuestionnaireService.ExtractedAnswer;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

/**
 * The forms that belong to a referral, with their answers. The stored HTML of a form is never used.
 *
 * @since 2026-12-31
 */
@Component
@Lazy
public class EReferralFormLoader {

    private static final Logger LOG = MiscUtils.getLogger();

    private final EReferralQuestionnaireResponseDao forms;
    private final SdcQuestionnaireService questionnaires;

    public EReferralFormLoader(EReferralQuestionnaireResponseDao forms, SdcQuestionnaireService questionnaires) {
        this.forms = forms;
        this.questionnaires = questionnaires;
    }

    /**
     * The forms of one referral.
     *
     * @param answers    the answers of each form that has any
     * @param unreadable whether a form is missing in the answers because it cannot be read or is about another patient, so that
     *                   the rest of the referral can still be shown
     */
    record Forms(List<EReferralQuestionnaireResponse> forms, List<List<ExtractedAnswer>> answers, boolean unreadable) {

        static final Forms NONE = new Forms(List.of(), List.of(), false);
    }

    Forms load(EReferralRequest referral) {
        List<EReferralQuestionnaireResponse> stored = forms.findByEReferralRequestId(referral.getId());
        List<List<ExtractedAnswer>> answers = new ArrayList<>();
        boolean unreadable = false;
        for (EReferralQuestionnaireResponse form : stored) {
            if (StringUtils.isNotBlank(form.getResponseJson())) {
                Optional<List<ExtractedAnswer>> read = answersOf(form, referral.getDemographicNo());
                read.filter(found -> !found.isEmpty()).ifPresent(answers::add);
                unreadable |= read.isEmpty();
            }
        }
        return new Forms(stored, answers, unreadable);
    }

    private Optional<List<ExtractedAnswer>> answersOf(EReferralQuestionnaireResponse form, Integer demographicNo) {
        try {
            var response = questionnaires.parseQuestionnaireResponse(form.getResponseJson());
            return SdcQuestionnaireService.hasCompatibleSubject(response, demographicNo)
                    ? Optional.of(questionnaires.extractAnswers(response)) : Optional.empty();
        } catch (RuntimeException e) {
            // Only the kind of error: the message of a parser can repeat what the form says.
            LOG.warn("Stored eReferral form {} cannot be shown: {}",
                    LogSafe.sanitizeObject(form.getId()), e.getClass().getSimpleName());
            return Optional.empty();
        }
    }
}
