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
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.ClinicLocationDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.ReportProviderDao;
import io.github.carlos_emr.carlos.commn.dao.projection.FluReportDemographicRow;
import io.github.carlos_emr.carlos.commn.dao.projection.ReporterRow;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ReportProvider;
import io.github.carlos_emr.carlos.report.gate.VisitReportViewModel.LarryKainSummary;
import io.github.carlos_emr.carlos.report.gate.VisitReportViewModel.VisitRow;
import io.github.carlos_emr.carlos.report.gate.VisitReportViewModel.VisitSummary;
import io.github.carlos_emr.carlos.util.ConversionUtils;

/**
 * Assembles view models for Ontario-only reports ({@code oscarReportCatchment.jsp},
 * {@code oscarReportFluBilling.jsp}, and {@code oscarReportVisitControl.jsp}).
 *
 * @since 2027-01-01
 */
@Service
public class OntarioReportViewModelAssembler {

    static final int MIN_REPORT_YEAR = 1900;
    static final int MAX_FUTURE_REPORT_YEARS = 2;
    private static final List<String> FLU_SERVICE_CODES = List.of("G590A", "G591A");

    private final DemographicDao demographicDao;
    private final ClinicLocationDao clinicLocationDao;
    private final ReportProviderDao reportProviderDao;
    private final ProviderDao providerDao;
    private final BillingONCHeader1Dao billingONCHeader1Dao;
    private final BillingDao billingDao;

    /**
     * @param demographicDao       DemographicDao source of catchment and flu-report patients
     * @param clinicLocationDao    ClinicLocationDao source of clinic location names
     * @param reportProviderDao    ReportProviderDao source of visit-report providers
     * @param providerDao          ProviderDao source of provider names and active providers
     * @param billingONCHeader1Dao BillingONCHeader1Dao source of Ontario billing queries
     * @param billingDao           BillingDao legacy billing visit-count source
     */
    public OntarioReportViewModelAssembler(
            DemographicDao demographicDao,
            ClinicLocationDao clinicLocationDao,
            ReportProviderDao reportProviderDao,
            ProviderDao providerDao,
            BillingONCHeader1Dao billingONCHeader1Dao,
            BillingDao billingDao) {
        this.demographicDao = demographicDao;
        this.clinicLocationDao = clinicLocationDao;
        this.reportProviderDao = reportProviderDao;
        this.providerDao = providerDao;
        this.billingONCHeader1Dao = billingONCHeader1Dao;
        this.billingDao = billingDao;
    }

    /**
     * Assembles one page of the PCN catchment report.
     *
     * @param limit1 zero-based row offset
     * @param limit2 page size
     * @return CatchmentReportViewModel prepared rows and pagination state
     */
    public CatchmentReportViewModel assembleCatchment(int limit1, int limit2) {
        List<CatchmentReportViewModel.Row> rows = new ArrayList<>();
        for (Demographic demographic : demographicDao.search_catchment("RO", limit1, limit2)) {
            String dob = nullToEmpty(demographic.getDateOfBirth())
                    + "-" + nullToEmpty(demographic.getMonthOfBirth())
                    + "-" + nullToEmpty(demographic.getYearOfBirth());
            rows.add(new CatchmentReportViewModel.Row(
                    nullToEmpty(demographic.getLastName()),
                    nullToEmpty(demographic.getFirstName()),
                    nullToEmpty(demographic.getSex()),
                    dob,
                    nullToEmpty(demographic.getCity()),
                    nullToEmpty(demographic.getProvince()),
                    nullToEmpty(demographic.getPostal()),
                    nullToEmpty(demographic.getPatientStatus())));
        }
        int prevOffset = limit1 - limit2;
        int nextOffset = limit1 + limit2;
        return new CatchmentReportViewModel(
                rows, prevOffset, prevOffset >= 0, nextOffset, rows.size() == limit2, limit2);
    }

