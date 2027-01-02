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
package io.github.carlos_emr.carlos.report.gate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicLocationDao;
import io.github.carlos_emr.carlos.commn.dao.ReportAgeSexDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.report.gate.AgeSexReportViewModel.AgeBandRow;
import io.github.carlos_emr.carlos.report.gate.AgeSexReportViewModel.ProviderOption;

/**
 * Assembles {@link AgeSexReportViewModel} for {@code oscarReport/oscarReportAgeSex.jsp},
 * keeping DAO queries, date validation, and percentage math out of the JSP.
 *
 * @since 2027-01-01
 */
@Service
public class AgeSexReportViewModelAssembler {

    private static final int BAR_WIDTH = 10;
    private static final BigDecimal HUNDRED = new BigDecimal(100).setScale(2, RoundingMode.HALF_UP);
    private static final DateTimeFormatter STRICT_REPORT_DATE = DateTimeFormatter.ofPattern("uuuu-MM-dd", Locale.ROOT)
            .withResolverStyle(ResolverStyle.STRICT);
    private static final int[][] AGE_BANDS = {
        {0, 4}, {5, 9}, {10, 14}, {15, 19}, {20, 24},
        {25, 29}, {30, 34}, {35, 39}, {40, 44}, {45, 49},
        {50, 54}, {55, 59}, {60, 64}, {65, 69}, {70, 74},
        {75, 79}, {80, 84}, {85, 89}, {90, 94}, {95, 200}
    };

    private final ClinicLocationDao clinicLocationDao;
    private final ProviderDao providerDao;
    private final ReportAgeSexDao reportAgeSexDao;

    /**
     * @param clinicLocationDao ClinicLocationDao source of clinic location names
     * @param providerDao       ProviderDao source of active providers
     * @param reportAgeSexDao   ReportAgeSexDao source of age-sex counts
     */
    public AgeSexReportViewModelAssembler(
            ClinicLocationDao clinicLocationDao,
            ProviderDao providerDao,
            ReportAgeSexDao reportAgeSexDao) {
        this.clinicLocationDao = clinicLocationDao;
        this.providerDao = providerDao;
        this.reportAgeSexDao = reportAgeSexDao;
    }

