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
package io.github.carlos_emr.carlos.documentManager.actions;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.documentManager.StoredDocumentRevision;
import io.github.carlos_emr.carlos.documentManager.mutation.DocumentPageMutationCommand;
import io.github.carlos_emr.carlos.documentManager.mutation.DocumentPageMutationCommand.Operation;
import io.github.carlos_emr.carlos.documentManager.mutation.DocumentPageMutationCommand.PageSelection;
import io.github.carlos_emr.carlos.documentManager.mutation.DocumentPageMutationResult;
import io.github.carlos_emr.carlos.documentManager.mutation.StoredDocumentMutationPersistenceService;
import io.github.carlos_emr.carlos.documentManager.mutation.StoredDocumentPageMutationService;
import io.github.carlos_emr.carlos.documentManager.mutation.StoredDocumentPdfStagingService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * POST-only action handling {@code documentManager/SplitDocument}
 * ({@code split}, {@code rotate90}, {@code rotate180}, and {@code removeFirstPage}).
 *
 * @since 2026-12-19
 */
@PageController
public class StoredDocumentPageMutationController extends PageSupport {

    private static final String DEFAULT_QUEUE_ID = "1";
    private static final Pattern STRICT_POSITIVE_INT = Pattern.compile("^[1-9][0-9]{0,9}$");
    private static final Pattern STRICT_SIGNED_INT = Pattern.compile("^(?:0|-?[1-9][0-9]{0,9})$");
    private static final ObjectMapper JSON = new ObjectMapper();

    private final transient SecurityInfoManager securityInfoManager;
    private final transient StoredDocumentPageMutationService mutationService;

    /**
     * Constructs the action with Spring-managed collaborators.
     *
     * @param securityInfoManager security privilege evaluator
     * @param mutationService stored-document mutation orchestrator
     */
    @Autowired
    public StoredDocumentPageMutationController(
            SecurityInfoManager securityInfoManager,
            StoredDocumentPageMutationService mutationService) {
        this.securityInfoManager = securityInfoManager;
        this.mutationService = mutationService;
    }

    /**
     * Public no-argument fallback constructor resolving collaborators lazily via {@link SpringUtils}.
     */
    public StoredDocumentPageMutationController() {
        this(null, null);
    }

    @RequestMapping(path = "/documentManager/SplitDocument", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();

        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            writeResult(response, DocumentPageMutationResult.methodNotAllowed());
            return NONE;
        }

        Operation operation = Operation.fromMethod(request.getParameter("method"));
        if (operation == null) {
            writeResult(response, DocumentPageMutationResult.error(
                    HttpServletResponse.SC_BAD_REQUEST, false, false, false, null, null,
                    "Unrecognized document mutation operation."));
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        SecurityInfoManager security = resolveSecurityInfoManager();
        if (loggedInInfo == null || !security.hasPrivilege(loggedInInfo, "_edoc", "w", null)) {
            writeResult(response, DocumentPageMutationResult.error(
                    HttpServletResponse.SC_FORBIDDEN, false, false, false, null, null,
                    "Document write access is required."));
            return NONE;
        }

        String rawDocument = request.getParameter("document");
        if (!IncomingDocumentCapacityResponse.positiveId(rawDocument)) {
            writeResult(response, DocumentPageMutationResult.error(
                    HttpServletResponse.SC_BAD_REQUEST, false, false, false, null, null,
                    "A valid positive document ID is required."));
            return NONE;
        }
        int documentId = Integer.parseInt(rawDocument);

        String[] revisionValues = request.getParameterValues("sourceRevision");
        if (revisionValues == null || revisionValues.length != 1
                || !StoredDocumentRevision.valid(revisionValues[0])) {
            writeResult(response, DocumentPageMutationResult.sourceConflict(
                    "The document revision is missing or invalid. Reload the document and try again."));
            return NONE;
        }
        String sourceRevision = revisionValues[0];

        String queueId = DEFAULT_QUEUE_ID;
        List<PageSelection> selections = List.of();
        if (operation == Operation.SPLIT) {
            String rawQueue = request.getParameter("queueID");
            if (rawQueue != null && !rawQueue.isEmpty()) {
                if (!IncomingDocumentCapacityResponse.positiveId(rawQueue)) {
                    writeResult(response, DocumentPageMutationResult.error(
                            HttpServletResponse.SC_BAD_REQUEST, false, false, false, null, null,
                            "A valid target queue ID is required."));
                    return NONE;
                }
                queueId = rawQueue;
            }
            selections = parsePageSelections(request.getParameterValues("page"));
            if (selections == null) {
                writeResult(response, DocumentPageMutationResult.error(
                        HttpServletResponse.SC_BAD_REQUEST, false, false, false, null, null,
                        "Invalid page selection or rotation value."));
                return NONE;
            }
        }

        DocumentPageMutationCommand command = new DocumentPageMutationCommand(
                operation,
                documentId,
                sourceRevision,
                queueId,
                selections,
                loggedInInfo);
        DocumentPageMutationResult result = resolveMutationService().execute(command);
        writeResult(response, result);
        return NONE;
    }

