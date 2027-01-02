/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.cdsimport.service;

import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportImmunizationFieldReconcilerUnitTest;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.prevention.PreventionData;
import io.github.carlos_emr.carlos.prevention.PreventionDisplayConfig;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Map;
import java.util.LinkedHashMap;
import java.lang.reflect.Field;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.test.util.ReflectionTestUtils;
import static org.assertj.core.api.Assertions.*;

/** Each accepted schema type survives a real write and is recognized by the native page configuration. */
@Tag("integration")
@Isolated("PreventionDisplayConfig is a legacy static catalogue")
@org.springframework.test.context.ActiveProfiles("cds-immunization-projection-fixture")
@org.springframework.test.context.ContextConfiguration(
        classes = CdsImmunizationProjectionIntegrationTest.CvcConfiguration.class,
        inheritLocations = false)
class CdsImmunizationProjectionIntegrationTest extends CarlosTestBase {
    @org.springframework.context.annotation.Profile("cds-immunization-projection-fixture")
    @org.springframework.context.annotation.Configuration(proxyBeanMethods = false)
    @org.springframework.context.annotation.ImportResource("classpath:test-context-full.xml")
    static class CvcConfiguration {
        @org.springframework.context.annotation.Bean
        io.github.carlos_emr.carlos.managers.LookupListManager lookupListManager() {
            return new io.github.carlos_emr.carlos.managers.LookupListManager();
        }

        @org.springframework.context.annotation.Bean
        io.github.carlos_emr.carlos.managers.CanadianVaccineCatalogueManager cvcManager() {
            // Use the release's actual no-argument bean and field injection path.
            return new io.github.carlos_emr.carlos.managers.CanadianVaccineCatalogueManager();
        }

        @org.springframework.context.annotation.Bean
        io.github.carlos_emr.carlos.managers.DHIRSubmissionManager dhirSubmissionManager() {
            // PreventionData asks it whether a dose was sent to the registry: none of these was.
            return org.mockito.Mockito.mock(io.github.carlos_emr.carlos.managers.DHIRSubmissionManager.class);
        }
    }

    @TempDir Path directory;

    @Autowired
    @Qualifier("preventionDao")
    private PreventionDao preventions;

    @Autowired private PreventionExtDao extensions;
    @Autowired private PartialDateDao dates;
    @Autowired private CVCMappingDao mappings;
    @Autowired private CVCImmunizationDao vaccines;

    @Autowired
    private io.github.carlos_emr.carlos.managers.CanadianVaccineCatalogueManager catalogue;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @ParameterizedTest
    @CsvSource({
        "Tdap,,unused,Local booster",
        "Tdap,123,Generic Tdap,Local booster",
        "Tdap,456,Tdap,Local booster",
        "DTaP,456,DTaP,DTaP"
    })
    void shouldStoreRecognizedType_whenImportedPreferenceNeedsACatalogueMatch(
            String type, String catalogueId, String picklist, String expected) throws Exception {
        try (var _ = new NativeCatalogueScope(true)) {
            Path configured = directory.resolve("preventions.xml");
            java.nio.file.Files.writeString(configured,
                    "<preventions><item name='Local booster' healthCanadaType='Tdap' layout='injection'/>"
                            + "<item name='OtherA' healthCanadaType='' layout='injection'/></preventions>");
            io.github.carlos_emr.CarlosProperties.getInstance()
                    .setProperty("PREVENTION_ITEMS", configured.toString());
            var preference = new io.github.carlos_emr.carlos.commn.model.CVCMapping();
            preference.setOscarName("Local booster");
            preference.setCvcSnomedId("123");
            preference.setPreferCVC(true);
            mappings.persist(preference);
            if (catalogueId != null) {
                var vaccine = new io.github.carlos_emr.carlos.commn.model.CVCImmunization();
                vaccine.setSnomedConceptId(catalogueId);
                vaccine.setPicklistName(picklist);
                vaccine.setGeneric(true);
                vaccines.persist(vaccine);
            }
            entityManager.flush();
            entityManager.clear();

            var normalization = new CdsClinicalNormalizationService(new CdsFieldParser());
            var writer = new CdsImmunizationPersister(
                    preventions, extensions, normalization, ZoneId.systemDefault().getId(),
                    configured.toString(), mappings, vaccines);
            var source = normalization.immunization(CdsClinicalFixture.record(
                    directory, "Immunizations", Map.of("ImmunizationName", "Synthetic vaccine",
                            "ImmunizationType", type, "Date/YearOnly", "2019", "RefusedFlag/ynIndicatorsimple", "N")));
            assertThat(source.nativeType()).isNull();
            writer.validate(source);
            var receipt = writer.write(974235, "999998", source);
            assertThat(receipt).containsKey("preventionsExt#comments").doesNotContainKey("partial_date#date");
            entityManager.flush();
            entityManager.clear();

            var stored = preventions.find(Integer.parseInt(receipt.get("preventions")));
            assertThat(stored.getPreventionType()).isEqualTo(expected);
            CdsExportImmunizationFieldReconcilerUnitTest.assertReexportable(
                    directory, source, stored.getPreventionType(), java.nio.file.Files.readString(configured),
                    picklist, catalogueId);
            var display = PreventionDisplayConfig.getInstance();
            assertThat(display.getPrevention(stored.getPreventionType())).containsEntry("name", expected);
            assertThat(display.getPreventions()).extracting(item -> item.get("name")).containsOnlyOnce(expected);
        }
    }

