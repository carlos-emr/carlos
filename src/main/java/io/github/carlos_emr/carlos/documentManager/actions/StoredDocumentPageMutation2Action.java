/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import java.io.File;
import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentMutationLock;
import io.github.carlos_emr.carlos.documentManager.StoredDocumentRevision;
import io.github.carlos_emr.carlos.documentManager.annotation.BoundedPdfTask;
import io.github.carlos_emr.carlos.documentManager.service.StoredDocumentMutationPersister;
import io.github.carlos_emr.carlos.documentManager.service.StoredDocumentPdfStagingService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.Logger;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Clean-room Struts 7 Pattern 2 MVC action for {@code documentManager/SplitDocument}.
 *
 * <p>Executes {@code split}, {@code rotate90}, {@code rotate180}, and {@code removeFirstPage}
 * against stored PDFs with POST-only gating, triple authorization, optimistic SHA-256 revision
 * checking, per-document mutation leases, bounded disk-backed PDF preparation, cache invalidation
 * before replacement, atomic publication, and strict pre- vs. post-mutation failure reporting.</p>
 *
 * @since 2026-12-18
 */
public final class StoredDocumentPageMutation2Action extends ActionSupport {

    private static final long serialVersionUID = 1L;
    private static final Logger logger = MiscUtils.getLogger();
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern PAGE_SELECTION_PATTERN =
            Pattern.compile("^([1-9][0-9]{0,9}),(-?[0-9]{1,10})$");

    private final transient SecurityInfoManager securityInfoManager;
    private final transient DocumentDao documentDao;
    private final transient StoredDocumentPdfStagingService stagingService;
    private final transient StoredDocumentMutationPersister persister;