    /**
     * Assembles the Flu Billing recall worklist.
     *
     * @param requestedYear       String requested four-digit year parameter
     * @param requestedProviderNo String requested provider number parameter
     * @return FluBillingReportViewModel prepared filters and patient rows
     */
    public FluBillingReportViewModel assembleFluBilling(String requestedYear, String requestedProviderNo) {
        int thisYear = LocalDate.now().getYear();
        int curYear = thisYear;
        if (requestedYear != null && requestedYear.matches("\\d{4}")) {
            int parsedYear = Integer.parseInt(requestedYear);
            if (parsedYear >= MIN_REPORT_YEAR && parsedYear <= thisYear + MAX_FUTURE_REPORT_YEARS) {
                curYear = parsedYear;
            }
        }
        String yearText = String.valueOf(curYear);

        String selectedProvider = requestedProviderNo == null ? "-1" : requestedProviderNo.trim();
        List<Provider> activeProviders = providerDao.getActiveProviders();
        if (!"-1".equals(selectedProvider)) {
            boolean selectable = false;
            for (Provider candidate : activeProviders) {
                if (selectedProvider.equals(candidate.getProviderNo())) {
                    selectable = true;
                    break;
                }
            }
            if (!selectable) {
                selectedProvider = "-1";
            }
        }

        List<FluBillingReportViewModel.YearOption> yearOptions = new ArrayList<>();
        int startYear = Math.max(MIN_REPORT_YEAR, curYear - 2);
        int endYear = Math.min(thisYear + MAX_FUTURE_REPORT_YEARS, curYear + 2);
        for (int year = startYear; year <= endYear; year++) {
            yearOptions.add(new FluBillingReportViewModel.YearOption(String.valueOf(year), year == curYear));
        }

        List<FluBillingReportViewModel.ProviderOption> providerOptions = new ArrayList<>(activeProviders.size());
        for (Provider provider : activeProviders) {
            providerOptions.add(new FluBillingReportViewModel.ProviderOption(
                    provider.getProviderNo(),
                    provider.getFormattedName(),
                    selectedProvider.equals(provider.getProviderNo())));
        }

        java.util.Date startDate = ConversionUtils.fromDateString(yearText + "-01-01");
        java.util.Date endDate = ConversionUtils.fromDateString(yearText + "-12-31");
        List<FluBillingReportViewModel.Row> rows = new ArrayList<>();
        for (FluReportDemographicRow patient : demographicDao.findDemographicsForFluReport(selectedProvider)) {
            String billingDate = "";
            for (BillingONCHeader1 billing : billingONCHeader1Dao.findBillingsByDemoNoCh1HeaderServiceCodeAndDate(
                    ConversionUtils.fromIntString(patient.demographicNo()),
                    FLU_SERVICE_CODES,
                    startDate,
                    endDate)) {
                billingDate = ConversionUtils.toDateString(billing.getBillingDate());
                break;
            }
            rows.add(new FluBillingReportViewModel.Row(
                    patient.patientName(),
                    patient.dateOfBirth(),
                    patient.age(),
                    patient.rosterStatus(),
                    patient.patientStatus(),
                    patient.phone(),
                    billingDate));
        }

        return new FluBillingReportViewModel(
                yearText, yearOptions, "-1".equals(selectedProvider), providerOptions, rows);
    }

    /**
     * Assembles the Visit Report / Larry Kain control page and selected report summary.
     *
     * @param reportAction       String report type ({@code lk}, {@code vr}, or empty)
     * @param providerView       String selected provider number or {@code all}/{@code %}
     * @param xmlVdate           String optional begin date
     * @param xmlAppointmentDate String optional end date
     * @return VisitReportViewModel prepared controls and optional summary data
     */
    public VisitReportViewModel assembleVisitReport(
            String reportAction,
            String providerView,
            String xmlVdate,
            String xmlAppointmentDate) {
        String safeAction = reportAction == null ? "" : reportAction;
        String safeProvider = providerView == null ? "all" : providerView;
        String safeStart = xmlVdate == null ? "" : xmlVdate;
        String safeEnd = xmlAppointmentDate == null ? "" : xmlAppointmentDate;

        LocalDate today = LocalDate.now();
        String runOn = MyDateFormat.getMysqlStandardDate(today.getYear(), today.getMonthValue(), today.getDayOfMonth());
        String clinicView = CarlosProperties.getInstance().getProperty("clinic_view");
        String visitLocation = clinicLocationDao.searchVisitLocation(clinicView);
        String clinic = visitLocation != null ? visitLocation : "";

        List<VisitReportViewModel.ProviderOption> providers = new ArrayList<>();
        for (ReportProvider reportProvider : reportProviderDao.findByAction("visitreport")) {
            Provider provider = providerDao.getProvider(reportProvider.getProviderNo());
            if (provider != null && "1".equals(provider.getStatus())) {
                providers.add(new VisitReportViewModel.ProviderOption(
                        provider.getProviderNo(), provider.getFormattedName()));
            }
        }

        String printProviderLabel = "All";
        if ("vr".equals(safeAction) && !"%".equals(safeProvider) && !"all".equals(safeProvider)) {
            Provider printProvider = providerDao.getProvider(safeProvider);
            printProviderLabel = printProvider != null ? printProvider.getFormattedName() : safeProvider;
        }

        String dateBegin = safeStart.isEmpty() ? "1950-01-01" : safeStart;
        String dateEnd = safeEnd.isEmpty() ? runOn : safeEnd;
        LarryKainSummary larryKain = "lk".equals(safeAction)
                ? buildLarryKain(clinic, clinicView, dateBegin, dateEnd, runOn)
                : null;
        VisitSummary visitSummary = "vr".equals(safeAction)
                ? buildVisitSummary(safeProvider, dateBegin, dateEnd)
                : null;

        return new VisitReportViewModel(
                safeAction,
                "lk".equals(safeAction),
                "vr".equals(safeAction) || safeAction.isEmpty(),
                safeStart,
                safeEnd,
                printProviderLabel,
                !safeAction.isEmpty(),
                providers,
                larryKain,
                visitSummary);
    }

