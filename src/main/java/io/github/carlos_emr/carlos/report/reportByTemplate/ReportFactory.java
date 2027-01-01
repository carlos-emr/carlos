/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.report.reportByTemplate;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ReportTemplatesDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateDao;

/**
 * Creates per-execution {@link Reporter} instances wired with Spring-managed collaborators.
 */
@Service
public class ReportFactory {

    public static final String SQL_TYPE = "sql";
    public static final String UnusedMinutes = "unusedminutes";
    public static final String ThirdAppt = "thirdAppt";
    public static final String INR = "inr";
    public static final String CONTINUITY = "continuity";

    private final ReportManager reportManager;
    private final ReportTemplatesDao reportTemplatesDao;
    private final BillingONCHeader1Dao billingDao;
    private final OscarAppointmentDao appointmentDao;
    private final DxresearchDAO dxresearchDao;
    private final ScheduleTemplateDao scheduleTemplateDao;

    /**
     * Creates a new factory with the collaborators required by built-in report-by-template reporters.
     *
     * @param reportManager ReportManager used by reporters to load template metadata
     * @param reportTemplatesDao ReportTemplatesDao used by {@link SQLReporter} to validate active templates
     * @param billingDao BillingONCHeader1Dao used by {@link DepressionContinuityReporter}
     * @param appointmentDao OscarAppointmentDao used by appointment-based reporters
     * @param dxresearchDao DxresearchDAO used by {@link INRReporter}
     * @param scheduleTemplateDao ScheduleTemplateDao used by schedule-based reporters
     */
    @Autowired
    public ReportFactory(ReportManager reportManager,
                         ReportTemplatesDao reportTemplatesDao,
                         BillingONCHeader1Dao billingDao,
                         OscarAppointmentDao appointmentDao,
                         DxresearchDAO dxresearchDao,
                         ScheduleTemplateDao scheduleTemplateDao) {
        this.reportManager = reportManager;
        this.reportTemplatesDao = reportTemplatesDao;
        this.billingDao = billingDao;
        this.appointmentDao = appointmentDao;
        this.dxresearchDao = dxresearchDao;
        this.scheduleTemplateDao = scheduleTemplateDao;
    }

    /**
     * Builds a fresh reporter instance for the given stored template type.
     *
     * @param type String stored report template type, or blank/null for SQL reports
     * @return Reporter new reporter instance, or {@code null} when the type is unsupported
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public Reporter createReporter(String type) {
        if (type == null || type.equals("") || type.equalsIgnoreCase(SQL_TYPE)) {
            return new SQLReporter(reportManager, reportTemplatesDao);
        } else if (type.equalsIgnoreCase(UnusedMinutes)) {
            return new UnusedMinutesReporter(reportManager, scheduleTemplateDao, appointmentDao);
        } else if (type.equalsIgnoreCase(ThirdAppt)) {
            return new ThirdApptTimeReporter(reportManager, scheduleTemplateDao, appointmentDao);
        } else if (type.equalsIgnoreCase(INR)) {
            return new INRReporter(reportManager, dxresearchDao);
        } else if (type.equalsIgnoreCase(CONTINUITY)) {
            return new DepressionContinuityReporter(reportManager, billingDao, appointmentDao);
        } else {
            return null;
        }
    }
}
