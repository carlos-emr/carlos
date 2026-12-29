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
package io.github.carlos_emr.carlos.encounter.oceanEReferal.pageUtil;

import java.io.IOException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDao;
import io.github.carlos_emr.carlos.commn.model.EReferAttachment;
import io.github.carlos_emr.carlos.commn.model.EReferAttachmentData;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.AttachmentOwnershipService;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Struts 7 POST action mapped to {@code encounter/eRefer} for attaching and updating
 * Ocean eReferral consultation attachments with strict patient-record authorization and
 * attachment ownership verification.
 *
 * @since 2026-12-19
 */
@PageController
public class OceanEReferralAttachmentController extends PageSupport {

    private static final long serialVersionUID = 1L;

    private static final Logger LOGGER = MiscUtils.getLogger();

    /** A letter for the kind of attachment and its number; a lab may name its source between them: {@code LHL7:45}. */
    private static final Pattern ATTACHMENT_TOKEN_PATTERN =
            Pattern.compile("^(?:[A-Za-z]|[Ll]([A-Za-z][A-Za-z0-9]{0,19}):)(\\d{1,10})$");
    private static final Pattern NON_NEGATIVE_INT_PATTERN = Pattern.compile("^\\d{1,10}$");

    private static final String METHOD_ATTACH = "attachoceanereferralconsult";
    private static final String METHOD_EDIT = "editoceanereferralconsult";

    /** What a new referral does about batches Ocean has not fetched: answer 409 for them, or remove them. */
    private static final String WAITING_ASK = "ask";
    private static final String WAITING_REMOVE = "remove";

    /** The only source of labs that Ocean takes: its queue has no room for the source of a lab. */
    private static final String OCEAN_LAB_SOURCE = "HL7";

    /** Why Ocean cannot take the kind of attachment; the consultation form shows the same text. */
    private static final String MSG_KIND_REFUSED =
            "encounter.oscarConsultationRequest.ConsultationFormRequest.msgOceanAttachmentsFailed";

    /** Why a selected record cannot be used: not this patient's, not readable, or an ambiguous lab number. */
    private static final String MSG_RECORD_REFUSED =
            "encounter.oscarConsultationRequest.ConsultationFormRequest.msgOceanAttachmentsRefused";

    /** What the audit log calls the attachments that wait for Ocean. */
    private static final String AUDIT_CONTENT = "eReferral attachments";

    /**
     * eForms come first: attaching them locks the patient, and every writer that also locks a
     * consultation takes the patient first.
     */
    private static final List<DocumentType> ATTACHABLE_TYPES = List.of(
            DocumentType.EFORM,
            DocumentType.DOC,
            DocumentType.LAB,
            DocumentType.HRM);

    private final transient SecurityInfoManager securityInfoManager;
    private final transient DocumentAttachmentManager documentAttachmentManager;
    private final transient EReferAttachmentDao eReferAttachmentDao;
    private final transient AttachmentOwnershipService attachmentOwnershipService;
    private final transient PlatformTransactionManager transactionManager;

    /**
     * Constructs the action resolving collaborators from the Spring application context.
     */
    public OceanEReferralAttachmentController() {
        this(
                SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(DocumentAttachmentManager.class),
                SpringUtils.getBean(EReferAttachmentDao.class),
                SpringUtils.getBean(AttachmentOwnershipService.class),
                SpringUtils.getBean(PlatformTransactionManager.class));
    }

    /**
     * Constructs the action with explicitly injected Spring collaborators.
     *
     * @param securityInfoManager SecurityInfoManager privilege and patient access guard
     * @param documentAttachmentManager DocumentAttachmentManager consultation attachment service
     * @param eReferAttachmentDao EReferAttachmentDao pending Ocean queue repository
     * @param attachmentOwnershipService AttachmentOwnershipService attachment ownership verifier
     * @param transactionManager PlatformTransactionManager for a batch and its audit row
     */
    @Autowired
    public OceanEReferralAttachmentController(
            SecurityInfoManager securityInfoManager,
            DocumentAttachmentManager documentAttachmentManager,
            EReferAttachmentDao eReferAttachmentDao,
            AttachmentOwnershipService attachmentOwnershipService,
            PlatformTransactionManager transactionManager) {
        this.securityInfoManager = securityInfoManager;
        this.documentAttachmentManager = documentAttachmentManager;
        this.eReferAttachmentDao = eReferAttachmentDao;
        this.attachmentOwnershipService = attachmentOwnershipService;
        this.transactionManager = transactionManager;
    }

