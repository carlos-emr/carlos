/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 *
 * Derived from WEB-INF/jsp/lab/CA/ALL/labDisplay.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.io.ByteArrayInputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import javax.swing.text.Document;
import javax.swing.text.rtf.RTFEditorKit;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementMapDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.MeasurementMap;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisPatientResolver;
import io.github.carlos_emr.carlos.lab.LabRequestReportLink;
import io.github.carlos_emr.carlos.lab.ca.all.AcknowledgementData;
import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData;
import io.github.carlos_emr.carlos.lab.ca.all.pageUtil.EmbeddedLabDocumentLoader;
import io.github.carlos_emr.carlos.lab.ca.all.pageUtil.LabEmbeddedPdfPreviewModel;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.AlphaHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.CLSHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.ExcellerisOntarioHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.GDMLHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MEDITECHHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.OlisHl7DisplayHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.PATHL7Handler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.SpireHandler;
import io.github.carlos_emr.carlos.lab.ca.all.util.LabVersionComparator;
import io.github.carlos_emr.carlos.lab.pageUtil.LabDisplayViewModel.AckEntry;
import io.github.carlos_emr.carlos.lab.pageUtil.LabDisplayViewModel.ClientMessages;
import io.github.carlos_emr.carlos.lab.pageUtil.LabDisplayViewModel.ClientSettings;
import io.github.carlos_emr.carlos.lab.pageUtil.LabDisplayViewModel.FilingCandidate;
import io.github.carlos_emr.carlos.lab.pageUtil.LabDisplayViewModel.HeaderSection;
import io.github.carlos_emr.carlos.lab.pageUtil.LabDisplayViewModel.LabHistoryConfig;
import io.github.carlos_emr.carlos.lab.pageUtil.LabDisplayViewModel.LinkedTickler;
import io.github.carlos_emr.carlos.lab.pageUtil.LabDisplayViewModel.MacroOption;
import io.github.carlos_emr.carlos.lab.pageUtil.LabDisplayViewModel.MissingTest;
import io.github.carlos_emr.carlos.lab.pageUtil.LabDisplayViewModel.NormalRange;
import io.github.carlos_emr.carlos.lab.pageUtil.LabDisplayViewModel.PendingTickler;
import io.github.carlos_emr.carlos.lab.pageUtil.LabDisplayViewModel.ReportSection;
import io.github.carlos_emr.carlos.lab.pageUtil.LabDisplayViewModel.ResultRow;
import io.github.carlos_emr.carlos.lab.pageUtil.LabDisplayViewModel.SpireZdsRow;
import io.github.carlos_emr.carlos.lab.pageUtil.LabDisplayViewModel.VersionAckHistory;
import io.github.carlos_emr.carlos.lab.pageUtil.LabDisplayViewModel.VersionLink;
import io.github.carlos_emr.carlos.lab.service.LabAssignmentReviewService;
import io.github.carlos_emr.carlos.lab.service.LabPatientAccess;
import io.github.carlos_emr.carlos.lab.service.LabPdfPreviewSettings;
import io.github.carlos_emr.carlos.lab.service.LabPdfPreviewSettingsService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.AppointmentManager;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.mds.data.ReportStatus;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Assembles the immutable {@link LabDisplayViewModel} for {@code WEB-INF/jsp/lab/CA/ALL/labDisplay.jsp}.
 *
 * <p>Moves all HL7 handler inspection, version-chain checks, access-control flags, tickler lookups,
 * macro parsing, embedded PDF preview preparation, and client settings out of the JSP so the page
 * only renders prepared data.</p>
 *
 * @since 2027-01-01
 */
@Service
public class LabDisplayViewModelAssembler {

    private static final Logger LOG = MiscUtils.getLogger();
    private static final ObjectMapper JSON_MAPPER = new ObjectMapper();
    private static final DateTimeFormatter TICKLER_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final int EMBEDDED_PDF_COLSPAN = 9;
    private static final String MEDLINE_LOINC_BASE_URL =
            "https://apps.nlm.nih.gov/medlineplus/services/mpconnect.cfm?mainSearchCriteria.v.cs=2.16.840.1.113883.6.1&mainSearchCriteria.v.c=";
    private static final String MEDLINE_LOINC_SUFFIX = "&informationRecipient.languageCode.c=en";
    private static final String RTF_DISCLAIMER_SUFFIX =
            "\nIMPORTANT DISCLAIMER: You are viewing a PREVIEW of the original report. The rich text formatting"
                    + " contained in the original report may convey critical information that must be considered for"
                    + " clinical decision making. Please refer to the ORIGINAL report, by clicking 'Print', prior to"
                    + " making any decision on diagnosis or treatment.";

    private static final String LAB_VALUE_HX_DEFAULT =
            "[{\"name\":\"eGFR\",\"LOINC\":\"33914-3\",\"testName\":\"Glomerular Filtration Rate (eGFR)\",\"values\":[],\"dates\":[],\"normalRange\":{\"min\":60,\"max\":999}},"
                    + "{\"name\":\"A1C\",\"LOINC\":\"4548-4\",\"testName\":\"Hemoglobin A1c\",\"values\":[],\"dates\":[],\"normalRange\":{\"min\":4,\"max\":5.9}},"
                    + "{\"name\":\"K\",\"LOINC\":\"2823-3\",\"testName\":\"Potassium\",\"values\":[],\"dates\":[],\"normalRange\":{\"min\":3.5,\"max\":5}},"
                    + "{\"name\":\"CRP\",\"LOINC\":\"1988-5\",\"testName\":\"C Reactive Protein\",\"values\":[],\"dates\":[],\"normalRange\":{\"min\":0,\"max\":7.5}},"
                    + "{\"name\":\"Hb\",\"LOINC\":\"718-7\",\"testName\":\"Hemoglobin\",\"values\":[],\"dates\":[],\"normalRange\":{\"min\":135,\"max\":180}},"
                    + "{\"name\":\"AST\",\"LOINC\":\"1920-8\",\"testName\":\"Aspartate Aminotransferase\",\"values\":[],\"dates\":[],\"normalRange\":{\"min\":0,\"max\":36}},"
                    + "{\"name\":\"ALT\",\"LOINC\":\"1742-6\",\"testName\":\"Alanine Aminotransferase\",\"values\":[],\"dates\":[],\"normalRange\":{\"min\":0,\"max\":50}},"
                    + "{\"name\":\"LDL\",\"LOINC\":\"39469-2\",\"testName\":\"LDL Cholesterol\",\"values\":[],\"dates\":[],\"normalRange\":{\"min\":0,\"max\":0}},"
                    + "{\"name\":\"ACR\",\"LOINC\":\"9318-7\",\"testName\":\"Urine ACR (Albumin/Creatinine Ratio)\",\"values\":[],\"dates\":[],\"normalRange\":{\"min\":0,\"max\":2}},"
                    + "{\"name\":\"PSA\",\"LOINC\":\"2857-1\",\"testName\":\"Total PSA\",\"values\":[],\"dates\":[],\"normalRange\":{\"min\":0,\"max\":0}},"
                    + "{\"name\":\"CEA\",\"LOINC\":\"2039-6\",\"testName\":\"Carcinoembryonic Ag\",\"values\":[],\"dates\":[],\"normalRange\":{\"min\":0,\"max\":0}},"
                    + "{\"name\":\"Ferritin\",\"LOINC\":\"2276-4\",\"testName\":\"Ferritin\",\"values\":[],\"dates\":[],\"normalRange\":{\"min\":50,\"max\":200}},"
                    + "{\"name\":\"TSH\",\"LOINC\":\"3016-3\",\"testName\":\"TSH\",\"values\":[],\"dates\":[],\"normalRange\":{\"min\":0.3,\"max\":5.5}},"
                    + "{\"name\":\"TG\",\"LOINC\":\"14927-8\",\"testName\":\"Triglycerides\",\"values\":[],\"dates\":[],\"normalRange\":{\"min\":0,\"max\":2.3}}]";

    private final SecurityInfoManager securityInfoManager;
    private final PatientLabRoutingDao patientLabRoutingDao;
    private final UserPropertyDAO userPropertyDao;
    private final MeasurementMapDao measurementMapDao;
    private final LabPdfPreviewSettingsService labPdfPreviewSettingsService;
    private final Hl7TextMessageDao hl7TextMessageDao;
    private final Hl7TextInfoDao hl7TextInfoDao;
    private final TicklerManager ticklerManager;
    private final ProviderManager2 providerManager2;
    private final PropertyDao propertyDao;
    private final LabAssignmentReviewService labAssignmentReviewService;
    private final OlisPatientResolver olisPatientResolver;
    private final AppointmentManager appointmentManager;

