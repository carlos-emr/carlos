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
 * Modifications by CARLOS Contributors, 2026: derived from showDocument.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Hashtable;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderInboxItem;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.documentManager.ShowDocumentViewModel.AckRow;
import io.github.carlos_emr.carlos.documentManager.ShowDocumentViewModel.AppointmentRow;
import io.github.carlos_emr.carlos.documentManager.ShowDocumentViewModel.LinkedProvider;
import io.github.carlos_emr.carlos.documentManager.ShowDocumentViewModel.MacroOption;
import io.github.carlos_emr.carlos.documentManager.ShowDocumentViewModel.QueueOption;
import io.github.carlos_emr.carlos.documentManager.ShowDocumentViewModel.Settings;
import io.github.carlos_emr.carlos.documentManager.ShowDocumentViewModel.TicklerLink;
import io.github.carlos_emr.carlos.lab.ca.all.AcknowledgementData;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.AppointmentManager;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.mds.data.ReportStatus;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Assembles the immutable {@link ShowDocumentViewModel} for {@code documentManager/showDocument.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class ShowDocumentViewModelAssembler {

    private static final String ACTIVE_STATUS = "1";
    private static final int DEFAULT_QUEUE_ID = 1;
    private static final int APPOINTMENT_HISTORY_SIZE = 5;
    private static final ObjectMapper MACRO_MAPPER = new ObjectMapper();

    private final ProviderInboxRoutingDao providerInboxRoutingDao;
    private final UserPropertyDAO userPropertyDao;
    private final OscarAppointmentDao appointmentDao;
    private final ProviderDao providerDao;
    private final QueueDao queueDao;
    private final DemographicDao demographicDao;
    private final SecurityInfoManager rights;
    private final TicklerManager ticklerManager;
    private final AppointmentManager appointmentManager;

    /**
     * Constructs the assembler with its required collaborators.
     *
     * @param providerInboxRoutingDao ProviderInboxRoutingDao loading linked routing rows
     * @param userPropertyDao         UserPropertyDAO loading provider display and macro preferences
     * @param appointmentDao          OscarAppointmentDao loading recent appointment history
     * @param providerDao             ProviderDao resolving provider names and status
     * @param queueDao                QueueDao loading available intake queues
     * @param demographicDao          DemographicDao resolving patient name and MRP
     * @param rights                  SecurityInfoManager privilege and patient-access checks
     * @param ticklerManager          TicklerManager loading pending ticklers
     * @param appointmentManager      AppointmentManager next appointment lookup
     */
    public ShowDocumentViewModelAssembler(ProviderInboxRoutingDao providerInboxRoutingDao,
            UserPropertyDAO userPropertyDao,
            OscarAppointmentDao appointmentDao,
            ProviderDao providerDao,
            QueueDao queueDao,
            DemographicDao demographicDao,
            SecurityInfoManager rights,
            TicklerManager ticklerManager,
            AppointmentManager appointmentManager) {
        this.providerInboxRoutingDao = providerInboxRoutingDao;
        this.userPropertyDao = userPropertyDao;
        this.appointmentDao = appointmentDao;
        this.providerDao = providerDao;
        this.queueDao = queueDao;
        this.demographicDao = demographicDao;
        this.rights = rights;
        this.ticklerManager = ticklerManager;
        this.appointmentManager = appointmentManager;
    }

    /**
     * Builds the view model for rendering a stored document standalone or as an inbox fragment.
     *
     * @param user        LoggedInInfo current signed-in user
     * @param locale      Locale current request locale
     * @param contextPath servlet context path
     * @param remoteAddr  client IP recorded in the read audit log
     * @param documentNo  document identifier
     * @param inQueue     optional queue indicator parameter
     * @param inWindow    {@code true} when rendered as a standalone popup window
     * @return ShowDocumentViewModel immutable page model
     */
    public ShowDocumentViewModel assemble(LoggedInInfo user,
            Locale locale,
            String contextPath,
            String remoteAddr,
            String documentNo,
            String inQueue,
            boolean inWindow) {
        String safeCtx = nonNull(contextPath);
        String providerNo = user == null ? "" : nonNull(user.getLoggedInProviderNo());
        String safeInQueue = nonNull(inQueue);
        boolean inQueueFlag = inQueue != null;

        UserProperty ackProp = userPropertyDao == null
                ? null : userPropertyDao.getProp(providerNo, UserProperty.LAB_ACK_COMMENT);
        boolean skipComment = ackProp != null && "yes".equalsIgnoreCase(ackProp.getValue());

        UserProperty displayProp = userPropertyDao == null
                ? null : userPropertyDao.getProp(providerNo, UserProperty.DISPLAY_DOCUMENT_AS);
        String displayDocumentAs = displayProp != null && UserProperty.PDF.equals(displayProp.getValue())
                ? UserProperty.PDF : UserProperty.IMAGE;

        UserProperty storedQueue = userPropertyDao == null
                ? null : userPropertyDao.findIncomingDocumentQueue(providerNo);
        int queueId = parseQueueId(storedQueue == null ? null : storedQueue.getValue());

        EDoc curdoc = EDocUtil.getDoc(documentNo);
        if (curdoc == null) {
            curdoc = new EDoc();
        }
        List<String> docTypes = new ArrayList<>();
        List<String> activeTypes = EDocUtil.getActiveDocTypes("demographic");
        if (activeTypes != null) {
            docTypes.addAll(activeTypes);
        }
        if (StringUtils.isNotBlank(curdoc.getType()) && !docTypes.contains(curdoc.getType())) {
            docTypes.add(curdoc.getType());
        }

        String demographicId = nonNull(curdoc.getModuleId());
        boolean linkedToDemographic = !demographicId.isEmpty() && !"-1".equals(demographicId)
                && !"null".equalsIgnoreCase(demographicId);
        String demoName = "";
        String mrpProviderName = "";
        if (linkedToDemographic && demographicDao != null) {
            Demographic demographic = demographicDao.getDemographic(demographicId);
            if (demographic != null) {
                demoName = nonNull(demographic.getLastName()) + "," + nonNull(demographic.getFirstName());
                String mrp = StringUtils.isEmpty(demographic.getProviderNo()) || providerDao == null
                        ? "Unknown" : nonNull(providerDao.getProviderNameLastFirst(demographic.getProviderNo()));
                mrpProviderName = " (MRP: " + mrp + ")";
            }
        }

        LogAction.addLog(providerNo, LogConst.READ, LogConst.CON_DOCUMENT, documentNo, remoteAddr, demographicId);

        String docId = nonNull(curdoc.getDocId());
        String sourceRevision = "";
        try {
            sourceRevision = nonNull(StoredDocumentRevision.forDocumentFile(curdoc.getFileName()));
        } catch (IOException | SecurityException unavailableRevision) {
            MiscUtils.getLogger().warn("Document revision could not be observed; page edits require refresh");
        }

        String fullContentType = nonNull(curdoc.getContentType());
        int slash = fullContentType.indexOf('/');
        String contentType = slash >= 0 ? fullContentType.substring(slash + 1) : "";
        int numOfPage = curdoc.getNumberOfPages();
        String numOfPageStr = numOfPage == 0 ? "unknown" : Integer.toString(numOfPage);
        String currentDate = new SimpleDateFormat("yyyy-MM-dd").format(new Date());

        boolean faxEnabled = FaxManager.isEnabled()
                && rights.hasPrivilege(user, "_fax", SecurityInfoManager.READ, null);
        boolean docIsPdf = "application/pdf".equalsIgnoreCase(StringUtils.trimToEmpty(fullContentType));
        boolean canAnnotate = docIsPdf && rights.hasPrivilege(user, "_edoc", SecurityInfoManager.WRITE, null);
        boolean canChangeFiledPatient = "demographic".equals(curdoc.getModule()) && linkedToDemographic
                && IncomingDocumentCapacityResponse.mayChangeFiledPatient(rights, user, documentNo, demographicId);

        boolean allowUpdateFalse = "false".equalsIgnoreCase(
                CarlosProperties.getInstance().getProperty("ALLOW_UPDATE_DOCUMENT_CONTENT", "false"));
        boolean updatableContent = !(allowUpdateFalse && !"-1".equals(demographicId));

        List<QueueOption> queues = new ArrayList<>();
        Set<Integer> docFiledQueues = new HashSet<>();
        List<Hashtable> rawQueues = queueDao == null ? null : queueDao.getQueues();
        if (rawQueues != null) {
            for (Hashtable<?, ?> entry : rawQueues) {
                Object idObj = entry.get("id");
                if (idObj instanceof Integer id) {
                    boolean alreadyRefiled = EDocUtil.isDocumentAlreadyRefiledInQueue(docId, curdoc.getFileName(), id);
                    if (alreadyRefiled) {
                        docFiledQueues.add(id);
                    }
                    Object nameObj = entry.get("queue");
                    queues.add(new QueueOption(id, nameObj == null ? "" : String.valueOf(nameObj), alreadyRefiled));
                }
            }
        }
        boolean refileDisabled = docFiledQueues.contains(queueId);

        int demoInt = 0;
        if (linkedToDemographic) {
            try {
                demoInt = Integer.parseInt(demographicId);
            } catch (NumberFormatException invalid) {
                MiscUtils.getLogger().warn("Invalid demographicID in showDocument: {}",
                        LogSafe.sanitizeObject(demographicId));
            }
        }

        List<TicklerLink> ticklers = new ArrayList<>();
        boolean canReadTickler = rights.hasPrivilege(user, "_tickler", SecurityInfoManager.READ, demoInt);
        if (canReadTickler && linkedToDemographic && ticklerManager != null) {
            String endDate = LocalDate.now().plusWeeks(6).format(DateTimeFormatter.ofPattern("yyyy-MM-dd"));
            List<Tickler> found = ticklerManager.search_tickler(user, demoInt, MyDateFormat.getSysDate(endDate));
            if (found != null) {
                for (Tickler tickler : found) {
                    if (tickler.getMessage() != null && !tickler.getMessage().trim().isEmpty()) {
                        String url = safeCtx + LocalAddress.of("/tickler/ViewTicklerEdit")
                                .with("tickler_no", tickler.getId());
                        ticklers.add(new TicklerLink(url, tickler.getMessage()));
                    }
                }
            }
        }
        boolean showTicklerBanner = canReadTickler && linkedToDemographic && !ticklers.isEmpty();

        List<MacroOption> macros = loadMacros(providerNo);

        List<AckRow> ackRows = new ArrayList<>();
        String docCommentTxt = "";
        boolean ackedOrFiled = false;
        ArrayList<?> ackList = AcknowledgementData.getAcknowledgements("DOC", docId);
        if (ackList != null) {
            for (Object entry : ackList) {
                ReportStatus report = (ReportStatus) entry;
                String ackProviderNo = nonNull(report.getOscarProviderNo());
                String ackStatus = nonNull(report.getStatus());
                if (ackProviderNo.equals(providerNo)) {
                    docCommentTxt = nonNull(report.getComment());
                    ackedOrFiled = "A".equalsIgnoreCase(ackStatus) || "F".equalsIgnoreCase(ackStatus);
                }
                String statusKey;
                if ("A".equals(ackStatus)) {
                    statusKey = "showDocument.statusAcknowledged";
                } else if ("F".equals(ackStatus)) {
                    statusKey = "showDocument.statusFiledNotAck";
                } else {
                    statusKey = "showDocument.statusNotAck";
                }
                ackRows.add(new AckRow(
                        ackProviderNo,
                        nonNull(report.getProviderName()),
                        statusKey,
                        report.getTimestamp() == null ? "" : String.valueOf(report.getTimestamp()),
                        nonNull(report.getComment())));
            }
        }

        String inactiveWord = LocaleUtils.getMessage(locale, "admin.provider.formStatusInactive");
        List<LinkedProvider> linkedProviders = loadLinkedProviders(docId, inactiveWord);

        String nextApptText = "";
        if (linkedToDemographic && demoInt > 0 && appointmentManager != null) {
            try {
                nextApptText = nonNull(appointmentManager.getNextAppointmentDate(demoInt));
            } catch (RuntimeException ignored) {
                nextApptText = "";
            }
        }
        List<AppointmentRow> appointments = loadAppointments(linkedToDemographic, demoInt, providerNo);

        String imageUrl = safeCtx + LocalAddress.of("/documentManager/ManageDocumentViewPage")
                .with("doc_no", docId)
                .with("curPage", 1);
        String downloadUrl = safeCtx + LocalAddress.of("/documentManager/ManageDocumentDisplay")
                .with("doc_no", docId);
        String faxUrl = safeCtx + LocalAddress.of("/documentManager/FaxDocument")
                .with("docId", docId);
        String annotateUrl = safeCtx + LocalAddress.of("/documentManager/AnnotateDocument")
                .with("docId", docId);
        String eChartBaseUrl = safeCtx + LocalAddress.of("/encounter/IncomingEncounter")
                .with("reason", LocaleUtils.getMessage(locale, "oscarMDS.segmentDisplay.labResults"))
                .with("curDate", currentDate)
                .with("appointmentNo", "")
                .with("appointmentDate", "")
                .with("startTime", "")
                .with("status", "")
                + "&demographicNo=";
        String ticklersUrl = safeCtx + LocalAddress.of("/tickler/ViewTicklerDemoMain")
                .with("demoview", demographicId);

        return new ShowDocumentViewModel(
                inWindow,
                safeInQueue,
                inQueueFlag,
                docId,
                providerNo,
                demographicId,
                linkedToDemographic,
                demoName,
                mrpProviderName,
                displayDocumentAs,
                UserProperty.IMAGE.equals(displayDocumentAs),
                skipComment,
                contentType,
                nonNull(curdoc.getDateTimeStamp()),
                numOfPage,
                numOfPageStr,
                numOfPage > 1,
                sourceRevision,
                nonNull(curdoc.getType()),
                nonNull(curdoc.getDescription()),
                nonNull(curdoc.getObservationDate()),
                nonNull(curdoc.getCreatorName()),
                docCommentTxt,
                ackedOrFiled,
                faxEnabled,
                docIsPdf,
                canAnnotate,
                canChangeFiledPatient,
                updatableContent,
                showTicklerBanner,
                queueId,
                refileDisabled,
                imageUrl,
                downloadUrl,
                faxUrl,
                annotateUrl,
                eChartBaseUrl,
                ticklersUrl,
                nextApptText,
                docTypes,
                queues,
                macros,
                ticklers,
                linkedProviders,
                ackRows,
                appointments,
                new Settings(safeCtx, inWindow, safeInQueue, inQueueFlag, docId, providerNo, skipComment,
                        displayDocumentAs, demoName));
    }

    private List<MacroOption> loadMacros(String providerNo) {
        if (userPropertyDao == null) {
            return List.of();
        }
        UserProperty labMacroProp = userPropertyDao.getProp(providerNo, UserProperty.LAB_MACRO_JSON);
        if (labMacroProp == null || StringUtils.isEmpty(labMacroProp.getValue())) {
            return List.of();
        }
        List<MacroOption> macros = new ArrayList<>();
        try {
            JsonNode root = MACRO_MAPPER.readTree(labMacroProp.getValue());
            if (root != null && root.isArray()) {
                for (JsonNode macro : root) {
                    JsonNode nameNode = macro.get("name");
                    if (nameNode != null) {
                        boolean closeOnSuccess = macro.has("closeOnSuccess") && macro.get("closeOnSuccess").asBoolean();
                        macros.add(new MacroOption(nameNode.asText(), closeOnSuccess));
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            MiscUtils.getLogger().warn("Invalid JSON for lab macros in document viewer{}", LogSafe.exceptionTrace(e));
        }
        return macros;
    }

    private List<LinkedProvider> loadLinkedProviders(String docId, String inactiveWord) {
        if (!IncomingDocumentCapacityResponse.positiveId(docId) || providerInboxRoutingDao == null) {
            return List.of();
        }
        List<ProviderInboxItem> routeList =
                providerInboxRoutingDao.getProvidersWithRoutingForDocument("DOC", Integer.parseInt(docId));
        if (routeList == null) {
            return List.of();
        }
        Map<String, String> cache = new HashMap<>();
        List<LinkedProvider> result = new ArrayList<>();
        for (ProviderInboxItem item : routeList) {
            String provNo = item.getProviderNo();
            if (StringUtils.isBlank(provNo) || "X".equals(item.getStatus())) {
                continue;
            }
            String label = cache.computeIfAbsent(provNo, key -> resolveProviderLabel(key, inactiveWord));
            if (!"0".equals(label) && !"null".equals(label)) {
                result.add(new LinkedProvider(provNo, label));
            }
        }
        return result;
    }

    private List<AppointmentRow> loadAppointments(boolean linkedToDemographic, int demoInt, String currentUser) {
        if (!linkedToDemographic || demoInt <= 0 || appointmentDao == null) {
            return List.of();
        }
        List<Appointment> found = appointmentDao.getAppointmentHistory(demoInt, 0, APPOINTMENT_HISTORY_SIZE);
        if (found == null) {
            return List.of();
        }
        List<AppointmentRow> rows = new ArrayList<>(found.size());
        for (Appointment appointment : found) {
            Provider provider = providerDao == null ? null : providerDao.getProvider(appointment.getProviderNo());
            String status = appointment.getStatus();
            String statusKey = "";
            if (status != null) {
                if (status.startsWith("N")) {
                    statusKey = "oscar.appt.ApptStatusData.msgNoShow";
                } else if (status.startsWith("C")) {
                    statusKey = "oscar.appt.ApptStatusData.msgCanceled";
                }
            }
            rows.add(new AppointmentRow(
                    nonNull(ConversionUtils.toDateString(appointment.getAppointmentDate())),
                    nonNull(ConversionUtils.toTimeString(appointment.getStartTime())),
                    provider == null ? "" : nonNull(provider.getFormattedName()),
                    statusKey,
                    currentUser.equals(appointment.getProviderNo())));
        }
        return rows;
    }

    private String resolveProviderLabel(String providerNo, String inactiveWord) {
        Provider provider = providerDao == null ? null : providerDao.getProvider(providerNo);
        if (provider == null) {
            return providerNo;
        }
        String formatted = nonNull(provider.getFormattedName());
        return ACTIVE_STATUS.equals(provider.getStatus()) ? formatted : formatted + " (" + inactiveWord + ")";
    }

    private static int parseQueueId(String value) {
        if (value == null || value.isBlank()) {
            return DEFAULT_QUEUE_ID;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException invalid) {
            return DEFAULT_QUEUE_ID;
        }
    }

    private static String nonNull(String value) {
        return value == null ? "" : value;
    }
}