    private LarryKainSummary buildLarryKain(
            String clinic, String clinicView, String dateBegin, String dateEnd, String runOn) {
        java.util.Date startDate = ConversionUtils.fromDateString(dateBegin);
        java.util.Date endDate = ConversionUtils.fromDateString(dateEnd);

        long clinicCount = lastCount(billingONCHeader1Dao.count_larrykain_clinic(clinicView, startDate, endDate));
        long hospitalCount = lastCount(billingONCHeader1Dao.count_larrykain_hospital(
                "1972", "1982", "1983", "1994", startDate, endDate));
        long otherCount = lastCount(billingONCHeader1Dao.count_larrykain_other(
                clinicView, "1972", "1982", "1983", "1994", startDate, endDate));

        BigDecimal total = BigDecimal.valueOf(clinicCount)
                .add(BigDecimal.valueOf(hospitalCount))
                .add(BigDecimal.valueOf(otherCount))
                .setScale(0, RoundingMode.HALF_UP);

        return new LarryKainSummary(
                clinic,
                dateBegin,
                dateEnd,
                runOn,
                String.valueOf(clinicCount),
                String.valueOf(hospitalCount),
                String.valueOf(otherCount),
                total.toPlainString());
    }

    private VisitSummary buildVisitSummary(String providerNo, String dateBegin, String dateEnd) {
        boolean isNewBilling = CarlosProperties.getInstance().getBooleanProperty("isNewONbilling", "true");
        java.util.Date startDate = ConversionUtils.fromDateString(dateBegin);
        java.util.Date endDate = ConversionUtils.fromDateString(dateEnd);

        long[] creatorTotals = new long[6];
        long[] apptTotals = new long[6];
        boolean shaded = true;
        String previousTeam = "";
        List<VisitRow> rows = new ArrayList<>();

        for (ReporterRow reporter : reportProviderDao.search_reportprovider("visitreport", providerNo)) {
            List<Object[]> creatorRows = isNewBilling
                    ? billingONCHeader1Dao.countBillingVisitsByCreator(reporter.providerNo(), startDate, endDate)
                    : billingDao.countBillingVisitsByCreator(reporter.providerNo(), startDate, endDate);
            List<Object[]> apptRows = isNewBilling
                    ? billingONCHeader1Dao.countBillingVisitsByProvider(reporter.providerNo(), startDate, endDate)
                    : billingDao.countBillingVisitsByProvider(reporter.providerNo(), startDate, endDate);

            String[] creatorCounts = toVisitCounts(creatorRows);
            String[] apptCounts = toVisitCounts(apptRows);

            String team = reporter.team();
            if (!previousTeam.equals(team)) {
                shaded = !shaded;
            }
            String teamDisplay = previousTeam.equals(team) ? "" : team;

            rows.add(new VisitRow(
                    shaded,
                    teamDisplay,
                    reporter.providerNo(),
                    reporter.lastName(),
                    reporter.firstName(),
                    List.of(creatorCounts),
                    List.of(apptCounts)));

            for (int i = 0; i < 6; i++) {
                creatorTotals[i] += Long.parseLong(creatorCounts[i]);
                apptTotals[i] += Long.parseLong(apptCounts[i]);
            }
            previousTeam = team;
        }

        return new VisitSummary(rows, toStrings(creatorTotals), toStrings(apptTotals));
    }

    private static long lastCount(List<Long> values) {
        long result = 0L;
        if (values != null) {
            for (Long value : values) {
                result = value == null ? 0L : value;
            }
        }
        return result;
    }

    private static String[] toVisitCounts(List<Object[]> rows) {
        String[] counts = new String[6];
        Arrays.fill(counts, "0");
        if (rows == null) {
            return counts;
        }
        for (Object[] row : rows) {
            String visitType = row[0] == null ? "" : String.valueOf(row[0]).trim();
            if (visitType.isEmpty()) {
                continue;
            }
            char last = visitType.charAt(visitType.length() - 1);
            if (last < '0' || last > '5') {
                continue;
            }
            counts[last - '0'] = String.valueOf(row[1]);
        }
        return counts;
    }

    private static List<String> toStrings(long[] values) {
        List<String> result = new ArrayList<>(values.length);
        for (long value : values) {
            result.add(String.valueOf(value));
        }
        return result;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
