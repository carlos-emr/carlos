/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.cdsexport.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Verifies OntarioMD CDS-S 5.2 export compatibility across all synthetic HRM 1.1.2
 * conformance fixtures using {@link CdsExportHospitalReportMessage}.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@DisplayName("CDS-S 5.2 CdsExportHospitalReportMessage HRM conformance fixture tests")
class CdsExportHrmConformanceFixturesUnitTest {

    private static final Path FIXTURES_DIR = Path.of("src", "test", "resources", "hrm", "conformance");

    @Test
    void shouldParseAllPositiveSyntheticHrmFixtures_withCdsExportHospitalReportMessage() throws Exception {
        List<Path> positives;
        try (Stream<Path> stream = Files.list(FIXTURES_DIR)) {
            positives = stream
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".xml"))
                    .filter(p -> !p.getFileName().toString().contains("invalid")
                            && !p.getFileName().toString().contains("malformed")
                            && !p.getFileName().toString().contains("xxe"))
                    .sorted()
                    .toList();
        }
        assertThat(positives).hasSizeGreaterThanOrEqualTo(12);

        for (Path fixture : positives) {
            byte[] bytes = Files.readAllBytes(fixture);
            CdsExportHospitalReportMessage.Parsed parsed = CdsExportHospitalReportMessage.parse(bytes);
            assertThat(parsed)
                    .as("CDS export hospital report message parser must parse %s", fixture.getFileName())
                    .isNotNull();
            assertThat(parsed.reports())
                    .as("Positive HRM fixture %s must contain at least one report", fixture.getFileName())
                    .isNotEmpty();
        }
    }

    @Test
    void shouldRejectMalformedAndXxeHrmFixtures_inCdsExportHospitalReportMessage() throws Exception {
        byte[] malformed = Files.readAllBytes(FIXTURES_DIR.resolve("fake-hrm-malformed.xml"));
        byte[] xxe = Files.readAllBytes(FIXTURES_DIR.resolve("fake-hrm-xxe.xml"));

        assertThatThrownBy(() -> CdsExportHospitalReportMessage.parse(malformed))
                .isInstanceOf(CdsExportHospitalReportMessage.Unreadable.class);
        assertThatThrownBy(() -> CdsExportHospitalReportMessage.parse(xxe))
                .isInstanceOf(CdsExportHospitalReportMessage.Unreadable.class);
    }
}
