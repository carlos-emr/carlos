/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.lab.service;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7LinkDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7MessageDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7PidDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.LabPatientPhysicianInfoDao;
import io.github.carlos_emr.carlos.commn.dao.MdsMSHDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;

/** Resolves a manual correction from its stored report, patient routes and filed readings. */
@Service
public class LabAssignmentReviewService {
    public record Reading(int id, Integer chart) { }
    public record Report(int number, List<Integer> charts, List<Reading> readings, String revision) { }
    public record Review(Report selected, List<Report> related, List<Integer> alsoMatch, String matchRevision) { }

    public static final class Changed extends RuntimeException {
        private static final long serialVersionUID = 1L;
        public Changed() { super("The report's patient assignment has changed. Reopen the report before continuing."); }
    }

    private final PatientLabRoutingDao routes;
    private final MeasurementDao measurements;
    private final SecurityInfoManager security;
    private final Hl7PidDao pathnetPatients;
    private final Hl7LinkDao pathnetLinks;
    private final Hl7TextMessageDao hl7Messages;
    private final MdsMSHDao mdsMessages;
    private final LabPatientPhysicianInfoDao cmlReports;
    private final Hl7MessageDao pathnetMessages;

    @Autowired
    public LabAssignmentReviewService(PatientLabRoutingDao routes, MeasurementDao measurements,
                                      SecurityInfoManager security, Hl7PidDao pathnetPatients, Hl7LinkDao pathnetLinks,
                                      Hl7TextMessageDao hl7Messages, MdsMSHDao mdsMessages,
                                      LabPatientPhysicianInfoDao cmlReports, Hl7MessageDao pathnetMessages) {
        this.routes = routes;
        this.measurements = measurements;
        this.security = security;
        this.pathnetPatients = pathnetPatients;
        this.pathnetLinks = pathnetLinks;
        this.hl7Messages = hl7Messages;
        this.mdsMessages = mdsMessages;
        this.cmlReports = cmlReports;
        this.pathnetMessages = pathnetMessages;
    }

    /** Verifies that the requested report exists in the backing table for {@code labType}. */
    void requireReport(int reportId, String labType) {
        if (reportId <= 0 || StringUtils.isBlank(labType)) throw new IllegalArgumentException("Invalid lab identifier or type");
        boolean exists = switch (labType) {
            case "HL7" -> hl7Messages.find(reportId) != null;
            case "MDS" -> mdsMessages.find(reportId) != null;
            case "CML" -> cmlReports.find(reportId) != null;
            case "BCP" -> pathnetMessages.find(reportId) != null;
            default -> throw new IllegalArgumentException("Unsupported lab source");
        };
        if (!exists) throw new IllegalArgumentException("Lab report does not exist");
    }

    /** Resolve only source-related reports. Each report and its readings require their own chart access. */
    @Transactional(readOnly = true)
    public Review review(int number, String type, LoggedInInfo actor) {
        requireReport(number, type);
        Report selected = accessibleReport(number, type, actor);
        if (selected == null) throw new SecurityException("access to patient record is restricted");
        List<Report> related = new ArrayList<>();
        if (hasPatientScopedHistory(type)) {
            String chain = new CommonLabResultData().getMatchingLabsForMutation(Integer.toString(number), type);
            for (int id : Arrays.stream(chain.split(",")).map(String::trim).mapToInt(Integer::parseInt).distinct().toArray()) {
                if (id == number) continue;
                Report other = accessibleReport(id, type, actor);
                if (other != null) related.add(other);
            }
        }
        var alsoMatch = unassigned(selected) ? related.stream().filter(LabAssignmentReviewService::unassigned).toList() : List.<Report>of();
        var group = new ArrayList<>(alsoMatch);
        group.add(selected);
        return new Review(selected, List.copyOf(related), alsoMatch.stream().map(Report::number).toList(),
                alsoMatch.isEmpty() ? selected.revision() : groupRevision(group));
    }

    static boolean hasPatientScopedHistory(String type) {
        // Both source selectors require patient evidence before grouping separate deliveries.
        return "HL7".equals(type) || "CML".equals(type);
    }

    private static boolean unassigned(Report report) {
        return report.charts().isEmpty() && report.readings().isEmpty();
    }

    private static String groupRevision(List<Report> reports) {
        return "versions-" + DigestUtils.sha256Hex(String.join(",", reports.stream().map(Report::revision).sorted().toList()));
    }

    /** For initial matching, preserve genuine versions explicitly listed as unassigned on the form. */
    List<Report> requireUnassignedVersions(List<Integer> numbers, int selected, String type, String expected,
                                           int destination, LoggedInInfo actor) {
        if (!hasPatientScopedHistory(type)) throw new Changed();
        var unassigned = new ArrayList<Report>();
        for (int number : numbers) {
            Report report = describe(number, type, routes.findByLabNoAndLabTypeForUpdate(number, type));
            if (unassigned(report)) {
                unassigned.add(report);
            } else if (number == selected) {
                throw new Changed();
            }
        }
        if (!allowed(actor, destination, SecurityInfoManager.WRITE)) throw new SecurityException("access to patient record is restricted");
        requireRevision(groupRevision(unassigned), expected);
        return unassigned;
    }

