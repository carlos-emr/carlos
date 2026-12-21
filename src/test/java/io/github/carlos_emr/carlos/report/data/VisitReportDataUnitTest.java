/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.List;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Pins how the visit report turns grouped visit-type rows into its six counters.
 *
 * @since 2026-12-10
 */
@Tag("unit")
@Tag("billing")
@DisplayName("VisitReportData visit counts")
class VisitReportDataUnitTest extends CarlosUnitTestBase {

    private String savedNewBilling;

    @BeforeEach
    void rememberBillingMode() {
        savedNewBilling = CarlosProperties.getInstance().getProperty("isNewONbilling");
    }

    @AfterEach
    void restoreBillingMode() {
        if (savedNewBilling == null) {
            CarlosProperties.getInstance().remove("isNewONbilling");
        } else {
            CarlosProperties.getInstance().setProperty("isNewONbilling", savedNewBilling);
        }
    }

    private VisitReportData report() {
        VisitReportData data = new VisitReportData();
        data.setProviderNo("999998");
        data.setDateBegin("2026-01-01");
        data.setDateEnd("2026-01-31");
        return data;
    }

    private static List<Object[]> rows() {
        return Arrays.asList(new Object[]{null, 3L}, new Object[]{"02", 5L}, new Object[]{"  ", 1L});
    }

    @Test
    @DisplayName("should count creator visits from ontario claims when new billing is on")
    void shouldCountCreatorVisits_whenNewBillingOn() {
        CarlosProperties.getInstance().setProperty("isNewONbilling", "true");
        BillingONCHeader1Dao dao = createAndRegisterMock(BillingONCHeader1Dao.class);
        when(dao.countBillingVisitsByCreator(eq("999998"), any(), any())).thenReturn(rows());

        assertThat(report().getCreatorCount()).containsExactly("0", "0", "5", "0", "0", "0");
    }

    @Test
    @DisplayName("should count creator visits from legacy billing when new billing is off")
    void shouldCountCreatorVisits_whenNewBillingOff() {
        CarlosProperties.getInstance().setProperty("isNewONbilling", "false");
        BillingDao dao = createAndRegisterMock(BillingDao.class);
        when(dao.countBillingVisitsByCreator(eq("999998"), any(), any())).thenReturn(rows());

        assertThat(report().getCreatorCount()).containsExactly("0", "0", "5", "0", "0", "0");
    }

    @Test
    @DisplayName("should count provider visits from ontario claims when new billing is on")
    void shouldCountProviderVisits_whenNewBillingOn() {
        CarlosProperties.getInstance().setProperty("isNewONbilling", "true");
        BillingONCHeader1Dao dao = createAndRegisterMock(BillingONCHeader1Dao.class);
        when(dao.countBillingVisitsByProvider(eq("999998"), any(), any())).thenReturn(rows());

        assertThat(report().getApptProviderCount()).containsExactly("0", "0", "5", "0", "0", "0");
    }

    @Test
    @DisplayName("should count provider visits from legacy billing when new billing is off")
    void shouldCountProviderVisits_whenNewBillingOff() {
        CarlosProperties.getInstance().setProperty("isNewONbilling", "false");
        BillingDao dao = createAndRegisterMock(BillingDao.class);
        when(dao.countBillingVisitsByProvider(eq("999998"), any(), any())).thenReturn(rows());

        assertThat(report().getApptProviderCount()).containsExactly("0", "0", "5", "0", "0", "0");
    }


    @Test
    @DisplayName("should skip unusable visit types when counting visits")
    void shouldSkipUnusableVisitTypes_whenCountingVisits() {
        List<Object[]> rows = Arrays.asList(
                new Object[]{null, 3L},
                new Object[]{"", 4L},
                new Object[]{"  ", 8L},
                new Object[]{"02", 5L},
                new Object[]{"0x", 1L},
                new Object[]{"09", 2L},
                new Object[]{"0-", 6L});

        assertThat(VisitReportData.toVisitCounts(rows)).containsExactly("0", "0", "5", "0", "0", "0");
    }

    @Test
    @DisplayName("should use last digit for two character visit type")
    void shouldUseLastDigit_forTwoCharacterVisitType() {
        List<Object[]> rows = Arrays.<Object[]>asList(new Object[]{"05", 7L});

        assertThat(VisitReportData.toVisitCounts(rows)).containsExactly("0", "0", "0", "0", "0", "7");
    }
}
