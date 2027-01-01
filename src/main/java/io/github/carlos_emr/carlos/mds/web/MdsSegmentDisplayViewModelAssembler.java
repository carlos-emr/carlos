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
package io.github.carlos_emr.carlos.mds.web;

import io.github.carlos_emr.carlos.utility.LogSafe;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.managers.AppointmentManager;
import io.github.carlos_emr.carlos.mds.data.GroupedReports;
import io.github.carlos_emr.carlos.mds.data.Headers;
import io.github.carlos_emr.carlos.mds.data.MDSSegmentData;
import io.github.carlos_emr.carlos.mds.data.PatientData;
import io.github.carlos_emr.carlos.mds.data.ReportStatus;
import io.github.carlos_emr.carlos.mds.data.Results;
import io.github.carlos_emr.carlos.mds.web.MdsSegmentDisplayViewModel.AntibioticRow;
import io.github.carlos_emr.carlos.mds.web.MdsSegmentDisplayViewModel.ReportSection;
import io.github.carlos_emr.carlos.mds.web.MdsSegmentDisplayViewModel.ResultRow;
import io.github.carlos_emr.carlos.mds.web.MdsSegmentDisplayViewModel.SectionBlock;
import io.github.carlos_emr.carlos.mds.web.MdsSegmentDisplayViewModel.StatusEntry;
import io.github.carlos_emr.carlos.mds.web.MdsSegmentDisplayViewModel.VersionLink;
import io.github.carlos_emr.carlos.mds.web.MdsSegmentDisplayViewModel.VersionStatus;
import io.github.carlos_emr.carlos.util.StringUtils;

/**
 * Assembles an immutable {@link MdsSegmentDisplayViewModel} for {@code oscarMDS/SegmentDisplay.jsp}.
 *
 * <p>Requires wiring into {@code LabDisplayController#showMds} by the coordinator after Wave W4.</p>
 *
 * @since 2026-12-31
 */
@Service
public class MdsSegmentDisplayViewModelAssembler {

    private static final Logger LOGGER = LoggerFactory.getLogger(MdsSegmentDisplayViewModelAssembler.class);
    private static final String MICROBIOLOGY_FLAG = "MICROBIOLOGY CULTURE";

    private final AppointmentManager appointmentManager;
    private final Supplier<MDSSegmentData> segmentDataFactory;
    private final Supplier<CommonLabResultData> labResultDataFactory;
    private final Supplier<PatientData> patientDataFactory;

    /**
     * Creates the assembler with the Spring-managed appointment manager.
     *
     * @param appointmentManager AppointmentManager lookup for next scheduled appointment
     */
    @Autowired
    public MdsSegmentDisplayViewModelAssembler(AppointmentManager appointmentManager) {
        this(appointmentManager, MDSSegmentData::new, CommonLabResultData::new, PatientData::new);
    }

    MdsSegmentDisplayViewModelAssembler(AppointmentManager appointmentManager,
                                        Supplier<MDSSegmentData> segmentDataFactory,
                                        Supplier<CommonLabResultData> labResultDataFactory,
                                        Supplier<PatientData> patientDataFactory) {
        this.appointmentManager = appointmentManager;
        this.segmentDataFactory = segmentDataFactory;
        this.labResultDataFactory = labResultDataFactory;
        this.patientDataFactory = patientDataFactory;
    }