    private static final String YEAR_NOTE =
            "Imported date was year-only: 2019. January 1 is a placeholder; the exact date is unknown.";
    private static final String MONTH_NOTE =
            "Imported date was year and month only: 2019-05. The first day of the month is a placeholder;"
                    + " the exact date is unknown.";

    static java.util.stream.Stream<Arguments> preventionDates() {
        String annotated = "Source notes\n" + YEAR_NOTE;
        return java.util.stream.Stream.of(
                Arguments.of("YearOnly", "2019", "YEAR", "2019-01-01", "Source notes", annotated),
                Arguments.of("YearOnly", "2019", "YEAR", "2019-01-01", annotated, annotated),
                Arguments.of("YearOnly", "2019", "YEAR", "2019-01-01", "", YEAR_NOTE),
                Arguments.of("YearMonth", "2019-05", "MONTH", "2019-05-01", null, MONTH_NOTE),
                Arguments.of("FullDate", "2019-01-01", "FULL_DATE", "2019-01-01", "Source notes", "Source notes"));
    }

    @ParameterizedTest
    @MethodSource("preventionDates")
    void shouldOpenWithAnEditableDateAndOneNote_whenTheSourceGivesOnlyAYearOrMonth(
            String branch, String original, String precision, String day, String notes, String expected)
            throws Exception {
        try (var _ = new NativeCatalogueScope(true); var _ = new PreventionReaderScope()) {
            var normalization = new CdsClinicalNormalizationService(new CdsFieldParser());
            var writer = new CdsImmunizationPersister(
                    preventions, extensions, normalization, ZoneId.systemDefault().getId());
            var fields = new LinkedHashMap<>(Map.of(
                    "ImmunizationName", "Synthetic vaccine", "ImmunizationType", "Td",
                    "Date/" + branch, original, "RefusedFlag/ynIndicatorsimple", "N"));
            if (notes != null) fields.put("Notes", notes);
            var immunization = CdsClinicalFixture.record(directory, "Immunizations", fields);
            var receipt = writer.write(974235, "999998", immunization);
            assertThat(receipt).containsKey("preventionsExt#comments").doesNotContainKey("partial_date#date");
            entityManager.flush();
            entityManager.clear();

            String id = receipt.get("preventions");
            assertThat(dates.getFormat(PartialDate.PREVENTION, Integer.valueOf(id),
                    PartialDate.PREVENTION_PREVENTIONDATE)).isNull();
            assertThat(PreventionData.getPreventionById(id))
                    .containsEntry("cds_imported", true)
                    .containsEntry("preventionDate", day + " 00:00");
            assertThat(extensions.getPreventionExt(Integer.valueOf(id)))
                    .containsEntry("cdsDateOriginal", original)
                    .containsEntry("cdsDatePrecision", precision)
                    .containsEntry("comments", expected);
        }
    }

