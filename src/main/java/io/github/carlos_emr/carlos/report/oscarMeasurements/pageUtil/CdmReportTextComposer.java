/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.report.oscarMeasurements.pageUtil;

import java.util.ArrayList;
import java.util.List;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.report.oscarMeasurements.service.CdmReportRow;
import io.github.carlos_emr.carlos.report.oscarMeasurements.service.CdmReportRow.Frequency;
import io.github.carlos_emr.carlos.report.oscarMeasurements.service.CdmReportRow.Guideline;
import io.github.carlos_emr.carlos.report.oscarMeasurements.service.CdmReportRow.Range;
import io.github.carlos_emr.carlos.report.oscarMeasurements.service.CdmReportShare;
import io.github.carlos_emr.carlos.report.oscarMeasurements.service.CdmTestFrequency;

/** Puts the counts of a chronic disease report into sentences in the language of the user. */
final class CdmReportTextComposer {

    private CdmReportTextComposer() {
    }

    static List<String> metGuideline(CdmReportRow<Guideline> row, List<CdmReportShare> shares, PageMessages messages) {
        return shares.stream().map(share -> {
            String result = counts(share.met(), share.patients()) + " " + share.percentage();
            return share.answers()
                    ? messages.text("oscarReport.CDMReport.msgNbOfPatientsIs", row.startDate(), row.endDate(), row.type(),
                            share.instruction(), row.asked().value(), result)
                    : messages.text("oscarReport.CDMReport.msgNbOfPatientsMetGuideline", row.startDate(),
                            row.endDate(), row.type(), share.instruction(), result, row.asked().comparator(),
                            row.asked().value());
        }).toList();
    }

    static List<String> inRange(CdmReportRow<Range> row, List<CdmReportShare> shares, PageMessages messages) {
        return shares.stream().map(share -> {
            String result = counts(share.met(), share.patients()) + share.percentage();
            return share.answers()
                    ? messages.text("oscarReport.CDMReport.msgNbOfPatientsIs", row.startDate(), row.endDate(), row.type(),
                            share.instruction(), row.asked().upper(), result)
                    : messages.text("oscarReport.CDMReport.msgNbOfPatientsInAbnormalRange", row.startDate(),
                            row.endDate(), row.type(), share.instruction(), row.asked().lower(), row.asked().upper(),
                            result);
        }).toList();
    }

    static List<String> frequency(CdmReportRow<Frequency> row, List<CdmTestFrequency> frequencies,
                                  PageMessages messages) {
        List<String> lines = new ArrayList<>();
        for (CdmTestFrequency found : frequencies) {
            lines.add(times("oscarReport.CDMReport.msgFrequencyOfRelevantTestsExact", row, found, found.exactly(),
                    row.asked().exactly(), messages));
            lines.add(times("oscarReport.CDMReport.msgFrequencyOfRelevantTestsMoreThan", row, found, found.moreThan(),
                    row.asked().moreThan(), messages));
            lines.add(times("oscarReport.CDMReport.msgFrequencyOfRelevantTestsLessThan", row, found, found.lessThan(),
                    row.asked().lessThan(), messages));
            lines.add("");
        }
        return lines;
    }

    private static String times(String key, CdmReportRow<Frequency> row, CdmTestFrequency found, int count,
                                int asked, PageMessages messages) {
        return messages.text(key, row.startDate(),
                row.endDate(), row.type(), found.instruction(),
                (double) count + "/" + (double) found.patients() + " (" + found.percentage(count) + "%)",
                Integer.toString(asked));
    }

    private static String counts(int met, int patients) {
        return "(" + (double) met + "/" + (double) patients + ")";
    }
}
