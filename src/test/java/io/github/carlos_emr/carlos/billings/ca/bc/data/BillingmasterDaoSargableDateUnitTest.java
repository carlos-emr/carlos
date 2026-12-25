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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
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
        assertThat(BillingmasterDAO.parseLocalDateOrNull(" 2026-03-04 "))
                .isEqualTo(LocalDate.of(2026, 3, 4));
        assertThat(BillingmasterDAO.parseLocalDateOrNull("2024-02-29"))
                .isEqualTo(LocalDate.of(2024, 2, 29));
        assertThat(BillingmasterDAO.parseLocalDateOrNull("0001-01-01"))
                .isEqualTo(LocalDate.of(1, 1, 1));
        assertThat(BillingmasterDAO.parseLocalDateOrNull("9999-12-31"))
                .isEqualTo(LocalDate.of(9999, 12, 31));
        assertThat(BillingmasterDAO.parseLocalDateOrNull(" 20260304 "))
                .isEqualTo(LocalDate.of(2026, 3, 4));
        assertThat(BillingmasterDAO.toYyyyMmDdOrNull("2026-03-04")).isEqualTo("20260304");
        assertThat(BillingmasterDAO.toYyyyMmDdOrNull("0001-01-01")).isEqualTo("00010101");
        assertThat(BillingmasterDAO.formatYyyyMmDd(LocalDate.of(2026, 3, 4))).isEqualTo("20260304");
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
        assertThat(BillingmasterDAO.parseLocalDateOrNull(raw)).isNull();
        assertThat(BillingmasterDAO.toYyyyMmDdOrNull(raw)).isNull();
    }

    @Test
    void shouldAppendSargableOrFallbackServiceDateBounds_whenPresenceAndFormatVary() {
        StringBuilder absent = new StringBuilder();
        assertThat(BillingmasterDAO.appendServiceDateBound(absent, false, "2026-03-04", true)).isNull();
        assertThat(absent.toString()).isEmpty();

        StringBuilder lowerSargable = new StringBuilder();
        assertThat(BillingmasterDAO.appendServiceDateBound(lowerSargable, true, "2026-03-04", true))
                .isEqualTo("20260304");
        assertThat(lowerSargable.toString()).isEqualTo(" and bm.service_date > :startDate ");

        StringBuilder upperSargable = new StringBuilder();
        assertThat(BillingmasterDAO.appendServiceDateBound(upperSargable, true, "20260304", false))
                .isEqualTo("20260304");
        assertThat(upperSargable.toString())
                .isEqualTo(" and bm.service_date >= '00010101' and bm.service_date < :endDate ");

        StringBuilder lowerFallback = new StringBuilder();
        assertThat(BillingmasterDAO.appendServiceDateBound(lowerFallback, true, " 2026/03/04 ", true))
                .isEqualTo("2026/03/04");
        assertThat(lowerFallback.toString()).isEqualTo(" and ( to_days(service_date) > to_days(:startDate)) ");

        StringBuilder upperFallback = new StringBuilder();
        assertThat(BillingmasterDAO.appendServiceDateBound(upperFallback, true, " 0000-01-01 ", false))
                .isEqualTo("0000-01-01");
        assertThat(upperFallback.toString()).isEqualTo(" and ( to_days(service_date) < to_days(:endDate)) ");
    }

    @Test
    void shouldBuildSargableCriteriaForServiceDatePaymentDateAndCreationDate_whenDatesAreValid() {
        BillingmasterDAO dao = new BillingmasterDAO();

        List<Object> serviceParams = new ArrayList<>();
        String serviceSql = dao.createBcCriteriaString(
                "all", "all", "all", "2026-03-01", "9999-12-31",
                false, false, false, false, "", "", serviceParams);
        assertThat(serviceSql)
                .contains("and service_date >= ?")
                .contains("and service_date >= '00010101' and service_date <= ?");
        assertThat(serviceParams).containsExactly("20260301", "99991231");

        List<Object> paymentParams = new ArrayList<>();
        String paymentSql = dao.createBcCriteriaString(
                "all", "all", "all", "20260301", "20260331",
                false, false, false, false, BcBillingConstants.REP_PAYREF, "", paymentParams);
        assertThat(paymentSql)
                .contains("and t_payment >= ?")
                .contains("and t_payment >= '00010101' and t_payment <= ?");
        assertThat(paymentParams).containsExactly("20260301", "20260331");

        List<Object> creationParams = new ArrayList<>();
        String creationSql = dao.createBcCriteriaString(
                "all", "all", "all", "2026-03-01", "2026-03-04",
                false, false, false, false, "", "creation_date", creationParams);
        assertThat(creationSql)
                .contains("and creation_date >= ?")
                .contains("and creation_date >= '0001-01-01 00:00:00' and creation_date < ?");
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
                .contains("to_days(service_date) >= to_days(?)")
                .contains("to_days(service_date) <= to_days(?)");
        assertThat(fallbackParams).containsExactly("2026/03/01", "0000-01-01");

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
}
