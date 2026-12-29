/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.dao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto;
import io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto.Column;
import io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsExportReviewException;
import io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsExportSourceCatalogue;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The columns {@code carlos-ctl import-o19} adds to live tables do not stop an export; any other
 * column does.
 *
 * <p>The packaged list is written from the current manifest and known earlier mappings with {@code mvn test
 * -Dtest=CdsExportO19ArchiveReadSupportUnitTest -Dcarlos.cdsExport.writeArchivedColumns=true}.
 */
@Tag("unit")
@Tag("cds-export")
class CdsExportO19ArchiveReadSupportUnitTest {
    private static final Path ROOT = Path.of(System.getProperty("basedir", "."));
    private static final Path MANIFEST = ROOT.resolve("debian/assets/o19-manifest/o19map_schema.json");
    private static final Path PACKAGED =
            ROOT.resolve("src/main/resources/cds-export/o19-archived-columns.json");
    private static final Path LEDGER = ROOT.resolve(
            "scripts/migration/o19/fixtures/oscar15-site/expected/adaptation-ledger.txt");
    private static final String WRITE = "carlos.cdsExport.writeArchivedColumns";
    private static final Pattern PRESERVED = Pattern.compile(
            "^ {2}(\\w+)\\.\\w+ .*; preserved as the live column (import_archived_\\w+)$");

    // o19map-11 (88fa160d) kept these originals. New imports copy the fields directly,
    // but a schema upgrade leaves existing recovery columns in place.
    private static final Map<String, List<String>> EARLIER_IMPORTS = Map.of(
            "formRourke2017", List.of("ID"),
            "formLabReq07", List.of("copy2clinician", "copyAddress", "copyFname", "copyLname",
                    "fobt_CCC", "fobt_nonCCC", "psa_free", "psa_insured", "psa_total", "psa_uninsured"));

    @Test
    void shouldPackageTheManifestColumns_forEveryTableTheImportFills() throws Exception {
        var expected = new TreeMap<String, TreeSet<String>>();
        for (var columns : manifest().values())
            columns.forEach((table, names) ->
                    expected.computeIfAbsent(table, ignored -> new TreeSet<>()).addAll(names));
        assertThat(expected).containsKeys("Facility", "ProviderPreference", "security")
                .doesNotContainKeys("formLabReq07", "formRourke2017");
        EARLIER_IMPORTS.forEach((table, names) -> expected.put(table, new TreeSet<>(names)));
        // List each archived column name on its own line so additions and removals are explicit.
        String text = expected.entrySet().stream()
                .map(table -> "  \"" + table.getKey() + "\": [\n" + table.getValue().stream()
                        .map(name -> "    \"" + name + '"').collect(Collectors.joining(",\n")) + "\n  ]")
                .collect(Collectors.joining(",\n", "{\n", "\n}\n"));
        if (Boolean.getBoolean(WRITE)) Files.writeString(PACKAGED, text, StandardCharsets.UTF_8);

        assertThat(Files.readString(PACKAGED, StandardCharsets.UTF_8))
                .as("the import manifest changed: write the list again with -D%s=true", WRITE)
                .isEqualTo(text);
    }

    @Test
    void shouldAcceptEveryColumnTheImportAdds_forBothProvincialSchemas() throws Exception {
        var manifest = manifest();
        for (var profile : CdsExportSourceCatalogue.current().profiles()) {
            var installed = new HashMap<>(profile.tables());
            var imported = new TreeMap<>(manifest.get(profile.name()));
            EARLIER_IMPORTS.forEach((table, names) -> imported.put(table, new TreeSet<>(names)));
            imported.keySet().retainAll(installed.keySet());
            assertThat(imported).hasSizeGreaterThan(60);
            imported.forEach((table, names) -> {
                for (String name : names) {
                    String column = "import_archived_" + name;
                    installed.compute(table, (key, schema) -> withColumn(schema, copied(column, 1)));
                    assertThat(CdsExportO19ArchiveReadSupport.isArchived(table, column))
                            .as("%s.%s stays out of the receipts", table, column).isTrue();
                    // The importer keeps the source's own type and encoding, whatever they are.
                    for (int kind = 0; kind < 4; kind++)
                        assertThat(CdsExportO19ArchiveReadSupport.nativeSchema(
                                        withColumn(profile.tables().get(table), copied(column, kind))))
                                .as("%s.%s", table, column).isEqualTo(profile.tables().get(table));
                }
            });
            CdsExportSourceCatalogueDao.requireReviewed(profile.tables(), installed);
        }
    }

    @Test
    void shouldAcceptThePreservedColumns_ofAnImportedClinicSchema() throws Exception {
        var ontario = profile("on");
        var installed = new HashMap<>(ontario.tables());
        int preserved = 0;
        for (String line : Files.readAllLines(LEDGER, StandardCharsets.UTF_8)) {
            var column = PRESERVED.matcher(line);
            if (!column.matches()) continue;
            preserved++;
            installed.compute(
                    column.group(1), (table, schema) -> withColumn(schema, copied(column.group(2), 0)));
        }
        assertThat(preserved).isEqualTo(22);

        CdsExportSourceCatalogueDao.requireReviewed(ontario.tables(), installed);
    }

    @Test
    void shouldAcceptThePreservedColumn_inTheSpellingOfTheSourceDump() {
        var category = profile("on").tables().get("HRMCategory");
        assertThat(CdsExportO19ArchiveReadSupport.nativeSchema(
                        withColumn(category, copied("import_archived_SENDINGFACILITYID", 1))))
                .isEqualTo(category);
    }