    /**
     * Enforces HTTP POST method gating, consultation write privilege checks, and dispatches
     * {@code attachOceanEReferralConsult} or {@code editOceanEReferralConsult}.
     *
     * @return String always {@link ActionSupport#NONE}
     * @throws IOException if writing the plain-text response fails
     */
    @RequestMapping(path = "/encounter/eRefer", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();

        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            response.setHeader("Allow", "POST");
            writeBareStatus(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_con)");
        }

        String rawMethod = request.getParameter("method");
        if (rawMethod == null || rawMethod.isBlank()) {
            return NONE;
        }

        String normalizedMethod = rawMethod.trim().toLowerCase(Locale.ROOT);
        if (METHOD_ATTACH.equals(normalizedMethod)) {
            handleAttach(request, response, loggedInInfo);
        } else if (METHOD_EDIT.equals(normalizedMethod)) {
            handleEdit(request, response, loggedInInfo);
        }
        return NONE;
    }

    private void handleAttach(
            HttpServletRequest request,
            HttpServletResponse response,
            LoggedInInfo loggedInInfo) throws IOException {
        String rawDemographicNo = request.getParameter("demographicNo");
        String rawDocuments = request.getParameter("documents");
        if (isBlank(rawDemographicNo) || isBlank(rawDocuments)) {
            return;
        }

        Integer demographicNo = parseNonNegativeInt(rawDemographicNo);
        if (demographicNo == null) {
            writeBareStatus(response, HttpServletResponse.SC_BAD_REQUEST);
            return;
        }

        ParsedAttachmentBatch parsedBatch = parseAttachmentTokens(rawDocuments);
        if (parsedBatch == null) {
            writeBareStatus(response, HttpServletResponse.SC_BAD_REQUEST);
            return;
        }

        enforcePatientConsultWriteAccess(loggedInInfo, demographicNo);

        if (parsedBatch.hasLabOfAnotherSource) {
            refuse(request, response, MSG_KIND_REFUSED);
            return;
        }

        // Ocean names only the patient when it fetches the attachments, so a batch left by a referral
        // that was never finished would go along with this one. Only the user knows which it is.
        String waitingBatches = request.getParameter("waitingBatches");
        Date waitingSince = Date.from(Instant.now().minus(1, ChronoUnit.HOURS));
        if (WAITING_ASK.equals(waitingBatches)
                && eReferAttachmentDao.getRecentByDemographic(demographicNo, waitingSince) != null) {
            writeBareStatus(response, HttpServletResponse.SC_CONFLICT);
            return;
        }

        if (!parsedBatch.entries.isEmpty()
                && !attachmentOwnershipService.allBelongToDemographic(parsedBatch.idsByType, demographicNo)) {
            writeBareStatus(response, HttpServletResponse.SC_FORBIDDEN);
            return;
        }

        // The batches and their audit rows stand or fall together: Ocean may fetch a batch at any time.
        Integer savedId = new TransactionTemplate(transactionManager).execute(status -> {
            if (WAITING_REMOVE.equals(waitingBatches)) {
                int removed = eReferAttachmentDao.archiveWaiting(demographicNo, waitingSince);
                if (removed > 0) {
                    LogAction.addLogStrict(loggedInInfo, LogConst.ARCHIVE, AUDIT_CONTENT, null,
                            String.valueOf(demographicNo), "waiting batches removed: " + removed);
                }
            }
            return parsedBatch.entries.isEmpty() ? null : queueBatch(loggedInInfo, demographicNo, parsedBatch);
        });
        if (parsedBatch.entries.isEmpty()) {
            return;
        }

        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType("text/plain; charset=UTF-8");
        response.setHeader("X-Content-Type-Options", "nosniff");
        if (savedId != null) {
            response.getWriter().write(String.valueOf(savedId));
        }
    }

    private Integer queueBatch(LoggedInInfo loggedInInfo, Integer demographicNo, ParsedAttachmentBatch parsedBatch) {
        EReferAttachment queuedBatch = new EReferAttachment(demographicNo);
        List<EReferAttachmentData> queuedItems = new ArrayList<>(parsedBatch.entries.size());
        for (ParsedAttachmentEntry entry : parsedBatch.entries) {
            queuedItems.add(new EReferAttachmentData(queuedBatch, entry.id, entry.type.getType()));
        }
        queuedBatch.setAttachments(queuedItems);

        EReferAttachment savedBatch = eReferAttachmentDao.saveEntity(queuedBatch);
        Integer savedId = savedBatch != null ? savedBatch.getId() : queuedBatch.getId();
        LogAction.addLogStrict(loggedInInfo, LogConst.ADD, AUDIT_CONTENT, String.valueOf(savedId),
                String.valueOf(demographicNo), queuedItems.stream()
                        .map(item -> item.getLabType() + item.getLabId())
                        .collect(Collectors.joining(", ", "queued for Ocean: ", "")));
        return savedId;
    }

    private void handleEdit(
            HttpServletRequest request,
            HttpServletResponse response,
            LoggedInInfo loggedInInfo) throws IOException {
        String rawDemographicNo = request.getParameter("demographicNo");
        String rawRequestId = request.getParameter("requestId");
        String rawDocuments = request.getParameter("documents");
        if (isBlank(rawDemographicNo) || isBlank(rawRequestId) || isBlank(rawDocuments)) {
            return;
        }

        Integer demographicNo = parseNonNegativeInt(rawDemographicNo);
        Integer requestId = parseNonNegativeInt(rawRequestId);
        if (demographicNo == null || requestId == null) {
            writeBareStatus(response, HttpServletResponse.SC_BAD_REQUEST);
            return;
        }

        ParsedAttachmentBatch parsedBatch = parseAttachmentTokens(rawDocuments);
        if (parsedBatch == null) {
            writeBareStatus(response, HttpServletResponse.SC_BAD_REQUEST);
            return;
        }

        enforcePatientConsultWriteAccess(loggedInInfo, demographicNo);

        if (parsedBatch.hasLabOfAnotherSource) {
            refuse(request, response, MSG_KIND_REFUSED);
            return;
        }

        if (!attachmentOwnershipService.consultationRequestBelongsToDemographic(requestId, demographicNo)) {
            writeBareStatus(response, HttpServletResponse.SC_FORBIDDEN);
            return;
        }

        Map<DocumentType, String[]> attachmentIdsByType = new EnumMap<>(DocumentType.class);
        for (DocumentType type : ATTACHABLE_TYPES) {
            attachmentIdsByType.put(type, parsedBatch.entries.stream()
                    .filter(entry -> entry.type == type)
                    .map(entry -> entry.selection)
                    .toArray(String[]::new));
        }

        String providerNo = loggedInInfo != null ? loggedInInfo.getLoggedInProviderNo() : null;
        try {
            documentAttachmentManager.verifyConsultAttachments(
                    loggedInInfo, requestId, demographicNo, attachmentIdsByType, Boolean.TRUE);
            // The selection is checked again under the locks of each write. All kinds are saved or none,
            // or the referral would keep a part of a selection that was refused.
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                for (DocumentType type : ATTACHABLE_TYPES) {
                    documentAttachmentManager.attachToConsult(
                            loggedInInfo,
                            type,
                            attachmentIdsByType.get(type),
                            providerNo,
                            requestId,
                            demographicNo,
                            Boolean.TRUE);
                }
            });
        } catch (DocumentAttachmentManager.OceanLabSourceException ex) {
            refuse(request, response, MSG_KIND_REFUSED);
        } catch (SecurityException | IllegalArgumentException ex) {
            LOGGER.warn("Refused a change of an Ocean referral's attachments: {}", ex.getClass().getSimpleName());
            refuse(request, response, MSG_RECORD_REFUSED);
        }
    }

    private void enforcePatientConsultWriteAccess(LoggedInInfo loggedInInfo, Integer demographicNo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.WRITE, demographicNo)) {
            throw new SecurityException("missing required sec object (_con)");
        }
        if (!securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicNo)) {
            throw new SecurityException("missing required patient record access");
        }
    }

    private static ParsedAttachmentBatch parseAttachmentTokens(String rawDocuments) {
        String[] tokenSegments = rawDocuments.split("\\|", -1);
        List<ParsedAttachmentEntry> entries = new ArrayList<>();
        Map<DocumentType, Set<Integer>> seenIdsByType = new EnumMap<>(DocumentType.class);
        boolean hasLabOfAnotherSource = false;

        for (String segment : tokenSegments) {
            if (segment.isEmpty()) {
                continue;
            }
            Matcher token = ATTACHMENT_TOKEN_PATTERN.matcher(segment);
            if (!token.matches()) {
                return null;
            }
            String prefix = segment.substring(0, 1).toUpperCase(Locale.ROOT);
            DocumentType type = mapTokenPrefix(prefix);
            if (type == null) {
                return null;
            }
            Integer parsedId = parseNonNegativeInt(token.group(2));
            if (parsedId == null) {
                return null;
            }
            String labSource = token.group(1);
            hasLabOfAnotherSource |= labSource != null && !OCEAN_LAB_SOURCE.equals(labSource);
            if (type == DocumentType.FORM) {
                continue;
            }
            if (seenIdsByType.computeIfAbsent(type, ignored -> new LinkedHashSet<>()).add(parsedId)) {
                // The same number can belong to labs of several sources, so a named source goes along.
                entries.add(new ParsedAttachmentEntry(type, parsedId,
                        labSource == null ? String.valueOf(parsedId) : labSource + ":" + parsedId));
            }
        }

        Map<DocumentType, List<Integer>> idsByType = new EnumMap<>(DocumentType.class);
        for (Map.Entry<DocumentType, Set<Integer>> entry : seenIdsByType.entrySet()) {
            idsByType.put(entry.getKey(), new ArrayList<>(entry.getValue()));
        }

        return new ParsedAttachmentBatch(entries, idsByType, hasLabOfAnotherSource);
    }

    private static DocumentType mapTokenPrefix(String prefix) {
        switch (prefix) {
            case "D":
                return DocumentType.DOC;
            case "L":
                return DocumentType.LAB;
            case "E":
                return DocumentType.EFORM;
            case "H":
                return DocumentType.HRM;
            case "F":
                return DocumentType.FORM;
            default:
                return null;
        }
    }

    private static Integer parseNonNegativeInt(String rawValue) {
        if (rawValue == null) {
            return null;
        }
        String trimmed = rawValue.trim();
        if (!NON_NEGATIVE_INT_PATTERN.matcher(trimmed).matches()) {
            return null;
        }
        try {
            long parsed = Long.parseLong(trimmed);
            if (parsed < 0 || parsed > Integer.MAX_VALUE) {
                return null;
            }
            return (int) parsed;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static void writeBareStatus(HttpServletResponse response, int statusCode) {
        response.setStatus(statusCode);
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setContentLength(0);
    }

    /** Turns the whole selection down with a text for the user, which the consultation form shows. */
    // FindSecBugs XSS_SERVLET: writes a server-side localized resource-bundle message as text/plain with X-Content-Type-Options: nosniff, never HTML or request-controlled input.
    @SuppressFBWarnings(
            value = "XSS_SERVLET",
            justification = "Writes a server-side localized resource-bundle message as text/plain with X-Content-Type-Options: nosniff, never HTML or request-controlled input")
    private static void refuse(HttpServletRequest request, HttpServletResponse response, String messageKey)
            throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType("text/plain; charset=UTF-8");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.getWriter().write(LocaleUtils.getMessage(request, messageKey));
    }

    private static final class ParsedAttachmentEntry {
        private final DocumentType type;
        private final Integer id;
        /** The attachment as the consultation form names it: a number, or {@code HL7:45} for a lab. */
        private final String selection;

        private ParsedAttachmentEntry(DocumentType type, Integer id, String selection) {
            this.type = type;
            this.id = id;
            this.selection = selection;
        }
    }

    private static final class ParsedAttachmentBatch {
        private final List<ParsedAttachmentEntry> entries;
        private final Map<DocumentType, List<Integer>> idsByType;
        private final boolean hasLabOfAnotherSource;

        private ParsedAttachmentBatch(
                List<ParsedAttachmentEntry> entries,
                Map<DocumentType, List<Integer>> idsByType,
                boolean hasLabOfAnotherSource) {
            this.entries = entries;
            this.idsByType = idsByType;
            this.hasLabOfAnotherSource = hasLabOfAnotherSource;
        }
    }
}
