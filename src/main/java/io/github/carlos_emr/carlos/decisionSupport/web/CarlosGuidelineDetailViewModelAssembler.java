/**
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
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.decisionSupport.web;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.decisionSupport.model.DSCondition;
import io.github.carlos_emr.carlos.decisionSupport.model.DSConsequence;
import io.github.carlos_emr.carlos.decisionSupport.model.DSGuideline;

/**
 * Assembles {@link CarlosGuidelineDetailViewModel} for {@code encounter/decisionSupport/guidelineDetail.jsp}.
 *
 * @since 2027-01-01
 */
@Component
public class CarlosGuidelineDetailViewModelAssembler {

    /**
     * Builds the view model for the guideline detail page.
     *
     * @param guideline        DSGuideline the guideline being displayed
     * @param patientName      String patient display name, or null when no patient is evaluated
     * @param consequences     List of triggered DSConsequence objects, or null
     * @param conditionResults List of GuidelineCondition rows, or null
     * @param demographicNo    String canonical demographic number, or null
     * @param providerNo       String optional provider number for the back link
     * @return CarlosGuidelineDetailViewModel ready for rendering
     */
    public CarlosGuidelineDetailViewModel assemble(
            DSGuideline guideline,
            String patientName,
            List<DSConsequence> consequences,
            List<GuidelineCondition> conditionResults,
            String demographicNo,
            String providerNo) {
        List<String> consequenceTexts = new ArrayList<>();
        if (consequences != null) {
            for (DSConsequence consequence : consequences) {
                if (consequence != null) {
                    consequenceTexts.add(Objects.toString(consequence.getText(), ""));
                }
            }
        }

        List<CarlosGuidelineDetailViewModel.ConditionRow> rows = new ArrayList<>();
        if (conditionResults != null) {
            for (int i = 0; i < conditionResults.size(); i++) {
                GuidelineCondition conditionResult = conditionResults.get(i);
                DSCondition condition = conditionResult.condition();
                rows.add(new CarlosGuidelineDetailViewModel.ConditionRow(
                        condition == null ? "" : Objects.toString(condition.getConditionType(), ""),
                        condition == null ? "" : Objects.toString(condition.getListOperator(), ""),
                        condition == null ? "" : Objects.toString(condition.getValues(), ""),
                        conditionResult.valuesShown(),
                        conditionResult.actualValues(),
                        Boolean.TRUE.equals(conditionResult.result()),
                        i % 2 == 1 ? "odd" : "even"));
            }
        }

        String guidelineListUrl = LocalAddress.of("/encounter/decisionSupport/guidelineList")
                .withOptional("demographic_no", demographicNo)
                .withOptional("provider_no", providerNo)
                .toString();

        return new CarlosGuidelineDetailViewModel(
                patientName,
                List.copyOf(consequenceTexts),
                Objects.toString(guideline.getTitle(), ""),
                Objects.toString(guideline.getAuthor(), ""),
                Objects.toString(guideline.getDateStart(), ""),
                List.copyOf(rows),
                guidelineListUrl);
    }
}
