/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.medication;

import io.github.carlos_emr.carlos.commn.model.Allergy;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
class AllergyAlertsUnitTest {
    @Test
    void shouldRecognizeOnlyExplicitUncodedNkda_whenReadingLegacyLabels() {
        Allergy entry = new Allergy();
        entry.setTypeCode(0);
        entry.setDescription("  nkda  ");
        assertThat(AllergyAlerts.needsDrugReview(entry)).isFalse();
        entry.setDescription(" No  known drug allergies ");
        assertThat(AllergyAlerts.needsDrugReview(entry)).isFalse();
        entry.setDescription("NKDA unconfirmed");
        assertThat(AllergyAlerts.needsDrugReview(entry)).isTrue();
        entry.setDescription("NKDA");
        entry.setAtc("J01C");
        assertThat(AllergyAlerts.needsDrugReview(entry)).isTrue();
    }

    @Test
    void shouldPreserveDrugClues_whenLabelOrIndicatorSuggestsNoDrug() {
        Allergy entry = new Allergy();
        entry.setTypeCode(0);
        entry.setDescription("No Known Drug Allergies");
        assertThat(AllergyAlerts.needsDrugReview(entry)).isFalse();
        entry.setNonDrug(true);
        entry.setAtc("J01C");
        assertThat(AllergyAlerts.needsDrugReview(entry)).isTrue();
        entry.setAtc(null);
        entry.setRegionalIdentifier("00000001");
        assertThat(AllergyAlerts.needsDrugReview(entry)).isTrue();
        entry.setRegionalIdentifier(null);
        entry.setTypeCode(13);
        assertThat(AllergyAlerts.needsDrugReview(entry)).isTrue();
    }

    @Test
    void shouldKeepUnknownSeverityBetweenMildAndNoReaction_whenCodesAreUnsetOrInvalid() {
        Allergy unknown = new Allergy();
        Allergy mild = new Allergy();
        mild.setSeverityOfReaction("1");
        Allergy none = new Allergy();
        none.setSeverityOfReaction("5");
        assertThat(AllergyAlerts.DISPLAY_ORDER.compare(mild, unknown)).isNegative();
        unknown.setSeverityOfReaction("X");
        assertThat(AllergyAlerts.DISPLAY_ORDER.compare(unknown, none)).isNegative();
        assertThat(Allergy.getOnSetOfReactionDesc("4")).isEqualTo("Unknown");
        assertThat(Allergy.getOnSetOfReactionDesc(null)).isEqualTo("Unknown");
    }
}
