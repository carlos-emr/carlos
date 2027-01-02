/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.decisionSupport.web;

import io.github.carlos_emr.carlos.decisionSupport.model.DSCondition;
import io.github.carlos_emr.carlos.decisionSupport.model.DSDemographicAccess;
import io.github.carlos_emr.carlos.decisionSupport.model.DSGuideline;
import io.github.carlos_emr.carlos.decisionSupport.model.DSGuidelineFactory;
import io.github.carlos_emr.carlos.decisionSupport.model.DecisionSupportException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Loads the conditions of a guideline for its detail page, alone or with what each of them says about a patient.
 */
@Component
public class GuidelineConditionLoader {

    List<GuidelineCondition> load(DSGuideline guideline) {
        return guideline.getConditions().stream().map(condition -> new GuidelineCondition(condition, null, null)).toList();
    }

    List<GuidelineCondition> evaluate(DSGuideline guideline, LoggedInInfo user, String patient)
            throws DecisionSupportException {
        List<GuidelineCondition> evaluated = new ArrayList<>();
        for (DSCondition condition : guideline.getConditions()) {
            String values = new DSDemographicAccess(user, patient).getDemogrpahicValues(condition.getConditionType());
            evaluated.add(new GuidelineCondition(condition, alone(condition, guideline).evaluateBoolean(user, patient), values));
        }
        return evaluated;
    }

    /** A guideline with this one condition, so that its result does not depend on the others. */
    private static DSGuideline alone(DSCondition condition, DSGuideline guideline) {
        DSGuideline single = new DSGuidelineFactory().createBlankGuideline();
        single.setConditions(new ArrayList<>(List.of(condition)));
        single.setConsequences(new ArrayList<>());
        single.setTitle(guideline.getTitle());
        // It has no text of its own; reading that would replace the condition.
        single.setParsed(true);
        return single;
    }
}
