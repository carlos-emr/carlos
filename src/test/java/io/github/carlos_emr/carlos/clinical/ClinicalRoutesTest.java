/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.clinical;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.clinical.gate.ViewClinicalController;
import io.github.carlos_emr.carlos.clinical.gate.ViewMeasurementMapController;
import io.github.carlos_emr.carlos.commn.web.FlowSheetCustomController;
import io.github.carlos_emr.carlos.dxresearch.gate.ViewDxResearchController;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctMeasurementsController;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Guards the "137 encounter + casemgmt JSPs return 404 when hit directly"
 * promise of PR #1682. The JSP files themselves are on disk under
 * {@code /WEB-INF/jsp/}; the only way they become publicly reachable again is
 * if a controller (a) shows an {@code /encounter/*.jsp} or
 * {@code /casemgmt/*.jsp} path outside {@code /WEB-INF/}, or (b) takes over an
 * address from the shared {@link ViewClinicalController} gate without a check of
 * its own.
 *
 * @since 2026-04-14
 */
@DisplayName("Chart pages")
@Tag("unit")
@Tag("fast")
@Tag("clinical")
class ClinicalRoutesTest {

    private static final String SUBMISSION_PAGE =
            "/WEB-INF/jsp/encounter/oscarMeasurements/ProcessMeasurementsSubmission.jsp";
    private static final String FLOWSHEET_EDITOR =
            "/WEB-INF/jsp/encounter/oscarMeasurements/adminFlowsheet/EditFlowsheet.jsp";

    /**
     * PR #1682 introduced ~129 addresses of view gates; without the legacy CAISI/PMmodule views 118 remain.
     * Far fewer means that addresses went missing.
     */
    private static final int VIEW_GATES = 115;

    @Test
    @DisplayName("should show a page below WEB-INF at every address of a chart view gate")
    void shouldShowInternalPage_atEveryViewGate() {
        assertThat(PageRoutes.all()).filteredOn(ClinicalRoutesTest::isViewGate)
                .hasSizeGreaterThanOrEqualTo(VIEW_GATES)
                .allSatisfy(route -> {
                    assertThat(route.pages()).as(route.address()).isNotEmpty();
                    assertThat(route.outcomes().values()).as(route.address())
                            .allMatch(target -> target.startsWith("view:/WEB-INF/jsp/"));
                });
    }

    private static boolean isViewGate(PageRoutes.Route route) {
        return List.of(ViewClinicalController.class.getName(), ViewMeasurementMapController.class.getName(),
                ViewDxResearchController.class.getName()).contains(route.controller());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ViewAddMeasurementMap", "ViewAddMeasurementMap2", "ViewNewMeasurementMap",
            "ViewRemapMeasurementMap", "ViewRemoveMeasurementMap", "ViewViewMeasurementMap"})
    @DisplayName("should let the administration gate decide who sees the measurement mapping")
    void shouldRouteMeasurementMapViews_throughAdminGate(String address) {
        assertThat(PageRoutes.of("/encounter/oscarMeasurements/" + address).controllerType())
                .isEqualTo(ViewMeasurementMapController.class);
    }

    @Test
    @DisplayName("should show no chart page that a browser could open directly")
    void shouldForbidPublicChartPages_atEveryAddress() {
        assertThat(PageRoutes.all()).flatExtracting(PageRoutes.Route::pages).filteredOn(page -> page.endsWith(".jsp"))
                .hasSizeGreaterThan(500)
                .noneMatch(page -> page.startsWith("/encounter/") || page.startsWith("/casemgmt/"));
    }

    /** The pages edited in PR #1682 link to these addresses. */
    @ParameterizedTest
    @ValueSource(strings = {"/casemgmt/ViewNoteBrowser", "/encounter/oscarMeasurements/ViewTemplateFlowSheet",
            "/encounter/oscarMeasurements/ViewViewMeasurementMap",
            "/encounter/immunization/config/ViewCreateImmunizationSetInit"})
    @DisplayName("should keep the addresses that other pages link to")
    void shouldKeepAddress_forLinkedViewGate(String address) {
        assertThat(isViewGate(PageRoutes.of(address))).isTrue();
    }

    @Test
    @DisplayName("should show the disease registry again after a code that does not exist")
    void shouldShowRegistryAgain_afterInvalidCode() {
        assertThat(PageRoutes.of("/oscarResearch/oscarDxResearch/dxResearch").page("failure"))
                .as("a redirect to setupDxResearch would lose the message")
                .isEqualTo("/WEB-INF/jsp/oscarResearch/oscarDxResearch/dxResearch.jsp");
    }

    @Test
    @DisplayName("should show the measurement submission page only after a POST-only save")
    void shouldShowMeasurementSubmission_onlyAfterPostOnlySaves() {
        assertThat(PageRoutes.all()).filteredOn(route -> route.pages().contains(SUBMISSION_PAGE))
                .isNotEmpty().noneMatch(ClinicalRoutesTest::isViewGate);

        assertThat(PageRoutes.of("/encounter/Measurements").controllerType()).isEqualTo(EctMeasurementsController.class);
        assertThat(PageRoutes.of("/encounter/Measurements2").controllerType()).isEqualTo(EctMeasurementsController.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"success", "error"})
    @DisplayName("should stay in the flowsheet editor, which shows the message of a refused change")
    void shouldShowFlowsheetEditor_whateverTheAnswer(String outcome) {
        PageRoutes.Route change =
                PageRoutes.of("/encounter/oscarMeasurements/adminFlowsheet/FlowSheetCustomAction");

        assertThat(change.controllerType()).isEqualTo(FlowSheetCustomController.class);
        assertThat(change.page(outcome)).isEqualTo(FLOWSHEET_EDITOR);
    }
}
