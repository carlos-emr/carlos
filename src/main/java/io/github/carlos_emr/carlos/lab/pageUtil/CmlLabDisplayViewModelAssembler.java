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
import java.util.Map;
import java.util.Objects;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.lab.LabRequestReportLink;
import io.github.carlos_emr.carlos.lab.ca.on.CML.CMLLabTest;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.AppointmentManager;
import io.github.carlos_emr.carlos.mds.data.ReportStatus;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Assembles {@link CmlLabDisplayViewModel} for {@code lab/CA/ON/CMLDisplay.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class CmlLabDisplayViewModelAssembler {

    private final PatientLabRoutingDao patientLabRoutingDao;
    private final AppointmentManager appointmentManager;

    /**
     * Creates the assembler.
     *
     * @param patientLabRoutingDao PatientLabRoutingDao routing lookup repository
     * @param appointmentManager AppointmentManager next-appointment lookup service
     */
    public CmlLabDisplayViewModelAssembler(
            PatientLabRoutingDao patientLabRoutingDao, AppointmentManager appointmentManager) {
        this.patientLabRoutingDao = patientLabRoutingDao;
        this.appointmentManager = appointmentManager;
    }

    /**
     * Builds the Ontario CML lab display view model and records the READ audit entry.
     *
     * @param segmentId String CML report identifier
     * @param providerNo String optional provider number
     * @param searchProviderNo String optional search provider number
     * @param user LoggedInInfo signed-in provider
     * @param remoteAddr String client remote address for audit log
     * @param contextPath String servlet context path
     * @return CmlLabDisplayViewModel immutable page model
     */
    public CmlLabDisplayViewModel assemble(
            String segmentId,
            String providerNo,
            String searchProviderNo,
            LoggedInInfo user,
            String remoteAddr,
            String contextPath) {
        String safeSeg = StringUtils.noNull(segmentId);
        String numericSeg = "";
        try {
            numericSeg = Integer.toString(Integer.parseInt(safeSeg));
        } catch (NumberFormatException ignored) {
            numericSeg = "";
        }

        CMLLabTest lab = new CMLLabTest();
        lab.populateLab(safeSeg);

        Map<String, Object> reqMap = LabRequestReportLink.getLinkByReport("labPatientPhysicianInfo", Long.valueOf(safeSeg));
        String reqId = Objects.toString(reqMap.get("id"), "");
        String reqTableId = Objects.toString(LabRequestReportLink.getRequestTableId(reqMap), "");

        PatientLabRouting routing = patientLabRoutingDao.findByLabNo(ConversionUtils.fromIntString(safeSeg));
        String routedDemographicId = routing != null ? ConversionUtils.toIntString(routing.getDemographicNo()) : "";

        String actorProvider = user == null ? "" : Objects.toString(user.getLoggedInProviderNo(), "");
        if (lab.demographicNo != null && !"null".equals(lab.demographicNo)) {
            LogAction.addLog(actorProvider, LogConst.READ, LogConst.CON_HL7_LAB, safeSeg, remoteAddr, lab.demographicNo);
        } else {
            LogAction.addLog(actorProvider, LogConst.READ, LogConst.CON_HL7_LAB, safeSeg, remoteAddr);
        }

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
            MiscUtils.getLogger().error("Error calculating CML patient age", ex);
        }

        String ctx = contextPath == null ? "" : contextPath;
        String safeProvider = StringUtils.noNull(providerNo);
        String lastName = Objects.toString(lab.pLastName, "");
        String firstName = Objects.toString(lab.pFirstName, "");
        String linkReqUrl = LocalAddress.of(ctx + "/lab/ViewLinkReq")
                .with("table", "labPatientPhysicianInfo")
                .with("rptid", safeSeg)
                .with("reqid", reqId)
                .with("demographicNo", routedDemographicId)
                .toString();
        String msgUrl = hasDemographic
                ? LocalAddress.of(ctx + "/messenger/SendDemoMessage").with("demographic_no", demographicNo).toString()
                : "";
        String ticklerUrl = hasDemographic
                ? LocalAddress.of(ctx + "/tickler/ForwardDemographicTickler").with("demographic_no", demographicNo).toString()
                : "";
        String searchPatientUrl = searchProviderNo != null
                ? LocalAddress.of(ctx + "/oscarMDS/SearchPatient")
                        .with("labType", "CML")
                        .with("segmentID", safeSeg)
                        .with("name", lastName + ", " + firstName)
                        .toString()
                : "";

        List<CmlLabDisplayViewModel.VersionLink> versions = new ArrayList<>();
        String multiLabId = Objects.toString(lab.multiLabId, "");
        if (!multiLabId.isEmpty()) {
            String[] multiIds = multiLabId.split(",");
            if (multiIds.length > 1) {
                for (int i = 0; i < multiIds.length; i++) {
                    String id = multiIds[i];
                    boolean current = id.equals(safeSeg);
                    String url = "";
                    if (!current) {
                        LocalAddress addr = LocalAddress.of(ctx + "/lab/CA/ON/ViewCMLDisplay")
                                .with("segmentID", id)
                                .with("multiID", multiLabId)
                                .with("providerNo", safeProvider);
                        if (searchProviderNo != null) {
                            addr.with("searchProviderNo", searchProviderNo);
                        }
                        url = addr.toString();
                    }
                    versions.add(new CmlLabDisplayViewModel.VersionLink("v" + (i + 1), current, url));
                }
            }
        }

        List<CmlLabDisplayViewModel.VersionStatus> statuses = new ArrayList<>();
        boolean showStatusSection = !"U".equals(lab.status);
        if (showStatusSection && !multiLabId.isEmpty()) {
            String[] multiIds = multiLabId.split(",");
            boolean startFlag = false;
            for (int j = multiIds.length - 1; j >= 0; j--) {
                if (multiIds[j].equals(safeSeg)) {
                    startFlag = true;
                }
                if (startFlag) {
                    List<ReportStatus> statusArray = lab.getStatusArray(multiIds[j]);
                    if (!statusArray.isEmpty()) {
                        List<CmlLabDisplayViewModel.AckRow> acks = new ArrayList<>(statusArray.size());
                        for (ReportStatus report : statusArray) {
                            String statusText = Objects.toString(report.getStatus(), "");
                            String comment = Objects.toString(report.getComment(), "");
                            acks.add(new CmlLabDisplayViewModel.AckRow(
                                    Objects.toString(report.getProviderName(), ""),
                                    statusText,
                                    "Acknowledged".equals(statusText),
                                    Objects.toString(report.getTimestamp(), ""),
                                    comment.isEmpty() ? "no comment" : "comment : " + comment));
                        }
                        statuses.add(new CmlLabDisplayViewModel.VersionStatus(
                                multiIds.length > 1, "v" + (j + 1), acks));
                    }
                }
            }
        }

        ArrayList<?> groupLabs = lab.getGroupResults(lab.labResults);
        List<CmlLabDisplayViewModel.ResultGroup> groups = new ArrayList<>(groupLabs.size());
        for (Object item : groupLabs) {
            CMLLabTest.GroupResults group = (CMLLabTest.GroupResults) item;
            List<?> rawResults = group.getLabResults();
            List<CmlLabDisplayViewModel.ResultRow> rows = new ArrayList<>(rawResults.size());
            for (Object rawResult : rawResults) {
                CMLLabTest.LabResult result = (CMLLabTest.LabResult) rawResult;
                String lineClass = "A".equals(result.abn) ? "AbnormalRes" : "NormalRes";
                String testHistoryUrl = LocalAddress.of(ctx + "/lab/CA/ON/ViewLabValues")
                        .with("testName", result.testName)
                        .with("demo", demographicNo)
                        .with("labType", "CML")
                        .toString();
                rows.add(new CmlLabDisplayViewModel.ResultRow(
                        result.isLabResult(),
                        lineClass,
                        Objects.toString(result.testName, ""),
                        testHistoryUrl,
                        Objects.toString(result.result, ""),
                        Objects.toString(result.abn, ""),
                        Objects.toString(result.getReferenceRange(), ""),
                        Objects.toString(result.units, ""),
                        Objects.toString(lab.collectionDate, ""),
                        Objects.toString(result.locationId, ""),
                        Objects.toString(result.description, "")));
            }
            groups.add(new CmlLabDisplayViewModel.ResultGroup(Objects.toString(group.groupName, ""), rows));
        }

        String healthNumber = Objects.toString(lab.pHealthNum, "");
        return new CmlLabDisplayViewModel(
                safeSeg,
                numericSeg,
                safeProvider,
                providerNo != null,
                searchProviderNo != null,
                lab.versionChainReliable,
                hasDemographic,
                Objects.toString(demographicNo, ""),
                lastName,
                firstName,
                Objects.toString(lab.pDOB, ""),
                patientAge,
                Objects.toString(lab.pSex, ""),
                healthNumber.startsWith("X"),
                healthNumber,
                Objects.toString(lab.pPhone, ""),
                Objects.toString(lab.serviceDate, ""),
                "F".equals(lab.status) ? "Final" : "Partial",
                Objects.toString(lab.docNum, ""),
                Objects.toString(lab.accessionNum, ""),
                Objects.toString(lab.docName, ""),
                reqTableId,
                linkReqUrl,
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
