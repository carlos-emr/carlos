/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.lab.ca.bc.PathNet.PathnetLabTest;
import io.github.carlos_emr.carlos.managers.AppointmentManager;
import io.github.carlos_emr.carlos.mds.data.ReportStatus;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Assembles {@link PathNetLabDisplayViewModel} for {@code lab/CA/BC/labDisplay.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class PathNetLabDisplayViewModelAssembler {

    private final AppointmentManager appointmentManager;

    /**
     * Creates the assembler.
     *
     * @param appointmentManager AppointmentManager next-appointment lookup service
     */
    public PathNetLabDisplayViewModelAssembler(AppointmentManager appointmentManager) {
        this.appointmentManager = appointmentManager;
    }

    /**
     * Builds the PathNet lab display view model.
     *
     * @param segmentId String PathNet report identifier
     * @param providerNo String optional provider number
     * @param searchProviderNo String optional search provider number (present when opened from lab module)
     * @param contextPath String servlet context path
     * @return PathNetLabDisplayViewModel immutable page model
     */
    public PathNetLabDisplayViewModel assemble(
            String segmentId, String providerNo, String searchProviderNo, String contextPath) {
        String safeSeg = StringUtils.noNull(segmentId);
        String trimmedSeg = safeSeg.trim();
        String numericSeg = "";
        try {
            if (!trimmedSeg.isEmpty()) {
                long parsed = Long.parseLong(trimmedSeg);
                if (parsed >= 0) {
                    numericSeg = Long.toString(parsed);
                }
            }
        } catch (NumberFormatException ignored) {
            numericSeg = "";
        }

        PathnetLabTest lab = new PathnetLabTest();
        lab.populateLab(safeSeg);
        ArrayList<?> groupLabs = lab.getResults(lab.pid);

        String demographicNo = lab.getDemographicNo();
        boolean hasDemographic = demographicNo != null && !demographicNo.isEmpty()
                && !"null".equalsIgnoreCase(demographicNo);
        String nextAppointment = "";
        if (hasDemographic) {
            try {
                nextAppointment = Objects.toString(
                        appointmentManager.getNextAppointmentDate(Integer.parseInt(demographicNo)), "");
            } catch (Exception ex) {
                MiscUtils.getLogger().error("Could not fetch next appointment{}", LogSafe.exceptionTrace(ex));
            }
        }

        String patientAge = "";
        try {
            patientAge = Objects.toString(lab.getAge(), "");
        } catch (Exception ex) {
            MiscUtils.getLogger().error("Error calculating PathNet patient age", ex);
        }

        String ctx = contextPath == null ? "" : contextPath;
        String safeProvider = StringUtils.noNull(providerNo);
        String patientName = Objects.toString(lab.pName, "");
        String msgUrl = hasDemographic
                ? LocalAddress.of(ctx + "/messenger/SendDemoMessage").with("demographic_no", demographicNo).toString()
                : "";
        String ticklerUrl = hasDemographic
                ? LocalAddress.of(ctx + "/tickler/ForwardDemographicTickler").with("demographic_no", demographicNo).toString()
                : "";
        String searchPatientUrl = searchProviderNo != null
                ? LocalAddress.of(ctx + "/oscarMDS/SearchPatient")
                        .with("labType", "BCP")
                        .with("segmentID", safeSeg)
                        .with("name", patientName)
                        .toString()
                : "";

        List<PathNetLabDisplayViewModel.VersionLink> versions = new ArrayList<>();
        String multiLabId = Objects.toString(lab.multiLabId, "");
        if (!multiLabId.isEmpty()) {
            String[] multiIds = multiLabId.split(",");
            if (multiIds.length > 1) {
                for (int i = 0; i < multiIds.length; i++) {
                    String id = multiIds[i];
                    boolean current = id.equals(safeSeg);
                    String url = "";
                    if (!current) {
                        LocalAddress addr = LocalAddress.of(ctx + "/lab/CA/BC/ViewLabDisplay")
                                .with("segmentID", id)
                                .with("multiID", multiLabId)
                                .with("providerNo", safeProvider);
                        if (searchProviderNo != null) {
                            addr.with("searchProviderNo", searchProviderNo);
                        }
                        url = addr.toString();
                    }
                    versions.add(new PathNetLabDisplayViewModel.VersionLink("v" + (i + 1), current, url));
                }
            }
        }

        List<PathNetLabDisplayViewModel.VersionStatus> statuses = new ArrayList<>();
        boolean showStatusSection = !"U".equals(lab.status);
        if (showStatusSection && !multiLabId.isEmpty()) {
            String[] multiIds = multiLabId.split(",");
            boolean startFlag = false;
            for (int j = multiIds.length - 1; j >= 0; j--) {
                List<ReportStatus> statusArray = lab.getStatusArray(multiIds[j]);
                if (multiIds[j].equals(safeSeg)) {
                    startFlag = true;
                }
                if (startFlag && !statusArray.isEmpty()) {
                    List<PathNetLabDisplayViewModel.AckRow> acks = new ArrayList<>(statusArray.size());
                    for (ReportStatus rs : statusArray) {
                        String statusText = Objects.toString(rs.getStatus(), "");
                        String comment = Objects.toString(rs.getComment(), "");
                        acks.add(new PathNetLabDisplayViewModel.AckRow(
                                Objects.toString(rs.getProviderName(), ""),
                                statusText,
                                "Acknowledged".equals(statusText),
                                Objects.toString(rs.getTimestamp(), ""),
                                comment.isEmpty() ? "no comment" : "comment : " + comment));
                    }
                    statuses.add(new PathNetLabDisplayViewModel.VersionStatus(
                            multiIds.length > 1, "v" + (j + 1), acks));
                }
            }
        }

        List<PathNetLabDisplayViewModel.ResultGroup> groups = new ArrayList<>(groupLabs.size());
        for (Object item : groupLabs) {
            PathnetLabTest.GroupResults group = (PathnetLabTest.GroupResults) item;
            List<?> rawResults = group.getLabResults();
            List<PathNetLabDisplayViewModel.ResultRow> rows = new ArrayList<>(rawResults.size());
            String currentService = "";
            for (Object rawResult : rawResults) {
                PathnetLabTest.LabResult result = (PathnetLabTest.LabResult) rawResult;
                String abnFlag = result.abn != null ? result.abn.trim() : "";
                String lineClass = "NormalRes";
                if (abnFlag.startsWith("A") || abnFlag.startsWith("H") || ">".equals(abnFlag)) {
                    lineClass = "AbnormalRes";
                } else if (abnFlag.startsWith("L") || "<".equals(abnFlag)) {
                    lineClass = "HiLoRes";
                }
                boolean isLab = result.isLabResult();
                boolean showService = false;
                String serviceName = Objects.toString(result.service_name, "");
                if (isLab && !currentService.equals(serviceName)) {
                    showService = true;
                    currentService = serviceName;
                }
                String testHistoryUrl = LocalAddress.of(ctx + "/lab/CA/ON/ViewLabValues")
                        .with("testName", result.testName)
                        .with("demo", demographicNo)
                        .with("labType", "BCP")
                        .toString();
                rows.add(new PathNetLabDisplayViewModel.ResultRow(
                        isLab,
                        showService,
                        serviceName,
                        lineClass,
                        Objects.toString(result.testName, ""),
                        testHistoryUrl,
                        Objects.toString(result.result, ""),
                        Objects.toString(result.abn, ""),
                        Objects.toString(result.getReferenceRange(), ""),
                        Objects.toString(result.units, ""),
                        Objects.toString(result.timeStamp, ""),
                        Objects.toString(result.locationId, ""),
                        Objects.toString(result.resultStatus, ""),
                        result.notes != null,
                        Objects.toString(result.notes, "")));
            }
            List<String> headers = new ArrayList<>();
            for (Object header : group.getHeaderResults()) {
                headers.add(Objects.toString(header, ""));
            }
            groups.add(new PathNetLabDisplayViewModel.ResultGroup(
                    Objects.toString(group.groupName, ""), rows, headers));
        }

        String healthNumber = Objects.toString(lab.pHealthNum, "");
        return new PathNetLabDisplayViewModel(
                safeSeg,
                numericSeg,
                multiLabId,
                safeProvider,
                providerNo != null,
                searchProviderNo != null,
                lab.isReportFound(),
                lab.isLoadFailed(),
                hasDemographic,
                Objects.toString(demographicNo, ""),
                patientName,
                Objects.toString(lab.pDOB, ""),
                patientAge,
                Objects.toString(lab.pSex, ""),
                healthNumber.startsWith("X"),
                healthNumber,
                Objects.toString(lab.pPhone, ""),
                Objects.toString(lab.patientLocation, ""),
                Objects.toString(lab.serviceDate, ""),
                Objects.toString(lab.status, ""),
                Objects.toString(lab.docNum, ""),
                Objects.toString(lab.accessionNum, ""),
                Objects.toString(lab.docName, ""),
                Objects.toString(lab.ccedDocs, ""),
                nextAppointment,
                ctx + "/oscarMDS/ViewSelectProvider",
                msgUrl,
                ticklerUrl,
                searchPatientUrl,
                versions,
                showStatusSection,
                statuses,
                groups);
    }
}