    /**
     * Request inputs accepted by {@code labDisplay.jsp}.
     *
     * @param segmentId String requested segment/lab number
     * @param providerNo String optional viewing provider number
     * @param searchProviderNo String optional search provider number
     * @param remoteFacilityId String optional remote facility identifier
     * @param remoteLabKey String optional remote lab key
     * @param demographicId String optional demographic hint (replaced by routing lookup for local labs)
     * @param all String optional {@code All} view flag
     * @param multiId String optional comma-separated version list when {@code all} is enabled
     * @param showLatest String optional flag requesting the newest version in the chain
     * @param inWindowParam String optional popup-window indicator
     */
    public record DisplayRequest(
            String segmentId,
            String providerNo,
            String searchProviderNo,
            String remoteFacilityId,
            String remoteLabKey,
            String demographicId,
            String all,
            String multiId,
            String showLatest,
            String inWindowParam) {
    }

    /**
     * Creates a new assembler with all required DAOs and services injected.
     *
     * @param securityInfoManager SecurityInfoManager privilege checks
     * @param patientLabRoutingDao PatientLabRoutingDao patient-lab routing lookups
     * @param userPropertyDao UserPropertyDAO provider preference lookups
     * @param measurementMapDao MeasurementMapDao LOINC mapping lookups
     * @param labPdfPreviewSettingsService LabPdfPreviewSettingsService inline PDF preview settings
     * @param hl7TextMessageDao Hl7TextMessageDao received-timestamp lookups
     * @param hl7TextInfoDao Hl7TextInfoDao lab label and discipline lookups
     * @param ticklerManager TicklerManager pending and lab-linked tickler lookups
     * @param providerManager2 ProviderManager2 file-for-others setting check
     * @param propertyDao PropertyDao colleague opt-out property checks
     * @param labAssignmentReviewService LabAssignmentReviewService assignment revision tokens
     * @param olisPatientResolver OlisPatientResolver unmatched OLIS patient mismatch elements
     * @param appointmentManager AppointmentManager next appointment lookup
     */
    public LabDisplayViewModelAssembler(
            SecurityInfoManager securityInfoManager,
            PatientLabRoutingDao patientLabRoutingDao,
            UserPropertyDAO userPropertyDao,
            MeasurementMapDao measurementMapDao,
            LabPdfPreviewSettingsService labPdfPreviewSettingsService,
            Hl7TextMessageDao hl7TextMessageDao,
            Hl7TextInfoDao hl7TextInfoDao,
            TicklerManager ticklerManager,
            ProviderManager2 providerManager2,
            PropertyDao propertyDao,
            LabAssignmentReviewService labAssignmentReviewService,
            OlisPatientResolver olisPatientResolver,
            AppointmentManager appointmentManager) {
        this.securityInfoManager = securityInfoManager;
        this.patientLabRoutingDao = patientLabRoutingDao;
        this.userPropertyDao = userPropertyDao;
        this.measurementMapDao = measurementMapDao;
        this.labPdfPreviewSettingsService = labPdfPreviewSettingsService;
        this.hl7TextMessageDao = hl7TextMessageDao;
        this.hl7TextInfoDao = hl7TextInfoDao;
        this.ticklerManager = ticklerManager;
        this.providerManager2 = providerManager2;
        this.propertyDao = propertyDao;
        this.labAssignmentReviewService = labAssignmentReviewService;
        this.olisPatientResolver = olisPatientResolver;
        this.appointmentManager = appointmentManager;
    }