    /**
     * Assembles all display data for one authorized MDS report.
     *
     * @param segmentId String authorized MDS report identifier
     * @param providerNo String viewing provider number (nullable)
     * @param searchProviderNo String inbox provider filter (null when opened from e-chart)
     * @param status String inbox review status filter (nullable)
     * @return MdsSegmentDisplayViewModel immutable view model
     */
    public MdsSegmentDisplayViewModel assemble(String segmentId, String providerNo,
                                               String searchProviderNo, String status) {
        String safeSegmentId = StringUtils.noNull(segmentId);
        String safeProviderNo = StringUtils.noNull(providerNo);
        boolean calledFromEChart = searchProviderNo == null;
        String safeSearchProviderNo = StringUtils.noNull(searchProviderNo);
        String safeStatus = StringUtils.noNull(status);

        MDSSegmentData mdsSegmentData = segmentDataFactory.get();
        mdsSegmentData.populateMDSSegmentData(safeSegmentId);

        CommonLabResultData commonLabResultData = labResultDataFactory.get();
        // Always resolve the version chain server-side; never trust a client multiID parameter.
        String multiLabId = StringUtils.noNull(commonLabResultData.getMatchingLabs(safeSegmentId, "MDS"));
        String demoNo = StringUtils.noNull(commonLabResultData.getDemographicNo(safeSegmentId, "MDS"));
        boolean hasDemo = !demoNo.isEmpty() && !"null".equalsIgnoreCase(demoNo);

        PatientData.Patient patient = patientDataFactory.get().getPatient(safeSegmentId);
        String patientName = patient == null ? "" : StringUtils.noNull(patient.getPatientName());
        String rawHealthNumber = patient == null ? "" : StringUtils.noNull(patient.getHealthNumber());
        String healthLabelKey = rawHealthNumber.startsWith("X")
                ? "oscarMDS.segmentDisplay.formHealthNumber"
                : "oscarMDS.segmentDisplay.formMDSIDNumber";
        String healthNumber = rawHealthNumber.length() > 1 ? rawHealthNumber.substring(1) : rawHealthNumber;

        boolean showAcknowledge = providerNo != null && !mdsSegmentData.getAcknowledgedStatus(providerNo);
        String nextAppointment = hasDemo ? loadNextAppointment(demoNo) : "";

        String[] multiIds = multiLabId.isEmpty() ? new String[0] : multiLabId.split(",");
        List<VersionLink> versions = buildVersionLinks(multiIds, safeSegmentId, multiLabId,
                safeProviderNo, calledFromEChart, safeSearchProviderNo, safeStatus);
        List<VersionStatus> statusHistory = buildStatusHistory(multiIds, safeSegmentId);
        List<ReportSection> sections = buildSections(mdsSegmentData, demoNo);

        String patientSearchUrl = LocalAddress.of("/oscarMDS/SearchPatient")
                .with("labType", "MDS")
                .with("segmentID", safeSegmentId)
                .with("name", patientName)
                .toString();
        String apptHistoryUrl = LocalAddress.of("/demographic/DemographicApptHistory")
                .with("demographic_no", hasDemo ? demoNo : "")
                .with("orderby", "appointment_date")
                .with("dboperation", "appt_history")
                .with("limit1", 0)
                .with("limit2", 25)
                .toString();
        String msgUrl = hasDemo
                ? LocalAddress.of("/messenger/SendDemoMessage").with("demographic_no", demoNo).toString()
                : "";
        String ticklerUrl = hasDemo
                ? LocalAddress.of("/tickler/ForwardDemographicTickler").with("demographic_no", demoNo).toString()
                : "";

        return new MdsSegmentDisplayViewModel(
                safeSegmentId,
                multiLabId,
                safeProviderNo,
                safeSearchProviderNo,
                calledFromEChart,
                safeStatus,
                hasDemo ? demoNo : "",
                hasDemo,
                showAcknowledge,
                nextAppointment,
                patientName,
                patient == null ? "" : StringUtils.noNull(patient.getDOB()),
                patient == null ? "" : StringUtils.noNull(patient.getAge()),
                patient == null ? "" : StringUtils.noNull(patient.getSex()),
                healthLabelKey,
                healthNumber,
                patient == null ? "" : StringUtils.noNull(patient.getHomePhone()),
                patient == null ? "" : StringUtils.noNull(patient.getWorkPhone()),
                patient == null ? "" : StringUtils.noNull(patient.getPatientLocation()),
                StringUtils.noNull(mdsSegmentData.reportDate),
                StringUtils.noNull(mdsSegmentData.reportStatus),
                StringUtils.noNull(mdsSegmentData.clientNo),
                StringUtils.noNull(mdsSegmentData.accessionNo),
                mdsSegmentData.providers == null ? "" : StringUtils.noNull(mdsSegmentData.providers.referringDoctor),
                mdsSegmentData.providers == null ? "" : StringUtils.noNull(mdsSegmentData.providers.admittingDoctor),
                mdsSegmentData.providers == null ? "" : StringUtils.noNull(mdsSegmentData.providers.consultingDoctor),
                mdsSegmentData.isLoadFailed(),
                patientSearchUrl,
                apptHistoryUrl,
                msgUrl,
                ticklerUrl,
                versions,
                statusHistory,
                sections);
    }

