/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.form.graphic;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The class a graph layout file's {@code __className} resolves to.
 *
 * <p>Layout files in a clinic's eForm image directory came with the form, so they name the classes
 * by the package of the system the form was written for. The names must keep resolving, and the
 * factory must keep creating nothing but its three graphic classes.</p>
 */
@DisplayName("FrmGraphicFactory")
@Tag("unit")
@Tag("fast")
@Tag("security")
class FrmGraphicFactoryUnitTest {

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "io.github.carlos_emr.carlos.form.graphic.FrmPdfGraphicAR, FrmPdfGraphicAR",
            "io.github.carlos_emr.carlos.form.graphic.FrmPdfGraphicGrowthChart, FrmPdfGraphicGrowthChart",
            "io.github.carlos_emr.carlos.form.graphic.FrmPdfGraphicRourke, FrmPdfGraphicRourke",
    })
    @DisplayName("should create the graphic class a bundled layout names")
    void shouldCreateGraphic_whenLayoutNamesCurrentClass(String className, String expectedSimpleName) {
        assertThat(FrmGraphicFactory.create(className))
                .isNotNull()
                .extracting(graphic -> graphic.getClass().getSimpleName())
                .isEqualTo(expectedSimpleName);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            // OSCAR 19, as in the Rourke Baby Record eForm's growth-chart layouts.
            "oscar.form.graphic.FrmPdfGraphicAR, FrmPdfGraphicAR",
            "oscar.form.graphic.FrmPdfGraphicGrowthChart, FrmPdfGraphicGrowthChart",
            "oscar.form.graphic.FrmPdfGraphicRourke, FrmPdfGraphicRourke",
            // OpenO, between OSCAR and CARLOS.
            "ca.openosp.openo.form.graphic.FrmPdfGraphicAR, FrmPdfGraphicAR",
            "ca.openosp.openo.form.graphic.FrmPdfGraphicGrowthChart, FrmPdfGraphicGrowthChart",
            "ca.openosp.openo.form.graphic.FrmPdfGraphicRourke, FrmPdfGraphicRourke",
    })
    @DisplayName("should create the same graphic class for the name it had in OSCAR and OpenO")
    void shouldCreateGraphic_whenLayoutNamesLegacyPackage(String className, String expectedSimpleName) {
        FrmPdfGraphic graphic = FrmGraphicFactory.create(className);

        assertThat(graphic).isNotNull();
        assertThat(graphic.getClass().getName())
                .isEqualTo("io.github.carlos_emr.carlos.form.graphic." + expectedSimpleName);
    }

    @ParameterizedTest(name = "\"{0}\"")
    @NullAndEmptySource
    @ValueSource(strings = {
            // Not a graphic class, whatever package it claims.
            "java.lang.Runtime",
            "oscar.form.graphic.FrmGraphicFactory",
            "oscar.form.graphic.FrmGraphicAR",
            "ca.openosp.openo.form.graphic.FrmPdfGraphic",
            "io.github.carlos_emr.carlos.form.graphic.FrmPdfGraphic",
            // A legacy prefix is a package, not a way to reach another one.
            "oscar.form.graphic.sub.FrmPdfGraphicRourke",
            "oscar.form.graphic.FrmPdfGraphicRourke.Inner",
            "oscar.form.graphic.oscar.form.graphic.FrmPdfGraphicRourke",
            "oscar.form.graphicFrmPdfGraphicRourke",
            "oscar.form.FrmPdfGraphicRourke",
            "evil.oscar.form.graphic.FrmPdfGraphicRourke",
            "FrmPdfGraphicRourke",
            " oscar.form.graphic.FrmPdfGraphicRourke",
            "OSCAR.form.graphic.FrmPdfGraphicRourke",
    })
    @DisplayName("should create nothing for any other class name")
    void shouldCreateNothing_whenNameIsNotAllowedGraphicClass(String className) {
        assertThat(FrmGraphicFactory.create(className)).isNull();
    }
}