    /**
     * Parses repeatable {@code page=<pageNo>,<rotationDegrees>} parameters strictly.
     *
     * @param rawValues parameter values from the request
     * @return parsed list, or {@code null} when missing or malformed
     */
    private static final int MAX_SPLIT_PAGES = 500;

    public static List<PageSelection> parsePageSelections(String[] rawValues) {
        if (rawValues == null || rawValues.length == 0 || rawValues.length > MAX_SPLIT_PAGES) {
            return null;
        }
        List<PageSelection> parsed = new ArrayList<>(rawValues.length);
        for (String raw : rawValues) {
            if (raw == null) {
                return null;
            }
            int comma = raw.indexOf(',');
            if (comma <= 0 || comma != raw.lastIndexOf(',') || comma == raw.length() - 1) {
                return null;
            }
            String pageToken = raw.substring(0, comma);
            String rotationToken = raw.substring(comma + 1);
            if (!STRICT_POSITIVE_INT.matcher(pageToken).matches()
                    || !STRICT_SIGNED_INT.matcher(rotationToken).matches()) {
                return null;
            }
            int pageNo;
            int rotation;
            try {
                pageNo = Integer.parseInt(pageToken);
                rotation = Integer.parseInt(rotationToken);
            } catch (NumberFormatException ex) {
                return null;
            }
            if (pageNo <= 0 || rotation % 90 != 0) {
                return null;
            }
            parsed.add(new PageSelection(pageNo, rotation));
        }
        return parsed;
    }

    private void writeResult(HttpServletResponse response, DocumentPageMutationResult result) throws IOException {
        response.setHeader("Cache-Control", "no-store");
        if (result.allowHeader() != null) {
            response.setHeader("Allow", result.allowHeader());
        }
        if (result.retryAfterHeader() != null) {
            response.setHeader("Retry-After", result.retryAfterHeader());
        }
        response.setStatus(result.httpStatus());
        response.setContentType("application/json;charset=UTF-8");
        JSON.writeValue(response.getWriter(), result.payload());
    }

    private SecurityInfoManager resolveSecurityInfoManager() {
        return securityInfoManager != null ? securityInfoManager : SpringUtils.getBean(SecurityInfoManager.class);
    }

    private StoredDocumentPageMutationService resolveMutationService() {
        if (mutationService != null) {
            return mutationService;
        }
        try {
            StoredDocumentPageMutationService springBean =
                    SpringUtils.getBean(StoredDocumentPageMutationService.class);
            if (springBean != null) {
                return springBean;
            }
        } catch (RuntimeException ignored) {
            // Unit tests register DAO mocks without registering the composite @Service bean.
        }
        StoredDocumentPdfStagingService staging = new StoredDocumentPdfStagingService();
        StoredDocumentMutationPersistenceService persistence = new StoredDocumentMutationPersistenceService(
                SpringUtils.getBean(PlatformTransactionManager.class),
                SpringUtils.getBean(DocumentDao.class),
                SpringUtils.getBean(CtlDocumentDao.class),
                SpringUtils.getBean(PatientLabRoutingDao.class),
                SpringUtils.getBean(ProviderInboxRoutingDao.class),
                SpringUtils.getBean(ProviderLabRoutingDao.class),
                SpringUtils.getBean(QueueDocumentLinkDao.class));
        return new StoredDocumentPageMutationService(
                resolveSecurityInfoManager(),
                SpringUtils.getBean(DocumentDao.class),
                SpringUtils.getBean(CtlDocumentDao.class),
                SpringUtils.getBean(PatientLabRoutingDao.class),
                staging,
                persistence);
    }
}
