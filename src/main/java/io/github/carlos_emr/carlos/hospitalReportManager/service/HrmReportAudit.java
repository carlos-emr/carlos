/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager.service;

import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.text.SimpleDateFormat;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Audit rows for what users do with hospital reports.
 *
 * <p>A row is written in the caller's transaction and says what the change replaced, because the report's own
 * tables keep only the latest state. A failed row fails the change: nothing is changed without a record.</p>
 */
public final class HrmReportAudit {

    private final HRMDocumentToDemographicDao patientLinks;
    private final HRMDocumentToProviderDao routes;
    private final HRMDocumentDao reports;

    /**
     * @param patientLinks HRMDocumentToDemographicDao the patients reports are filed to
     * @param routes       HRMDocumentToProviderDao the providers reports are routed to
     * @param reports      HRMDocumentDao the reports
     */
    public HrmReportAudit(
            HRMDocumentToDemographicDao patientLinks, HRMDocumentToProviderDao routes, HRMDocumentDao reports) {
        this.patientLinks = patientLinks;
        this.routes = routes;
        this.reports = reports;
    }

    /**
     * Records an action under every chart the report is filed to, or once without a chart when there is none.
     *
     * @param actor  LoggedInInfo the signed-in user
     * @param action String audit action
     * @param report int report document ID
     * @param links  Collection the report's patient links, may be {@code null}
     * @param detail String what was done and what it replaced, or {@code null}
     */
    public static void record(LoggedInInfo actor, String action, int report,
            Collection<HRMDocumentToDemographic> links, String detail) {
        List<Integer> charts = charts(links);
        if (charts.isEmpty()) {
            recordOnChart(actor, action, report, null, detail);
        }
        for (Integer chart : charts) {
            recordOnChart(actor, action, report, chart, detail);
        }
    }

    /**
     * Makes a change to the providers of a report, or to their sign-off, and records them before and after it, and
     * the recipients unknown to CARLOS that the change settles.
     *
     * @param actor  LoggedInInfo the signed-in user
     * @param action String audit action
     * @param report int report document ID, locked by the caller
     * @param detail String what is done
     * @param change Supplier the change
     * @return the result of the change
     */
    public <T> T recordRouting(LoggedInInfo actor, String action, int report, String detail, Supplier<T> change) {
        List<HRMDocumentToDemographic> links = patientLinks.findByHrmDocumentId(report);
        List<String> before = providers(report);
        List<String> unknown = HrmUnmatchedProviders.names(reports.find(report));
        T result = change.get();
        boolean settled = !unknown.isEmpty() && HrmUnmatchedProviders.names(reports.find(report)).isEmpty();
        record(actor, action, report, links, detail + beforeAndAfter(before, providers(report))
                + (settled ? "; unknown recipients before: " + unknown + "; after: []" : ""));
        return result;
    }

    void recordUpdate(LoggedInInfo actor, int report, String detail) {
        record(actor, LogConst.UPDATE, report, patientLinks.findByHrmDocumentId(report), detail);
    }

    /**
     * Files a report to a chart, or to none, and records it leaving its charts and the chart it went to, as is
     * done for laboratory reports. The rows name the providers as well when they changed: filing also deletes the
     * routes that the previous patient's main provider was given automatically, with the sign-off on them.
     * {@code HRMDocumentToDemographicDao.wasTakenOutOfChart} reads the row of the chart that the report leaves.
     *
     * @param actor    LoggedInInfo the signed-in user
     * @param report   int report document ID, locked by the caller
     * @param newChart Integer the patient the report is filed to, or {@code null} when it is removed from its chart
     * @param change   Supplier the change to the patient links and the routes that follow from it
     * @return the result of the change
     */
    <T> T recordFiling(LoggedInInfo actor, int report, Integer newChart, Supplier<T> change) {
        List<Integer> previousCharts = charts(patientLinks.findByHrmDocumentId(report));
        List<String> before = providers(report);
        T result = change.get();
        List<String> after = providers(report);
        String routing = before.equals(after) ? "" : beforeAndAfter(before, after);
        for (Integer chart : previousCharts) {
            if (newChart == null) {
                recordOnChart(actor, LogConst.UNLINK, report, chart, "report removed from chart" + routing);
            } else if (!chart.equals(newChart)) {
                recordOnChart(actor, LogConst.REASSIGN_PATIENT, report, chart,
                        "report moved to chart " + newChart + routing);
            }
        }
        if (newChart != null) {
            recordOnChart(actor, "match patient", report, newChart,
                    "previous chart assignments " + previousCharts + routing);
        }
        return result;
    }

    private static String beforeAndAfter(List<String> before, List<String> after) {
        return "; providers before: " + before + "; after: " + after;
    }

    private static List<Integer> charts(Collection<HRMDocumentToDemographic> links) {
        return links == null ? List.of() : links.stream().map(HRMDocumentToDemographic::getDemographicNo)
                .filter(chart -> chart != null && chart > 0).distinct().sorted().toList();
    }

    private List<String> providers(int report) {
        List<HRMDocumentToProvider> rows = routes.findByHrmDocumentId(report);
        return rows == null ? List.of() : rows.stream().filter(Objects::nonNull).map(HrmReportAudit::describe).toList();
    }

    private static String describe(HRMDocumentToProvider route) {
        if (!Integer.valueOf(1).equals(route.getSignedOff())) {
            return route.getProviderNo();
        }
        return route.getProviderNo() + " signed off" + (route.getSignedOffTimestamp() == null ? ""
                : " " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(route.getSignedOffTimestamp()));
    }

    private static void recordOnChart(LoggedInInfo actor, String action, int report, Integer chart, String detail) {
        LogAction.addLogStrict(actor, action, LogConst.CON_HRM, String.valueOf(report),
                chart == null ? null : chart.toString(), detail);
    }
}
