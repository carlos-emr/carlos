/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * You may redistribute and/or modify it under GPL version 2 or later.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.decision;

import java.util.Properties;

import io.github.carlos_emr.SxmlMisc;
import io.github.carlos_emr.carlos.commn.model.DesAnnualReviewPlan;

/** Reconstructs checklist visibility from the same saved selections for screen and print. */
public final class PlannerSelections {
    private PlannerSelections() {
    }

    /** Restore only selected configured risks. A missing XML element reads as an empty string. */
    public static Properties savedRisks(Properties configured, String riskContent) {
        Properties selected = new Properties();
        for (String name : configured.stringPropertyNames()) {
            if ("checked".equals(SxmlMisc.getXmlContent(riskContent, "risk_" + name))) {
                selected.setProperty(name, "checked");
            }
        }
        return selected;
    }

    /** A new plan offers every configured risk. Saved Done/N/A items remain visible independently. */
    public static Properties annualReview(Properties configured, DesAnnualReviewPlan plan) {
        if (plan == null) {
            Properties initial = new Properties();
            initial.putAll(configured);
            return initial;
        }
        Properties selected = savedRisks(configured, plan.getRiskContent());
        for (String field : AntenatalPlannerCheckedFields.extractCheckedFieldIds(null, plan.getChecklistContent())) {
            // The colon keeps checklist field names separate from configured risk identifiers.
            selected.setProperty("item:" + field, "checked");
        }
        return selected;
    }

    static boolean hasSavedItem(Properties selected, String name) {
        String prefix = "item:checklist_" + name;
        return selected.containsKey(prefix + "_done") || selected.containsKey(prefix + "_na");
    }
}