    /**
     * Assembles the complete view model for a lab display request.
     *
     * @param input DisplayRequest request parameters
     * @param preResolvedChain Hl7textResultsData.DisplayLabVersions chain resolved by the controller, or {@code null}
     * @param user LoggedInInfo authenticated user
     * @param request HttpServletRequest current servlet request
     * @param printError boolean {@code true} when rendered after a print failure
     * @param auditRead boolean {@code true} to write a {@code READ} audit entry for the selected report
     * @return LabDisplayViewModel ready for {@code labDisplay.jsp}
     */
    public LabDisplayViewModel assemble(
            DisplayRequest input,
            Hl7textResultsData.DisplayLabVersions preResolvedChain,
            LoggedInInfo user,
            HttpServletRequest request,
            boolean printError,
            boolean auditRead) {
        Locale locale = LocaleUtils.resolveBundleLocale(request);
        String contextPath = StringUtils.defaultString(request.getContextPath());
        String baseHref = contextPath + "/";
        String reviewerProviderNo = user.getLoggedInProviderNo();
        String providerNo = input.providerNo() != null ? input.providerNo() : reviewerProviderNo;
        String searchProviderNo = StringUtils.trimToEmpty(input.searchProviderNo());
        String remoteFacilityId = input.remoteFacilityId();
        String remoteLabKey = input.remoteLabKey();
        String segmentId = input.segmentId();
        String demographicId = input.demographicId();
        boolean inWindow = input.inWindowParam() == null || "true".equals(input.inWindowParam());

        CarlosProperties props = CarlosProperties.getInstance();
        UserProperty ackCommentProp = userPropertyDao.getProp(providerNo, UserProperty.LAB_ACK_COMMENT);
        boolean skipComment = ackCommentProp != null && "yes".equalsIgnoreCase(ackCommentProp.getValue());

        UserProperty recallDelegateProp = userPropertyDao.getProp(providerNo, UserProperty.LAB_RECALL_DELEGATE);
        UserProperty recallAssigneeProp = userPropertyDao.getProp(providerNo, UserProperty.LAB_RECALL_TICKLER_ASSIGNEE);
        UserProperty recallPriorityProp = userPropertyDao.getProp(providerNo, UserProperty.LAB_RECALL_TICKLER_PRIORITY);
        boolean recall = recallDelegateProp != null;
        String recallDelegate = recall ? StringUtils.defaultString(recallDelegateProp.getValue()) : "";
        String recallTaskTo = (recall && recallAssigneeProp != null && "yes".equals(recallAssigneeProp.getValue()))
                ? recallDelegate : "";
        String recallTicklerPriority = (recall && recallPriorityProp != null)
                ? StringUtils.defaultString(recallPriorityProp.getValue()) : "";

        LabPdfPreviewSettings previewSettings = labPdfPreviewSettingsService.load();

        boolean shortcutForm1 = "on".equalsIgnoreCase(props.getProperty("appt_formview", ""));
        String formName1 = shortcutForm1 ? StringUtils.defaultString(props.getProperty("appt_formview_name")) : "";
        String formName1Short = shortenFormName(formName1);
        String formName2 = shortcutForm1 ? StringUtils.defaultString(props.getProperty("appt_formview_name2", "")) : "";
        String formName2Short = shortenFormName(formName2);
        boolean shortcutForm2 = shortcutForm1 && !formName2.isEmpty();
        boolean confirmAck = "yes".equals(props.getProperty("confirmAck", ""));
        List<LabHistoryConfig> labHistoryConfigs = loadLabHistoryConfigs(props);

        boolean showAll = input.all() != null && !"null".equalsIgnoreCase(input.all());
        boolean versionChainReliable = true;
        String multiLabId = null;
        String resolvedLabIds = null;
        String[] segmentIds = new String[0];
        List<MessageHandler> handlers = new ArrayList<>();
        MessageHandler primaryHandler = null;
        String hl7 = null;
        String duplicateOfLab = null;
        Map<String, ExcellerisOntarioHandler.OrderStatus> missingTestsMap = new HashMap<>();
        String reqId = "";
        String reqTableId = "";
        boolean isLinkedToDemographic = false;

        if (remoteFacilityId == null) {
            LabPatientAccess.requireLabs(securityInfoManager, patientLabRoutingDao, user,
                    new String[] {segmentId}, "HL7");
            if (showAll) {
                multiLabId = StringUtils.defaultString(input.multiId());
                LabPatientAccess.requireLabs(securityInfoManager, patientLabRoutingDao, user,
                        multiLabId.split(","), "HL7");
            }
            Hl7textResultsData.DisplayLabVersions display = preResolvedChain != null
                    ? preResolvedChain : Hl7textResultsData.getMatchingLabsForDisplay(segmentId);
            resolvedLabIds = display.labIds();
            versionChainReliable = display.reliable();
            if (!versionChainReliable) {
                showAll = false;
            }
            if (showAll) {
                multiLabId = StringUtils.defaultString(input.multiId());
                segmentIds = multiLabId.split(",");
                LabPatientAccess.requireLabs(securityInfoManager, patientLabRoutingDao, user, segmentIds, "HL7");
                for (String sid : segmentIds) {
                    handlers.add(Factory.getHandler(sid));
                }
                primaryHandler = handlers.isEmpty() ? null : handlers.get(0);
            } else {
                multiLabId = resolvedLabIds;
                segmentIds = multiLabId.split(",");
                LabPatientAccess.requireLabs(securityInfoManager, patientLabRoutingDao, user, segmentIds, "HL7");
                if ("true".equals(input.showLatest()) && segmentIds.length > 1) {
                    segmentId = segmentIds[segmentIds.length - 1];
                }
                primaryHandler = Factory.getHandler(segmentId);
                handlers.add(primaryHandler);
                if (primaryHandler != null && "ExcellerisON".equals(primaryHandler.getMsgType()) && segmentIds.length > 1) {
                    LabVersionComparator comparator = new LabVersionComparator(Arrays.asList(segmentIds));
                    duplicateOfLab = comparator.isLabDuplicate(segmentId);
                    missingTestsMap = comparator.findMissingTests(segmentId, true);
                }
                segmentIds = new String[] {segmentId};
                hl7 = Factory.getHL7Body(segmentId);
            }

            if (primaryHandler == null || handlers.contains(null)) {
                return LabDisplayViewModel.unreadable(locale, baseHref, printError, versionChainReliable);
            }

            Map<String, Object> reqMap = LabRequestReportLink.getLinkByReport("hl7TextMessage", Long.valueOf(segmentId));
            if (reqMap != null && reqMap.get("id") != null && reqMap.get("request_id") != null) {
                reqId = reqMap.get("id").toString();
                reqTableId = reqMap.get("request_id").toString();
            }

            List<PatientLabRouting> selectedRoutes = patientLabRoutingDao.findByLabNoAndLabType(
                    ConversionUtils.fromIntString(segmentId), "HL7");
            demographicId = null;
            for (PatientLabRouting route : selectedRoutes) {
                demographicId = String.valueOf(route.getDemographicNo());
            }
            if (demographicId != null && !demographicId.isEmpty() && !"0".equals(demographicId)) {
                isLinkedToDemographic = true;
                if (auditRead) {
                    LogAction.addLog(reviewerProviderNo, LogConst.READ, LogConst.CON_HL7_LAB,
                            segmentId, request.getRemoteAddr(), demographicId);
                }
            } else if (auditRead) {
                LogAction.addLog(reviewerProviderNo, LogConst.READ, LogConst.CON_HL7_LAB,
                        segmentId, request.getRemoteAddr());
            }
        } else {
            return LabDisplayViewModel.unreadable(locale, baseHref, printError, false);
        }

        String dateLabReceived = resolveDateLabReceived(segmentId);
        int demoNo = parseDemographicNo(demographicId);
        List<PendingTickler> pendingTicklers = loadPendingTicklers(user, isLinkedToDemographic, demoNo, contextPath);
        boolean showPendingTicklers = !pendingTicklers.isEmpty() && !searchProviderNo.isEmpty();
        String pendingTicklersUrl = showPendingTicklers
                ? contextPath + LocalAddress.of("/tickler/ViewTicklerDemoMain")
                        .with("demoview", demographicId).toString()
                : "";

        String unnamedTest = LocaleUtils.getMessage(locale, "oscarMDS.segmentDisplay.unnamedTest");
        boolean offerFilingBase = versionChainReliable
                && providerManager2.isHl7OfferFileForOthers(user, reviewerProviderNo);
        List<MacroOption> macros = loadMacros(reviewerProviderNo);
        int ticklerIndex = Arrays.asList(segmentIds).indexOf(segmentId);

        int[] previewFrameCounter = new int[] {0};
        Map<String, Integer> tableIdCounts = new HashMap<>();
        List<ReportSection> reportSections = new ArrayList<>();
        for (int idx = 0; idx < segmentIds.length; idx++) {
            String sectionSegmentId = segmentIds[idx];
            MessageHandler sectionHandler = handlers.get(idx);
            reportSections.add(buildReportSection(
                    sectionSegmentId,
                    sectionHandler,
                    multiLabId,
                    resolvedLabIds,
                    providerNo,
                    reviewerProviderNo,
                    searchProviderNo,
                    remoteLabKey,
                    demographicId,
                    demoNo,
                    isLinkedToDemographic,
                    dateLabReceived,
                    reqId,
                    reqTableId,
                    versionChainReliable,
                    skipComment,
                    offerFilingBase,
                    macros,
                    shortcutForm1,
                    formName1,
                    formName1Short,
                    shortcutForm2,
                    formName2,
                    formName2Short,
                    recall,
                    idx == ticklerIndex,
                    hl7,
                    unnamedTest,
                    previewSettings,
                    previewFrameCounter,
                    tableIdCounts,
                    contextPath,
                    user,
                    request));
        }

        List<MissingTest> missingTests = new ArrayList<>();
        if (missingTestsMap != null) {
            missingTestsMap.forEach((name, status) ->
                    missingTests.add(new MissingTest(name, status == null ? "" : status.getDescription())));
        }

        boolean matchOnLoad = versionChainReliable && !isLinkedToDemographic;
        String primaryPatientSearchUrl = matchOnLoad
                ? buildPatientSearchUrl(contextPath, segmentId, primaryHandler) : "";
        ClientMessages messages = new ClientMessages(
                LocaleUtils.getMessage(locale, "oscarMDS.segmentDisplay.msgComment"),
                LocaleUtils.getMessage(locale, "oscarMDS.index.msgConfirmAcknowledge"),
                LocaleUtils.getMessage(locale, "oscarMDS.index.msgConfirmAcknowledgeUnmatched"),
                LocaleUtils.getMessage(locale, "oscarMDS.segmentDisplay.msgConfirmRemoveLabel"),
                LocaleUtils.getMessage(locale, "oscarMDS.segmentDisplay.msgLabelRequired"),
                LocaleUtils.getMessage(locale, "oscarMDS.segmentDisplay.msgLabelNotSaved"),
                LocaleUtils.getMessage(locale, "oscarMDS.segmentDisplay.msgUnlink"),
                LocaleUtils.getMessage(locale, "oscarMDS.segmentDisplay.msgUnlinkArchived"),
                LocaleUtils.getMessage(locale, "global.btnClose"),
                LocaleUtils.getMessage(locale, "lab.assignment.changed"));
        ClientSettings clientSettings = new ClientSettings(
                contextPath,
                providerNo,
                segmentId,
                isLinkedToDemographic ? StringUtils.defaultString(demographicId) : "",
                inWindow,
                confirmAck,
                matchOnLoad,
                primaryPatientSearchUrl,
                printError,
                recallTaskTo,
                recallTicklerPriority,
                contextPath + "/documentManager/InboxManageLabPatient",
                contextPath + "/oscarMDS/AddReportComment",
                contextPath + "/oscarMDS/RunMacro",
                contextPath + "/lab/CA/ALL/UnlinkDemographic",
                contextPath + "/lab/CA/ALL/createLabLabel",
                contextPath + "/lab/CA/ALL/RemoveLabLabel",
                contextPath + "/lab/CA/ALL/PrintPDF",
                contextPath + "/lab/ViewLinkReq",
                contextPath + "/lab/CA/ON/ViewLabValues",
                contextPath + "/messenger/SendDemoMessage",
                contextPath + "/tickler/ForwardDemographicTickler",
                labHistoryConfigs,
                messages);

        return new LabDisplayViewModel(
                locale,
                locale.toLanguageTag(),
                baseHref,
                StringUtils.defaultString(primaryHandler.getPatientName()) + " Lab Results",
                false,
                printError,
                versionChainReliable,
                showPendingTicklers,
                pendingTicklers.size(),
                pendingTicklersUrl,
                pendingTicklers,
                StringUtils.isNotEmpty(duplicateOfLab),
                duplicateOfLab,
                !missingTests.isEmpty(),
                missingTests,
                reportSections,
                clientSettings);
    }