    private String loadNextAppointment(String demoNo) {
        if (appointmentManager == null) {
            return "";
        }
        try {
            return StringUtils.noNull(appointmentManager.getNextAppointmentDate(Integer.parseInt(demoNo)));
        } catch (Exception e) {
            LOGGER.error("Could not fetch next appointment for MDS report{}", LogSafe.exceptionTrace(e));
            return "";
        }
    }

    private static List<VersionLink> buildVersionLinks(String[] multiIds, String segmentId, String multiLabId,
                                                       String providerNo, boolean calledFromEChart,
                                                       String searchProviderNo, String status) {
        if (multiIds.length <= 1) {
            return List.of();
        }
        List<VersionLink> links = new ArrayList<>(multiIds.length);
        for (int i = 0; i < multiIds.length; i++) {
            String id = multiIds[i];
            boolean current = id.equals(segmentId);
            String url = "";
            if (!current) {
                LocalAddress address = LocalAddress.of("/oscarMDS/ViewSegmentDisplay")
                        .with("segmentID", id)
                        .with("multiID", multiLabId)
                        .with("providerNo", providerNo);
                if (!calledFromEChart) {
                    address.with("searchProviderNo", searchProviderNo);
                }
                address.with("status", status);
                url = address.toString();
            }
            links.add(new VersionLink(i + 1, current, url));
        }
        return links;
    }

    private List<VersionStatus> buildStatusHistory(String[] multiIds, String segmentId) {
        List<VersionStatus> history = new ArrayList<>();
        boolean startFlag = false;
        for (int j = multiIds.length - 1; j >= 0; j--) {
            String versionId = multiIds[j];
            MDSSegmentData currentData = segmentDataFactory.get();
            currentData.populateMDSSegmentData(versionId);
            if (versionId.equals(segmentId)) {
                startFlag = true;
            }
            if (!startFlag) {
                continue;
            }
            boolean loadFailedOlder = currentData.isLoadFailed() && !versionId.equals(segmentId);
            List<StatusEntry> entries = new ArrayList<>();
            for (ReportStatus rs : currentData.statusArray) {
                boolean ack = "Acknowledged".equals(rs.getStatus());
                String comment = (rs.getComment() == null || rs.getComment().isEmpty())
                        ? "no comment"
                        : "comment : " + rs.getComment();
                entries.add(new StatusEntry(
                        StringUtils.noNull(rs.getProviderName()),
                        StringUtils.noNull(rs.getStatus()),
                        ack,
                        StringUtils.noNull(rs.getTimestamp()),
                        comment));
            }
            if (loadFailedOlder || !entries.isEmpty()) {
                history.add(new VersionStatus(j + 1, multiIds.length > 1, loadFailedOlder, entries));
            }
        }
        return history;
    }

    private static List<ReportSection> buildSections(MDSSegmentData data, String demoNo) {
        List<ReportSection> sections = new ArrayList<>(data.headersArray.size());
        for (int i = 0; i < data.headersArray.size(); i++) {
            Headers header = data.headersArray.get(i);
            boolean microbiology = MICROBIOLOGY_FLAG.equals(header.reportFlag);
            List<String> headings = new ArrayList<>();
            int lineNum = 0;
            if (header.reportHeading != null) {
                for (String heading : header.reportHeading) {
                    headings.add(StringUtils.noNull(heading));
                }
                lineNum++;
            }
            int lineNumBefore = lineNum;
            List<SectionBlock> blocks = new ArrayList<>();
            int j = 0;
            while (j < header.groupedReportsArray.size()) {
                GroupedReports group = header.groupedReportsArray.get(j);
                if (microbiology && isOrganismGroup(group)) {
                    int firstOrg = j;
                    int lastOrg = j;
                    while (lastOrg + 1 < header.groupedReportsArray.size()
                            && isOrganismGroup(header.groupedReportsArray.get(lastOrg + 1))) {
                        lastOrg++;
                    }
                    blocks.add(buildSensitivityBlock(header.groupedReportsArray, firstOrg, lastOrg));
                    lineNum += (lastOrg - firstOrg + 2);
                    j = lastOrg + 1;
                } else {
                    for (Results result : group.resultsArray) {
                        if (isSkippedResult(result)) {
                            continue;
                        }
                        blocks.add(new SectionBlock(false, List.of(), List.of(), 0,
                                buildResultRow(result, group, microbiology, lineNum % 2 == 1, demoNo)));
                        lineNum++;
                    }
                    j++;
                }
            }
            sections.add(new ReportSection(
                    i,
                    StringUtils.noNull(header.reportFlag),
                    microbiology,
                    headings,
                    lineNumBefore == lineNum,
                    blocks));
        }
        return sections;
    }

