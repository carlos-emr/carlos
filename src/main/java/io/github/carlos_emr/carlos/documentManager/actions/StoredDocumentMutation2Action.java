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
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.Logger;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;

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
import io.github.carlos_emr.carlos.documentManager.actions.StoredDocumentPdfStagingService.InvalidPageMutationException;
import io.github.carlos_emr.carlos.documentManager.actions.StoredDocumentPdfStagingService.MutationKind;
import io.github.carlos_emr.carlos.documentManager.actions.StoredDocumentPdfStagingService.StagedPdf;
import io.github.carlos_emr.carlos.documentManager.annotation.BoundedPdfTask;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * POST-only Struts 7 MVC action mapped to {@code documentManager/SplitDocument}.
 *
 * <p>Orchestrates {@code split}, {@code rotate90}, {@code rotate180}, and
 * {@code removeFirstPage} mutations with triple authorization, optimistic SHA-256 revision
 * checking, leased disk-backed PDF staging, pre-replacement cache invalidation, and strict
 * 6-step transactional publication.</p>
 *
 * @since 2026-12-18
 */
@Component("storedDocumentMutation2Action")
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class StoredDocumentMutation2Action extends ActionSupport {

    private static final long serialVersionUID = 1L;
    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final String DEFAULT_QUEUE_ID = "1";

    private final transient SecurityInfoManager securityInfoManager;
    private final transient DocumentDao documentDao;
    private final transient StoredDocumentPdfStagingService stagingService;
    private final transient StoredDocumentMutationPersister persister;

    /**
     * Public no-arg fallback constructor for Struts harnesses and standalone instantiation.
     */
    public StoredDocumentMutation2Action() {
        this(
                SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(DocumentDao.class),
                new StoredDocumentPdfStagingService(),
                new StoredDocumentMutationPersister(
                        SpringUtils.getBean(SecurityInfoManager.class),
                        SpringUtils.getBean(DocumentDao.class),
                        SpringUtils.getBean(CtlDocumentDao.class),
                        SpringUtils.getBean(PatientLabRoutingDao.class),
                        SpringUtils.getBean(ProviderInboxRoutingDao.class),
                        SpringUtils.getBean(ProviderLabRoutingDao.class),
                        SpringUtils.getBean(QueueDocumentLinkDao.class),
                        SpringUtils.getBean(PlatformTransactionManager.class)));
    }

    /**
     * Dependency-injection constructor for Spring and unit tests.
     *
     * @param securityInfoManager authorization manager
     * @param documentDao         document DAO
     * @param stagingService      bounded PDFBox staging service
     * @param persister           atomic publication and persistence collaborator
     */
    @Autowired
    public StoredDocumentMutation2Action(
            SecurityInfoManager securityInfoManager,
            DocumentDao documentDao,
            StoredDocumentPdfStagingService stagingService,
            StoredDocumentMutationPersister persister) {
        this.securityInfoManager = securityInfoManager;
        this.documentDao = documentDao;
        this.stagingService = stagingService;
        this.persister = persister;
    }

    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        response.setHeader("Cache-Control", "no-store");
        response.setContentType("application/json;charset=UTF-8");

        // 1. POST-only HTTP verb gate BEFORE privilege checks.
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            response.setHeader("Allow", "POST");
            writeError(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED, false, false, false,
                    "Method not allowed; POST is required.");
            return NONE;
        }

        // 2. Method validation.
        MutationKind kind = parseMutationKind(request.getParameter("method"));
        if (kind == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, false, false, false,
                    "Unsupported document mutation method.");
            return NONE;
        }

        // 3. Initial _edoc write check before exposing document or revision state.
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", SecurityInfoManager.WRITE, null)) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN, false, false, false,
                    "Access denied.");
            return NONE;
        }

        // 4. Document ID validation.
        String rawDocId = request.getParameter("document");
        if (!IncomingDocumentCapacityResponse.positiveId(rawDocId)) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, false, false, false,
                    "Invalid document identifier.");
            return NONE;
        }
        int documentId = Integer.parseInt(rawDocId.trim());

        // 5. Optimistic sourceRevision validation (exactly one value, 64 lowercase hex chars).
        String[] revisions = request.getParameterValues("sourceRevision");
        if (revisions == null || revisions.length != 1 || !StoredDocumentRevision.valid(revisions[0])) {
            writeError(response, HttpServletResponse.SC_CONFLICT, false, false, true,
                    "The document revision is missing or invalid; refresh the source and try again.");
            return NONE;
        }
        String observedRevision = revisions[0];

        // 6. Target queue & split page selection parsing.
        String rawQueue = request.getParameter("queueID");
        String targetQueueId = (rawQueue == null || rawQueue.isBlank()) ? DEFAULT_QUEUE_ID : rawQueue.trim();
        List<StoredDocumentPageSelection> selections = List.of();
        if (kind == MutationKind.SPLIT) {
            try {
                selections = StoredDocumentPageSelection.parseAll(request.getParameterValues("page"));
            } catch (IllegalArgumentException ex) {
                writeError(response, HttpServletResponse.SC_BAD_REQUEST, false, false, false, ex.getMessage());
                return NONE;
            }
        }

        AtomicBoolean postMutationEntered = new AtomicBoolean(false);
        try {
            // Authorization Point (a): before acquiring mutation lease / starting PDF work.
            persister.authorizeDocumentMutation(loggedInInfo, documentId, kind, targetQueueId);

            Document initialDoc = documentDao.find(documentId);
            if (initialDoc == null || initialDoc.getStatus() == 'D'
                    || initialDoc.getDocfilename() == null || initialDoc.getDocfilename().isBlank()) {
                writeError(response, HttpServletResponse.SC_NOT_FOUND, false, false, false,
                        "The requested document could not be found.");
                return NONE;
            }

            File documentDir = PathValidationUtils.resolveConfiguredDirectory(
                    CarlosProperties.getInstance().getProperty("DOCUMENT_DIR"), "DOCUMENT_DIR");
            File initialSource = StoredDocumentRevision.resolveStoredChild(documentDir, initialDoc.getDocfilename());
            if (!Files.exists(initialSource.toPath())) {
                writeError(response, HttpServletResponse.SC_NOT_FOUND, false, false, false,
                        "The document file could not be found.");
                return NONE;
            }

            try (IncomingDocumentMutationLock.Lease lease =
                         IncomingDocumentMutationLock.acquire(initialSource, documentDir)) {
                // Re-load Document under lease and verify canonical identity.
                Document leasedDoc = documentDao.find(documentId);
                if (leasedDoc == null || leasedDoc.getStatus() == 'D'
                        || leasedDoc.getDocfilename() == null || leasedDoc.getDocfilename().isBlank()) {
                    writeError(response, HttpServletResponse.SC_NOT_FOUND, false, false, false,
                            "The requested document could not be found.");
                    return NONE;
                }
                File leasedSource = StoredDocumentRevision.resolveStoredChild(documentDir, leasedDoc.getDocfilename());
                if (!Files.exists(leasedSource.toPath())
                        || !Files.isSameFile(leasedSource.toPath(), lease.source().toPath())) {
                    writeError(response, HttpServletResponse.SC_FORBIDDEN, false, false, false,
                            "The stored document file identity changed.");
                    return NONE;
                }

                // Authorization Point (b): under the lease, before PDF preparation.
                persister.authorizeDocumentMutation(loggedInInfo, documentId, kind, targetQueueId);
                StoredDocumentRevision.requireMatch(leasedSource.toPath(), observedRevision);

                StagedPdf staged = stagingService.prepareStagedMutation(leasedSource, documentDir, kind, selections);
                StoredDocumentMutationPersister.PersistenceOutcome outcome;
                try {
                    // In-place cache invalidation BEFORE replacing stored PDF bytes.
                    if (kind.isInPlace()) {
                        for (int page = 1; page <= staged.originalPageCount(); page++) {
                            ManageDocument2Action.deleteCacheVersionChecked(leasedDoc, page);
                        }
                    }

                    // Authorization Point (c) + strict 6-step REQUIRES_NEW / ISOLATION_READ_COMMITTED transaction.
                    outcome = persister.publishAndPersist(
                            loggedInInfo,
                            documentId,
                            kind,
                            observedRevision,
                            targetQueueId,
                            documentDir,
                            lease.source(),
                            staged,
                            postMutationEntered);
                } catch (RuntimeException | IOException ex) {
                    try {
                        staged.close();
                    } catch (IOException closeEx) {
                        LOGGER.warn("Staging cleanup failed after mutation error ({})", closeEx.getClass().getName());
                    }
                    throw ex;
                }

                // Invoke staging cleanup BEFORE writing HTTP 200 so cleanup failures surface cleanly.
                staged.close();
                writeSuccess(response, kind, outcome);
                return NONE;
            }
        } catch (StoredDocumentMutationPersister.PostMutationFailureException ex) {
            writeError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, true, false, false,
                    "The document change could not be confirmed after publication.");
            return NONE;
        } catch (StoredDocumentRevision.ConflictException ex) {
            if (postMutationEntered.get()) {
                writeError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, true, false, false,
                        "The document change could not be confirmed.");
            } else {
                writeError(response, HttpServletResponse.SC_CONFLICT, false, false, true,
                        "The document changed; refresh its source before trying again.");
            }
            return NONE;
        } catch (BoundedPdfTask.BusyException ex) {
            if (postMutationEntered.get()) {
                writeError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, true, false, false,
                        "The document change could not be confirmed.");
            } else {
                response.setHeader("Retry-After", Integer.toString(BoundedPdfTask.RETRY_AFTER_SECONDS));
                writeError(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE, false, true, false,
                        "Document processing is temporarily busy; retry shortly.");
            }
            return NONE;
        } catch (InvalidPageMutationException ex) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, postMutationEntered.get(), false, false,
                    ex.getMessage());
            return NONE;
        } catch (SecurityException ex) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN, postMutationEntered.get(), false, false,
                    "Access denied.");
            return NONE;
        } catch (StoredDocumentMutationPersister.DocumentNotFoundException | NoSuchFileException ex) {
            writeError(response, HttpServletResponse.SC_NOT_FOUND, postMutationEntered.get(), false, false,
                    "The requested document could not be found.");
            return NONE;
        } catch (IOException | RuntimeException ex) {
            LOGGER.error("Stored document mutation failed (postMutation={}, cause={})",
                    postMutationEntered.get(), ex.getClass().getName());
            if (response.isCommitted()) {
                throw ex instanceof IOException io ? io : new IOException("Response already committed", ex);
            }
            if (postMutationEntered.get()) {
                writeError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, true, false, false,
                        "The document change could not be confirmed.");
            } else {
                writeError(response, 422, false, false, false,
                        "The document could not be updated.");
            }
            return NONE;
        }
    }

    private static MutationKind parseMutationKind(String rawMethod) {
        if (rawMethod == null) {
            return null;
        }
        return switch (rawMethod) {
            case "split" -> MutationKind.SPLIT;
            case "rotate90" -> MutationKind.ROTATE_90;
            case "rotate180" -> MutationKind.ROTATE_180;
            case "removeFirstPage" -> MutationKind.REMOVE_FIRST_PAGE;
            default -> null;
        };
    }

    private static void writeSuccess(
            HttpServletResponse response,
            MutationKind kind,
            StoredDocumentMutationPersister.PersistenceOutcome outcome) throws IOException {
        response.setStatus(HttpServletResponse.SC_OK);
        ObjectNode node = OBJECT_MAPPER.createObjectNode();
        node.put("success", true);
        node.put("accepted", true);
        node.put("sourceRevision", outcome.sourceRevision());
        if (kind == MutationKind.SPLIT) {
            node.put("newDocNum", outcome.newDocNum());
        } else {
            node.put("pageCount", outcome.pageCount());
            node.put("document", outcome.documentId());
        }
        response.getWriter().write(OBJECT_MAPPER.writeValueAsString(node));
        response.getWriter().flush();
    }

    private static void writeError(
            HttpServletResponse response,
            int status,
            boolean accepted,
            boolean retryable,
            boolean sourceChanged,
            String message) throws IOException {
        response.setStatus(status);
        ObjectNode node = OBJECT_MAPPER.createObjectNode();
        node.put("success", false);
        node.put("accepted", accepted);
        node.put("retryable", retryable);
        if (sourceChanged) {
            node.put("sourceChanged", true);
        }
        node.put("error", message);
        response.getWriter().write(OBJECT_MAPPER.writeValueAsString(node));
        response.getWriter().flush();
    }
}
