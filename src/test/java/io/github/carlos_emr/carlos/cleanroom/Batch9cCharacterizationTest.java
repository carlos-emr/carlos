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
package io.github.carlos_emr.carlos.cleanroom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import javax.xml.XMLConstants;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Pure black-box characterization tests for Track 2 Batch 9c deliverables:
 * synthetic OntarioMD HRM 1.1.2 conformance fixtures (validating against XSD 1.1.2
 * and carrying FAKE synthetic markers) and the HRM v4.3 traceability matrix.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("cleanroom")
@DisplayName("Batch 9c HRM Conformance Fixtures and Traceability Matrix Characterization")
class Batch9cCharacterizationTest {

    private static final Path FIXTURES_DIR = Path.of("src", "test", "resources", "hrm", "conformance");
    private static final Path MATRIX_PATH = Path.of(
            "docs", "security", "cleanroom", "track2-hrm", "hrm-v4.3-traceability-matrix.md");

    @Test
    void shouldProvideSyntheticPositiveConformanceFixtures_validatingAgainstHrmXsd112() throws Exception {
        assertThat(FIXTURES_DIR)
                .as("Synthetic HRM conformance fixture directory must exist")
                .isDirectory();

        List<Path> positiveFixtures;
        try (Stream<Path> stream = Files.list(FIXTURES_DIR)) {
            positiveFixtures = stream
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".xml"))
                    .filter(p -> !p.getFileName().toString().contains("invalid")
                            && !p.getFileName().toString().contains("malformed")
                            && !p.getFileName().toString().contains("xxe"))
                    .sorted()
                    .toList();
        }

        assertThat(positiveFixtures)
                .as("Conformance fixture directory must contain at least 10 positive synthetic HRM 1.1.2 XML fixtures")
                .hasSizeGreaterThanOrEqualTo(10);

        SchemaFactory factory = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);
        factory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "file,jar");
        Schema schema = factory.newSchema(getClass().getClassLoader().getResource("xsd/hrm/1.1.2/ontariomd_hrm.xsd"));

        for (Path fixture : positiveFixtures) {
            String xml = Files.readString(fixture, StandardCharsets.UTF_8);
            assertThat(xml)
                    .as("Fixture %s must contain synthetic FAKE marker", fixture.getFileName())
                    .contains("FAKE");
            assertThatCode(() -> schema.newValidator().validate(new StreamSource(fixture.toFile())))
                    .as("Positive fixture %s must validate against OntarioMD HRM 1.1.2 XSD", fixture.getFileName())
                    .doesNotThrowAnyException();
        }
    }

    @Test
    void shouldProvideHrmV43TraceabilityMatrix_coveringAllMandatoryDomains() throws IOException {
        assertThat(MATRIX_PATH)
                .as("HRM v4.3 traceability matrix must exist")
                .isRegularFile();

        String matrix = Files.readString(MATRIX_PATH, StandardCharsets.UTF_8);
        assertThat(matrix)
                .containsIgnoringCase("SFTP")
                .containsIgnoringCase("AES")
                .containsIgnoringCase("1.1.2")
                .containsIgnoringCase("CNO")
                .containsIgnoringCase("eNotification")
                .containsIgnoringCase("OSCAR 19")
                .containsIgnoringCase("CDS");
    }
}
