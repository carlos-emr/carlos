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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.data;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.billing.CA.BC.model.BcBillingConstants;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Unit tests for sargable date parsing and SQL bound generation in {@link BillingmasterDAO}.
 *
 * @since 2026-12-25
 */
@DisplayName("BillingmasterDAO Sargable Date Unit Tests")
@Tag("unit")
@Tag("billing-bc")
class BillingmasterDaoSargableDateUnitTest {

    @Test
    void shouldParseValidIsoAndCompactDates_whenWithinMariaDbToDaysRange() {
        assertThat(BcBillingDates.parseOrNull(" 2026-03-04 "))
                .isEqualTo(LocalDate.of(2026, 3, 4));
        assertThat(BcBillingDates.parseOrNull("2024-02-29"))
                .isEqualTo(LocalDate.of(2024, 2, 29));
        assertThat(BcBillingDates.parseOrNull("0001-01-01"))
                .isEqualTo(LocalDate.of(1, 1, 1));
        assertThat(BcBillingDates.parseOrNull("9999-12-31"))
                .isEqualTo(LocalDate.of(9999, 12, 31));
        assertThat(BcBillingDates.parseOrNull(" 20260304 "))
                .isEqualTo(LocalDate.of(2026, 3, 4));
        assertThat(BcBillingDates.compactOrNull("2026-03-04")).isEqualTo("20260304");
        assertThat(BcBillingDates.compactOrNull("0001-01-01")).isEqualTo("00010101");
        assertThat(BcBillingDates.compactOrNull(" 20240229 ")).isEqualTo("20240229");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
        "   ",
        "2026-3-4",
        "2026/03/04",
        "2026-03/04",
        "2026030",
        "202603045",
        "2026030a",
        "2026030/",
        "\u0662\u0660\u0662\u0666\u0660\u0663\u0660\u0664",
        "0000-01-01",
        "00000101",
        "2026-02-30",
        "20260230",
        "2026-13-01"
    })
    void shouldReturnNull_whenDateIsMalformedYearZeroOrNonAscii(String raw) {
        assertThat(BcBillingDates.parseOrNull(raw)).isNull();
        assertThat(BcBillingDates.compactOrNull(raw)).isNull();
    }

    @ParameterizedTest
    @CsvSource({"20260105,20260105", "2026-01-05,20260105", " 2026/1/5 ,20260105", "2026-1-5,20260105",
            "2026.1.5,20260105", "2026/01/05,20260105", "2024/2/29,20240229", "2026/12/31,20261231"})
    void shouldReadATypedDate_whenYearMonthAndDayAreCertain(String typed, String compact) {
        assertThat(BcBillingDates.typedOrNull(typed)).isEqualTo(compact);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
        "   ", "260105", "26/1/5", "05012026", "1/5/2026", "5/1/26", "2026/1-5", "2026/1/", "2026/1", "2026",
        "2026/2/30", "2026-02-30", "20260230", "2025/2/29", "2026/13/1", "2026/0/5", "2026/1/0", "0000/1/5",
        "00000000", "2026 1 5", "2026/1/5 x", "2026/001/5", "tomorrow", "\u0662\u0660\u0662\u0666/1/5"
    })
    void shouldNotGuessADay_whenTheTypedTextNamesNoneForCertain(String typed) {
        assertThat(BcBillingDates.typedOrNull(typed)).isNull();
    }

    /** The first range alone serves the bills in the standard form, with no function round the column. */
    @Test
    void shouldSearchTheIndexByRanges_beforeReadingTheDates() {
        List<String> values = new ArrayList<>();
        String sql = BcBillingDates.serviceDateCondition("bm.service_date", "b.billing_date", "2026-03-04", "20260331", true, value -> {
            values.add(value);
            return "?";
        });
        assertThat(sql).startsWith(" and ((bm.service_date >= ? and bm.service_date <= ?)"
                + " or (bm.service_date >= ? and bm.service_date < ?)"
                + " or (bm.service_date >= ? and bm.service_date < ?))"
                + " and to_days(")
                .contains(" else bm.service_date end) >= to_days(?) and ")
                .endsWith(" else bm.service_date end) <= to_days(?) ");
        assertThat(values).containsExactly("20260304", "20260331", "2026", "20260", "26", "2613", "20260304", "20260331");
    }

    @Test
    void shouldCompareWithTheRequestedBoundsOnly_whenPresenceAndFormatVary() {
        List<String> values = new ArrayList<>();
        UnaryOperator<String> bind = value -> {
            values.add(value);
            return ":d" + values.size();
        };
        assertThat(BcBillingDates.serviceDateCondition("service_date", "b.billing_date", null, "  ", true, bind)).isEmpty();
        assertThat(values).isEmpty();

        assertThat(BcBillingDates.serviceDateCondition("service_date", "b.billing_date", "2026-03-04", "", false, bind))
                .startsWith(" and ((service_date >= :d1 and service_date <= :d2)")
                .endsWith(" else service_date end) > to_days(:d7) ");
        assertThat(values).startsWith("20260304", "99991231").endsWith("20260304").hasSize(7);

        values.clear();
        assertThat(BcBillingDates.serviceDateCondition("service_date", "b.billing_date", " 2026/03/04 ", " 0000-01-01 ", false, bind))
                .contains(" else service_date end) > to_days(:d9) and ")
                .endsWith(" else service_date end) < to_days(:d10) ");
        assertThat(values).startsWith("00010101", "99991231").endsWith("2026/03/04", "0000-01-01");
    }

    @Test
    void shouldBuildSargableCriteriaForServiceDatePaymentDateAndCreationDate_whenDatesAreValid() {
        BillingmasterDAO dao = new BillingmasterDAO();

        List<Object> serviceParams = new ArrayList<>();
        String serviceSql = dao.createBcCriteriaString(
                "all", "all", "all", "2026-03-01", "9999-12-31",
                false, false, false, false, "", "", serviceParams);
        assertThat(serviceSql)
                .startsWith(" and ((service_date >= ? and service_date <= ?) or ")
                .contains(" else service_date end) >= to_days(?) and ")
                .endsWith(" else service_date end) <= to_days(?) ");
        assertThat(serviceSql.chars().filter(c -> c == '?').count()).isEqualTo(serviceParams.size());
        assertThat(serviceParams).startsWith("20260301", "99991231").endsWith("20260301", "99991231");

        List<Object> paymentParams = new ArrayList<>();
        String paymentSql = dao.createBcCriteriaString(
                "all", "all", "all", "20260301", "20260331",
                false, false, false, false, BcBillingConstants.REP_PAYREF, "", paymentParams);
        assertThat(paymentSql)
                .contains("and to_days(t_payment) is not null")
                .contains("and t_payment >= ?")
                .contains("and t_payment <= ?");
        assertThat(paymentParams).containsExactly("20260301", "20260331");

        List<Object> creationParams = new ArrayList<>();
        String creationSql = dao.createBcCriteriaString(
                "all", "all", "all", "2026-03-01", "2026-03-04",
                false, false, false, false, "", "creation_date", creationParams);
        assertThat(creationSql)
                .contains("and to_days(creation_date) is not null")
                .contains("and creation_date >= ?")
                .contains("and creation_date < ?");
        assertThat(creationParams).containsExactly(
                Timestamp.valueOf(LocalDate.of(2026, 3, 1).atStartOfDay()),
                Timestamp.valueOf(LocalDate.of(2026, 3, 5).atStartOfDay()));
    }

    @Test
    void shouldFallBackToToDays_whenCriteriaDatesAreInvalidOrCreationDateAtMaxBoundary() {
        BillingmasterDAO dao = new BillingmasterDAO();

        List<Object> fallbackParams = new ArrayList<>();
        String fallbackSql = dao.createBcCriteriaString(
                "all", "all", "all", "2026/03/01", "0000-01-01",
                false, false, false, false, "", "", fallbackParams);
        assertThat(fallbackSql)
                .contains(" else service_date end) >= to_days(?)")
                .contains(" else service_date end) <= to_days(?)");
        assertThat(fallbackParams).endsWith("2026/03/01", "0000-01-01");

        List<Object> maxDateParams = new ArrayList<>();
        String maxDateSql = dao.createBcCriteriaString(
                "all", "all", "all", null, "9999-12-31",
                false, false, false, false, "", "creation_date", maxDateParams);
        assertThat(maxDateSql)
                .doesNotContain("creation_date < ?")
                .contains("to_days(creation_date) <= to_days(?)");
        assertThat(maxDateParams).containsExactly("9999-12-31");

        List<Object> blankParams = new ArrayList<>();
        String blankSql = dao.createBcCriteriaString(
                "all", "all", "all", "   ", "",
                false, false, false, false, "", "", blankParams);
        assertThat(blankSql).isEmpty();
        assertThat(blankParams).isEmpty();
    }

    @Test
    void shouldTrimStoredDateBeforeCutDayCheck_andNormalizeHyphenAndDotSeparators() {
        assertThat(BcBillingDates.storedOrNull(" 2026/1/1 ")).isNull();
        assertThat(BcBillingDates.storedOrNull(" 2026-1-2")).isNull();
        assertThat(BcBillingDates.storedOrNull(" 2026.1.3")).isNull();
        assertThat(BcBillingDates.storedOrNull(" 2026/1/5 ")).isEqualTo("20260105");

        assertThat(BcBillingDates.reportDay("2026-01-", "2026-01-15")).isEqualTo("20260115");
        assertThat(BcBillingDates.reportDay("2026.01.", "2026-01-15")).isEqualTo("20260115");
        assertThat(BcBillingDates.reportDay(" 2026-1-1 ", "2026-01-15")).isEqualTo("20260115");
        assertThat(BcBillingDates.reportDay("   ", "2026-01-15")).isEqualTo("   ");

        String sql = BcBillingDates.serviceDateCondition(
                "bm.service_date", "b.billing_date", "2026-01-01", "2026-01-31", true, value -> "?");
        assertThat(sql)
                .contains("trim(bm.service_date) <> ''")
                .contains("replace(replace(replace(trim(bm.service_date), '-', '/'), '.', '/'), '/0', '/')")
                .contains("replace(replace(replace(b.billing_date, '-', '/'), '.', '/'), '/0', '/')");
    }
}