    public StoredDocumentPageMutation2Action(
            SecurityInfoManager securityInfoManager,
            DocumentDao documentDao,
            CtlDocumentDao ctlDocumentDao,
            PatientLabRoutingDao patientLabRoutingDao,
            QueueDocumentLinkDao queueDocumentLinkDao,
            ProviderInboxRoutingDao providerInboxRoutingDao,
            ProviderLabRoutingDao providerLabRoutingDao,
            PlatformTransactionManager transactionManager) {
        this.securityInfoManager = securityInfoManager;
        this.documentDao = documentDao;
        this.stagingService = new StoredDocumentPdfStagingService();
        this.persister = new StoredDocumentMutationPersister(
                securityInfoManager,
                documentDao,
                ctlDocumentDao,
                patientLabRoutingDao,
                queueDocumentLinkDao,
                providerInboxRoutingDao,
                providerLabRoutingDao,
                transactionManager);
    }

    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        response.setHeader("Cache-Control", "no-store");

        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            writeError(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED,
                    false, false, "Document changes require POST");
            return NONE;
        }

        StoredDocumentPdfStagingService.Operation operation = parseOperation(request.getParameter("method"));
        if (operation == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST,
                    false, false, "Unknown document operation");
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN,
                    false, false, "Document access denied");
            return NONE;
        }

        String rawDocId = request.getParameter("document");
        if (!IncomingDocumentCapacityResponse.positiveId(rawDocId)) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST,
                    false, false, "Invalid document or page selection");
            return NONE;
        }
        int documentNo = Integer.parseInt(rawDocId);

        String[] revisionValues = request.getParameterValues("sourceRevision");
        if (revisionValues == null || revisionValues.length != 1
                || !StoredDocumentRevision.valid(revisionValues[0])) {
            writeSourceChanged(response);
            return NONE;
        }
        String observedRevision = revisionValues[0];

        List<StoredDocumentPdfStagingService.PageSelection> selections = List.of();
        int targetQueueId = 1;
        if (operation == StoredDocumentPdfStagingService.Operation.SPLIT) {
            try {
                selections = parsePageSelections(request.getParameterValues("page"));
                targetQueueId = parseQueueId(request.getParameter("queueID"));
            } catch (IllegalArgumentException invalid) {
                writeError(response, HttpServletResponse.SC_BAD_REQUEST,
                        false, false, "Invalid document or page selection");
                return NONE;
            }
        }

        StoredDocumentMutationPersister.MutationTracker tracker =
                new StoredDocumentMutationPersister.MutationTracker();
        StoredDocumentPdfStagingService.StagedPdfMutation staged = null;

        try {
            // 1st authorization check (before acquiring lease / starting PDF work)
            persister.authorizeDocumentMutation(loggedInInfo, documentNo);

            Document initialDoc = documentDao.find(documentNo);
            if (initialDoc == null || initialDoc.getStatus() == 'D'
                    || initialDoc.getDocfilename() == null || initialDoc.getDocfilename().isBlank()) {
                writeError(response, HttpServletResponse.SC_NOT_FOUND,
                        false, false, "Document is no longer available");
                return NONE;
            }

            File documentDir = PathValidationUtils.validateConfiguredDirectory(
                    CarlosProperties.getInstance().getProperty("DOCUMENT_DIR"), "DOCUMENT_DIR");
            File initialSourceFile = StoredDocumentRevision.resolveStoredChild(
                    documentDir, initialDoc.getDocfilename());

            try (IncomingDocumentMutationLock.Lease lease =
                         IncomingDocumentMutationLock.acquire(initialSourceFile, documentDir)) {
                // Re-load document under lease and verify canonical identity
                Document leasedDoc = documentDao.find(documentNo);
                if (leasedDoc == null || leasedDoc.getStatus() == 'D'
                        || leasedDoc.getDocfilename() == null || leasedDoc.getDocfilename().isBlank()) {
                    writeError(response, HttpServletResponse.SC_NOT_FOUND,
                            false, false, "Document is no longer available");
                    return NONE;
                }
                File leasedCanonical = StoredDocumentRevision.resolveStoredChild(
                        documentDir, leasedDoc.getDocfilename()).getCanonicalFile();
                if (!leasedCanonical.toPath().equals(lease.source().toPath())) {
                    writeError(response, HttpServletResponse.SC_FORBIDDEN,
                            false, false, "Document access denied");
                    return NONE;
                }

                // 2nd authorization check (under mutation lease)
                persister.authorizeDocumentMutation(loggedInInfo, documentNo);

                // Verify observed source revision under lease before PDF work
                StoredDocumentRevision.requireMatch(lease.source().toPath(), observedRevision);

                // Stage new PDF off-thread with bounded concurrency/deadline
                staged = stagingService.prepare(
                        lease.source(), documentDir, observedRevision, operation, selections);

                // For in-place mutations, invalidate page caches under lease BEFORE replacing bytes
                if (operation.isInPlace()) {
                    for (int page = 1; page <= staged.originalPageCount(); page++) {
                        ManageDocument2Action.deleteCacheVersionChecked(leasedDoc, page);
                    }
                }

                // Publish and persist inside REQUIRES_NEW / READ_COMMITTED transaction (3rd authz + revision check)
                StoredDocumentMutationPersister.PersistenceOutcome outcome = persister.persistMutation(
                        loggedInInfo,
                        documentNo,
                        targetQueueId,
                        documentDir,
                        lease,
                        operation,
                        staged,
                        tracker);

                // Close/clean staging BEFORE emitting HTTP 200 so cleanup failures are surfaced
                staged.close();
                staged = null;

                if (operation == StoredDocumentPdfStagingService.Operation.SPLIT) {
                    writeSplitSuccess(response, outcome.resultingRevision(), outcome.newDocNum());
                } else {
                    writeInPlaceSuccess(response, outcome.resultingRevision(), outcome.pageCount(), documentNo);
                }
                return NONE;
            }
        } catch (StoredDocumentRevision.ConflictException conflict) {
            if (tracker.isMutationStarted() || tracker.isUncertain()) {
                writeUnconfirmedOutcome(response);
            } else {
                writeSourceChanged(response);
            }
            return NONE;
        } catch (BoundedPdfTask.BusyException busy) {
            if (tracker.isMutationStarted() || tracker.isUncertain()) {
                writeUnconfirmedOutcome(response);
            } else {
                response.setHeader("Retry-After", String.valueOf(BoundedPdfTask.RETRY_AFTER_SECONDS));
                writeError(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                        false, true, "Document server is busy; waiting is safe");
            }
            return NONE;
        } catch (SecurityException denied) {
            if (tracker.isMutationStarted() || tracker.isUncertain()) {
                writeUnconfirmedOutcome(response);
            } else {
                writeError(response, HttpServletResponse.SC_FORBIDDEN,
                        false, false, "Document access denied");
            }
            return NONE;
        } catch (NoSuchFileException missing) {
            if (tracker.isMutationStarted() || tracker.isUncertain()) {
                writeUnconfirmedOutcome(response);
            } else {
                writeError(response, HttpServletResponse.SC_NOT_FOUND,
                        false, false, "Document is no longer available");
            }
            return NONE;
        } catch (IllegalArgumentException badRequest) {
            if (tracker.isMutationStarted() || tracker.isUncertain()) {
                writeUnconfirmedOutcome(response);
            } else {
                writeError(response, HttpServletResponse.SC_BAD_REQUEST,
                        false, false, "Invalid document or page selection");
            }
            return NONE;
        } catch (IOException | RuntimeException failure) {
            logger.error("Stored document page mutation failed (mutationStarted={} uncertain={} type={})",
                    tracker.isMutationStarted(), tracker.isUncertain(), failure.getClass().getSimpleName());
            if (response.isCommitted()) {
                if (failure instanceof IOException io) {
                    throw io;
                }
                throw failure;
            }
            if (tracker.isMutationStarted() || tracker.isUncertain()) {
                writeUnconfirmedOutcome(response);
            } else {
                writeError(response, HttpServletResponse.SC_UNPROCESSABLE_CONTENT,
                        false, false, "Document could not be changed");
            }
            return NONE;
        } finally {
            if (staged != null && !staged.isUncertain()) {
                try {
                    staged.close();
                } catch (IOException cleanupFailure) {
                    logger.warn("Failed cleaning staged document mutation directory ({})",
                            cleanupFailure.getClass().getSimpleName());
                }
            }
        }
    }

    private static StoredDocumentPdfStagingService.Operation parseOperation(String rawMethod) {
        if (rawMethod == null) {
            return null;
        }
        return switch (rawMethod) {
            case "split" -> StoredDocumentPdfStagingService.Operation.SPLIT;
            case "rotate90" -> StoredDocumentPdfStagingService.Operation.ROTATE_90;
            case "rotate180" -> StoredDocumentPdfStagingService.Operation.ROTATE_180;
            case "removeFirstPage" -> StoredDocumentPdfStagingService.Operation.REMOVE_FIRST_PAGE;
            default -> null;
        };
    }

    static List<StoredDocumentPdfStagingService.PageSelection> parsePageSelections(String[] rawPages) {
        if (rawPages == null || rawPages.length == 0) {
            throw new IllegalArgumentException("At least one page selection is required");
        }
        List<StoredDocumentPdfStagingService.PageSelection> parsed = new ArrayList<>(rawPages.length);
        for (String raw : rawPages) {
            if (raw == null) {
                throw new IllegalArgumentException("Null page selection");
            }
            var matcher = PAGE_SELECTION_PATTERN.matcher(raw.trim());
            if (!matcher.matches()) {
                throw new IllegalArgumentException("Malformed page selection");
            }
            int pageNo;
            int rotation;
            try {
                pageNo = Integer.parseInt(matcher.group(1));
                rotation = Integer.parseInt(matcher.group(2));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Page selection out of integer range", e);
            }
            if (pageNo < 1 || rotation % 90 != 0) {
                throw new IllegalArgumentException("Invalid page number or rotation");
            }
            parsed.add(new StoredDocumentPdfStagingService.PageSelection(pageNo, rotation));
        }
        return parsed;
    }

    private static int parseQueueId(String rawQueueId) {
        if (rawQueueId == null || rawQueueId.isEmpty()) {
            return 1;
        }
        if (!IncomingDocumentCapacityResponse.positiveId(rawQueueId)) {
            throw new IllegalArgumentException("Invalid queueID");
        }
        return Integer.parseInt(rawQueueId);
    }

    private static void writeSplitSuccess(
            HttpServletResponse response, String sourceRevision, int newDocNum) throws IOException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("success", true);
        body.put("accepted", true);
        body.put("sourceRevision", sourceRevision);
        body.put("newDocNum", newDocNum);
        writeJson(response, HttpServletResponse.SC_OK, body);
    }

    private static void writeInPlaceSuccess(
            HttpServletResponse response, String newRevision, int pageCount, int documentNo) throws IOException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("success", true);
        body.put("accepted", true);
        body.put("sourceRevision", newRevision);
        body.put("pageCount", pageCount);
        body.put("document", documentNo);
        writeJson(response, HttpServletResponse.SC_OK, body);
    }

    private static void writeSourceChanged(HttpServletResponse response) throws IOException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("success", false);
        body.put("accepted", false);
        body.put("retryable", false);
        body.put("sourceChanged", true);
        body.put("error", "The document changed. Refresh it before submitting a new selection.");
        writeJson(response, HttpServletResponse.SC_CONFLICT, body);
    }

    private static void writeUnconfirmedOutcome(HttpServletResponse response) throws IOException {
        writeError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                true, false, "Document outcome is unconfirmed; do not submit again");
    }

    private static void writeError(
            HttpServletResponse response,
            int status,
            boolean accepted,
            boolean retryable,
            String error) throws IOException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("success", false);
        body.put("accepted", accepted);
        body.put("retryable", retryable);
        body.put("error", error);
        writeJson(response, status, body);
    }

    private static void writeJson(
            HttpServletResponse response, int status, Map<String, Object> body) throws IOException {
        response.setStatus(status);
        response.setHeader("Cache-Control", "no-store");
        response.setContentType("application/json;charset=UTF-8");
        JSON.writeValue(response.getWriter(), body);
    }
}
