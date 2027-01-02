/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.report.gate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.BilledProviderReportDao;
import io.github.carlos_emr.carlos.report.gate.BilledPhcpReportViewModel.ProviderOption;
import io.github.carlos_emr.carlos.report.gate.BilledPhcpReportViewModel.ReportRow;

/**
 * Assembles {@link BilledPhcpReportViewModel} for {@code report/reportonbilledphcp.jsp}, replacing
 * the scriptlet DAO queries and mutable JSP total array with per-request immutable state.
 *
 * @since 2027-01-01
 */
@Service
public class BilledPhcpReportViewModelAssembler {

    private static final String[] PROVIDER_PARAM_NAMES = {
            "providerNoDoctor", "providerNoResident", "providerNoNP", "providerNoSW"
    };
    private static final String[] METRIC_KEYS = {
            "pat", "vis",
            "patSexF", "visSexF",
            "patSexM", "visSexM",
            "pat0_1", "vis0_1",
            "pat2_11", "vis2_11",
            "pat12_20", "vis12_20",
            "pat21_34", "vis21_34",
            "pat35_50", "vis35_50",
            "pat51_64", "vis51_64",
            "pat65_70", "vis65_70",
            "pat71_", "vis71_"
    };

    private final BilledProviderReportDao reportDao;

    /**
     * Creates the assembler.
     *
     * @param reportDao BilledProviderReportDao query collaborator
     */
    public BilledPhcpReportViewModelAssembler(BilledProviderReportDao reportDao) {
        this.reportDao = reportDao;
    }

    /**
     * Builds the PHCP billed-encounter report view model for the given request.
     *
     * @param request HttpServletRequest request carrying report filter parameters
     * @return BilledPhcpReportViewModel prepared page model
     */
    public BilledPhcpReportViewModel assemble(HttpServletRequest request) {
        String codeType = request.getParameter("codeType");
        String startDate = request.getParameter("startDate");
        String endDate = request.getParameter("endDate");
        String submitted = request.getParameter("submit");
        String providerNo = firstSelectedProvider(request);

        List<ProviderOption> doctors = new ArrayList<>();
        List<ProviderOption> residents = new ArrayList<>();
        List<ProviderOption> nurses = new ArrayList<>();
        List<ProviderOption> socialWorkers = new ArrayList<>();
        String providerDisplayName = "";

        for (BilledProviderReportDao.ProviderRole provider : reportDao.providerRoles()) {
            String fullName = provider.firstName() + " " + provider.lastName();
            ProviderOption option = new ProviderOption(provider.providerNo(), fullName);
            switch (provider.role()) {
                case "doctor" -> doctors.add(option);
                case "resident" -> residents.add(option);
                case "nurse" -> nurses.add(option);
                case "social worker" -> socialWorkers.add(option);
                default -> {
                    // Other roles have no selector on this form.
                }
            }
            if (provider.providerNo().equals(providerNo)) {
                providerDisplayName = fullName;
            }
        }

        boolean hasReport = submitted != null && providerNo != null;
        boolean diagnosisMode = "DxCode".equals(codeType);
        List<ReportRow> rows = new ArrayList<>();
        long[] totals = new long[METRIC_KEYS.length];

        if (hasReport) {
            Map<String, BilledProviderReportDao.Category> categoryByCode = new HashMap<>();
            if (diagnosisMode) {
                for (BilledProviderReportDao.Category category : reportDao.categories()) {
                    categoryByCode.putIfAbsent(category.code(), category);
                }
            }

            List<BilledProviderReportDao.Code> codes = reportDao.codes(diagnosisMode, startDate, endDate);
            String currentCategoryName = "";
            String subtitleColor = "#CCFF99";

            for (BilledProviderReportDao.Code code : codes) {
                String rowColor;
                if (diagnosisMode) {
                    BilledProviderReportDao.Category category = code.code() == null
                            ? null
                            : categoryByCode.get(code.code());
                    if (category != null) {
                        rowColor = "white";
                        String label = category.level1().toUpperCase(Locale.ROOT) + " - " + category.level2();
                        if (!label.equals(currentCategoryName)) {
                            int dashIndex = currentCategoryName.indexOf('-');
                            if (dashIndex > 0 && !label.startsWith(currentCategoryName.substring(0, dashIndex))) {
                                subtitleColor = "#00FF99";
                            } else {
                                subtitleColor = "mediumaquamarine";
                            }
                            currentCategoryName = label;
                            rows.add(new ReportRow(true, subtitleColor, label, "", "", List.of()));
                        }
                    } else {
                        // Preserve the legacy ServiceCode rendering: only unmapped diagnoses are gold.
                        rowColor = "gold";
                    }
                } else {
                    rowColor = "";
                }

                Map<String, Long> countByKey = new HashMap<>();
                for (BilledProviderReportDao.MetricCount count : reportDao.counts(
                        diagnosisMode, providerNo, startDate, endDate, code.code(), code.description())) {
                    countByKey.put(count.key(), count.value());
                }

                List<String> metrics = new ArrayList<>(METRIC_KEYS.length);
                for (int i = 0; i < METRIC_KEYS.length; i++) {
                    Long raw = countByKey.get(METRIC_KEYS[i]);
                    long value = raw == null ? 0L : raw;
                    totals[i] += value;
                    metrics.add(raw == null ? "" : String.valueOf(value));
                }
                rows.add(new ReportRow(false, rowColor, "",
                        String.valueOf(code.code()), String.valueOf(code.description()), metrics));
            }
        }

        List<Long> subTotals = new ArrayList<>(totals.length);
        for (long total : totals) {
            subTotals.add(total);
        }

        return new BilledPhcpReportViewModel(
                ReportCalendarLocale.calendarScript(request.getLocale()),
                startDate,
                endDate,
                doctors,
                residents,
                nurses,
                socialWorkers,
                hasReport,
                diagnosisMode,
                providerDisplayName,
                rows,
                subTotals);
    }

    private static String firstSelectedProvider(HttpServletRequest request) {
        for (String name : PROVIDER_PARAM_NAMES) {
            String value = request.getParameter(name);
            if (value != null && !value.isEmpty()) {
                return value;
            }
        }
        return null;
    }
}
