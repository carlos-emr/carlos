/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.bc.data;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingmasterDaoIntegrationTest;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Runs {@link BcBillingDates#serviceDateCondition} against every form a service date can be stored in and
 * compares the rows with the days those texts name. {@link BcBillingDates#reportDay} has to name the same days.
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
    /** Bills whose invoice was given another date later, by a correction of its other lines. */
    private static final List<Bill> OTHER_INVOICE_DATE = List.of(new Bill("2026/1/1", "2026-03-09", "2026-01-01"),
            new Bill("2026/1/5", "2026-01-15", "2026-01-05"), new Bill("20260105", "2026-01-09", "2026-01-05"),
            new Bill("260105", "2026-01-15", "2026-01-05"), new Bill("2026/01/", "2026-02-28", null),
            new Bill("20260230", "2026-03-02", null));

    /** A service date as the column holds it, the date of its invoice, and the day that was typed. */
    private record Bill(String stored, String invoiceDate, String day) { }

    @Test
    void shouldFindTheBillsOfThePeriod_inEveryStoredForm() throws Exception {
        List<Bill> bills = Stream.of(DAYS.stream().flatMap(BcBillingDatesIntegrationTest::typed),
                NO_DAYS.stream().map(text -> new Bill(text, null, null)), OTHER_INVOICE_DATE.stream())
                .flatMap(group -> group).toList();
        try (Connection connection = DriverManager.getConnection("jdbc:h2:mem:" + UUID.randomUUID(), "sa", "")) {
            try (var statement = connection.createStatement()) {
                statement.execute("CREATE TABLE bills (id INT, service_date VARCHAR(8), billing_date DATE)");
                statement.execute("CREATE ALIAS TO_DAYS FOR '" + BillingmasterDaoIntegrationTest.class.getName() + ".toDays'");
            }
            try (var insert = connection.prepareStatement("INSERT INTO bills VALUES (?, ?, ?)")) {
                for (Bill bill : bills) {
                    insert.setInt(1, bills.indexOf(bill));
                    insert.setString(2, bill.stored());
                    insert.setString(3, bill.invoiceDate());
                    insert.executeUpdate();
                }
            }
            List<String> bounds = Stream.concat(Stream.of(""), DAYS.stream()).toList();
            for (String start : bounds) {
                for (String end : bounds) {
                    for (boolean inclusive : new boolean[]{true, false}) {
                        assertThat(find(connection, start, end, inclusive).stream().map(bills::get))
                                .as("%s to %s, inclusive %s", start, end, inclusive)
                                .containsExactlyInAnyOrderElementsOf(bills.stream()
                                        .filter(bill -> start.isEmpty() && end.isEmpty() || within(bill, start, end, inclusive))
                                        .toList());
                    }
                }
            }
        }
    }

    @Test
    void shouldNameTheDayOfTheCondition_forEveryStoredForm() {
        Stream.of(DAYS.stream().flatMap(BcBillingDatesIntegrationTest::typed),
                NO_DAYS.stream().map(text -> new Bill(text, null, null)), OTHER_INVOICE_DATE.stream())
                .flatMap(group -> group).forEach(bill ->
                        assertThat(BcBillingDates.reportDay(bill.stored(), bill.invoiceDate())).as("%s", bill)
                                .isEqualTo(bill.day() == null ? bill.stored() : bill.day().replace("-", "")));
        // An empty text is the beginning of every date, but no condition finds it.
        assertThat(BcBillingDates.reportDay("", "2026-01-05")).isEmpty();
        assertThat(BcBillingDates.reportDay("00000000", "2026-01-05")).isEqualTo("00000000");
        assertThat(BcBillingDates.reportDay(null, "2026-01-05")).isNull();
    }

    /** The day in every form Adjust Bill once stored. The column kept eight characters, the invoice the whole date. */
    private static Stream<Bill> typed(String day) {
        LocalDate date = LocalDate.parse(day);
        String compact = day.replace("-", "");
        Stream<String> fullYear = Stream.of("-", "/", ".").map(separator ->
                date.getYear() + separator + date.getMonthValue() + separator + date.getDayOfMonth())
                .filter(form -> form.length() <= 8);
        Stream<String> shortYear = date.getYear() < 1970 ? Stream.of() : Stream.of(compact.substring(2), day.substring(2),
                day.substring(2, 4) + "/" + date.getMonthValue() + "/" + date.getDayOfMonth());
        Stream<String> cut = Stream.of("uuuu/M/d", "uuuu/MM/dd", "uuuu/M/dd", "uuuu/MM/d").map(pattern ->
                StringUtils.left(date.format(DateTimeFormatter.ofPattern(pattern)), 8));
        return Stream.of(Stream.of(compact), fullYear, shortYear, cut).flatMap(forms -> forms).distinct()
                .map(form -> new Bill(form, day, day));
    }

    private static boolean within(Bill bill, String start, String end, boolean inclusive) {
        LocalDate day = bill.day() == null ? null : LocalDate.parse(bill.day());
        int margin = inclusive ? 0 : 1;
        return day != null
                && (start.isEmpty() || !day.isBefore(LocalDate.parse(start).plusDays(margin)))
                && (end.isEmpty() || !day.isAfter(LocalDate.parse(end).minusDays(margin)));
    }

    private static List<Integer> find(Connection connection, String start, String end, boolean inclusive) throws Exception {
        List<String> values = new ArrayList<>();
        String sql = "SELECT id FROM bills bm WHERE 1=1"
                + BcBillingDates.serviceDateCondition("bm.service_date", "bm.billing_date", start, end, inclusive, value -> {
                    values.add(value);
                    return "?";
                });
        try (var query = connection.prepareStatement(sql)) {
            for (int i = 0; i < values.size(); i++) {
                query.setString(i + 1, values.get(i));
            }
            List<Integer> found = new ArrayList<>();
            try (var rows = query.executeQuery()) {
                while (rows.next()) {
                    found.add(rows.getInt(1));
                }
            }
            return found;
        }
    }
}