    private ReportSection buildReportSection(
            String segmentId,
            MessageHandler handler,
            String multiLabId,
            String resolvedLabIds,
            String providerNo,
            String reviewerProviderNo,
            String searchProviderNo,
            String remoteLabKey,
            String demographicId,
            int demoNo,
            boolean isLinkedToDemographic,
            String dateLabReceived,
            String reqId,
            String reqTableId,
            boolean versionChainReliable,
            boolean skipComment,
            boolean offerFiling,
            List<MacroOption> macros,
            boolean shortcutForm1,
            String formName1,
            String formName1Short,
            boolean shortcutForm2,
            String formName2,
            String formName2Short,
            boolean recall,
            boolean includeLinkedTicklers,
            String hl7,
            String unnamedTest,
            LabPdfPreviewSettings previewSettings,
            int[] previewFrameCounter,
            Map<String, Integer> tableIdCounts,
            String contextPath,
            LoggedInInfo user,
            HttpServletRequest request) {
        String msgType = StringUtils.defaultString(handler.getMsgType());
        ArrayList<ReportStatus> ackList = AcknowledgementData.getAcknowledgements(segmentId);
        if (ackList == null) {
            ackList = new ArrayList<>();
        }
        boolean ackFlag = false;
        String labStatus = "";
        for (ReportStatus reportStatus : ackList) {
            if (providerNo.equals(reportStatus.getOscarProviderNo())) {
                labStatus = StringUtils.defaultString(reportStatus.getStatus());
                if ("A".equals(labStatus)) {
                    ackFlag = true;
                    break;
                }
            }
        }

        int labNo = Integer.parseInt(segmentId);
        Hl7TextInfo hl7Lab = hl7TextInfoDao.findLabId(labNo);
        String label = hl7Lab != null && hl7Lab.getLabel() != null ? hl7Lab.getLabel() : "";
        String labelDisplay = label.isEmpty() ? "(not set)" : label;
        boolean showDiscipline = hl7Lab != null && "ExcellerisON".equals(msgType)
                && StringUtils.isNotBlank(hl7Lab.getDiscipline());
        String discipline = showDiscipline ? hl7Lab.getDiscipline() : "";

        String ackMode = offerFiling ? "filing" : (skipComment ? "direct" : "comment");
        List<FilingCandidate> filingCandidates = offerFiling
                ? buildFilingCandidates(ackList, reviewerProviderNo) : List.of();
        String reportRevision = versionChainReliable ? labAssignmentReviewService.hl7Revision(labNo) : "";
        String reviewUrl = versionChainReliable
                ? contextPath + LocalAddress.of("/oscarMDS/ViewPatientSearch")
                        .with("labNo", segmentId).with("labType", "HL7").toString()
                : "";
        String patientSearchUrl = buildPatientSearchUrl(contextPath, segmentId, handler);
        String shortcutForm1Url = shortcutForm1
                ? buildShortcutFormUrl(contextPath, formName1, demographicId) : "";
        String shortcutForm2Url = shortcutForm2
                ? buildShortcutFormUrl(contextPath, formName2, demographicId) : "";

        String[] multiIds = StringUtils.defaultString(multiLabId).split(",");
        List<VersionLink> versionLinks = buildVersionLinks(
                multiIds, segmentId, multiLabId, providerNo, searchProviderNo, contextPath);
        String allVersionsUrl = versionLinks.isEmpty() ? "" : buildVersionUrl(
                contextPath, segmentId, multiLabId, providerNo, searchProviderNo, true);

        List<String> olisPatientOpenKeys = List.of();
        if (!isLinkedToDemographic && handler instanceof OlisHl7DisplayHandler olisHandler) {
            olisPatientOpenKeys = olisPatientResolver.openElements(olisHandler.getNormalizedReport().patient())
                    .stream().map(Object::toString).toList();
        }
        boolean showNextAppointment = isLinkedToDemographic && demoNo > 0;
        String nextAppointment = showNextAppointment ? lookupNextAppointment(demoNo) : "";

        List<LinkedTickler> linkedTicklers = includeLinkedTicklers && isLinkedToDemographic
                ? loadLinkedTicklers(user, labNo, resolvedLabIds, demoNo) : List.of();
        List<VersionAckHistory> ackHistory = buildAckHistory(multiIds, segmentId);

        List<String> allLicenseNames = new ArrayList<>();
        List<HeaderSection> sections = buildHeaderSections(
                segmentId, handler, msgType, demographicId, unnamedTest, previewSettings,
                previewFrameCounter, tableIdCounts, allLicenseNames, contextPath, request);
        List<SpireZdsRow> spireZdsRows = buildSpireZdsRows(handler, msgType);

        boolean excellerisOn = "ExcellerisON".equals(msgType);
        String reportStatusChangeDate = excellerisOn
                ? StringUtils.defaultString(((ExcellerisOntarioHandler) handler).getReportStatusChangeDate()) : "";
        String alternativePatientIdentifier = excellerisOn
                ? StringUtils.defaultString(((ExcellerisOntarioHandler) handler).getAlternativePatientIdentifier()) : "";

        return new ReportSection(
                segmentId,
                labNo,
                StringUtils.defaultString(multiLabId),
                providerNo,
                reviewerProviderNo,
                ackFlag,
                labStatus,
                !ackFlag && versionChainReliable && !macros.isEmpty(),
                macros,
                ackMode,
                offerFiling,
                contextPath + "/oscarMDS/FileLabsOnBehalf",
                filingCandidates,
                versionChainReliable,
                reviewUrl,
                reportRevision,
                versionChainReliable,
                versionChainReliable,
                patientSearchUrl,
                reqTableId,
                reqId,
                shortcutForm1,
                formName1Short,
                shortcutForm1Url,
                shortcutForm2,
                formName2Short,
                shortcutForm2Url,
                recall,
                remoteLabKey == null || remoteLabKey.isEmpty(),
                !label.isEmpty(),
                label,
                labelDisplay,
                showDiscipline,
                discipline,
                versionLinks,
                allVersionsUrl,
                isLinkedToDemographic,
                StringUtils.defaultString(handler.getPatientName()),
                StringUtils.defaultString(handler.getDOB()),
                StringUtils.defaultString(handler.getAge()),
                StringUtils.defaultString(handler.getHealthNum()),
                olisPatientOpenKeys,
                showNextAppointment,
                nextAppointment,
                StringUtils.defaultString(handler.getHomePhone()),
                StringUtils.defaultString(handler.getWorkPhone()),
                StringUtils.defaultString(handler.getSex()),
                excellerisOn,
                StringUtils.defaultString(handler.getPatientLocation()),
                "CLS".equals(msgType),
                StringUtils.defaultString(handler.getServiceDate()),
                reportStatusChangeDate,
                StringUtils.defaultString(handler.getRequestDate(0)),
                dateLabReceived,
                StringUtils.defaultString(handler.getOrderStatus()),
                StringUtils.defaultString(handler.getClientRef()),
                StringUtils.defaultString(handler.getAccessionNum()),
                alternativePatientIdentifier,
                StringUtils.defaultString(handler.getNteForPID()),
                StringUtils.defaultString(handler.getDocName()),
                StringUtils.defaultString(handler.getCCDocs()),
                linkedTicklers,
                ackHistory,
                sections,
                spireZdsRows,
                allLicenseNames,
                hl7,
                "rawhl7_" + segmentId);
    }

