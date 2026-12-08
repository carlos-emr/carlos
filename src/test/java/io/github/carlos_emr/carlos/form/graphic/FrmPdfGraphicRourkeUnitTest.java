/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.form.graphic;

import io.github.carlos_emr.carlos.test.logging.LogCapture;

import java.util.List;
import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * The plot positions the Rourke growth graph computes, and what it writes to the log on the way.
 *
 * <p>The start date of a growth graph is the patient's date of birth and every point is one of
 * their measurements, so none of it may reach the log, at any level. Values here are synthetic.</p>
 */
@DisplayName("FrmPdfGraphicRourke")
@Tag("unit")
@Tag("fast")
@Tag("security")
class FrmPdfGraphicRourkeUnitTest {

    private static final String BIRTH_DATE = "17/04/2025";
    private static final String VISIT_DATE = "17/06/2025";
    private static final String WEIGHT = "5.2";
    private static final String UNPARSEABLE_WEIGHT = "7.31kg";

    /** A length-and-weight layout as a clinic's growth-chart file gives it, start date resolved. */
    private static FrmPdfGraphicRourke graphic() {
        Properties layout = new Properties();
        layout.setProperty("__nMaxPixX", "392");
        layout.setProperty("__nMaxPixY", "453");
        layout.setProperty("__fStartX", "0");
        layout.setProperty("__fEndX", "24");
        layout.setProperty("__fStartY", "0.4");
        layout.setProperty("__fEndY", "18");
        layout.setProperty("__xDateScale", "2");
        layout.setProperty("__dateFormat", "dd/MM/yyyy");
        layout.setProperty("__finalEDB", BIRTH_DATE);
        FrmPdfGraphicRourke graphic = new FrmPdfGraphicRourke();
        graphic.init(layout);
        return graphic;
    }

    @Test
    @DisplayName("should place a measurement by the months since birth and its value")
    void shouldPlotMeasurement_fromBirthAndVisitDates() {
        Properties points = graphic().getGraphicXYProp(List.of(VISIT_DATE), List.of(WEIGHT));

        // Two months after birth on a 24-month, 392-point axis; 4.8 above the 0.4 origin of a
        // 17.6-unit, 453-point axis.
        assertThat(points).hasSize(1);
        String x = points.stringPropertyNames().iterator().next();
        assertThat(Float.parseFloat(x)).isCloseTo(32.67f, within(0.2f));
        assertThat(Float.parseFloat(points.getProperty(x))).isCloseTo(123.55f, within(0.1f));
    }

    @Test
    @DisplayName("should write no date, measurement or plot position to the debug log")
    void shouldLogNoPatientValue_whenDebugLoggingIsOn() {
        try (LogCapture logs = LogCapture.forLogger(FrmPdfGraphicRourke.class)) {
            Properties points = graphic().getGraphicXYProp(
                    List.of(VISIT_DATE, VISIT_DATE), List.of(WEIGHT, UNPARSEABLE_WEIGHT));

            assertThat(points).hasSize(1);
            // The capture is live: the layout's scale and the refused value are both reported.
            assertThat(logs.messages())
                    .anyMatch(message -> message.startsWith("deltaX "))
                    .contains("FrmPdfGraphicRourke class: error parsing float");
            // Apart from the two scale factors, which come from the layout file alone, no
            // message carries a number: not the birth date, a visit date, a value or a position.
            assertThat(logs.messages())
                    .filteredOn(message -> !message.startsWith("deltaX ") && !message.startsWith("deltaY "))
                    .noneMatch(message -> message.matches("(?s).*\\d.*"));
            assertThat(logs.messages())
                    .noneMatch(message -> message.contains(BIRTH_DATE) || message.contains(VISIT_DATE)
                            || message.contains(UNPARSEABLE_WEIGHT));
        }
    }
}
