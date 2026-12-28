/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.prescript.util;

import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

@Tag("prescription")
class PrescriptionDispensingFooterUnitTest extends CarlosUnitTestBase {
    @ParameterizedTest
    @ValueSource(strings = {
            "Take one tablet. If pain repeats: take a second dose after 2 hours.",
            "Repite: una tableta cada 8 horas",
            "Repite: 1 tableta cada 8 horas",
            "Repeats: 2 hours after first dose",
            "Qty:",
            "Mitte: 30 days then reduce to half a tablet",
            "Qty:30 Repeats:0 Hold before surgery",
            "Qty:30 Repeats:0 SUBSTITUTION NOT ALLOWED",
            "Refill: Qty:2 Duration:30 Days then stop"
    })
    void shouldPreserveDirections_whenTheyContainDispensingLabels(String directions) {
        assertThat(PrescriptionDispensingFooter.isDispensingLine(directions)).isFalse();
        assertThat(PrescriptionDispensingFooter.stripSummaryFooter(directions)).isEqualTo(directions);
        assertThat(PrescriptionDispensingFooter.stripSummaryFooter(directions + "  Qty:30 Repeats:0"))
                .isEqualTo(directions);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Qty:30",
            "Qty:1/2 tablet",
            "Qty:1 1/2 tablets",
            "Qty:one bottle",
            "Mitte: 7 days Repeats:0",
            "Qty/Mitte:1 bottle (120 mL) Repeats:1 No Subs",
            "Qté/Mitte : 30 comprimés Répétitions : 0",
            "Cant/Mitte: 30 Repite:2",
            "Qtd/Mitte:15 mL Repetições:1",
            "Ilość/Mitte:30 ponownie:1",
            "Repeats:0",
            "Repeats: none",
            "Repeats: 1 No Subs LU Code: 123",
            "Refill: Qty:2 Duration:30 Days"
    })
    void shouldRecognizeDispensingFields_whenComplete(String footer) {
        assertThat(PrescriptionDispensingFooter.isDispensingLine("  " + footer)).isTrue();
        assertThat(PrescriptionDispensingFooter.isDispensingLine("Take daily " + footer)).isFalse();
        assertThat(PrescriptionDispensingFooter.stripSummaryFooter("Take daily  " + footer)).isEqualTo("Take daily");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Qty:30 Repeats:0", "Repeats:0", "Qté/Mitte:30 Répétitions:1"})
    void shouldKeepTheSubstitutionRestriction_whenRemovingDispensingFieldsFromAChartOutline(String footer) {
        var rx = new RxPrescriptionData.Prescription(1, "999998", 1001);
        rx.setNosubs(true);
        rx.setSpecial("Synthetic X\nTake one daily\n" + footer);
        String expected = "Synthetic X  Take one daily  SUBSTITUTION NOT ALLOWED";
        assertThat(PrescriptionDispensingFooter.stripSummaryFooter(rx.getFullOutLine().replace(';', ' ')))
                .isEqualTo(expected);

        rx.setRefillQuantity(15);
        rx.setRefillDuration(15);
        assertThat(PrescriptionDispensingFooter.stripSummaryFooter(rx.getFullOutLine().replace(';', ' ')))
                .isEqualTo(expected);
    }

    @Test
    void shouldDistinguishRefillWordingFromADosingInstruction() {
        assertThat(PrescriptionDispensingFooter.singleField("Repeats: none")).isNotNull();
        assertThat(PrescriptionDispensingFooter.singleField("Repeats: 2 hours after first dose")).isNull();
    }

    @Test
    void shouldRejectUnverifiedInlineFields_whenUpdatingAnEchoedPrescription() {
        var conflict = catchThrowableOfType(PrescriptionDispensingFooter.ConflictingInstructionsException.class,
                () -> PrescriptionDispensingFooter.updateEchoed(
                        "If symptoms recur Qty:30 Repeats:0", "30", null, 0, "60", null, 1));
        assertThat(conflict).isNotNull();
        assertThat(conflict.hasUnconfirmedUnit()).isFalse();
    }

    @Test
    void shouldStripOnlyTrailingMetadata_whenFieldsSpanLines() {
        String footer = "Qté/Mitte:30\r\nRépétitions:1";
        assertThat(PrescriptionDispensingFooter.isDispensingLine(footer)).isFalse();
        assertThat(PrescriptionDispensingFooter.isDispensingLine("Qty:1\nRepeats:1")).isFalse();
        assertThat(PrescriptionDispensingFooter.stripSummaryFooter("Prendre un comprimé\n" + footer))
                .isEqualTo("Prendre un comprimé");
        String note = "Take daily\nRepeats:0\nHold before surgery";
        assertThat(PrescriptionDispensingFooter.stripSummaryFooter(note)).isEqualTo(note);
    }
}
