/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.prescript.data.RxDrugData;
import io.github.carlos_emr.carlos.prescript.data.RxInteractionData;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import java.util.Comparator;
import java.util.List;
import java.util.Vector;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;

@Tag("unit")
@Tag("prescript")
class RxSessionBeanInteractionsUnitTest {
    private static final int PATIENT = 41;

    private static RxPrescriptionData.Prescription drug(String code) {
        var rx = new RxPrescriptionData.Prescription(0, "990001", PATIENT);
        rx.setAtcCode(code);
        return rx;
    }

    private static MockedConstruction<RxPrescriptionData> active(RxPrescriptionData.Prescription... current) {
        return mockConstruction(RxPrescriptionData.class, (data, context) ->
                when(data.getActivePrescriptionsByPatient(PATIENT)).thenReturn(current));
    }

    private static RxSessionBean withStagedDrug(String code) {
        RxSessionBean bean = new RxSessionBean();
        bean.setDemographicNo(PATIENT);
        bean.getStashList().add(drug(code));
        return bean;
    }

    @Test
    void shouldReturnAnEmptyArrayWithoutALookup_whenThereIsNoPair() {
        RxSessionBean bean = withStagedDrug(null);
        var note = drug(null);
        note.setCustomNote(true);
        RxInteractionData lookup = mock(RxInteractionData.class);
        try (var _ = active(note); var interactions = mockStatic(RxInteractionData.class)) {
            interactions.when(RxInteractionData::getInstance).thenReturn(lookup);

            assertThat(bean.getInteractions()).isEmpty();
            verifyNoInteractions(lookup);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldReportAnUncheckedPair_whenEitherDrugHasNoAtcCode(boolean currentMissing) {
        RxSessionBean bean = withStagedDrug(currentMissing ? "J01MA02" : null);
        try (var _ = active(drug(currentMissing ? " " : "R03DA04"));
             var interactions = mockStatic(RxInteractionData.class)) {
            assertThat(bean.checkInteractions().incomplete()).isTrue();
            assertThat(bean.getInteractions()).isNull();
            interactions.verifyNoInteractions();
        }
    }

    @Test
    void shouldReportAnUncheckedPair_whenAStagedDrugHasNoAtcCode() {
        RxSessionBean bean = withStagedDrug("J01MA02");
        var custom = drug(null);
        bean.getStashList().add(custom);
        try (var _ = active(); var interactions = mockStatic(RxInteractionData.class)) {
            assertThat(bean.getInteractions()).isNull();
            custom.setCustomNote(true);
            assertThat(bean.getInteractions()).isEmpty();
            interactions.verifyNoInteractions();
        }
    }

    @Test
    void shouldKeepKnownWarningsAndFlagIncompleteChecks_whenAnotherMedicationHasNoCode() {
        RxSessionBean bean = withStagedDrug("J01MA02");
        RxInteractionData lookup = mock(RxInteractionData.class);
        var pair = new Vector<>(List.of("R03DA04", "J01MA02"));
        var match = mock(RxDrugData.Interaction.class);
        when(lookup.getInteractions(pair)).thenReturn(new RxDrugData.Interaction[]{match})
                .thenReturn(new RxDrugData.Interaction[0]);
        try (var _ = active(drug("R03DA04"), drug("R03DA04"), drug(null));
             var interactions = mockStatic(RxInteractionData.class)) {
            interactions.when(RxInteractionData::getInstance).thenReturn(lookup);

            var partial = bean.checkInteractions();
            assertThat(partial.incomplete()).isTrue();
            assertThat(partial.warnings()).containsExactly(match);
            assertThat(bean.getInteractions()).isNull();
            verify(lookup, times(2)).getInteractions(pair);
        }
    }

    @Test
    void shouldKeepAllWarningsInDescendingOrder_whenMultipleInteractionsAreUngraded() {
        RxSessionBean bean = withStagedDrug("J01MA02");
        RxInteractionData lookup = mock(RxInteractionData.class);
        var pair = new Vector<>(List.of("R03DA04", "J01MA02"));
        // This order triggers TimSort's contract check when two blank grades each sort after the other.
        var data = new RxDrugData();
        var rows = "3 21322221212122232 333222332322".chars().mapToObj(grade -> {
            var row = data.new Interaction();
            row.effect = "I";
            row.significance = Character.toString(grade);
            return row;
        }).toArray(RxDrugData.Interaction[]::new);
        var original = rows.clone();
        when(lookup.getInteractions(pair)).thenReturn(rows);
        try (var _ = active(drug("R03DA04")); var interactions = mockStatic(RxInteractionData.class)) {
            interactions.when(RxInteractionData::getInstance).thenReturn(lookup);

            var check = bean.checkInteractions();
            assertThat(check.incomplete()).isFalse();
            assertThat(check.warnings()).containsExactlyInAnyOrder(original);
            assertThat(check.warnings()).extracting(row -> row.significance)
                    .isSortedAccordingTo(Comparator.reverseOrder());
            assertThat(rows).containsExactly(original);
        }
    }

    @Test
    void shouldRankUngradedWarningsEqually_whenSignificanceIsMissingOrUnknown() {
        var data = new RxDrugData();
        var minor = data.new Interaction();
        minor.significance = "1";
        var missing = data.new Interaction();
        var unknown = data.new Interaction();
        unknown.significance = "?";

        assertThat(missing.compareTo(unknown)).isZero();
        assertThat(unknown.compareTo(missing)).isZero();
        assertThat(minor.compareTo(missing)).isNegative();
    }

    @Test
    void shouldNotCountNoEffectRecordsAsWarningsDuringAPartialCheck() {
        RxSessionBean bean = withStagedDrug("C07AB02");
        RxInteractionData lookup = mock(RxInteractionData.class);
        var pair = new Vector<>(List.of("M04AA01", "C07AB02"));
        var first = mock(RxDrugData.Interaction.class);
        first.effect = "N";
        var second = mock(RxDrugData.Interaction.class);
        second.effect = " n ";
        var warning = mock(RxDrugData.Interaction.class);
        warning.effect = "I";
        when(lookup.getInteractions(pair)).thenReturn(new RxDrugData.Interaction[]{first, second})
                .thenReturn(new RxDrugData.Interaction[]{first, warning, second});
        try (var _ = active(drug("M04AA01"), drug(null));
             var interactions = mockStatic(RxInteractionData.class)) {
            interactions.when(RxInteractionData::getInstance).thenReturn(lookup);
            assertThat(bean.getInteractions()).isNull();
            var partial = bean.checkInteractions();
            assertThat(partial.incomplete()).isTrue();
            assertThat(partial.warnings()).containsExactly(warning);
        }
    }

    @Test
    void shouldDistinguishAnOutageFromNoMatches_whenCheckingAStagedDrugAgainstACurrentDrug() {
        RxSessionBean bean = withStagedDrug("J01MA02");
        RxInteractionData lookup = mock(RxInteractionData.class);
        var pair = new Vector<>(List.of("R03DA04", "J01MA02"));
        when(lookup.getInteractions(pair)).thenReturn(null).thenReturn(new RxDrugData.Interaction[0]);
        try (var _ = active(drug("R03DA04")); var interactions = mockStatic(RxInteractionData.class)) {
            interactions.when(RxInteractionData::getInstance).thenReturn(lookup);

            assertThat(bean.getInteractions()).isNull();
            assertThat(bean.getInteractions()).isEmpty();
            verify(lookup, times(2)).getInteractions(pair);
        }
    }
}