    private List<HeaderSection> buildHeaderSections(
            String segmentId,
            MessageHandler handler,
            String msgType,
            String demographicId,
            String unnamedTest,
            LabPdfPreviewSettings previewSettings,
            int[] previewFrameCounter,
            Map<String, Integer> tableIdCounts,
            List<String> allLicenseNames,
            String contextPath,
            HttpServletRequest request) {
        List<HeaderSection> sections = new ArrayList<>();
        List<String> headers = handler.getHeaders();
        if (headers == null) {
            return sections;
        }
        int obrCount = handler.getOBRCount();
        String lastLicenseNo = null;
        String currentLicenseNo = null;

        for (int i = 0; i < headers.size(); i++) {
            String rawHeader = StringUtils.defaultString(headers.get(i));
            boolean isUnstructuredDoc = false;
            boolean isVihaRtf = false;
            boolean isSgOrCdc = false;

            if ("PATHL7".equals(msgType)) {
                PATHL7Handler pathHandler = (PATHL7Handler) handler;
                isUnstructuredDoc = pathHandler.unstructuredDocCheck(rawHeader);
                isVihaRtf = pathHandler.vihaRtfCheck(rawHeader);
                String loc = handler.getPatientLocation();
                isSgOrCdc = "SG".equals(loc) || "CDC".equals(loc);
            } else if ("CLS".equals(msgType)) {
                isUnstructuredDoc = ((CLSHandler) handler).isUnstructured();
            } else if ("MEDITECH".equals(msgType)) {
                isUnstructuredDoc = ((MEDITECHHandler) handler).isNarrative(rawHeader);
            }

            String tableKind;
            String baseTableId;
            if ("MEDITECH".equals(msgType) && isUnstructuredDoc) {
                tableKind = "meditech-narrative";
                baseTableId = "tblDiscs2";
            } else if (isUnstructuredDoc) {
                tableKind = "unstructured";
                baseTableId = "tblDiscs3";
            } else {
                tableKind = "structured";
                baseTableId = "tblDiscs4";
            }
            int seen = tableIdCounts.merge(baseTableId, 1, Integer::sum);
            String tableId = seen == 1 ? baseTableId : baseTableId + "_" + seen;

            boolean showSpecimenInfo = handler instanceof MEDITECHHandler meditech
                    && "MIC".equals(meditech.getSendingApplication());
            String specimenSource = showSpecimenInfo
                    ? StringUtils.defaultString(((MEDITECHHandler) handler).getSpecimenSource(i)) : "";
            String specimenDescription = showSpecimenInfo
                    ? StringUtils.defaultString(((MEDITECHHandler) handler).getSpecimenDescription(i)) : "";

            List<ResultRow> rows = new ArrayList<>();
            for (int j = 0; j < obrCount; j++) {
                String lastObxSetId = "0";
                boolean obrFlag = false;
                int obxCount = handler.getOBXCount(j);

                if ("ExcellerisON".equals(msgType)
                        && rawHeader.equals(handler.getObservationHeader(j, 0))) {
                    String orderRequestStatus = StringUtils.defaultString(
                            ((ExcellerisOntarioHandler) handler).getOrderStatus(j));
                    int obrCommentCount = handler.getOBRCommentCount(j);
                    if (ExcellerisOntarioHandler.OrderStatus.DELETED.getDescription().equals(orderRequestStatus)) {
                        continue;
                    }
                    if (obxCount > 0 || !orderRequestStatus.isEmpty() || obrCommentCount > 0) {
                        obrFlag = true;
                        rows.add(obrHeaderRow(handler.getOBRName(j), orderRequestStatus, 1, true));
                    }
                }

                for (int k = 0; k < obxCount; k++) {
                    String obxName = MessageHandler.displayName(handler, j, k, unnamedTest);
                    boolean isAllowedDuplicate = isAllowedPathL7Duplicate(handler, msgType, j, k);
                    boolean b1 = false;
                    boolean b2 = false;
                    boolean b3 = false;
                    boolean fail = true;
                    try {
                        b1 = !"DNS".equals(handler.getOBXResultStatus(j, k));
                        b2 = !obxName.isEmpty();
                        b3 = rawHeader.equals(MessageHandler.headingOf(handler, j, k));
                        fail = false;
                    } catch (Exception ignored) {
                        // Preserve legacy parser tolerance for missing observation segments.
                    }

                    if ("MEDITECH".equals(msgType)) {
                        b2 = true;
                    }
                    if ("EPSILON".equals(msgType)) {
                        b2 = true;
                        b3 = true;
                    } else if ("CML".equals(msgType) || "HHSEMR".equals(msgType)) {
                        b2 = true;
                    }

                    if (fail || !b1 || !b2 || !b3) {
                        continue;
                    }

                    String obrName = StringUtils.defaultString(handler.getOBRName(j));
                    boolean showObrHeader = !obrFlag && !obrName.isEmpty()
                            && !obxName.contains(obrName)
                            && !(obxCount < 2 && !isUnstructuredDoc)
                            && !"ExcellerisON".equals(msgType);
                    if (showObrHeader) {
                        rows.add(obrHeaderRow(obrName, "", 6, true));
                        obrFlag = true;
                    }

                    String lineClass = resolveLineClass(handler, j, k);
                    EmbeddedLabDocumentLoader.Inspection embeddedDocument = handler.isOBXEmbeddedDocument(j, k)
                            ? EmbeddedLabDocumentLoader.inspect(handler, j, k, previewSettings.maxBytes())
                            : null;
                    boolean isEmbeddedPdf = embeddedDocument != null && embeddedDocument.isPdf();
                    boolean isUndisplayable = embeddedDocument != null && embeddedDocument.isUndisplayable();
                    String embeddedDownloadHref = buildEmbeddedDocHref(
                            contextPath, "/lab/DownloadEmbeddedDocumentFromLab", segmentId, j, k);
                    String embeddedViewHref = buildEmbeddedDocHref(
                            contextPath, "/lab/ViewEmbeddedDocumentFromLab", segmentId, j, k);
                    String labValuesUrl = buildLabValuesUrl(
                            contextPath, obxName, demographicId, handler.getOBXIdentifier(j, k));
                    String observationHref = isEmbeddedPdf ? embeddedDownloadHref : labValuesUrl;
                    String loincInfoUrl = buildLoincInfoUrl(handler.getOBXIdentifier(j, k));
                    boolean blocked = handler.isTestResultBlocked(j, k);

                    if ("EPSILON".equals(msgType)) {
                        if (rawHeader.equals(handler.getOBXIdentifier(j, k)) && !obxName.isEmpty()) {
                            LabEmbeddedPdfPreviewModel preview = preparePreview(
                                    embeddedDocument, embeddedViewHref, previewSettings,
                                    previewFrameCounter, request);
                            String resultKind = resolveResultKind(isEmbeddedPdf, isUndisplayable);
                            String resultText = resolveEmbeddedOrResultText(handler, embeddedDocument, j, k);
                            rows.add(new ResultRow(
                                    "epsilon-named", lineClass, false, obrFlag, true, false,
                                    obxName, observationHref, !isEmbeddedPdf, loincInfoUrl,
                                    "right", resultKind, embeddedDownloadHref, resultText, false, blocked,
                                    StringUtils.defaultString(handler.getOBXAbnormalFlag(j, k)), true,
                                    StringUtils.defaultString(handler.getOBXReferenceRange(j, k)), true,
                                    StringUtils.defaultString(handler.getOBXUnits(j, k)), true,
                                    StringUtils.defaultString(handler.getTimeStamp(j, k)), true,
                                    StringUtils.defaultString(handler.getOBXResultStatus(j, k)), "",
                                    1, false, "", false, true, false, preview));
                        } else if (rawHeader.equals(handler.getOBXIdentifier(j, k)) && obxName.isEmpty()) {
                            LabEmbeddedPdfPreviewModel preview = preparePreview(
                                    embeddedDocument, embeddedViewHref, previewSettings,
                                    previewFrameCounter, request);
                            String resultKind = resolveResultKind(isEmbeddedPdf, isUndisplayable);
                            String resultText = resolveEmbeddedOrResultText(handler, embeddedDocument, j, k);
                            rows.add(new ResultRow(
                                    "epsilon-unnamed", "NormalRes", false, false, false, false,
                                    "", "", false, null,
                                    "left", resultKind, embeddedDownloadHref, resultText, false, blocked,
                                    "", false, "", false, "", false, "", false, "", "",
                                    9, false, "", true, true, false, preview));
                        }
                    } else if (embeddedDocument == null && ("HHSEMR".equals(msgType) || "CML".equals(msgType))) {
                        if (!obxName.isEmpty()) {
                            rows.add(new ResultRow(
                                    "hhsemr-named", lineClass, false, obrFlag, true, false,
                                    obxName, labValuesUrl, true, loincInfoUrl,
                                    "right", "text", "", StringUtils.defaultString(handler.getOBXResult(j, k)),
                                    false, blocked,
                                    StringUtils.defaultString(handler.getOBXAbnormalFlag(j, k)), true,
                                    StringUtils.defaultString(handler.getOBXReferenceRange(j, k)), true,
                                    StringUtils.defaultString(handler.getOBXUnits(j, k)), true,
                                    StringUtils.defaultString(handler.getTimeStamp(j, k)), true,
                                    StringUtils.defaultString(handler.getOBXResultStatus(j, k)), "",
                                    1, false, "", false, true, false, null));
                        } else {
                            rows.add(new ResultRow(
                                    "hhsemr-unnamed", "NormalRes", false, false, false, false,
                                    "", "", false, null,
                                    "left", "text", "", StringUtils.defaultString(handler.getOBXResult(j, k)),
                                    false, blocked, "", false, "", false, "", false, "", false, "", "",
                                    9, false, "", true, true, false, null));
                        }
                        String nte = handler.getNteForOBX(j, k);
                        if (StringUtils.isNotEmpty(nte)) {
                            rows.add(commentRow(nte, true, false));
                        }
                        addObxComments(rows, handler, j, k, false);
                    } else if (embeddedDocument == null && "Spire".equals(msgType)) {
                        String obxResult = StringUtils.defaultString(handler.getOBXResult(j, k));
                        String abnormalFlag = StringUtils.defaultString(handler.getOBXAbnormalFlag(j, k));
                        String refRange = StringUtils.defaultString(handler.getOBXReferenceRange(j, k));
                        String units = StringUtils.defaultString(handler.getOBXUnits(j, k));
                        boolean longResult = obxResult.length() > 20;
                        rows.add(new ResultRow(
                                longResult ? "spire-long" : "spire-short", lineClass, false, obrFlag, true, false,
                                obxName, labValuesUrl, true, loincInfoUrl,
                                longResult ? "left" : "right", "text", "", obxResult, false, blocked,
                                abnormalFlag, !longResult || !abnormalFlag.isEmpty(),
                                refRange, !longResult || !refRange.isEmpty(),
                                units, !longResult || !units.isEmpty(),
                                StringUtils.defaultString(handler.getTimeStamp(j, k)), true,
                                StringUtils.defaultString(handler.getOBXResultStatus(j, k)), "",
                                longResult ? 4 : 1, false, "", false, true, false, null));
                        addObxComments(rows, handler, j, k, false);
                    } else if (!"EPSILON".equals(msgType)) {
                        LabEmbeddedPdfPreviewModel preview = preparePreview(
                                embeddedDocument, embeddedViewHref, previewSettings,
                                previewFrameCounter, request);
                        boolean narrativeLine = embeddedDocument == null
                                && handler instanceof MEDITECHHandler && obxName.isEmpty();

                        if (isUnstructuredDoc && !isEmbeddedPdf && !isUndisplayable) {
                            if (handler instanceof MEDITECHHandler && k == 0 && !obxName.isEmpty()) {
                                rows.add(new ResultRow(
                                        "unstructured-header", "NarrativeRes", false, false, true, false,
                                        obxName, labValuesUrl, true, null,
                                        "left", "text", "", "", false, false,
                                        "", false, "", false, "", false, "", false, "", "",
                                        2, false, "", false, false, false, null));
                            }
                            boolean showNameCell = !"MEDITECH".equals(msgType);
                            boolean blankNameLink = MessageHandler.isSameTestAsRowBefore(handler, j, k, unnamedTest)
                                    && obxCount > 1 && !"MEDITECH".equals(msgType);
                            String resultText = isVihaRtf
                                    ? extractRtfPreviewText(handler.getOBXResult(j, k))
                                    : resolveEmbeddedOrResultText(handler, embeddedDocument, j, k);
                            boolean showTimestamp = !(obxCount > 1
                                    && Objects.equals(handler.getTimeStamp(j, k), handler.getTimeStamp(j, k - 1)));
                            rows.add(new ResultRow(
                                    "unstructured", "NarrativeRes", false, obrFlag, showNameCell, blankNameLink,
                                    obxName, labValuesUrl, true, null,
                                    "left", isVihaRtf ? "rtf-preview" : "text", "", resultText, false,
                                    !isVihaRtf && blocked, "", false, "", false, "", false,
                                    StringUtils.defaultString(handler.getTimeStamp(j, k)), showTimestamp, "", "",
                                    1, false, "", false, !isVihaRtf, isVihaRtf, preview));
                        } else if (narrativeLine) {
                            rows.add(new ResultRow(
                                    "narrative-line", "NarrativeRes", false, false, false, false,
                                    "", "", false, null,
                                    "left", "text", "", StringUtils.defaultString(handler.getOBXResult(j, k)),
                                    false, blocked, "", false, "", false, "", false,
                                    StringUtils.defaultString(handler.getTimeStamp(j, k)), true,
                                    StringUtils.defaultString(handler.getOBXResultStatus(j, k)), "",
                                    5, false, "", false, true, false, preview));
                        } else {
                            boolean blankPathL7Dup = "PATHL7".equals(msgType) && !isAllowedDuplicate && obxCount > 1
                                    && MessageHandler.isSameTestAsRowBefore(handler, j, k, unnamedTest)
                                    && ("TX".equals(handler.getOBXValueType(j, k))
                                            || "FT".equals(handler.getOBXValueType(j, k)));
                            boolean alphaDupSetId = !blankPathL7Dup && handler instanceof AlphaHandler alpha
                                    && lastObxSetId.equals(alpha.getObxSetId(j, k));
                            boolean showNameCell = !alphaDupSetId;

                            String statusText = StringUtils.defaultString(handler.getOBXResultStatus(j, k));
                            if ("GDML".equals(msgType) && ((GDMLHandler) handler).isTestResultBlocked(j, k)) {
                                statusText = statusText.isEmpty() ? "BLOCKED" : statusText + "/BLOCKED";
                            }
                            String licenseCell = "";
                            if ("ExcellerisON".equals(msgType)) {
                                lastLicenseNo = currentLicenseNo;
                                currentLicenseNo = StringUtils.defaultString(
                                        ((ExcellerisOntarioHandler) handler).getLabLicenseNo(j, k));
                                String licenseName = ((ExcellerisOntarioHandler) handler).getLabLicenseName(j, k);
                                if (licenseName != null && !allLicenseNames.contains(licenseName)) {
                                    allLicenseNames.add(licenseName);
                                }
                                licenseCell = currentLicenseNo.equals(lastLicenseNo) ? "" : currentLicenseNo;
                            }

                            if (handler instanceof AlphaHandler alpha
                                    && "FT".equals(handler.getOBXValueType(j, k))
                                    && StringUtils.isBlank(handler.getOBXAbnormalFlag(j, k))) {
                                lastObxSetId = StringUtils.defaultString(alpha.getObxSetId(j, k));
                                rows.add(new ResultRow(
                                        "alpha-ft", lineClass, false, obrFlag, showNameCell, blankPathL7Dup,
                                        obxName, observationHref, !isEmbeddedPdf, blankPathL7Dup ? null : loincInfoUrl,
                                        "left", "text", embeddedDownloadHref,
                                        StringUtils.defaultString(handler.getOBXResult(j, k)),
                                        false, blocked, "", false, "", false, "", false,
                                        StringUtils.defaultString(handler.getTimeStamp(j, k)), true,
                                        statusText, licenseCell, 4, false, "", false, true, false, preview));
                            } else if (handler instanceof PATHL7Handler
                                    && "FT".equals(handler.getOBXValueType(j, k))
                                    && StringUtils.isBlank(handler.getOBXAbnormalFlag(j, k))
                                    && StringUtils.isEmpty(handler.getOBXReferenceRange(j, k))
                                    && StringUtils.isEmpty(handler.getOBXUnits(j, k))) {
                                rows.add(new ResultRow(
                                        "pathl7-ft", lineClass, false, obrFlag, showNameCell, blankPathL7Dup,
                                        obxName, observationHref, !isEmbeddedPdf, blankPathL7Dup ? null : loincInfoUrl,
                                        "left", "text", embeddedDownloadHref,
                                        StringUtils.defaultString(handler.getOBXResult(j, k)),
                                        false, blocked, "", false, "", false, "", false,
                                        StringUtils.defaultString(handler.getTimeStamp(j, k)), true,
                                        statusText, licenseCell, 4, false, "", false, true, false, preview));
                            } else if (embeddedDocument == null && handler instanceof CLSHandler cls
                                    && cls.isUnstructured()) {
                                rows.add(new ResultRow(
                                        "cls-unstructured", lineClass, false, obrFlag, showNameCell, blankPathL7Dup,
                                        obxName, observationHref, !isEmbeddedPdf, blankPathL7Dup ? null : loincInfoUrl,
                                        "left", "text", "",
                                        StringUtils.defaultString(handler.getOBXResult(j, k)),
                                        false, blocked, "", false, "", false, "", false,
                                        StringUtils.defaultString(handler.getTimeStamp(j, k)), true,
                                        statusText, licenseCell, 4, false, "", false, true, false, preview));
                            } else {
                                String align = resolveStandardAlignment(handler, isSgOrCdc, j, k);
                                String resultKind = resolveResultKind(isEmbeddedPdf, isUndisplayable);
                                boolean emphasized = false;
                                String resultText;
                                if (embeddedDocument != null
                                        && embeddedDocument.status() == EmbeddedLabDocumentLoader.Status.TEXT) {
                                    if ("ExcellerisON".equals(msgType)
                                            && !((ExcellerisOntarioHandler) handler).getOBXSubId(j, k).isEmpty()) {
                                        resultText = StringUtils.defaultString(
                                                ((ExcellerisOntarioHandler) handler)
                                                        .getOBXSubIdWithEmbeddedDocumentText(j, k));
                                        emphasized = true;
                                    } else {
                                        resultText = StringUtils.defaultString(
                                                handler.getOBXEmbeddedDocumentText(j, k));
                                    }
                                } else if ("ExcellerisON".equals(msgType)
                                        && !((ExcellerisOntarioHandler) handler).getOBXSubId(j, k).isEmpty()) {
                                    resultText = StringUtils.defaultString(
                                            ((ExcellerisOntarioHandler) handler)
                                                    .getOBXSubIdWithObservationValue(j, k));
                                    emphasized = true;
                                } else {
                                    resultText = StringUtils.defaultString(handler.getOBXResult(j, k));
                                }

                                rows.add(new ResultRow(
                                        "standard", lineClass, false, obrFlag, showNameCell, blankPathL7Dup,
                                        obxName, observationHref, !isEmbeddedPdf, blankPathL7Dup ? null : loincInfoUrl,
                                        align, resultKind, embeddedDownloadHref, resultText, emphasized, blocked,
                                        StringUtils.defaultString(handler.getOBXAbnormalFlag(j, k)), true,
                                        StringUtils.defaultString(handler.getOBXReferenceRange(j, k)), true,
                                        StringUtils.defaultString(handler.getOBXUnits(j, k)), true,
                                        StringUtils.defaultString(handler.getTimeStamp(j, k)), true,
                                        statusText, licenseCell, 1, false, "", false, true, false, preview));
                            }
                        }
                        addObxComments(rows, handler, j, k, false);
                    } else {
                        addObxComments(rows, handler, j, k, true);
                    }
                }

                if (!"EPSILON".equals(msgType) && rawHeader.equals(handler.getOBRCommentHeader(j))) {
                    for (int k = 0; k < handler.getOBRCommentCount(j); k++) {
                        if (!obrFlag && MessageHandler.displayName(handler, j, 0, "unnamed").isEmpty()) {
                            rows.add(obrHeaderRow(handler.getOBRName(j), "", 6, false));
                            obrFlag = true;
                        }
                        rows.add(commentRow(handler.getOBRComment(j, k), false, true));
                        if (!"HHSEMR".equals(msgType) && !"TRUENORTH".equals(msgType)
                                && !"MEDITECH".equals(msgType)
                                && MessageHandler.displayName(handler, j, k, "unnamed").isEmpty()) {
                            rows.add(new ResultRow(
                                    "obr-fallback", "", false, false, false, false,
                                    "", "", false, null,
                                    "left", "text", "",
                                    StringUtils.defaultString(handler.getOBXResult(j, k)),
                                    false, false, "", false, "", false, "", false, "", false, "", "",
                                    7, false, "", false, true, false, null));
                        }
                    }
                }
            }

            sections.add(new HeaderSection(
                    StringUtils.removeEnd(rawHeader, OlisHl7DisplayHandler.ORDER_INFORMATION),
                    rawHeader.endsWith(OlisHl7DisplayHandler.ORDER_INFORMATION),
                    tableKind,
                    tableId,
                    showSpecimenInfo,
                    specimenSource,
                    specimenDescription,
                    "CLS".equals(msgType),
                    "ExcellerisON".equals(msgType),
                    rows));
        }
        return sections;
    }

