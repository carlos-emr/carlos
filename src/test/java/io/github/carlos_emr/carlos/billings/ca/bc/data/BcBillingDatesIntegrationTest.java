/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.bc.data;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingmasterDaoIntegrationTest;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Runs {@link BcBillingDates#serviceDateCondition} against every form a service date can be stored in and
 * compares the rows with the days those texts name.
 */
@DisplayName("BC service date condition")
@Tag("integration")
@Tag("dao")
@Tag("billing-bc")
class BcBillingDatesIntegrationTest {
    private static final List<String> DAYS = List.of("1969-12-31", "1970-01-01", "1999-12-31", "2000-01-01",
            "2001-10-09", "2012-12-31", "2013-01-01", "2019-06-30", "2020-01-02", "2020-12-31", "2025-12-31",
            "2026-01-05", "2026-02-28", "2026-12-31", "2027-01-01", "2069-11-30");
    private static final List<String> NO_DAYS = List.of("", "00000000", "20260230", "26/2/30", "20260900", "1/5/2026",
            "2026", "2026/1/", "2026/01/", "260230", "unknown");

    @Test
    void shouldFindTheBillsOfThePeriod_inEveryStoredForm() throws Exception {
        List<String> stored = Stream.concat(DAYS.stream().flatMap(BcBillingDatesIntegrationTest::forms), NO_DAYS.stream()).toList();
        try (Connection connection = DriverManager.getConnection("jdbc:h2:mem:" + UUID.randomUUID(), "sa", "")) {
            try (var statement = connection.createStatement()) {
                statement.execute("CREATE TABLE billingmaster (service_date VARCHAR(8))");
                statement.execute("CREATE ALIAS TO_DAYS FOR '" + BillingmasterDaoIntegrationTest.class.getName() + ".toDays'");
            }
            try (var insert = connection.prepareStatement("INSERT INTO billingmaster VALUES (?)")) {
                for (String date : stored) {
                    insert.setString(1, date);
                    insert.executeUpdate();
                }
            }
            List<String> bounds = Stream.concat(Stream.of(""), DAYS.stream()).toList();
            for (String start : bounds) {
                for (String end : bounds) {
                    for (boolean inclusive : new boolean[]{true, false}) {
                        assertThat(find(connection, start, end, inclusive)).as("%s to %s, inclusive %s", start, end, inclusive)
                                .containsExactlyInAnyOrderElementsOf(stored.stream()
                                        .filter(date -> start.isEmpty() && end.isEmpty() || within(date, start, end, inclusive))
                                        .toList());
                    }
                }
            }
        }
    }

    private static Stream<String> forms(String day) {
        LocalDate date = LocalDate.parse(day);
        String compact = day.replace("-", "");
        Stream<String> fullYear = Stream.of("-", "/", ".").map(separator ->
                date.getYear() + separator + date.getMonthValue() + separator + date.getDayOfMonth());
        Stream<String> shortYear = date.getYear() < 1970 ? Stream.of() : Stream.of(compact.substring(2), day.substring(2),
                day.substring(2, 4) + "/" + date.getMonthValue() + "/" + date.getDayOfMonth());
        // The column holds eight characters.
        return Stream.concat(Stream.of(compact), Stream.concat(fullYear, shortYear)).filter(form -> form.length() <= 8);
    }

    private static boolean within(String stored, String start, String end, boolean inclusive) {
        Long day = BillingmasterDaoIntegrationTest.toDays(stored);
        long margin = inclusive ? 0 : 1;
        return day != null
                && (start.isEmpty() || day >= LocalDate.parse(start).toEpochDay() + margin)
                && (end.isEmpty() || day <= LocalDate.parse(end).toEpochDay() - margin);
    }

    private static List<String> find(Connection connection, String start, String end, boolean inclusive) throws Exception {
        List<String> values = new ArrayList<>();
        String sql = "SELECT service_date FROM billingmaster bm WHERE 1=1"
                + BcBillingDates.serviceDateCondition("bm.service_date", start, end, inclusive, value -> {
                    values.add(value);
                    return "?";
                });
        try (var query = connection.prepareStatement(sql)) {
            for (int i = 0; i < values.size(); i++) {
                query.setString(i + 1, values.get(i));
            }
            List<String> found = new ArrayList<>();
            try (var rows = query.executeQuery()) {
                while (rows.next()) {
                    found.add(rows.getString(1));
                }
            }
            return found;
        }
    }
}
