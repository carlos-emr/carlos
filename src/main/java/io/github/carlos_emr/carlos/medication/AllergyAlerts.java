/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.medication;

import io.github.carlos_emr.carlos.commn.model.Allergy;
import java.util.Comparator;
import org.apache.commons.lang3.StringUtils;

/** Ordering and display rules shared by allergy lists and prescription warnings. */
public final class AllergyAlerts {
    private AllergyAlerts() { }

    /** Keep archived entries last. Unknown severity and "No Reaction" are not more severe than "Severe". */
    public static final Comparator<Allergy> DISPLAY_ORDER = Comparator.comparing(Allergy::getArchived)
            .thenComparingInt(allergy -> switch (allergy.getSeverityOfReaction()) {
                case "3" -> 0;
                case "2" -> 1;
                case "1" -> 2;
                case "5" -> 4;
                case null, default -> 3;
            });

    private static boolean uncodedCustomEntry(Allergy allergy) {
        return Integer.valueOf(0).equals(allergy.getTypeCode())
                && StringUtils.isBlank(allergy.getAtc()) && StringUtils.isBlank(allergy.getRegionalIdentifier());
    }

    /** The NKDA button records an uncoded, custom entry. Never discard a drug code based on its label. */
    public static boolean isNoKnownDrugAllergies(Allergy allergy) {
        return "No Known Drug Allergies".equals(allergy.getDescription()) && uncodedCustomEntry(allergy);
    }

    /** Only for unresolved entries. A confirmed match always wins, even on a misclassified record. */
    public static boolean needsDrugReview(Allergy allergy) {
        return !isNoKnownDrugAllergies(allergy)
                && !(Boolean.TRUE.equals(allergy.isNonDrug()) && uncodedCustomEntry(allergy));
    }
}
