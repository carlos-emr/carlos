/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.temporal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import org.apache.commons.csv.CSVFormat;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@Tag("unit")
@DisplayName("Laboratory temporal field registry")
class TemporalFieldsContractUnitTest {
    private static final Path INVENTORY =
            Path.of("docs/temporal/7177/CARLOS-2026.08-temporal-fields.csv");

    @ParameterizedTest
    @ValueSource(strings = {"ON", "BC"})
    void shouldCoverEveryPilotColumnOnce_inEachProvincialInventory(String province) throws IOException {
        Set<String> actual = new HashSet<>();
        for (TemporalFields field : TemporalFields.values()) {
            String prefix = field.table() + ".";
            assertTrue(actual.add(prefix + field.column()), field::name);
            field.precisionColumn().ifPresent(column -> assertTrue(actual.add(prefix + column), field::name));
        }

        Set<String> expected = new HashSet<>();
        var format = CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true).get();
        try (var reader = Files.newBufferedReader(INVENTORY, StandardCharsets.UTF_8);
                var records = format.parse(reader)) {
            for (var row : records) {
                if (province.equals(row.get("province")) && "pilot".equals(row.get("proposed_track"))) {
                    String key = row.get("table") + "." + row.get("column");
                    assertTrue(expected.add(key), key);
                    assertEquals("id", row.get("primary_key"), key);
                    assertEquals(key.endsWith("Precision") ? "NO" : "YES", row.get("nullable"), key);
                }
            }
        }
        assertEquals(expected, actual, province);
    }

    @Test
    void shouldKeepSourcePrecision_pairedWithItsOwnEvent() {
        for (TemporalFields field : TemporalFields.values()) {
            switch (field) {
                case CDS_COLLECTION -> assertPair(field, "collection");
                case CDS_REQUISITION -> assertPair(field, "requisition");
                case REPORT_SORT_KEY -> assertProjection(field, "hl7TextInfo", "obr_date");
                case OBSERVATION -> assertProjection(field, "measurements", "dateObserved");
                case ARCHIVED_OBSERVATION -> assertProjection(field, "measurementsDeleted", "dateObserved");
            }
        }
    }

    private static void assertProjection(TemporalFields field, String table, String column) {
        assertEquals(table, field.table());
        assertEquals(column, field.column());
        assertTrue(field.precisionColumn().isEmpty(), field::name);
    }

    private static void assertPair(TemporalFields field, String event) {
        assertEquals("cds_laboratory_result", field.table());
        assertEquals(event + "Date", field.column());
        assertEquals(event + "Precision", field.precisionColumn().orElseThrow());
    }
}