    private LabEmbeddedPdfPreviewModel preparePreview(
            EmbeddedLabDocumentLoader.Inspection embeddedDocument,
            String embeddedViewHref,
            LabPdfPreviewSettings previewSettings,
            int[] previewFrameCounter,
            HttpServletRequest request) {
        LabEmbeddedPdfPreviewModel preview = LabEmbeddedPdfPreviewModel.prepare(
                embeddedDocument, embeddedViewHref, previewSettings,
                EMBEDDED_PDF_COLSPAN, previewFrameCounter[0], request);
        if (preview.rendersFrame()) {
            previewFrameCounter[0]++;
        }
        return preview;
    }

    private List<SpireZdsRow> buildSpireZdsRows(MessageHandler handler, String msgType) {
        if (!"Spire".equals(msgType)) {
            return List.of();
        }
        SpireHandler spire = (SpireHandler) handler;
        int numZds = spire.getNumZDSSegments();
        List<SpireZdsRow> rows = new ArrayList<>();
        for (int m = 0; m < numZds; m++) {
            rows.add(new SpireZdsRow(
                    StringUtils.defaultString(spire.getZDSName(m)),
                    StringUtils.defaultString(spire.getZDSResult(m)),
                    StringUtils.defaultString(spire.getZDSProvider(m)),
                    StringUtils.defaultString(spire.getZDSTimeStamp(m)),
                    StringUtils.defaultString(spire.getZDSResultStatus(m)),
                    m % 2 == 1));
        }
        return rows;
    }

