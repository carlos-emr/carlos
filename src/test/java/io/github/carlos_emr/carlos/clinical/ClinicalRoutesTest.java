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


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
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

    @Test
    @DisplayName("should show no chart page that a browser could open directly")
    void shouldForbidPublicChartPages_atEveryAddress() {
        assertThat(PageRoutes.all()).flatExtracting(PageRoutes.Route::pages).filteredOn(page -> page.endsWith(".jsp"))
                .hasSizeGreaterThan(500)
                .noneMatch(page -> page.startsWith("/encounter/") || page.startsWith("/casemgmt/"));
    }

    @Test
    @DisplayName("should show the disease registry again after a code that does not exist")
    void shouldShowRegistryAgain_afterInvalidCode() {
        assertThat(PageRoutes.of("/oscarResearch/oscarDxResearch/dxResearch").page())
                .as("a redirect to setupDxResearch would lose the message")
                .isEqualTo("/WEB-INF/jsp/oscarResearch/oscarDxResearch/dxResearch.jsp");
    }

    @Test
    @DisplayName("should show the measurement submission page only after a POST-only save")
    void shouldShowMeasurementSubmission_onlyAfterPostOnlySaves() {
        assertThat(PageRoutes.all()).filteredOn(route -> route.pages().contains(SUBMISSION_PAGE))
                .isNotEmpty().noneMatch(route -> route.address().contains("/View"));

        assertThat(PageRoutes.of("/encounter/Measurements").controllerType()).isEqualTo(EctMeasurementsController.class);
        assertThat(PageRoutes.of("/encounter/Measurements2").controllerType()).isEqualTo(EctMeasurementsController.class);
    }
}