    @Test
    void shouldReadBackConfiguredTypesAndSourceNames_forEverySchemaImmunizationType()
            throws Exception {
        try (var _ = new NativeCatalogueScope(true)) {
            readBackConfiguredTypesAndSourceNames();
        }
    }

    private void readBackConfiguredTypesAndSourceNames() throws Exception {
        var factory =
                io.github.carlos_emr.carlos.utility.XmlUtils.createSecureDocumentBuilderFactory();
        factory.setNamespaceAware(true);
        var parser = factory.newDocumentBuilder();
        var types = new ArrayList<String>();
        try (var input =
                getClass()
                        .getResourceAsStream(
                                "/cds-import/schema/EMR_Data_Migration_Schema_DT.xsd")) {
            var schema = parser.parse(input);
            var definitions =
                    schema.getElementsByTagNameNS("http://www.w3.org/2001/XMLSchema", "simpleType");
            for (int i = 0; i < definitions.getLength(); i++) {
                var definition = (org.w3c.dom.Element) definitions.item(i);
                if (!"immunizationType".equals(definition.getAttribute("name"))) continue;
                var values =
                        definition.getElementsByTagNameNS(
                                "http://www.w3.org/2001/XMLSchema", "enumeration");
                for (int j = 0; j < values.getLength(); j++)
                    types.add(((org.w3c.dom.Element) values.item(j)).getAttribute("value"));
            }
        }
        assertThat(types).hasSizeGreaterThan(20);
        types.add("unmapped source type");
        var normalization = new CdsClinicalNormalizationService(new CdsFieldParser());
        var writer =
                new CdsImmunizationPersister(
                        preventions,
                        extensions,
                        normalization,
                        ZoneId.systemDefault().getId(),
                        "classpath:oscar/prevention/PreventionItems.xml",
                        mappings,
                        vaccines);
        var display = PreventionDisplayConfig.getInstance();
        display.loadPreventions();
        for (String type : types) {
            var source =
                    normalization.immunization(
                            CdsClinicalFixture.record(
                                    directory,
                                    "Immunizations",
                                    Map.of(
                                            "ImmunizationName",
                                            "Synthetic product café",
                                            "ImmunizationType",
                                            type,
                                            "RefusedFlag/ynIndicatorsimple",
                                            "N")));
            writer.validate(source);
            var receipt = writer.write(974235, "999998", source);
            int id = Integer.parseInt(receipt.get("preventions"));
            entityManager.flush();
            entityManager.clear();
            var stored = preventions.find(id);
            assertThat(display.getPrevention(stored.getPreventionType()))
                    .as("Native page recognizes %s", type)
                    .isNotNull();
            assertThat(extensions.getPreventionExt(id))
                    .containsEntry("cdsName", "Synthetic product café")
                    .containsEntry("cdsType", type);
        }
    }

    @Test
    void shouldNameTheImportedVaccineWhereItIsRead_withoutChangingWhatIsExported() throws Exception {
        try (var _ = new NativeCatalogueScope(true); var _ = new PreventionReaderScope()) {
            var normalization = new CdsClinicalNormalizationService(new CdsFieldParser());
            var writer = new CdsImmunizationPersister(
                    preventions, extensions, normalization, ZoneId.systemDefault().getId(),
                    "classpath:oscar/prevention/PreventionItems.xml", mappings, vaccines);
            // Rotavirus is a CDS type the shipped prevention list does not know.
            var source = normalization.immunization(CdsClinicalFixture.record(
                    directory, "Immunizations", Map.of("ImmunizationName", "FAKE Rotarix",
                            "ImmunizationType", "ROT", "Date/FullDate", "2024-05-11",
                            "RefusedFlag/ynIndicatorsimple", "N")));
            writer.validate(source);
            String id = writer.write(974235, "999998", source).get("preventions");
            entityManager.flush();
            entityManager.clear();

            assertThat(preventions.find(Integer.parseInt(id)).getPreventionType()).isEqualTo("OtherA");
            assertThat(PreventionData.getPreventionKeyValues(id)).containsEntry("name", "FAKE Rotarix");
            assertThat(PreventionData.getPreventionById(id)).containsEntry("name", "FAKE Rotarix")
                    .extractingByKey("summary").asString().contains("\nName: FAKE Rotarix");
            // The exporter refuses a row whose name and cdsName are both stored.
            assertThat(extensions.getPreventionExt(Integer.valueOf(id)))
                    .containsEntry("cdsName", "FAKE Rotarix").doesNotContainKey("name");
            try (var items = getClass().getResourceAsStream("/oscar/prevention/PreventionItems.xml")) {
                CdsExportImmunizationFieldReconcilerUnitTest.assertReexportable(directory, source, "OtherA",
                        new String(items.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8), null, null);
            }
        }
    }

