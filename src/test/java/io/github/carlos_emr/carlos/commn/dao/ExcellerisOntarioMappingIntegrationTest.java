/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.*;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("integration")
@Tag("dao")
class ExcellerisOntarioMappingIntegrationTest extends CarlosTestBase {
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager em;
    @Autowired private MeasurementMapDao maps;
    @Autowired private MeasurementsExtDao extensions;

    @Test
    void prefersOntarioMappingToCanonicalLoincAndIsolatesLocalCodes() {
        String code = "987654-1";
        map("PATHL7", code, code, "Canonical");
        target("QBC", code);
        assertThat(maps.findOntarioFlowsheet(code, null, true)).singleElement().satisfies(row -> assertThat(row[0]).isEqualTo("QBC"));
        assertThat(maps.findOntarioFlowsheet(code, null, false)).isEmpty();
        map("PATHL7", "987654-8", "987654-8", "Bad check digit");
        target("QXX", "987654-8");
        assertThat(maps.findOntarioFlowsheet("987654-8", null, true)).isEmpty();
        map("PATHL7", "LOCAL", code, "Ontario _ %");
        assertThat(maps.findOntarioFlowsheet("LOCAL", null, true)).isEmpty();
        map("ExcellerisON", code, "XONT", "Ontario _ %");
        target("QON", "XONT");
        assertThat(maps.findOntarioFlowsheet(code, "Ontario _ %", true)).singleElement().satisfies(row -> assertThat(row[0]).isEqualTo("QON"));
        assertThat(maps.findOntarioFlowsheet(code, "Ontario %", true)).isEmpty();
        assertThat(maps.findMeasurements("FLOWSHEET", code, "%")).isNotEmpty().allSatisfy(row ->
                assertThat(((MeasurementMap) row[0]).getLabType()).isNotEqualTo("ExcellerisON"));
        target("QOD", "XONT");
        assertThat(maps.findOntarioFlowsheet(code, null, true)).isEmpty();
    }

    @Test
    void listsEachUnresolvedSourceCodeAndNameIncludingAmbiguousCodes() {
        var msg = new Hl7TextMessage();
        msg.setType("ExcellerisON");
        msg.setServiceName("synthetic");
        msg.setBase64EncodedeMessage("UUE=");
        em.persist(msg);
        for (String code : new String[]{"QA-U1", "QA-U2", "QA-U1", "QA-M", "QA-A"}) {
            var measurement = new Measurement();
            measurement.setType("");
            measurement.setDemographicId(1);
            measurement.setProviderNo("0");
            measurement.setMeasuringInstruction("");
            em.persist(measurement);
            ext(measurement, "lab_no", msg.getId().toString());
            ext(measurement, "identifier", code);
            ext(measurement, "name", "QA, result");
        }
        map("PATHL7", "QA-U2", "XTEST", "QA, result");
        map("ExcellerisON", "QA-M", "XTEST", "QA, result");
        map("ExcellerisON", "QA-A", "XTEST", "QA, result");
        map("ExcellerisON", "QA-A", "XALT", "QA, result");
        target("QT1", "XTEST");
        for (boolean byName : new boolean[]{false, true}) {
            assertThat(extensions.findUnmappedLabCodes(byName)).filteredOn(row -> row[0].equals("ExcellerisON"))
                    .extracting(row -> row[1]).containsExactlyInAnyOrder("QA-U1", "QA-U2", "QA-A");
        }
    }

    private void ext(Measurement m, String key, String value) {
        var row = new MeasurementsExt(m.getId());
        row.setKeyVal(key);
        row.setVal(value);
        em.persist(row);
    }

    private void target(String identifier, String loinc) {
        var type = new MeasurementType();
        type.setType(identifier);
        type.setTypeDisplayName(identifier);
        type.setMeasuringInstruction("Synthetic instruction");
        type.setTypeDescription("Synthetic");
        type.setValidation("1");
        em.persist(type);
        map("FLOWSHEET", identifier, loinc, "QA target");
    }

    private void map(String source, String identifier, String loinc, String name) {
        var mapping = new MeasurementMap();
        mapping.setLabType(source);
        mapping.setIdentCode(identifier);
        mapping.setLoincCode(loinc);
        mapping.setName(name);
        em.persist(mapping);
    }
}
