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

import java.io.ByteArrayInputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import javax.swing.text.Document;
import javax.swing.text.rtf.RTFEditorKit;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.lab.LabRequestReportLink;
import io.github.carlos_emr.carlos.lab.ca.all.AcknowledgementData;
import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData;
import io.github.carlos_emr.carlos.lab.ca.all.pageUtil.EmbeddedLabDocumentLoader;
import io.github.carlos_emr.carlos.lab.ca.all.pageUtil.LabEmbeddedPdfPreviewModel;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.ExcellerisOntarioHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MEDITECHHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.OlisHl7DisplayHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.PATHL7Handler;
import io.github.carlos_emr.carlos.lab.pageUtil.LabDisplayAjaxViewModel.DisplayRow;
import io.github.carlos_emr.carlos.lab.pageUtil.LabDisplayAjaxViewModel.HeaderSection;
import io.github.carlos_emr.carlos.lab.pageUtil.LabDisplayAjaxViewModel.RowKind;
import io.github.carlos_emr.carlos.lab.pageUtil.LabDisplayAjaxViewModel.Settings;
import io.github.carlos_emr.carlos.lab.pageUtil.LabDisplayAjaxViewModel.TicklerItem;
import io.github.carlos_emr.carlos.lab.pageUtil.LabDisplayAjaxViewModel.VersionAck;
import io.github.carlos_emr.carlos.lab.pageUtil.LabDisplayAjaxViewModel.VersionLink;
import io.github.carlos_emr.carlos.lab.service.LabPdfPreviewSettings;
import io.github.carlos_emr.carlos.lab.service.LabPdfPreviewSettingsService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.AppointmentManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.mds.data.ReportStatus;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Assembles {@link LabDisplayAjaxViewModel} for {@code lab/CA/ALL/labDisplayAjax.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class LabDisplayAjaxViewModelAssembler {

    private static final int PREVIEW_COLSPAN = 8;
    private static final String RTF_DISCLAIMER =
            "IMPORTANT DISCLAIMER: You are viewing a PREVIEW of the original report. The rich text formatting "
                    + "contained in the original report may convey critical information that must be considered for "
                    + "clinical decision making. Please refer to the ORIGINAL report, by clicking 'Print', prior to "
                    + "making any decision on diagnosis or treatment.";

    private final UserPropertyDAO userPropertyDao;
    private final PatientLabRoutingDao patientLabRoutingDao;
    private final Hl7TextInfoDao hl7TextInfoDao;
    private final TicklerManager ticklerManager;
    private final LabPdfPreviewSettingsService labPdfPreviewSettingsService;
    private final AppointmentManager appointmentManager;

    /**
     * Creates the assembler.
     *
     * @param userPropertyDao UserPropertyDAO user preference repository
     * @param patientLabRoutingDao PatientLabRoutingDao patient lab routing repository
     * @param hl7TextInfoDao Hl7TextInfoDao HL7 metadata repository
     * @param ticklerManager TicklerManager linked tickler service
     * @param labPdfPreviewSettingsService LabPdfPreviewSettingsService embedded PDF preview settings
     * @param appointmentManager AppointmentManager next appointment service
     */
    public LabDisplayAjaxViewModelAssembler(
            UserPropertyDAO userPropertyDao,
            PatientLabRoutingDao patientLabRoutingDao,
            Hl7TextInfoDao hl7TextInfoDao,
            TicklerManager ticklerManager,
            LabPdfPreviewSettingsService labPdfPreviewSettingsService,
            AppointmentManager appointmentManager) {
        this.userPropertyDao = userPropertyDao;
        this.patientLabRoutingDao = patientLabRoutingDao;
        this.hl7TextInfoDao = hl7TextInfoDao;
        this.ticklerManager = ticklerManager;
        this.labPdfPreviewSettingsService = labPdfPreviewSettingsService;
        this.appointmentManager = appointmentManager;
    }

    /**
     * Builds the HL7 inbox preview fragment model and logs the READ audit entry.
     *
     * @param rawSegmentId String requested HL7 segment identifier
     * @param providerNo String optional provider number for the open inbox list
     * @param searchProviderNo String optional search provider number
     * @param loggedInInfo LoggedInInfo signed-in provider
     * @param request HttpServletRequest current request
     * @param printError boolean whether a PDF print error should be displayed
     * @return LabDisplayAjaxViewModel immutable fragment model
     */
    public LabDisplayAjaxViewModel assemble(
            String rawSegmentId,
            String providerNo,
            String searchProviderNo,
            LoggedInInfo loggedInInfo,
            HttpServletRequest request,
            boolean printError) {
        Locale locale = LocaleUtils.resolveBundleLocale(request);
        if (rawSegmentId == null || rawSegmentId.trim().isEmpty() || !rawSegmentId.trim().matches("\\d+")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid segmentID");
        }
        String segmentId = rawSegmentId.trim();
        CarlosProperties props = CarlosProperties.getInstance();

        UserProperty ackProp = userPropertyDao.getProp(providerNo, UserProperty.LAB_ACK_COMMENT);
        boolean skipComment = ackProp != null && "yes".equalsIgnoreCase(ackProp.getValue());

        UserProperty recallDelegateProp = userPropertyDao.getProp(providerNo, UserProperty.LAB_RECALL_DELEGATE);
        UserProperty recallAssigneeProp = userPropertyDao.getProp(providerNo, UserProperty.LAB_RECALL_TICKLER_ASSIGNEE);
        UserProperty recallPriorityProp = userPropertyDao.getProp(providerNo, UserProperty.LAB_RECALL_TICKLER_PRIORITY);
        boolean recall = recallDelegateProp != null;
        String recallTicklerQuery = "";
        if (recall) {
            String delegate = Objects.toString(recallDelegateProp.getValue(), "");
            String priority = recallPriorityProp == null ? "" : Objects.toString(recallPriorityProp.getValue(), "");
            String assigneeParam = (recallAssigneeProp != null && "yes".equals(recallAssigneeProp.getValue()))
                    ? "&taskTo=" + URLEncoder.encode(delegate, StandardCharsets.UTF_8)
                    : "";
            recallTicklerQuery = assigneeParam + "&priority=" + URLEncoder.encode(priority, StandardCharsets.UTF_8)
                    + "&recall";
        }

        Map<String, Object> reqMap = LabRequestReportLink.getLinkByReport("hl7TextMessage", Long.valueOf(segmentId));
        String reqId = Objects.toString(reqMap.get("id"), "");
        String reqTableId = Objects.toString(LabRequestReportLink.getRequestTableId(reqMap), "");

        String demographicId = "";
        for (PatientLabRouting routing : patientLabRoutingDao.findByLabNoAndLabType(
                ConversionUtils.fromIntString(segmentId), "HL7")) {
            demographicId = String.valueOf(routing.getDemographicNo());
        }

        String actorProvider = loggedInInfo == null ? "" : Objects.toString(loggedInInfo.getLoggedInProviderNo(), "");
        boolean isLinkedToDemographic = !demographicId.isEmpty() && !"0".equals(demographicId);
        if (isLinkedToDemographic) {
            LogAction.addLog(actorProvider, LogConst.READ, LogConst.CON_HL7_LAB, segmentId,
                    request.getRemoteAddr(), demographicId);
        } else {
            LogAction.addLog(actorProvider, LogConst.READ, LogConst.CON_HL7_LAB, segmentId,
                    request.getRemoteAddr());
        }

        boolean ackFlag = false;
        String labStatus = "";
        List<ReportStatus> ackList = AcknowledgementData.getAcknowledgements(segmentId);
        if (ackList != null) {
            for (ReportStatus reportStatus : ackList) {
                // Match against oscarProviderNo (CARLOS provider number), never getProviderNo() (#4124).
                if (providerNo != null && providerNo.equals(reportStatus.getOscarProviderNo())) {
                    labStatus = Objects.toString(reportStatus.getStatus(), "");
                    if ("A".equals(labStatus)) {
                        ackFlag = true;
                        break;
                    }
                }
            }
        }

        Hl7textResultsData.DisplayLabVersions displayVersions =
                Hl7textResultsData.getMatchingLabsForDisplay(segmentId);
        String multiLabId = Objects.toString(displayVersions.labIds(), "");
        boolean cmlVersionChainUnavailable = !displayVersions.reliable();
        int version = 0;
        String[] multiIds = multiLabId.isEmpty() ? new String[0] : multiLabId.split(",");
        if (multiIds.length > 1) {
            for (int k = 0; k < multiIds.length; k++) {
                if (multiIds[k].equals(segmentId)) {
                    version = k;
                }
            }
        }

        MessageHandler handler = Factory.getHandler(segmentId);
        if (handler == null) {
            return LabDisplayAjaxViewModel.unreadable(locale);
        }

        LabPdfPreviewSettings previewSettings = labPdfPreviewSettingsService.load();
        String hl7 = Objects.toString(Factory.getHL7Body(segmentId), "");
        int labNo = Integer.parseInt(segmentId);
        Hl7TextInfo hl7Lab = hl7TextInfoDao.findLabId(labNo);
        String label = (hl7Lab != null && hl7Lab.getLabel() != null) ? hl7Lab.getLabel() : "";
        String discipline = (hl7Lab != null && hl7Lab.getDiscipline() != null) ? hl7Lab.getDiscipline() : "";
        boolean showDiscipline = hl7Lab != null && "ExcellerisON".equals(handler.getMsgType())
                && hl7Lab.getDiscipline() != null;

        String nextAppointment = "";
        if (isLinkedToDemographic) {
            try {
                nextAppointment = Objects.toString(
                        appointmentManager.getNextAppointmentDate(Integer.parseInt(demographicId)), "");
            } catch (Exception ex) {
                MiscUtils.getLogger().error("Could not fetch next appointment{}", LogSafe.exceptionTrace(ex));
            }
        }

        String ctx = request.getContextPath() == null ? "" : request.getContextPath();
        String forwardPickerUrl = LocalAddress.of(ctx + "/oscarMDS/ViewSelectProviderAltView")
                .with("doc_no", segmentId)
                .with("providerNo", providerNo)
                .with("searchProviderNo", searchProviderNo)
                .toString();
        String searchPatientUrl = searchProviderNo != null
                ? LocalAddress.of(ctx + "/oscarMDS/SearchPatient")
                        .with("labType", "HL7")
                        .with("segmentID", segmentId)
                        .with("name", handler.getLastName() + ", " + handler.getFirstName())
                        .toString()
                : "";
        String linkReqUrl = LocalAddress.of(ctx + "/lab/ViewLinkReq")
                .with("table", "hl7TextMessage")
                .with("rptid", segmentId)
                .with("reqid", reqId)
                .with("demographicNo", demographicId)
                .toString();

        List<VersionLink> versionLinks = buildVersionLinks(ctx, segmentId, multiLabId, multiIds, providerNo, searchProviderNo);
        List<TicklerItem> ticklers = buildTicklers(isLinkedToDemographic, loggedInInfo, labNo, displayVersions.labIds(), demographicId);
        List<VersionAck> versionAcks = buildVersionAcks(segmentId, multiIds);
        String unnamedTest = LocaleUtils.getMessage(locale, "oscarMDS.segmentDisplay.unnamedTest");
        List<HeaderSection> sections = buildSections(handler, ctx, segmentId, demographicId, unnamedTest, previewSettings, request);

        String orderStatus = Objects.toString(handler.getOrderStatus(), "");
        String msgType = Objects.toString(handler.getMsgType(), "");
        String reportStatusLabel = "F".equals(orderStatus) ? "Final"
                : "C".equals(orderStatus) ? "Corrected"
                : ("PATHL7".equals(msgType) && "P".equals(orderStatus)) ? "Preliminary"
                : "X".equals(orderStatus) ? "DELETED"
                : orderStatus;

        Settings settings = new Settings(
                ctx,
                segmentId,
                version,
                actorProvider,
                skipComment,
                "yes".equals(props.getProperty("confirmAck", "")),
                recallTicklerQuery,
                LocaleUtils.getMessage(locale, "oscarMDS.segmentDisplay.msgComment"),
                LocaleUtils.getMessage(locale, "oscarMDS.index.msgConfirmAcknowledge"),
                LocaleUtils.getMessage(locale, "oscarMDS.index.msgConfirmAcknowledgeUnmatched"),
                LocaleUtils.getMessage(locale, "oscarMDS.segmentDisplay.msgConfirmRemoveLabel"),
                LocaleUtils.getMessage(locale, "oscarMDS.segmentDisplay.msgLabelRequired"),
                LocaleUtils.getMessage(locale, "oscarMDS.segmentDisplay.msgLabelNotSaved"),
                LocaleUtils.getMessage(locale, "oscarMDS.segmentDisplay.msgCommentNotSaved"),
                LocaleUtils.getMessage(locale, "oscarMDS.segmentDisplay.msgReviewNotSaved"));

        return new LabDisplayAjaxViewModel(
                locale,
                false,
                printError,
                cmlVersionChainUnavailable,
                segmentId,
                String.valueOf(labNo),
                multiLabId,
                Objects.toString(providerNo, ""),
                Objects.toString(searchProviderNo, ""),
                searchProviderNo != null,
                labStatus,
                ackFlag,
                skipComment,
                version,
                label,
                label.isEmpty() ? "(not set)" : label,
                label.isEmpty(),
                discipline,
                showDiscipline,
                demographicId,
                !isLinkedToDemographic,
                URLEncoder.encode(handler.getLastName() + ", " + handler.getFirstName(), StandardCharsets.UTF_8),
                reqId,
                reqTableId,
                linkReqUrl,
                recall,
                forwardPickerUrl,
                searchPatientUrl,
                nextAppointment,
                Objects.toString(handler.getPatientName(), ""),
                Objects.toString(handler.getDOB(), ""),
                Objects.toString(handler.getAge(), ""),
                Objects.toString(handler.getSex(), ""),
                Objects.toString(handler.getHealthNum(), ""),
                Objects.toString(handler.getHomePhone(), ""),
                Objects.toString(handler.getWorkPhone(), ""),
                Objects.toString(handler.getPatientLocation(), ""),
                Objects.toString(handler.getServiceDate(), ""),
                handler instanceof ExcellerisOntarioHandler,
                handler instanceof ExcellerisOntarioHandler excelleris
                        ? Objects.toString(excelleris.getReportStatusChangeDate(), "")
                        : "",
                reportStatusLabel,
                Objects.toString(handler.getClientRef(), ""),
                Objects.toString(handler.getAccessionNum(), ""),
                Objects.toString(handler.getNteForPID(), ""),
                Objects.toString(handler.getDocName(), ""),
                Objects.toString(handler.getCCDocs(), ""),
                hl7,
                versionLinks,
                ticklers,
                versionAcks,
                sections,
                settings);
    }

    private List<VersionLink> buildVersionLinks(
            String ctx, String segmentId, String multiLabId, String[] multiIds, String providerNo, String searchProviderNo) {
        if (multiIds.length <= 1) {
            return List.of();
        }
        List<VersionLink> links = new ArrayList<>(multiIds.length + 1);
        for (int i = 0; i < multiIds.length; i++) {
            String id = multiIds[i].trim();
            boolean current = multiIds[i].equals(segmentId);
            String url = current ? "" : versionUrl(ctx, id, multiLabId, providerNo, searchProviderNo, false);
            links.add(new VersionLink("v" + (i + 1), current, url));
        }
        links.add(new VersionLink("All", false, versionUrl(ctx, segmentId, multiLabId, providerNo, searchProviderNo, true)));
        return links;
    }

    private static String versionUrl(
            String ctx, String segmentId, String multiLabId, String providerNo, String searchProviderNo, boolean all) {
        LocalAddress addr = LocalAddress.of(ctx + "/lab/CA/ALL/ViewLabDisplay")
                .with("segmentID", segmentId)
                .with("multiID", multiLabId)
                .with("providerNo", providerNo);
        if (searchProviderNo != null) {
            addr.with("searchProviderNo", searchProviderNo);
        }
        if (all) {
            addr.with("all", "true");
        }
        return addr.toString();
    }

    private List<TicklerItem> buildTicklers(
            boolean isLinked, LoggedInInfo loggedInInfo, int labNo, String resolvedLabIds, String demographicId) {
        if (!isLinked) {
            return List.of();
        }
        List<Tickler> found = ticklerManager.getTicklersForLabDisplay(
                loggedInInfo, labNo, resolvedLabIds, Integer.valueOf(demographicId));
        List<TicklerItem> items = new ArrayList<>(found.size());
        for (Tickler tickler : found) {
            String status = tickler.getStatus().toString();
            String priority = tickler.getPriority().toString();
            String assignee = tickler.getAssignee() != null
                    ? tickler.getAssignee().getLastName() + ", " + tickler.getAssignee().getFirstName()
                    : "N/A";
            items.add(new TicklerItem(
                    "C".equals(status),
                    "High".equals(priority),
                    priority,
                    String.valueOf(tickler.getServiceDate()),
                    assignee,
                    "C".equals(status) ? "Completed" : "Active",
                    Objects.toString(tickler.getMessage(), "")));
        }
        return items;
    }

    private List<VersionAck> buildVersionAcks(String segmentId, String[] multiIds) {
        List<VersionAck> blocks = new ArrayList<>();
        boolean startFlag = false;
        for (int j = multiIds.length - 1; j >= 0; j--) {
            List<ReportStatus> ackList = AcknowledgementData.getAcknowledgements(multiIds[j]);
            if (multiIds[j].equals(segmentId)) {
                startFlag = true;
            }
            if (startFlag && ackList != null && !ackList.isEmpty()) {
                List<LabDisplayAjaxViewModel.AckEntry> entries = new ArrayList<>(ackList.size());
                for (ReportStatus report : ackList) {
                    String status = Objects.toString(report.getStatus(), "");
                    String statusLabel = "A".equals(status) ? "Acknowledged"
                            : "F".equals(status) ? "Filed but not Acknowledged"
                            : "Not Acknowledged";
                    String comment = Objects.toString(report.getComment(), "");
                    entries.add(new LabDisplayAjaxViewModel.AckEntry(
                            Objects.toString(report.getProviderName(), ""),
                            Objects.toString(report.getOscarProviderNo(), ""),
                            statusLabel,
                            String.valueOf(report.getTimestamp()),
                            comment.isEmpty() ? "no comment" : "comment: ",
                            comment));
                }
                blocks.add(new VersionAck(multiIds.length > 1, "v" + (j + 1), String.valueOf(j), entries));
            }
        }
        return blocks;
    }

    private List<HeaderSection> buildSections(
            MessageHandler handler,
            String ctx,
            String segmentId,
            String demographicId,
            String unnamedTest,
            LabPdfPreviewSettings previewSettings,
            HttpServletRequest request) {
        List<String> headers = handler.getHeaders();
        int obrCount = handler.getOBRCount();
        int previewCount = 0;
        String msgType = Objects.toString(handler.getMsgType(), "");
        List<HeaderSection> sections = new ArrayList<>(headers.size());

        for (String header : headers) {
            boolean isUnstructuredDoc = false;
            boolean isVihaRtf = false;
            boolean isSgOrCdc = false;
            if ("PATHL7".equals(msgType) && handler instanceof PATHL7Handler pathl7) {
                isUnstructuredDoc = pathl7.unstructuredDocCheck(header);
                isVihaRtf = pathl7.vihaRtfCheck(header);
                String location = Objects.toString(handler.getPatientLocation(), "");
                isSgOrCdc = "SG".equals(location) || "CDC".equals(location);
            }

            List<DisplayRow> rows = new ArrayList<>();
            for (int j = 0; j < obrCount; j++) {
                boolean obrFlag = false;
                int obxCount = handler.getOBXCount(j);

                if ("ExcellerisON".equals(msgType) && handler instanceof ExcellerisOntarioHandler excelleris
                        && header.equals(handler.getObservationHeader(j, 0))) {
                    String orderRequestStatus = Objects.toString(excelleris.getOrderStatus(j), "");
                    int obrCommentCount = handler.getOBRCommentCount(j);
                    if (ExcellerisOntarioHandler.OrderStatus.DELETED.getDescription().equals(orderRequestStatus)) {
                        continue;
                    }
                    if (obxCount > 0 || !orderRequestStatus.isEmpty() || obrCommentCount > 0) {
                        obrFlag = true;
                        rows.add(new DisplayRow(RowKind.OBR_HEADER, false, "", "",
                                Objects.toString(handler.getOBRName(j), ""), orderRequestStatus,
                                false, "", "", false, false, false, false, false, "", "", false,
                                "", "", "", "", "", null));
                    }
                }

                for (int k = 0; k < obxCount; k++) {
                    String obxName = MessageHandler.displayName(handler, j, k, unnamedTest);
                    boolean isAllowedDuplicate = false;
                    if ("PATHL7".equals(msgType)) {
                        String rawName = Objects.toString(handler.getOBXName(j, k), "");
                        String ident = Objects.toString(handler.getOBXIdentifier(j, k), "");
                        if (("Culture".equals(rawName) && "6463-4".equals(ident))
                                || ("Organism".equals(rawName) && ("X433".equals(ident) || "X30011".equals(ident)))) {
                            isAllowedDuplicate = true;
                        }
                    }
                    boolean hasName = !obxName.isEmpty();
                    boolean matchesHeader = header.equals(MessageHandler.headingOf(handler, j, k));
                    boolean narrativeLine = handler instanceof MEDITECHHandler && obxName.isEmpty()
                            && (!StringUtils.defaultString(handler.getOBXResult(j, k)).isBlank()
                                    || handler.getOBXCommentCount(j, k) > 0);
                    if ("EPSILON".equals(msgType)) {
                        hasName = true;
                        matchesHeader = true;
                    } else if ("HHSEMR".equals(msgType) || narrativeLine) {
                        hasName = true;
                    }

                    if (!"DNS".equals(handler.getOBXResultStatus(j, k)) && hasName && matchesHeader) {
                        boolean blocked = handler.isTestResultBlocked(j, k);
                        String obrName = Objects.toString(handler.getOBRName(j), "");
                        if (!obrFlag && !obrName.isEmpty() && !(obxName.contains(obrName) && obxCount < 2)
                                && !"ExcellerisON".equals(msgType)) {
                            obrFlag = true;
                        }
                        String abnormal = MessageHandler.measurementFlag(handler, j, k, handler.getOBXAbnormalFlag(j, k));
                        String lineClass = "L".equals(abnormal) ? "HiLoRes"
                                : "A".equals(abnormal) ? "AbnormalRes" : "NormalRes";
                        EmbeddedLabDocumentLoader.Inspection embeddedDocument = handler.isOBXEmbeddedDocument(j, k)
                                ? EmbeddedLabDocumentLoader.inspect(handler, j, k, previewSettings.maxBytes())
                                : null;
                        boolean isPdf = embeddedDocument != null && embeddedDocument.isPdf();
                        boolean isUnsupported = embeddedDocument != null && embeddedDocument.isUndisplayable();
                        boolean isEdText = embeddedDocument != null
                                && embeddedDocument.status() == EmbeddedLabDocumentLoader.Status.TEXT;
                        String downloadHref = LocalAddress.of(ctx + "/lab/DownloadEmbeddedDocumentFromLab")
                                .with("labNo", segmentId).with("segment", j).with("group", k).toString();
                        String viewHref = LocalAddress.of(ctx + "/lab/ViewEmbeddedDocumentFromLab")
                                .with("labNo", segmentId).with("segment", j).with("group", k).toString();
                        String labValuesUrl = LocalAddress.of(ctx + "/lab/CA/ON/ViewLabValues")
                                .with("testName", obxName)
                                .with("demo", demographicId)
                                .with("labType", "HL7")
                                .with("identifier", handler.getOBXIdentifier(j, k))
                                .toString();
                        String observationHref = isPdf ? downloadHref : labValuesUrl;
                        String indent = obrFlag ? "\u00A0 \u00A0 \u00A0" : "\u00A0";

                        if ("EPSILON".equals(msgType)) {
                            if (header.equals(handler.getOBXIdentifier(j, k))) {
                                LabEmbeddedPdfPreviewModel preview = LabEmbeddedPdfPreviewModel.prepare(
                                        embeddedDocument, viewHref, previewSettings, PREVIEW_COLSPAN, previewCount, request);
                                if (preview.rendersFrame()) {
                                    previewCount++;
                                }
                                String resultText = isEdText
                                        ? Objects.toString(handler.getOBXEmbeddedDocumentText(j, k), "")
                                        : Objects.toString(handler.getOBXResult(j, k), "");
                                if (!obxName.isEmpty()) {
                                    rows.add(new DisplayRow(RowKind.OBX_DATA, false, lineClass, indent, "", "",
                                            true, obxName, observationHref, isPdf, isUnsupported, false, false, false,
                                            resultText, downloadHref, blocked,
                                            Objects.toString(handler.getOBXAbnormalFlag(j, k), ""),
                                            Objects.toString(handler.getOBXReferenceRange(j, k), ""),
                                            Objects.toString(handler.getOBXUnits(j, k), ""),
                                            Objects.toString(handler.getTimeStamp(j, k), ""),
                                            Objects.toString(handler.getOBXResultStatus(j, k), ""),
                                            preview));
                                } else {
                                    rows.add(new DisplayRow(RowKind.OBX_NARRATIVE, false, "NormalRes", "", "", "",
                                            false, "", "", isPdf, isUnsupported, false, false, false,
                                            resultText, downloadHref, blocked, "", "", "", "", "", preview));
                                }
                            }
                        } else if (embeddedDocument == null && "HHSEMR".equals(msgType)) {
                            if (!obxName.isEmpty()) {
                                rows.add(new DisplayRow(RowKind.OBX_DATA, false, lineClass, indent, "", "",
                                        true, obxName, labValuesUrl, false, false, false, false, false,
                                        Objects.toString(handler.getOBXResult(j, k), ""), "", blocked,
                                        Objects.toString(handler.getOBXAbnormalFlag(j, k), ""),
                                        Objects.toString(handler.getOBXReferenceRange(j, k), ""),
                                        Objects.toString(handler.getOBXUnits(j, k), ""),
                                        Objects.toString(handler.getTimeStamp(j, k), ""),
                                        Objects.toString(handler.getOBXResultStatus(j, k), ""),
                                        null));
                            } else {
                                rows.add(new DisplayRow(RowKind.OBX_NARRATIVE, false, "NormalRes", "", "", "",
                                        false, "", "", false, false, false, false, false,
                                        Objects.toString(handler.getOBXResult(j, k), ""), "", blocked,
                                        "", "", "", "", "", null));
                            }
                            String nte = Objects.toString(handler.getNteForOBX(j, k), "");
                            if (!nte.isEmpty()) {
                                rows.add(narrative(nte));
                            }
                            for (int l = 0; l < handler.getOBXCommentCount(j, k); l++) {
                                rows.add(narrative(Objects.toString(handler.getOBXComment(j, k, l), "")));
                            }
                        } else {
                            LabEmbeddedPdfPreviewModel preview = LabEmbeddedPdfPreviewModel.prepare(
                                    embeddedDocument, viewHref, previewSettings, PREVIEW_COLSPAN, previewCount, request);
                            if (preview.rendersFrame()) {
                                previewCount++;
                            }
                            if (isUnstructuredDoc && !isPdf && !isUnsupported) {
                                boolean hideLabel = MessageHandler.isSameTestAsRowBefore(handler, j, k, unnamedTest)
                                        && obxCount > 1;
                                boolean hideTime = k > 0 && obxCount > 1
                                        && Objects.toString(handler.getTimeStamp(j, k), "")
                                                .equals(handler.getTimeStamp(j, k - 1));
                                String textValue = isVihaRtf
                                        ? extractRtfPlainText(handler.getOBXResult(j, k))
                                        : isEdText
                                                ? Objects.toString(handler.getOBXEmbeddedDocumentText(j, k), "")
                                                : Objects.toString(handler.getOBXResult(j, k), "");
                                rows.add(new DisplayRow(RowKind.OBX_DATA, false, lineClass, indent, "", "",
                                        !hideLabel, hideLabel ? "" : obxName, labValuesUrl, false, false, false, true,
                                        isVihaRtf, textValue, "", blocked, "", "", "",
                                        hideTime ? "" : Objects.toString(handler.getTimeStamp(j, k), ""),
                                        "", preview));
                            } else if (narrativeLine) {
                                rows.add(new DisplayRow(RowKind.MEDITECH_NARRATIVE, false, lineClass, "", "", "",
                                        false, "", "", false, false, false, true, false,
                                        Objects.toString(handler.getOBXResult(j, k), ""), "", blocked,
                                        "", "", "",
                                        Objects.toString(handler.getTimeStamp(j, k), ""),
                                        Objects.toString(handler.getOBXResultStatus(j, k), ""),
                                        preview));
                            } else {
                                String valueType = Objects.toString(handler.getOBXValueType(j, k), "");
                                boolean hideLabel = "PATHL7".equals(msgType) && !isAllowedDuplicate && obxCount > 1
                                        && MessageHandler.isSameTestAsRowBefore(handler, j, k, unnamedTest)
                                        && ("TX".equals(valueType) || "FT".equals(valueType));
                                String rawResult = Objects.toString(handler.getOBXResult(j, k), "");
                                boolean longSgCdc = embeddedDocument == null && rawResult.length() > 100 && isSgOrCdc;
                                boolean italicValue = false;
                                String resultText = rawResult;
                                if (isEdText) {
                                    if (handler instanceof ExcellerisOntarioHandler excelleris
                                            && !StringUtils.defaultString(excelleris.getOBXSubId(j, k)).isEmpty()) {
                                        italicValue = true;
                                        resultText = Objects.toString(excelleris.getOBXSubIdWithEmbeddedDocumentText(j, k), "");
                                    } else {
                                        resultText = Objects.toString(handler.getOBXEmbeddedDocumentText(j, k), "");
                                    }
                                } else if (handler instanceof ExcellerisOntarioHandler excelleris
                                        && !StringUtils.defaultString(excelleris.getOBXSubId(j, k)).isEmpty()) {
                                    italicValue = true;
                                    resultText = Objects.toString(excelleris.getOBXSubIdWithObservationValue(j, k), "");
                                }
                                rows.add(new DisplayRow(RowKind.OBX_DATA, false, lineClass, indent, "", "",
                                        !hideLabel, hideLabel ? "" : obxName, observationHref, isPdf, isUnsupported,
                                        italicValue, longSgCdc, false, resultText, downloadHref, blocked,
                                        Objects.toString(handler.getOBXAbnormalFlag(j, k), ""),
                                        Objects.toString(handler.getOBXReferenceRange(j, k), ""),
                                        Objects.toString(handler.getOBXUnits(j, k), ""),
                                        Objects.toString(handler.getTimeStamp(j, k), ""),
                                        Objects.toString(handler.getOBXResultStatus(j, k), ""),
                                        preview));
                            }
                            for (int l = 0; l < handler.getOBXCommentCount(j, k); l++) {
                                rows.add(narrative(Objects.toString(handler.getOBXComment(j, k, l), "")));
                            }
                        }
                    } else {
                        for (int l = 0; l < handler.getOBXCommentCount(j, k); l++) {
                            rows.add(narrative(Objects.toString(handler.getOBXComment(j, k, l), "")));
                        }
                    }
                }

                if (!"EPSILON".equals(msgType) && header.equals(handler.getOBRCommentHeader(j))) {
                    for (int k = 0; k < handler.getOBRCommentCount(j); k++) {
                        if (!obrFlag && MessageHandler.displayName(handler, j, 0, "unnamed").isEmpty()) {
                            rows.add(new DisplayRow(RowKind.OBR_HEADER, false, "", "",
                                    Objects.toString(handler.getOBRName(j), ""), "",
                                    false, "", "", false, false, false, false, false, "", "", false,
                                    "", "", "", "", "", null));
                            obrFlag = true;
                        }
                        rows.add(narrative(Objects.toString(handler.getOBRComment(j, k), "")));
                        if (!"HHSEMR".equals(msgType) && !"TRUENORTH".equals(msgType) && !"MEDITECH".equals(msgType)
                                && MessageHandler.displayName(handler, j, k, "unnamed").isEmpty()) {
                            String result = Objects.toString(handler.getOBXResult(j, k), "");
                            rows.add(new DisplayRow(RowKind.OBR_RESULT_FALLBACK, false, "", "", "", "",
                                    false, "", "", false, false, false, true, false,
                                    result, "", !result.isEmpty() && handler.isTestResultBlocked(j, k),
                                    "", "", "", "", "", null));
                        }
                    }
                }
            }

            boolean orderInfo = header.endsWith(OlisHl7DisplayHandler.ORDER_INFORMATION);
            String title = StringUtils.removeEnd(header, OlisHl7DisplayHandler.ORDER_INFORMATION);
            sections.add(new HeaderSection(title, orderInfo, isUnstructuredDoc, rows));
        }
        return sections;
    }

    private static DisplayRow narrative(String text) {
        return new DisplayRow(RowKind.OBX_NARRATIVE, false, "NormalRes", "", "", "",
                false, "", "", false, false, false, true, false,
                text, "", false, "", "", "", "", "", null);
    }

    private static String extractRtfPlainText(String rtf) {
        if (rtf == null || rtf.isEmpty()) {
            return RTF_DISCLAIMER;
        }
        try {
            byte[] rtfBytes = rtf.getBytes(StandardCharsets.UTF_8);
            ByteArrayInputStream rtfStream = new ByteArrayInputStream(rtfBytes);
            RTFEditorKit rtfParser = new RTFEditorKit();
            Document doc = rtfParser.createDefaultDocument();
            rtfParser.read(rtfStream, doc, 0);
            return doc.getText(0, doc.getLength()) + "\n" + RTF_DISCLAIMER;
        } catch (Exception ex) {
            MiscUtils.getLogger().error("Unable to parse VIHA RTF lab result preview{}", LogSafe.exceptionTrace(ex));
            return RTF_DISCLAIMER;
        }
    }
}