    @Test
    void shouldUseCurrentCatalogue_andRestoreDelegatesAfterAnEarlierContext() throws Exception {
        try (var _ = new NativeCatalogueScope(false)) {
            var stale =
                    org.mockito.Mockito.mock(
                            CVCMappingDao.class,
                            call -> {
                                throw new IllegalStateException(
                                        "Previous test application context is closed");
                            });
            field("cvcMapping").set(null, stale);
            try (var _ = new NativeCatalogueScope(true)) {
                var display = PreventionDisplayConfig.getInstance();
                display.loadPreventions();
                assertThat(display.getPrevention("BCG"))
                        .as("Native catalogue uses current context")
                        .isNotNull();
            }
            assertThat(field("cvcMapping").get(null)).isSameAs(stale);
        }
    }

    private static Field field(String name) throws Exception {
        var field = PreventionDisplayConfig.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    /** The prevention screens and the printout read through static DAOs that can belong to another test context. */
    private final class PreventionReaderScope implements AutoCloseable {
        private final Map<String, Object> previous = new LinkedHashMap<>();

        private PreventionReaderScope() {
            Map.of("preventionDao", preventions, "preventionExtDao", extensions, "partialDateDao", dates)
                    .forEach((name, current) -> {
                        previous.put(name, ReflectionTestUtils.getField(PreventionData.class, name));
                        ReflectionTestUtils.setField(PreventionData.class, name, current);
                    });
        }

        @Override
        public void close() {
            previous.forEach((name, dao) -> ReflectionTestUtils.setField(PreventionData.class, name, dao));
        }
    }

    private final class NativeCatalogueScope implements AutoCloseable {
        private final Map<Field, Object> previous = new LinkedHashMap<>();
        private final String previousItems;

        private NativeCatalogueScope(boolean bindCurrent) throws Exception {
            for (String name :
                    new String[] {
                        "cvcMapping", "cvcImmunizationDao", "cvcManager", "preventionDisplayConfig"
                    }) {
                var field = field(name);
                previous.put(field, field.get(null));
            }
            previousItems =
                    io.github.carlos_emr.CarlosProperties.getInstance()
                            .getProperty("PREVENTION_ITEMS");
            if (bindCurrent) {
                field("cvcMapping").set(null, mappings);
                field("cvcImmunizationDao").set(null, vaccines);
                field("cvcManager").set(null, catalogue);
                var constructor = PreventionDisplayConfig.class.getDeclaredConstructor();
                constructor.setAccessible(true);
                field("preventionDisplayConfig").set(null, constructor.newInstance());
                io.github.carlos_emr.CarlosProperties.getInstance()
                        .setProperty(
                                "PREVENTION_ITEMS",
                                "classpath:oscar/prevention/PreventionItems.xml");
            }
        }

        @Override
        public void close() throws Exception {
            for (var entry : previous.entrySet()) entry.getKey().set(null, entry.getValue());
            var properties = io.github.carlos_emr.CarlosProperties.getInstance();
            if (previousItems == null) properties.remove("PREVENTION_ITEMS");
            else properties.setProperty("PREVENTION_ITEMS", previousItems);
        }
    }
}
