/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.utility;

import java.math.BigDecimal;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
class TableSortValuesUnitTest {
    @Test
    void shouldKeepNumericValuesDistinctFromIdentifiers_forBrowserSorting() {
        assertThat(TableSortValues.type(42)).isEqualTo("number");
        assertThat(TableSortValues.value(42)).isEqualTo("42");
        assertThat(TableSortValues.type(new BigDecimal("123.450"))).isEqualTo("number");
        assertThat(TableSortValues.value(new BigDecimal("123.450"))).isEqualTo("123.450");
        assertThat(TableSortValues.type("00123")).isEqualTo("text");
        assertThat(TableSortValues.value("00123")).isEqualTo("00123");
        assertThat(TableSortValues.type(null)).isEqualTo("text");
        assertThat(TableSortValues.value(null)).isEmpty();
    }

    @Test
    void shouldUseEpochMilliseconds_forDateAndTimestampKeys() {
        for (java.util.Date date : new java.util.Date[]{new java.util.Date(1_700_000_000_000L),
                new java.sql.Timestamp(1_700_000_000_000L)}) {
            assertThat(TableSortValues.type(date)).isEqualTo("date");
            assertThat(TableSortValues.value(date)).isEqualTo("1700000000000");
        }
    }

    @Test
    void shouldRecognizeReportNumbers_withoutChangingCodesOrText() {
        for (String number : new String[]{"0", "2", "10", "-2.50", "+.75", "0.1", "2.", "1e3", "2.5E-2", "1e+3", "9007199254740993"}) {
            assertThat(TableSortValues.reportKey(number)).isEqualTo(new TableSortValues.Key("number", number));
        }
        for (String text : new String[]{"00123", "02", "-02", "2 units", "<b>\"&", ".", "+", "1e", "2e+", "e2",
                "1.2.3", "12E3x", "0x20", "UN\u212aNOWN", "\u0661\u0662"}) {
            assertThat(TableSortValues.reportKey(text)).isEqualTo(new TableSortValues.Key("text", text));
        }
        for (String missing : new String[]{"", " \u00a0", "Unknown", " unKNOWN ", null}) {
            assertThat(TableSortValues.reportKey(missing).value()).isEmpty();
        }
    }

    @Test
    void shouldKeepInvalidDatesAsText_whenReportsContainInvalidDaysOrSeparators() {
        for (String text : new String[]{"2026-02-29", "02-01/1970", "02/01-1970", "1970-01/02", "02.01.1970"}) {
            assertThat(TableSortValues.dateValue(text)).isEmpty();
            assertThat(TableSortValues.reportKey(text)).isEqualTo(new TableSortValues.Key("text", text));
        }
    }

    @Test
    void shouldUseEpochMilliseconds_whenReportsReturnDatesAsStrings() {
        for (String date : new String[]{"1970-01-02", "02/01/1970", "02-01-1970", "1970-01-02 00:00:00.0"}) {
            assertThat(TableSortValues.reportKey(date)).isEqualTo(new TableSortValues.Key("date", "86400000"));
        }
        assertThat(TableSortValues.reportKey("1969-12-31T23:59:59.999").value()).isEqualTo("-1");
        assertThat(TableSortValues.dateValue(null)).isEmpty();
    }
}
