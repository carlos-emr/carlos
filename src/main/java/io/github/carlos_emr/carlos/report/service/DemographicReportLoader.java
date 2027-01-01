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
package io.github.carlos_emr.carlos.report.service;

import java.text.ParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.apache.commons.lang3.ArrayUtils;
import org.apache.commons.lang3.math.NumberUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.DemographicArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormsDao;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.prevention.reports.PreventionReportUtil;
import io.github.carlos_emr.carlos.report.data.AgeMonthsParser;
import io.github.carlos_emr.carlos.report.data.DemographicReportColumns;
import io.github.carlos_emr.carlos.report.pageUtil.RptDemographicReport2Form;
import io.github.carlos_emr.carlos.util.DateUtils;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/** The demographic report: the patients who meet the conditions of its form, each with the columns that were ticked. */
@Service
public class DemographicReportLoader {

    private static final Logger logger = MiscUtils.getLogger();

    private final FormsDao queries;
    private final DemographicDao patients;
    private final DemographicManager demographicManager;
    private final DemographicArchiveDao demographicArchiveDao;

    public DemographicReportLoader(FormsDao queries, DemographicDao patients,
                                   DemographicManager demographicManager,
                                   DemographicArchiveDao demographicArchiveDao) {
        this.queries = queries;
        this.patients = patients;
        this.demographicManager = demographicManager;
        this.demographicArchiveDao = demographicArchiveDao;
    }

    /** The values that the records of patients have and the form offers. */
    public record Choices(List<String> rosterStatuses, List<String> patientStatuses, List<String> providers) { }

    public Choices choices() {
        return new Choices(patients.getAllRosterStatuses(), patients.getAllPatientStatuses(),
                patients.getAllProviderNumbers());
    }

    /**
     * Refuses a form with a column that does not exist or a limit of the age that is neither years nor months.
     *
     * @throws IllegalArgumentException with a fixed text
     */
    public static void requireReadable(RptDemographicReport2Form form) {
        DemographicReportColumns.requireKnown(form.getSelect());
        AgeMonthsParser.requireDemographicBounds(form.getAge(), form.getStartYear(), form.getEndYear());
    }

    /** One row for each patient, with the ticked columns in their order. No row if none is ticked. */
    public List<List<String>> rows(RptDemographicReport2Form form) {
        List<List<String>> rows = new ArrayList<>();
        if (!ArrayUtils.isEmpty(form.getSelect())) {
            DemographicReportQuery query = DemographicReportQuery.now(form);
            for (Object[] found : queries.runParameterizedNativeQuery(query.sql(), query.values())) {
                rows.add(row(form.getSelect(), found));
            }
        }
        return rows;
    }

    /**
     * The same for the patients whom one of the chosen providers had on a day. If no provider is chosen, the day does
     * not matter. A patient whose history cannot be checked is left out.
     *
     * @param day as yyyy-MM-dd, {@code null} for the providers that the patients have now
     */
    public List<List<String>> rowsRosteredOn(LoggedInInfo user, RptDemographicReport2Form form, String day) {
        if (day == null || ArrayUtils.isEmpty(form.getProviderNo())) {
            return rows(form);
        }
        List<List<String>> rows = new ArrayList<>();
        if (ArrayUtils.isEmpty(form.getSelect())) {
            return rows;
        }
        DemographicReportQuery query = DemographicReportQuery.withHistory(form,
                UtilDateUtilities.getDateFromString(day, "yyyy-MM-dd"));
        Set<String> providers = new HashSet<>(Arrays.asList(form.getProviderNo()));
        int most = NumberUtils.toInt(form.getResultNum());
        for (Object[] found : queries.runParameterizedNativeQuery(query.sql(), query.values())) {
            if (wasRostered(user, found[form.getSelect().length], day, providers)) {
                rows.add(row(form.getSelect(), found));
                if (rows.size() == most) {
                    break;
                }
            }
        }
        return rows;
    }

    private boolean wasRostered(LoggedInInfo user, Object demographicNo, String day, Set<String> providers) {
        if (demographicNo == null) {
            return false;
        }
        try {
            Date date = DateUtils.parseDate(day, null);
            return PreventionReportUtil.wasRosteredToAnyProvider(demographicManager, demographicArchiveDao,
                    user, Integer.parseInt(demographicNo.toString()), date, providers);
        } catch (NumberFormatException | ParseException unreadable) {
            logger.error("The roster history of a patient could not be checked, the report leaves the patient out: {}",
                    LogSafe.exceptionTrace(unreadable));
            return false;
        }
    }

    private static List<String> row(String[] columns, Object[] found) {
        List<String> row = new ArrayList<>();
        for (int i = 0; i < columns.length; i++) {
            row.add(DemographicReportColumns.display(columns[i], found[i] == null ? null : found[i].toString()));
        }
        return row;
    }
}