    @Test
    void shouldNameEveryUnknownColumn_whenTheClinicSchemaIsRefused() {
        var ontario = profile("on");
        var installed = new HashMap<>(ontario.tables());
        installed.compute("security", (table, schema) -> withColumn(schema, copied("import_archived_clinicField", 1)));
        installed.compute("Facility", (table, schema) -> withColumn(schema, copied("clinicField", 1)));
        // Preserved by the import, but on another table.
        installed.compute("drugs", (table, schema) -> withColumn(schema, copied("import_archived_eRxEnabled", 0)));
        installed.compute("Facility", (table, schema) -> withColumn(schema, copied("import_archived_integratorUrl", 1)));

        assertThat(refusal(ontario, installed))
                .contains("\"tables\":[\"Facility\",\"drugs\",\"security\"]")
                .contains("\"columns\":[\"Facility.clinicField\",\"drugs.import_archived_eRxEnabled\","
                        + "\"security.import_archived_clinicField\"]")
                .doesNotContain("integratorUrl");
    }

    @Test
    void shouldRefuseThePreservedName_whenTheColumnIsNotAPlainNullableCopy() {
        var ontario = profile("on");
        for (var column : List.of(
                new Column("import_archived_eRxEnabled", "tinyint(1)", "NO", null, null, null),
                new Column("import_archived_eRxEnabled", "tinyint(1)", "YES", null, null, "1"))) {
            var installed = new HashMap<>(ontario.tables());
            installed.compute("ProviderPreference", (table, schema) -> withColumn(schema, column));
            assertThat(refusal(ontario, installed))
                    .contains("\"tables\":[\"ProviderPreference\"]")
                    .contains("\"columns\":[\"ProviderPreference.import_archived_eRxEnabled\"]");
        }
    }

    @Test
    void shouldNameTheTable_whenAReviewedColumnIsMissing() {
        var ontario = profile("on");
        var drugs = ontario.tables().get("drugs");
        var installed = new HashMap<>(ontario.tables());
        installed.put("drugs", new CdsExportTableSchemaDto(
                "drugs", drugs.engine(), drugs.columns().subList(1, drugs.columns().size()), drugs.primaryKeyColumns()));

        assertThat(refusal(ontario, installed)).contains("\"tables\":[\"drugs\"]").contains("\"columns\":[]");
    }

    private static String refusal(
            CdsExportSourceCatalogue.Profile profile, Map<String, CdsExportTableSchemaDto> installed) {
        try (var log = LogCapture.forLogger("carlos.cds.safeTechnical")) {
            assertThatThrownBy(() -> CdsExportSourceCatalogueDao.requireReviewed(profile.tables(), installed))
                    .isInstanceOf(CdsExportReviewException.class)
                    .hasMessage("CDS_EXPORT_CLINIC_SOURCE_UNREVIEWED");
            assertThat(log.messages()).hasSize(1);
            return log.messages().getFirst();
        }
    }

    private static CdsExportSourceCatalogue.Profile profile(String province) {
        return CdsExportSourceCatalogue.current().profiles().stream()
                .filter(profile -> profile.name().equals(province)).findFirst().orElseThrow();
    }

    /** A column as the import adds it: the source's type and encoding, nullable, no expression. */
    private static Column copied(String name, int kind) {
        return switch (kind) {
            case 0 -> new Column(name, "int(10)", "YES", null, null, null);
            case 1 -> new Column(name, "varchar(255)", "YES", "latin1", "latin1_swedish_ci", null);
            case 2 -> new Column(name, "text", "YES", "utf8mb4", "utf8mb4_unicode_ci", null);
            default -> new Column(name, "datetime", "YES", null, null, null);
        };
    }

    private static CdsExportTableSchemaDto withColumn(CdsExportTableSchemaDto schema, Column column) {
        var columns = new ArrayList<>(schema.columns());
        columns.add(column);
        columns.sort(Comparator.comparing(Column::name));
        return new CdsExportTableSchemaDto(schema.table(), schema.engine(), columns, schema.primaryKeyColumns());
    }

    /**
     * The source columns of each province whose values the import does not place in a CARLOS
     * column and therefore keeps beside them: dropped, held for a ruling, or adaptive ones a dump
     * does not qualify for. A table marked {@code archive_twins: false} gets none.
     */
    private static Map<String, Map<String, TreeSet<String>>> manifest() throws Exception {
        JsonNode manifest = new ObjectMapper().readTree(Files.readString(MANIFEST, StandardCharsets.UTF_8));
        return Map.of(
                "on", preserved(manifest.required("TABLES")),
                "bc", preserved(manifest.required("PROFILES").required("bc").required("TABLES")));
    }

    private static Map<String, TreeSet<String>> preserved(JsonNode tables) {
        var result = new TreeMap<String, TreeSet<String>>();
        for (var table : tables.properties()) {
            var entry = table.getValue();
            if (!List.of("copy", "merge").contains(entry.path("class").asText())
                    || !entry.path("archive_twins").asBoolean(true)) continue;
            var names = new TreeSet<String>();
            for (String group : List.of("dropped", "held", "adaptive"))
                entry.path(group).fieldNames().forEachRemaining(names::add);
            if (!names.isEmpty()) result.put(table.getKey(), names);
        }
        return result;
    }
}
