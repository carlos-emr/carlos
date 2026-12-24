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
 */
package io.github.carlos_emr.carlos.chartspace;

import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayHRM2Action;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The ChartSpace HRM Documents box (#4349): the patient's Hospital Report Manager reports, as the
 * legacy box lists them ({@code EctDisplayHRM2Action}): duplicates filtered out, newest report date
 * first, unread ones marked. {@code HRMUtil} lists reports only in an Ontario billing region and
 * checks {@code _hrm} and the reader's access to the patient's reports again. A row opens the
 * report. Requires {@code _hrm} read.
 *
 * @since 2026-12-03
 */
@Service
public class HrmBlockLoader implements ChartSpaceBlockLoader {

    /** The block's id in the layout, the page and {@code encounter/chartspace/block?id=}. */
    public static final String BLOCK_ID = "hrm";

    private static final Pattern DAY = Pattern.compile("\\d{4}-\\d{2}-\\d{2}.*");

    private final SecurityInfoManager securityInfoManager;
    private final HrmReads reads;

    @Autowired
    public HrmBlockLoader(SecurityInfoManager securityInfoManager, OscarLogDao oscarLogDao) {
        this(securityInfoManager, new HrmReads() {
            @Override
            public List<? extends Map<String, ?>> reports(LoggedInInfo info, String demographicNo) {
                return HRMUtil.listHRMDocumentsWithUnreadable(info, "report_date", false, demographicNo);
            }

            @Override
            public java.util.Set<String> readReports(String providerNo, java.util.Collection<String> reportIds) {
                return oscarLogDao.findReadContentIds(providerNo, "hrm", reportIds);
            }
        });
    }

    /** Test seam: {@code reads} replaces the HRM reads. */
    HrmBlockLoader(SecurityInfoManager securityInfoManager, HrmReads reads) {
        this.securityInfoManager = securityInfoManager;
        this.reads = reads;
    }

    @Override
    public String blockId() {
        return BLOCK_ID;
    }

    @Override
    public RowBlockDto load(LoggedInInfo info, int demographicNo) {
        if (!securityInfoManager.hasPrivilege(info, "_hrm", "r", null)) {
            return new RowBlockDto(BlockStatus.NO_ACCESS, List.of());
        }
        List<RowBlockDto.Row> rows = new ArrayList<>();
        List<Map<String, ?>> reports = new ArrayList<>();
        for (Map<String, ?> report : reads.reports(info, String.valueOf(demographicNo))) {
            if (String.valueOf(report.get("id")).matches("\\d+")) {
                reports.add(report);
            }
        }
        // Which reports this provider has read, in one query rather than one per report.
        java.util.Set<String> read = reads.readReports(info.getLoggedInProviderNo(),
                reports.stream().map(report -> String.valueOf(report.get("id"))).toList());
        for (Map<String, ?> report : reports) {
            String id = String.valueOf(report.get("id"));
            String name = report.get("name") == null ? "" : String.valueOf(report.get("name"));
            Object stored = report.get("report_date");
            String date = stored != null && DAY.matcher(String.valueOf(stored)).matches() ? String.valueOf(stored).substring(0, 10) : "";
            List<RowFlag> flags = read.contains(id) ? List.of() : List.of(RowFlag.UNREAD);
            // The report's earlier versions go with it, as the legacy box sends them, so the report
            // page can show and compare them.
            rows.add(new RowBlockDto.Row(name, "", date, name, "/hospitalReportManager/Display?id=" + id + "&segmentID=" + id
                    + "&demographicNo=" + demographicNo
                    + EctDisplayHRM2Action.earlierVersionsParameter(report.get("duplicateLabIds")), flags));
        }
        // Newest report first, undated first (the legacy box's order).
        rows.sort(Comparator.comparing((RowBlockDto.Row row) -> row.date().isEmpty() ? null : row.date(),
                Comparator.nullsFirst(Comparator.<String>reverseOrder())));
        return RowBlockDto.of(rows);
    }

    /** The HRM reads, so a unit test can supply them. */
    interface HrmReads {

        List<? extends Map<String, ?>> reports(LoggedInInfo info, String demographicNo);

        /** The report ids, of those given, the provider has opened (an audit "read" entry). */
        java.util.Set<String> readReports(String providerNo, java.util.Collection<String> reportIds);
    }
}