    /**
     * Builds the immutable Age-Sex report view model.
     *
     * @param reportAction       String report mode ({@code RO}, {@code NR}, {@code TO}, or empty)
     * @param providerview       String selected provider number or {@code all}
     * @param xmlVdate           String optional start date filter
     * @param xmlAppointmentDate String optional end date filter
     * @return AgeSexReportViewModel prepared view model
     */
    public AgeSexReportViewModel assemble(
            String reportAction,
            String providerview,
            String xmlVdate,
            String xmlAppointmentDate) {
        String safeAction = reportAction == null ? "" : reportAction;
        String safeProvider = providerview == null ? "all" : providerview;
        String safeStart = xmlVdate == null ? "" : xmlVdate;
        String safeEnd = xmlAppointmentDate == null ? "" : xmlAppointmentDate;

        LocalDate today = LocalDate.now();
        String reportDate = today.getYear() + "-" + today.getMonthValue() + "-" + today.getDayOfMonth();
        String clinicView = CarlosProperties.getInstance().getProperty("clinic_view");
        String visitLocation = clinicLocationDao.searchVisitLocation(clinicView);
        String clinic = visitLocation != null ? visitLocation : "";

        java.util.Date joinedFrom = parseStrictDate(safeStart);
        java.util.Date joinedTo = parseStrictDate(safeEnd);
        boolean unreadableDate = (joinedFrom == null && !safeStart.isBlank())
                || (joinedTo == null && !safeEnd.isBlank());

        List<ProviderOption> providers = new ArrayList<>();
        for (Provider provider : providerDao.getActiveProviders()) {
            providers.add(new ProviderOption(
                    provider.getProviderNo(),
                    provider.getLastName(),
                    provider.getFirstName(),
                    safeProvider.equals(provider.getProviderNo())));
        }

        if (safeAction.isEmpty() || unreadableDate) {
            return new AgeSexReportViewModel(
                    today.getYear(),
                    today.getMonthValue(),
                    reportDate,
                    clinic,
                    safeAction,
                    safeProvider,
                    "all".equals(safeProvider),
                    safeStart,
                    safeEnd,
                    unreadableDate,
                    false,
                    providers,
                    List.of(),
                    "0",
                    "0.0",
                    "0",
                    "0.0",
                    "0",
                    "0.0",
                    false,
                    0L);
        }

        long totalCount = count(safeAction, "%", safeProvider, 0, 200, joinedFrom, joinedTo);
        BigDecimal bigTotal = BigDecimal.valueOf(totalCount).setScale(2, RoundingMode.HALF_UP);
        BigDecimal divisor = bigTotal.signum() == 0 ? BigDecimal.ONE : bigTotal;

        BigDecimal mPercTotal = BigDecimal.ZERO.setScale(1, RoundingMode.HALF_UP);
        BigDecimal fPercTotal = BigDecimal.ZERO.setScale(1, RoundingMode.HALF_UP);
        BigDecimal mTotal = BigDecimal.ZERO.setScale(0, RoundingMode.HALF_UP);
        BigDecimal fTotal = BigDecimal.ZERO.setScale(0, RoundingMode.HALF_UP);
        BigDecimal bigTotalPerc = BigDecimal.ZERO.setScale(1, RoundingMode.HALF_UP);

        List<AgeBandRow> rows = new ArrayList<>(AGE_BANDS.length);
        for (int[] band : AGE_BANDS) {
            long mCount = count(safeAction, "M%", safeProvider, band[0], band[1], joinedFrom, joinedTo);
            long fCount = count(safeAction, "F%", safeProvider, band[0], band[1], joinedFrom, joinedTo);

            BigDecimal mdNum = BigDecimal.valueOf(mCount).setScale(2, RoundingMode.HALF_UP);
            BigDecimal fdNum = BigDecimal.valueOf(fCount).setScale(2, RoundingMode.HALF_UP);

            BigDecimal mPerc = mdNum.multiply(HUNDRED).divide(divisor, RoundingMode.HALF_UP)
                    .setScale(1, RoundingMode.HALF_UP);
            BigDecimal fPerc = fdNum.multiply(HUNDRED).divide(divisor, RoundingMode.HALF_UP)
                    .setScale(1, RoundingMode.HALF_UP);

            int mBars = clampBar(mPerc.setScale(0, RoundingMode.HALF_UP).intValue());
            int fBars = clampBar(fPerc.setScale(0, RoundingMode.HALF_UP).intValue());

            BigDecimal lineTotal = fdNum.add(mdNum).setScale(0, RoundingMode.HALF_UP);
            BigDecimal linePerc = fPerc.add(mPerc);

            rows.add(new AgeBandRow(
                    band[0] + "-" + band[1],
                    String.valueOf(fCount),
                    fPerc.toPlainString(),
                    femaleBar(fBars),
                    maleBar(mBars),
                    mPerc.toPlainString(),
                    String.valueOf(mCount),
                    lineTotal.toPlainString(),
                    linePerc.toPlainString()));

            mPercTotal = mPercTotal.add(mPerc);
            fPercTotal = fPercTotal.add(fPerc);
            mTotal = mTotal.add(mdNum);
            fTotal = fTotal.add(fdNum);
            bigTotalPerc = bigTotalPerc.add(linePerc);
        }

        boolean showWithoutDateJoined = joinedFrom != null || joinedTo != null;
        long withoutDateJoined = 0L;
        if (showWithoutDateJoined) {
            Long missing = "NR".equals(safeAction)
                    ? reportAgeSexDao.countNotRosteredWithoutDateJoined("RO", safeProvider)
                    : reportAgeSexDao.countWithoutDateJoined("RO".equals(safeAction) ? "RO" : "%", safeProvider);
            withoutDateJoined = missing == null ? 0L : missing;
        }

        return new AgeSexReportViewModel(
                today.getYear(),
                today.getMonthValue(),
                reportDate,
                clinic,
                safeAction,
                safeProvider,
                "all".equals(safeProvider),
                safeStart,
                safeEnd,
                false,
                true,
                providers,
                rows,
                fTotal.setScale(0, RoundingMode.HALF_UP).toPlainString(),
                fPercTotal.toPlainString(),
                mTotal.setScale(0, RoundingMode.HALF_UP).toPlainString(),
                mPercTotal.toPlainString(),
                bigTotal.setScale(0, RoundingMode.HALF_UP).toPlainString(),
                bigTotalPerc.toPlainString(),
                showWithoutDateJoined,
                withoutDateJoined);
    }

    private long count(
            String reportAction,
            String sexPattern,
            String providerview,
            int minAge,
            int maxAge,
            java.util.Date joinedFrom,
            java.util.Date joinedTo) {
        Long value;
        if ("NR".equals(reportAction)) {
            value = reportAgeSexDao.count_reportagesex_noroster(
                    "RO", sexPattern, providerview, minAge, maxAge, joinedFrom, joinedTo);
        } else if ("RO".equals(reportAction)) {
            value = reportAgeSexDao.count_reportagesex(
                    "RO", sexPattern, providerview, minAge, maxAge, joinedFrom, joinedTo);
        } else {
            value = reportAgeSexDao.count_reportagesex(
                    "%", sexPattern, providerview, minAge, maxAge, joinedFrom, joinedTo);
        }
        return value == null ? 0L : value;
    }

    private static java.util.Date parseStrictDate(String raw) {
        if (raw.isBlank()) {
            return null;
        }
        try {
            return new java.util.Date(Date.valueOf(LocalDate.parse(raw.trim(), STRICT_REPORT_DATE)).getTime());
        } catch (DateTimeParseException _) {
            return null;
        }
    }

    private static int clampBar(int value) {
        return Math.max(0, Math.min(BAR_WIDTH, value));
    }

    private static List<Boolean> femaleBar(int filled) {
        List<Boolean> cells = new ArrayList<>(BAR_WIDTH);
        for (int i = 0; i < BAR_WIDTH - filled; i++) {
            cells.add(Boolean.FALSE);
        }
        for (int i = 0; i < filled; i++) {
            cells.add(Boolean.TRUE);
        }
        return cells;
    }

    private static List<Boolean> maleBar(int filled) {
        List<Boolean> cells = new ArrayList<>(BAR_WIDTH);
        for (int i = 0; i < filled; i++) {
            cells.add(Boolean.TRUE);
        }
        for (int i = 0; i < BAR_WIDTH - filled; i++) {
            cells.add(Boolean.FALSE);
        }
        return cells;
    }
}
