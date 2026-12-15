/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 */
package io.github.carlos_emr.carlos.prescript.sig;

import io.github.carlos_emr.carlos.prescript.sig.SigClause.ClauseKind;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeout;

/**
 * Unit tests for {@link SigClauseSplitter} and {@link SigClause}.
 *
 * @since 2026-12-15
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("SigClauseSplitter segmentation and classification")
class SigClauseSplitterUnitTest {

    private final SigClauseSplitter splitter = SigClauseSplitter.DEFAULT;

    @Test
    void shouldClassifyAdministrationMonitoringSupplyAndTaperEndClauses() {
        List<SigClause> clauses = splitter.splitClauses(
                "Take 2 tabs daily x 5 days, then 1 tab daily x 5 days, then stop. (Check BP daily) Dispense 15 tablets.");

        assertThat(clauses).extracting(SigClause::kind)
                .containsExactly(
                        ClauseKind.ADMINISTRATION,
                        ClauseKind.ADMINISTRATION,
                        ClauseKind.TAPER_END_MARKER,
                        ClauseKind.MONITORING_FOLLOWUP,
                        ClauseKind.SUPPLY);
        assertThat(clauses.get(3).parenthesized()).isTrue();
    }

    @Test
    void shouldDetectActiveHoldsWhileIgnoringNegatedCounselingAndBreathHolds() {
        List<SigClause> activeHold = splitter.splitClauses("Take 1 tab daily x 30 days. Hold dose if SBP < 100.");
        assertThat(activeHold).anyMatch(SigClause::blocksAutoCalculation);

        List<SigClause> negatedHold = splitter.splitClauses(
                "Take 1 tab daily x 30 days. Do not skip doses. Do not double the dose.");
        assertThat(negatedHold).noneMatch(SigClause::blocksAutoCalculation);
        assertThat(negatedHold).anyMatch(SigClause::negated);

        List<SigClause> breathHold = splitter.splitClauses(
                "Inhale 2 puffs BID x 30 days. Hold breath for 10 seconds, then rinse mouth.");
        assertThat(breathHold).noneMatch(SigClause::blocksAutoCalculation);
        assertThat(splitter.hasMultipleDosingSteps("Inhale 2 puffs BID x 30 days. Hold breath for 10 seconds, then rinse mouth."))
                .isFalse();
    }

    @Test
    void shouldDetectDoseModificationsAndDistinguishNegatedExtraDoseAdvice() {
        List<SigClause> activeMod = splitter.splitClauses("Take 1 tab daily x 30 days; double the dose if symptoms worsen.");
        assertThat(activeMod).anyMatch(c -> c.kind() == ClauseKind.MODIFICATION && c.blocksAutoCalculation());

        List<SigClause> negatedMod = splitter.splitClauses("Take 1 tab daily x 30 days. Never take an extra tablet.");
        assertThat(negatedMod).noneMatch(SigClause::blocksAutoCalculation);
    }

    @Test
    void shouldRecognizeQualifiedVitalThresholdsWithoutConfusingHoursForHeartRate() {
        assertThat(splitter.findMeasurementCondition("Take 1 tab daily; if SBP sitting < 100 hold")).isNotNull();
        assertThat(splitter.findMeasurementCondition("Take 1 tab daily; if HR < 55 hold")).isNotNull();
        assertThat(splitter.findMeasurementCondition("Wait 4 hr > 2 meals")).isNull();
    }

    @Test
    void shouldStripMonitoringAsidesAndCommaJoinedTestSuppliesCleanly() {
        String admin = splitter.administrationText("Take 1 tab BID (check BP sitting twice daily) x 14 days");
        assertThat(admin).doesNotContain("check BP");
        assertThat(admin).contains("BID").contains("14 days");

        String dosing = splitter.dosingClause("Take 1 tab daily x 30 days, use 1 blood glucose strip QID");
        assertThat(dosing).doesNotContain("QID");

        String stripUse = splitter.administrationText("Use 1 blood glucose test strip to check blood glucose QID x 30 days");
        assertThat(stripUse).contains("QID").contains("30 days");
    }

    @Test
    void shouldSplitLongAdversarialInputInLinearTime() {
        String longText = "Take 1 tab p.o. daily x 7 days. ".repeat(1500) + ",".repeat(4000);
        List<SigClause> clauses = assertTimeout(Duration.ofSeconds(1), () -> splitter.splitClauses(longText));
        assertThat(clauses).hasSize(1500);
    }
}