    /** A legacy PathNet row and its shared inbox routing must still describe the patient shown in the picker. */
    @Transactional(readOnly = true)
    public String pathnetRevision(int messageId, int pid, int displayedPatient, LoggedInInfo actor) {
        var link = pathnetLinks.find(pid);
        if ((link == null ? 0 : link.getDemographicNo()) != displayedPatient) return null;
        Report report = accessibleReport(messageId, "BCP", actor);
        return report == null ? null : report.revision();
    }

    private Report accessibleReport(int number, String type, LoggedInInfo actor) {
        Report report = describe(number, type, routes.findByLabNoAndLabType(number, type));
        return affectedCharts(report).stream().allMatch(chart -> allowed(actor, chart, SecurityInfoManager.READ))
                ? report : null;
    }

    /** Called under the report lock immediately before the route, readings and audit are written. */
    Report requireCurrent(int number, String type, String expected, int destination, LoggedInInfo actor) {
        Report report = describe(number, type, routes.findByLabNoAndLabTypeForUpdate(number, type));
        var charts = affectedCharts(report);
        charts.add(destination);
        for (int chart : charts) {
            if (!allowed(actor, chart, SecurityInfoManager.WRITE)) throw new SecurityException("access to patient record is restricted");
        }
        requireRevision(report.revision(), expected);
        return report;
    }

    private boolean allowed(LoggedInInfo actor, int chart, String right) {
        return security.hasPrivilege(actor, "_lab", right, String.valueOf(chart))
                && security.isAllowedAccessToPatientRecord(actor, chart);
    }

    private static TreeSet<Integer> affectedCharts(Report report) {
        var charts = new TreeSet<>(report.charts());
        for (Reading reading : report.readings()) {
            if (reading.chart() != null && reading.chart() > 0) charts.add(reading.chart());
        }
        return charts;
    }

    private Report describe(int number, String type, List<PatientLabRouting> routings) {
        var charts = new TreeSet<Integer>();
        var components = routeComponents(routings);
        for (PatientLabRouting row : routings) addChart(charts, row.getDemographicNo());
        if ("BCP".equals(type)) {
            for (var pid : pathnetPatients.findByMessageId(number)) {
                var link = pathnetLinks.find(pid.getId());
                Integer patient = link == null ? null : link.getDemographicNo();
                components.add("pid:" + pid.getId() + ":" + patient);
                addChart(charts, patient);
            }
        }
        List<Reading> readings = "HL7".equals(type)
                ? describeReadings(measurements.findByValue(LabPatientUnlinkService.LAB_NO_EXTENSION, Integer.toString(number)))
                : List.of();
        return new Report(number, List.copyOf(charts), readings, revision(number, type, components, readings));
    }

    private static void addChart(TreeSet<Integer> charts, Integer patient) {
        if (patient != null && patient > 0) charts.add(patient);
    }

    /** Snapshot for the unlink control on one displayed report. */
    @Transactional(readOnly = true)
    public String hl7Revision(int number) {
        return describe(number, "HL7", routes.findByLabNoAndLabType(number, "HL7")).revision();
    }

    /** Compare the very same routing rows and readings the unlink transaction will change. */
    static String hl7Revision(int number, List<PatientLabRouting> routes, List<Measurement> readings) {
        return revision(number, "HL7", routeComponents(routes), describeReadings(readings));
    }

    private static List<Reading> describeReadings(List<Measurement> readings) {
        return readings.stream().map(reading -> new Reading(reading.getId(), reading.getDemographicId()))
                .distinct().sorted(java.util.Comparator.comparingInt(Reading::id)).toList();
    }

    private static TreeSet<String> routeComponents(List<PatientLabRouting> routes) {
        var components = new TreeSet<String>();
        for (PatientLabRouting row : routes) components.add(routeIdentity(row));
        return components;
    }

    private static String routeIdentity(PatientLabRouting route) {
        return route.getId() + ":" + route.getDemographicNo() + ":"
                + (route.getDateModified() == null ? "" : route.getDateModified().getTime());
    }

    private static String revision(int number, String type, TreeSet<String> components, List<Reading> readings) {
        for (Reading reading : readings) components.add("reading:" + reading.id() + ":" + reading.chart());
        return DigestUtils.sha256Hex(type + ":" + number + ":" + String.join(",", components));
    }

    static void requireRevision(String current, String expected) {
        if (!current.equals(expected)) throw new Changed();
    }
}
