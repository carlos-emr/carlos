/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("ProcessMeasurementsSubmission.jsp regressions")
@Tag("unit")
@Tag("clinical")
class ProcessMeasurementsSubmissionJspRegressionTest {

    private static final int MAX_PARENT_SEARCH_DEPTH = 8;
    private static final Path JSP = resolveProjectPath(Path.of("src", "main", "webapp", "WEB-INF", "jsp",
            "encounter", "oscarMeasurements", "ProcessMeasurementsSubmission.jsp"));
    private static final Path CLOSE_SCRIPT = resolveProjectPath(Path.of("src", "main", "webapp", "js",
            "encounter", "measurements", "carlosMeasurementClose.js"));

    @Test
    @DisplayName("should render errors with the tag that encodes them")
    void shouldRenderErrors_withTheEncodingTag() throws Exception {
        String jsp = Files.readString(JSP);

        assertThat(jsp)
                .contains("<%@ taglib uri=\"jakarta.tags.core\" prefix=\"c\" %>")
                .contains("<c:when test=\"${not empty actionErrors}\">")
                .contains("<carlos:messages value=\"${actionErrors}\" cssClass=\"errorMessage\"/>")
                .doesNotContain("<%= error %>")
                .doesNotContain("for (String error : actionErrors)");
    }

    @Test
    @DisplayName("should only auto-close when there are no errors")
    void shouldOnlyAutoClose_whenThereAreNoErrors() throws Exception {
        String jsp = Files.readString(JSP);
        String script = Files.readString(CLOSE_SCRIPT);
        int whenErrors = jsp.indexOf("<c:when test=\"${not empty actionErrors}\">");
        int otherwise = jsp.indexOf("<c:otherwise>");
        int closeMarker = jsp.indexOf("<div data-start=\"measurements.closeOnly\"></div>");
        int endOtherwise = jsp.indexOf("</c:otherwise>");

        assertThat(jsp)
                .contains("<carlos:script src=\"/js/encounter/measurements/carlosMeasurementClose.js\" defer=\"defer\"/>")
                .contains("<c:choose>")
                .containsOnlyOnce("data-start=\"measurements.closeOnly\"")
                .doesNotContain("<body onload=\"closeWin();\">")
                .doesNotContain("onload=")
                .doesNotContain("data-start=\"measurements.close\"");
        assertThat(whenErrors).isNotNegative();
        assertThat(otherwise).isGreaterThan(whenErrors);
        assertThat(closeMarker).isGreaterThan(otherwise);
        assertThat(endOtherwise).isGreaterThan(closeMarker);
        assertThat(jsp.substring(whenErrors, otherwise))
                .doesNotContain("data-start=\"measurements.closeOnly\"");
        assertThat(script)
                .contains("carlosPage.start('measurements.closeOnly', () => {")
                .contains("window.close();");
    }

    private static Path resolveProjectPath(Path relativePath) {
        Path current = Path.of("").toAbsolutePath().normalize();
        for (int depth = 0; depth <= MAX_PARENT_SEARCH_DEPTH && current != null; depth++) {
            Path candidate = current.resolve(relativePath);
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Unable to locate project file: " + relativePath);
    }
}