    private static boolean isOrganismGroup(GroupedReports group) {
        return !group.resultsArray.isEmpty()
                && group.resultsArray.get(0).name != null
                && group.resultsArray.get(0).name.startsWith("ORG");
    }

    private static boolean isSkippedResult(Results result) {
        String status = StringUtils.noNull(result.resultStatus);
        return status.startsWith("DNR") || (status.startsWith("Deleted") && result.notes == null);
    }

    private static SectionBlock buildSensitivityBlock(List<GroupedReports> groups, int firstOrg, int lastOrg) {
        List<String> organisms = new ArrayList<>();
        for (int m = firstOrg; m <= lastOrg; m++) {
            organisms.add(StringUtils.noNull(groups.get(m).resultsArray.get(0).getLabNotes(0)));
        }
        Set<String> seenAntibiotics = new HashSet<>();
        List<AntibioticRow> rows = new ArrayList<>();
        for (int m = firstOrg; m <= lastOrg; m++) {
            GroupedReports group = groups.get(m);
            for (int n = 1; n < group.resultsArray.size(); n++) {
                String antibioticName = StringUtils.noNull(group.resultsArray.get(n).name);
                if (!seenAntibiotics.add(antibioticName)) {
                    continue;
                }
                List<String> values = new ArrayList<>();
                for (int p = firstOrg; p <= lastOrg; p++) {
                    String matchValue = "";
                    GroupedReports organismGroup = groups.get(p);
                    for (int q = 1; q < organismGroup.resultsArray.size(); q++) {
                        Results candidate = organismGroup.resultsArray.get(q);
                        if (antibioticName.equals(candidate.name)) {
                            matchValue = StringUtils.noNull(candidate.observationValue);
                            break;
                        }
                    }
                    values.add(matchValue);
                }
                rows.add(new AntibioticRow(antibioticName, values));
            }
        }
        return new SectionBlock(true, organisms, rows, 6 - lastOrg + firstOrg, null);
    }

    private static ResultRow buildResultRow(Results result, GroupedReports group, boolean microbiology,
                                            boolean alternateRow, String demoNo) {
        String abnFlag = StringUtils.noNull(result.abnormalFlags);
        String resultStatus = StringUtils.noNull(result.resultStatus);
        String cssClass;
        if (resultStatus.startsWith("Corrected")) {
            cssClass = "CorrectedRes";
        } else if (microbiology) {
            cssClass = "HI".equals(abnFlag) ? "AbnormalRes" : ("LO".equals(abnFlag) ? "HiLoRes" : "NormalRes");
        } else {
            int offset = abnFlag.indexOf('~') + 1;
            cssClass = abnFlag.startsWith("HI", offset) ? "AbnormalRes"
                    : (abnFlag.startsWith("LO", offset) ? "HiLoRes" : "NormalRes");
        }
        boolean lineContinued = StringUtils.noNull(result.observationValue).isEmpty() && result.notes != null;
        List<String> notes = new ArrayList<>();
        if (result.notes != null) {
            for (Object note : result.notes) {
                notes.add(note == null ? "" : String.valueOf(note));
            }
        }
        String valuesUrl = LocalAddress.of("/lab/CA/ON/ViewLabValues")
                .with("testName", result.name)
                .with("demo", demoNo)
                .with("labType", "MDS")
                .toString();
        return new ResultRow(
                cssClass,
                alternateRow,
                StringUtils.noNull(result.name),
                valuesUrl,
                lineContinued,
                StringUtils.noNull(result.observationValue),
                abnFlag,
                StringUtils.noNull(result.referenceRange),
                StringUtils.noNull(result.units),
                microbiology ? "" : StringUtils.noNull(group.timeStamp),
                StringUtils.noNull(result.labID),
                resultStatus,
                notes);
    }
}