    private List<FilingCandidate> buildFilingCandidates(
            List<ReportStatus> ackList, String reviewerProviderNo) {
        List<FilingCandidate> candidates = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ReportStatus candidate : ackList) {
            String target = candidate.getOscarProviderNo();
            if (!"N".equals(candidate.getStatus()) || target == null || "0".equals(target)
                    || reviewerProviderNo.equals(target) || !seen.add(target)) {
                continue;
            }
            boolean allowed = Boolean.TRUE.equals(propertyDao.isActiveBooleanProperty(
                    Property.PROPERTY_KEY.hl7_allow_others_file_for_you, target));
            candidates.add(new FilingCandidate(
                    target, StringUtils.defaultString(candidate.getProviderName()), allowed));
        }
        return candidates;
    }

    private List<VersionLink> buildVersionLinks(
            String[] multiIds,
            String segmentId,
            String multiLabId,
            String providerNo,
            String searchProviderNo,
            String contextPath) {
        if (multiIds.length <= 1) {
            return List.of();
        }
        List<VersionLink> links = new ArrayList<>();
        for (int i = 0; i < multiIds.length; i++) {
            boolean current = multiIds[i].equals(segmentId);
            String url = current ? "" : buildVersionUrl(
                    contextPath, multiIds[i], multiLabId, providerNo, searchProviderNo, false);
            links.add(new VersionLink(i + 1, current, url));
        }
        return links;
    }

    private List<VersionAckHistory> buildAckHistory(String[] multiIds, String segmentId) {
        List<VersionAckHistory> history = new ArrayList<>();
        boolean startFlag = false;
        boolean showVersionColumn = multiIds.length > 1;
        for (int j = multiIds.length - 1; j >= 0; j--) {
            ArrayList<ReportStatus> ackList = AcknowledgementData.getAcknowledgements(multiIds[j]);
            if (multiIds[j].equals(segmentId)) {
                startFlag = true;
            }
            if (!startFlag) {
                continue;
            }
            List<AckEntry> entries = new ArrayList<>();
            if (ackList != null) {
                for (ReportStatus report : ackList) {
                    String comment = StringUtils.defaultString(report.getComment());
                    String prefix = StringUtils.defaultString(report.getOscarProviderNo()) + "_" + segmentId;
                    entries.add(new AckEntry(
                            StringUtils.defaultString(report.getProviderName()),
                            StringUtils.defaultString(report.getStatus()),
                            StringUtils.defaultString(report.getTimestamp()),
                            prefix + "commentLabel",
                            prefix + "commentText",
                            comment,
                            !comment.isEmpty()));
                }
            }
            history.add(new VersionAckHistory(j + 1, showVersionColumn, entries));
        }
        return history;
    }

    private List<PendingTickler> loadPendingTicklers(
            LoggedInInfo user, boolean isLinkedToDemographic, int demoNo, String contextPath) {
        if (!isLinkedToDemographic
                || !securityInfoManager.hasPrivilege(user, "_tickler", "r", null)
                || !securityInfoManager.hasPrivilege(user, "_tickler", "r", demoNo)) {
            return List.of();
        }
        String cutoffDate = LocalDate.now().plusWeeks(6).format(TICKLER_DATE_FORMAT);
        List<Tickler> ticklers = ticklerManager.search_tickler(user, demoNo, MyDateFormat.getSysDate(cutoffDate));
        if (ticklers == null) {
            return List.of();
        }
        List<PendingTickler> pending = new ArrayList<>();
        for (Tickler tickler : ticklers) {
            if (tickler.getMessage() != null && !tickler.getMessage().trim().isEmpty()) {
                String editUrl = contextPath + LocalAddress.of("/tickler/ViewTicklerEdit")
                        .with("tickler_no", tickler.getId()).toString();
                pending.add(new PendingTickler(tickler.getId(), tickler.getMessage(), editUrl));
            }
        }
        return pending;
    }

    private List<LinkedTickler> loadLinkedTicklers(
            LoggedInInfo user, int labNo, String resolvedLabIds, int demoNo) {
        List<Tickler> ticklers = ticklerManager.getTicklersForLabDisplay(user, labNo, resolvedLabIds, demoNo);
        if (ticklers == null || ticklers.isEmpty()) {
            return List.of();
        }
        List<LinkedTickler> result = new ArrayList<>();
        for (Tickler tickler : ticklers) {
            String status = tickler.getStatus() == null ? "" : tickler.getStatus().toString();
            String priority = tickler.getPriority() == null ? "" : tickler.getPriority().toString();
            String assignedTo = tickler.getAssignee() != null
                    ? tickler.getAssignee().getLastName() + ", " + tickler.getAssignee().getFirstName()
                    : "N/A";
            result.add(new LinkedTickler(
                    priority,
                    "High".equals(priority),
                    "C".equals(status),
                    String.valueOf(tickler.getServiceDate()),
                    assignedTo,
                    StringUtils.defaultString(tickler.getMessage())));
        }
        return result;
    }

    private List<MacroOption> loadMacros(String providerNo) {
        UserProperty prop = userPropertyDao.getProp(providerNo, UserProperty.LAB_MACRO_JSON);
        if (prop == null || StringUtils.isEmpty(prop.getValue())) {
            return List.of();
        }
        List<MacroOption> macros = new ArrayList<>();
        try {
            JsonNode array = JSON_MAPPER.readTree(prop.getValue());
            if (array != null && array.isArray()) {
                for (JsonNode macro : array) {
                    JsonNode nameNode = macro.get("name");
                    if (nameNode == null || nameNode.isNull()) {
                        continue;
                    }
                    String name = nameNode.asText();
                    boolean closeOnSuccess = macro.has("closeOnSuccess") && macro.get("closeOnSuccess").asBoolean();
                    macros.add(new MacroOption(name, closeOnSuccess));
                }
            }
        } catch (Exception failure) {
            LOG.warn("Invalid JSON for lab macros: {}", LogSafe.exceptionTrace(failure));
        }
        return macros;
    }

    private List<LabHistoryConfig> loadLabHistoryConfigs(CarlosProperties props) {
        String raw = props.getProperty("LAB_VALUE_HX_JSON", LAB_VALUE_HX_DEFAULT);
        List<LabHistoryConfig> parsed = parseLabHistoryConfigs(raw);
        if (!parsed.isEmpty()) {
            return parsed;
        }
        return parseLabHistoryConfigs(LAB_VALUE_HX_DEFAULT);
    }

    private List<LabHistoryConfig> parseLabHistoryConfigs(String raw) {
        try {
            JsonNode root = JSON_MAPPER.readTree(raw);
            if (root == null || !root.isArray()) {
                return List.of();
            }
            List<LabHistoryConfig> configs = new ArrayList<>();
            for (JsonNode item : root) {
                JsonNode range = item.path("normalRange");
                configs.add(new LabHistoryConfig(
                        item.path("name").asText(""),
                        item.path("LOINC").asText(""),
                        item.path("testName").asText(""),
                        List.of(),
                        List.of(),
                        new NormalRange(range.path("min").asDouble(0), range.path("max").asDouble(0))));
            }
            return configs;
        } catch (Exception failure) {
            LOG.warn("Invalid LAB_VALUE_HX_JSON configuration: {}", LogSafe.exceptionTrace(failure));
            return List.of();
        }
    }

    private String resolveDateLabReceived(String segmentId) {
        if (StringUtils.isNotBlank(segmentId) && StringUtils.isNumeric(segmentId)) {
            Hl7TextMessage message = hl7TextMessageDao.find(Integer.parseInt(segmentId));
            if (message != null && message.getCreated() != null) {
                return UtilDateUtilities.DateToString(message.getCreated(), "yyyy-MM-dd HH:mm");
            }
        }
        return "n/a";
    }

    private String lookupNextAppointment(int demoNo) {
        try {
            return StringUtils.defaultString(appointmentManager.getNextAppointmentDate(demoNo));
        } catch (Exception failure) {
            LOG.error("Could not fetch next appointment for demo number {}: {}", demoNo, LogSafe.exceptionTrace(failure));
            return "";
        }
    }

    private String buildLoincInfoUrl(String identifier) {
        try {
            List<MeasurementMap> maps = measurementMapDao.getMapsByIdent(identifier);
            if (maps != null && !maps.isEmpty() && maps.get(0).getLoincCode() != null) {
                return MEDLINE_LOINC_BASE_URL
                        + URLEncoder.encode(maps.get(0).getLoincCode(), StandardCharsets.UTF_8)
                        + MEDLINE_LOINC_SUFFIX;
            }
        } catch (Exception failure) {
            LOG.error("Failed to look up LOINC code: {}", LogSafe.exceptionTrace(failure));
        }
        return null;
    }

    private static String extractRtfPreviewText(String rawRtf) {
        try {
            byte[] rtfBytes = StringUtils.defaultString(rawRtf).getBytes(StandardCharsets.UTF_8);
            RTFEditorKit rtfParser = new RTFEditorKit();
            Document doc = rtfParser.createDefaultDocument();
            rtfParser.read(new ByteArrayInputStream(rtfBytes), doc, 0);
            return doc.getText(0, doc.getLength()) + RTF_DISCLAIMER_SUFFIX;
        } catch (Exception failure) {
            LOG.warn("Failed to convert RTF lab report preview: {}", LogSafe.exceptionTrace(failure));
            return RTF_DISCLAIMER_SUFFIX;
        }
    }

    private static void addObxComments(
            List<ResultRow> rows, MessageHandler handler, int obrIndex, int obxIndex, boolean skipEmpty) {
        for (int l = 0; l < handler.getOBXCommentCount(obrIndex, obxIndex); l++) {
            String comment = StringUtils.defaultString(handler.getOBXComment(obrIndex, obxIndex, l));
            if (skipEmpty && comment.isEmpty()) {
                continue;
            }
            rows.add(commentRow(comment, true, true));
        }
    }

    private static ResultRow obrHeaderRow(String obrName, String obrStatus, int colspan, boolean boldLarge) {
        return new ResultRow(
                "obr-header", "", false, false, false, false,
                StringUtils.defaultString(obrName), "", false, null,
                "left", "text", "", "", false, false,
                "", false, "", false, "", false, "", false, "", "",
                colspan, boldLarge, StringUtils.defaultString(obrStatus), false, false, false, null);
    }

    private static ResultRow commentRow(String text, boolean indentPre, boolean breakMarkers) {
        return new ResultRow(
                "comment", "NormalRes", false, false, false, false,
                "", "", false, null,
                "left", "text", "", StringUtils.defaultString(text), false, false,
                "", false, "", false, "", false, "", false, "", "",
                indentPre ? 9 : 7, false, "", indentPre, breakMarkers, false, null);
    }

    private static boolean isAllowedPathL7Duplicate(MessageHandler handler, String msgType, int j, int k) {
        if (!"PATHL7".equals(msgType)) {
            return false;
        }
        String name = handler.getOBXName(j, k);
        String id = handler.getOBXIdentifier(j, k);
        return ("Culture".equals(name) && "6463-4".equals(id))
                || ("Organism".equals(name) && ("X433".equals(id) || "X30011".equals(id)));
    }

    private static String resolveLineClass(MessageHandler handler, int j, int k) {
        String abnormal = MessageHandler.measurementFlag(handler, j, k, handler.getOBXAbnormalFlag(j, k));
        if ("L".equals(abnormal)) {
            return "HiLoRes";
        }
        if ("A".equals(abnormal)) {
            return "AbnormalRes";
        }
        return "NormalRes";
    }

    private static String resolveResultKind(boolean isEmbeddedPdf, boolean isUndisplayable) {
        if (isEmbeddedPdf) {
            return "download-pdf";
        }
        if (isUndisplayable) {
            return "not-pdf";
        }
        return "text";
    }

    private static String resolveEmbeddedOrResultText(
            MessageHandler handler, EmbeddedLabDocumentLoader.Inspection embeddedDocument, int j, int k) {
        if (embeddedDocument != null && embeddedDocument.status() == EmbeddedLabDocumentLoader.Status.TEXT) {
            return StringUtils.defaultString(handler.getOBXEmbeddedDocumentText(j, k));
        }
        return StringUtils.defaultString(handler.getOBXResult(j, k));
    }

    private static String resolveStandardAlignment(MessageHandler handler, boolean isSgOrCdc, int j, int k) {
        String result = handler.getOBXResult(j, k);
        if (result != null && result.length() > 100 && (isSgOrCdc || handler instanceof MEDITECHHandler)) {
            return "left";
        }
        if (handler instanceof PATHL7Handler && "FT".equals(handler.getOBXValueType(j, k))) {
            return "left";
        }
        return "right";
    }

    private static String buildEmbeddedDocHref(String contextPath, String path, String segmentId, int j, int k) {
        return contextPath + LocalAddress.of(path)
                .with("labNo", segmentId == null ? "" : segmentId)
                .with("segment", j)
                .with("group", k)
                .toString();
    }

    private static String buildLabValuesUrl(
            String contextPath, String obxName, String demographicId, String identifier) {
        return contextPath + LocalAddress.of("/lab/CA/ON/ViewLabValues")
                .with("testName", obxName)
                .with("demo", demographicId != null ? demographicId : "")
                .with("labType", "HL7")
                .with("identifier", identifier)
                .toString();
    }

    private static String buildPatientSearchUrl(String contextPath, String segmentId, MessageHandler handler) {
        return contextPath + LocalAddress.of("/oscarMDS/SearchPatient")
                .with("labType", "HL7")
                .with("segmentID", segmentId)
                .with("name", StringUtils.defaultString(handler.getLastName()) + ", "
                        + StringUtils.defaultString(handler.getFirstName()))
                .toString();
    }

    private static String buildShortcutFormUrl(String contextPath, String formName, String demographicId) {
        return contextPath + LocalAddress.of("/form/forwardshortcutname")
                .with("formname", formName)
                .with("demographic_no", StringUtils.defaultString(demographicId))
                .toString();
    }

    private static String buildVersionUrl(
            String contextPath, String segmentId, String multiLabId, String providerNo,
            String searchProviderNo, boolean all) {
        LocalAddress address = LocalAddress.of("/lab/CA/ALL/ViewLabDisplay")
                .with("segmentID", segmentId)
                .with("multiID", multiLabId)
                .with("providerNo", providerNo)
                .with("searchProviderNo", searchProviderNo);
        if (all) {
            address.with("all", "true");
        }
        return contextPath + address.toString();
    }

    private static String shortenFormName(String formName) {
        return formName.length() > 3 ? formName.substring(0, 2) + "." : formName;
    }

    private static int parseDemographicNo(String demographicId) {
        if (demographicId == null || demographicId.isEmpty()) {
            return 0;
        }
        try {
            return Integer.parseInt(demographicId);
        } catch (NumberFormatException failure) {
            LOG.warn("Invalid demographicID: {}", LogSafe.exceptionTrace(failure));
            return 0;
        }
    }
}
