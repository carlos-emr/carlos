/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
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
    @Autowired private RecycleBinDao recycleBinDao;

    @Test
    void shouldPreferTheOntarioMapping_overCanonicalLoincWhileIsolatingLocalCodes() {
        String code = "987654-1";
        map("PATHL7", code, code, "Canonical");
        target("QBC", code);
        assertThat(maps.findOntarioFlowsheet(code, null, true)).singleElement().satisfies(row -> assertThat(row[0]).isEqualTo("QBC"));
        assertThat(maps.findOntarioFlowsheet(code, null, false)).isEmpty();
        map("PATHL7", "987654-8", "987654-8", "Bad check digit");
        target("QXX", "987654-8");
        assertThat(maps.findOntarioFlowsheet("987654-8", null, true)).isEmpty();
        // A clinic's own PATHL7 mapping of a local code is what the mapping page saved for every
        // lab before ExcellerisON had its own type, so it still files an Ontario code that has
        // no Ontario mapping; LOINC-shaped identifiers keep to the stock dictionary rule above.
        map("PATHL7", "LOCAL", code, "Ontario _ %");
        assertThat(maps.findOntarioFlowsheet("LOCAL", null, true)).singleElement().satisfies(row -> assertThat(row[0]).isEqualTo("QBC"));
        assertThat(maps.findOntarioFlowsheet("LOCAL", null, false)).singleElement().satisfies(row -> assertThat(row[0]).isEqualTo("QBC"));
        assertThat(maps.findOntarioFlowsheet("LOCAL", "Ontario _ %", false)).hasSize(1);
        assertThat(maps.findOntarioFlowsheet("LOCAL", "Ontario %", false)).isEmpty();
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
    void shouldFileALocalCode_byTheClinicsPathl7MappingOnlyWhenNothingOntarioDecides() {
        target("QL1", "XLOC1");
        target("QL2", "XLOC2");
        map("PATHL7", "QA-LOC", "XLOC1", "QA, result");
        assertThat(maps.findOntarioFlowsheet("QA-LOC", null, false)).singleElement()
                .satisfies(row -> assertThat(row[0]).isEqualTo("QL1"));

        // Two different LOINC codes for the same local code: ambiguous, so nothing is filed.
        map("PATHL7", "QA-LOC", "XLOC2", "QA, other result");
        assertThat(maps.findOntarioFlowsheet("QA-LOC", null, false)).isEmpty();
        assertThat(maps.findOntarioFlowsheet("QA-LOC", "QA, other result", false)).singleElement()
                .satisfies(row -> assertThat(row[0]).isEqualTo("QL2"));

        // Any Ontario mapping of the code decides instead, even one without a flowsheet target.
        map("ExcellerisON", "QA-LOC", "XNONE", "QA, unrelated name");
        assertThat(maps.findOntarioFlowsheet("QA-LOC", "QA, other result", false)).isEmpty();

        // A LOINC-shaped identifier never falls back: the stock dictionary rule governs it.
        String loinc = "987654-1";
        map("PATHL7", loinc, "XLOC1", "Alias");
        assertThat(maps.findOntarioFlowsheet(loinc, null, false)).isEmpty();
    }

    @Test
    void shouldListEachUnresolvedSourceCode_includingAmbiguousCodes() {
        unfiled("QA-U1", "QA-U2", "QA-U1", "QA-M", "QA-A");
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

    @Test
    void shouldApplyTheNameRule_onlyWhenMappingByIdentifierAndName() {
        unfiled("QA-N");
        map("ExcellerisON", "QA-N", "XNAME", "A different name");
        target("QTN", "XNAME");
        assertThat(ontarioCodes(extensions.findUnmappedLabCodes(false))).doesNotContain("QA-N");
        assertThat(ontarioCodes(extensions.findUnmappedLabCodes(true))).contains("QA-N");
    }

    @Test
    void shouldKeepOfferingACode_whenOnlyTheCanonicalDictionaryKnowsIt() {
        // A reading stored without a type was not resolved when it was filed, for example because
        // its coding system was the clinic's own. The stored reading no longer says which, so the
        // code stays offered for an ExcellerisON mapping instead of disappearing.
        String canonical = "987654-1";
        unfiled(canonical, "QA-ONLY");
        map("PATHL7", canonical, canonical, "Canonical");
        target("QCAN", canonical);
        assertThat(maps.findOntarioFlowsheet(canonical, null, true)).isNotEmpty();
        assertThat(maps.findOntarioFlowsheet(canonical, null, false)).isEmpty();
        assertThat(new io.github.carlos_emr.carlos.encounter.oscarMeasurements.data.MeasurementMapConfig(maps, extensions, recycleBinDao).getUnmappedMeasurements())
                .filteredOn(code -> "ExcellerisON".equals(code.type()))
                .extracting(code -> code.identifier()).contains(canonical, "QA-ONLY");
        // Once the clinic maps it, it is no longer offered.
        map("ExcellerisON", canonical, canonical, "QA, result");
        assertThat(new io.github.carlos_emr.carlos.encounter.oscarMeasurements.data.MeasurementMapConfig(maps, extensions, recycleBinDao).getUnmappedMeasurements())
                .filteredOn(code -> "ExcellerisON".equals(code.type()))
                .extracting(code -> code.identifier()).contains("QA-ONLY").doesNotContain(canonical);
    }

    private static java.util.List<String> ontarioCodes(java.util.List<String[]> rows) {
        return rows.stream().filter(row -> row[0].equals("ExcellerisON")).map(row -> row[1]).toList();
    }

    private void unfiled(String... codes) {
        var msg = new Hl7TextMessage();
        msg.setType("ExcellerisON");
        msg.setServiceName("synthetic");
        msg.setBase64EncodedeMessage("UUE=");
        em.persist(msg);
        for (String code : codes) {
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
