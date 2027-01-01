/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.decisionSupport;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.decisionSupport.model.DSGuidelineFactory;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Check the requested paths before the loader can catch and skip a missing resource. */
@Tag("unit")
@Tag("billing")
class BillingGuidelinesUnitTest extends CarlosUnitTestBase {
    private static final String DIRECTORY = "oscar/oscarBilling/ca/decisionSupport/";

    @Test
    void shouldRequestNoBundledGuidelines_whenBillingInBc() {
        assertThat(BillingGuidelines.populateFileList("BC", new Properties())).isEmpty();
    }

    @Test
    void shouldLoadOnlyTheFiveRemainingGuidelines_whenBillingInOntario() throws Exception {
        var files = BillingGuidelines.populateFileList("ON", new Properties());
        assertThat(files).containsOnlyKeys(
                DIRECTORY + "ONA003A.xml", DIRECTORY + "ONK017A.xml", DIRECTORY + "ONK130A.xml",
                DIRECTORY + "ONK131A.xml", DIRECTORY + "ONK132A.xml");

        var factory = new DSGuidelineFactory();
        for (String path : files.keySet()) {
            assertThat(files.get(path)).as("Classpath resource %s", path).isTrue();
            try (var input = getClass().getClassLoader().getResourceAsStream(path)) {
                assertThat(input).as(path).isNotNull();
                var guideline = factory.createGuidelineFromXml(new String(input.readAllBytes(), StandardCharsets.UTF_8));
                assertThat(guideline.getConsequences()).as(path).isNotEmpty();
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"BC", "ON"})
    void shouldIncludeClinicGuidelines_whenExternalFilesAreConfigured(String province) {
        var properties = new Properties();
        properties.setProperty("decision_support_dir", "clinic");
        properties.setProperty("decision_support_files", "first.xml,second.xml");

        var files = BillingGuidelines.populateFileList(province, properties);
        assertThat(files).containsAllEntriesOf(BillingGuidelines.populateFileList(province, new Properties()))
                .containsEntry("clinic/first.xml", false)
                .containsEntry("clinic/second.xml", false);
    }
}
