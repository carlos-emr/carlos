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
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.documentManager.StoredDocumentRevision;
import io.github.carlos_emr.carlos.documentManager.mutation.DocumentPageMutationCommand;
import io.github.carlos_emr.carlos.documentManager.mutation.DocumentPageMutationCommand.Operation;
import io.github.carlos_emr.carlos.documentManager.mutation.DocumentPageMutationCommand.PageSelection;
import io.github.carlos_emr.carlos.documentManager.mutation.DocumentPageMutationResult;
import io.github.carlos_emr.carlos.documentManager.mutation.StoredDocumentPageMutationService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;

/**
 * POST-only controller handling stored-document page mutations at dedicated endpoints:
 * {@code /documentManager/SplitDocumentPages}, {@code /documentManager/RotateDocument}
 * ({@code degrees=90} or {@code degrees=180}), and
 * {@code /documentManager/RemoveFirstDocumentPage}.
 *
 * @since 2026-12-19
 */
@Controller
public class StoredDocumentPageMutationController {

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
    public StoredDocumentPageMutationController(
            SecurityInfoManager securityInfoManager,
            StoredDocumentPageMutationService mutationService) {
        this.securityInfoManager = securityInfoManager;
        this.mutationService = mutationService;
    }

    /**
     * Creates a new document containing the selected pages and rotations.
     *
     * @param request HttpServletRequest carrying {@code document}, {@code sourceRevision}, optional {@code queueID}, and {@code page} values
     * @param response HttpServletResponse receiving the JSON mutation outcome
     * @throws IOException if writing the JSON response fails
     */
    @PostMapping("/documentManager/SplitDocumentPages")
    @RequiresSignIn("answers a missing _edoc right with JSON")
    public void split(HttpServletRequest request, HttpServletResponse response) throws IOException {
        mutate(Operation.SPLIT, request, response);
    }

    /**
     * Rotates every page of a stored document in place by 90 or 180 degrees.
     *
     * @param request HttpServletRequest carrying {@code degrees} ({@code "90"} or {@code "180"}), {@code document}, and {@code sourceRevision}
     * @param response HttpServletResponse receiving the JSON mutation outcome
     * @throws IOException if writing the JSON response fails
     */
    @PostMapping("/documentManager/RotateDocument")
    @RequiresSignIn("answers a missing _edoc right with JSON")
    public void rotate(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String[] degreesValues = request.getParameterValues("degrees");
        Operation operation = null;
        if (degreesValues != null && degreesValues.length == 1) {
            if ("90".equals(degreesValues[0])) {
                operation = Operation.ROTATE_90;
            } else if ("180".equals(degreesValues[0])) {
                operation = Operation.ROTATE_180;
            }
        }
        if (operation == null) {
            writeResult(response, DocumentPageMutationResult.error(
                    HttpServletResponse.SC_BAD_REQUEST, false, false, false, null, null,
                    "Unrecognized document mutation operation."));
            return;
        }
        mutate(operation, request, response);
    }

    /**
     * Removes the first page of a multi-page stored document in place.
     *
     * @param request HttpServletRequest carrying {@code document} and {@code sourceRevision}
     * @param response HttpServletResponse receiving the JSON mutation outcome
     * @throws IOException if writing the JSON response fails
     */
    @PostMapping("/documentManager/RemoveFirstDocumentPage")
    @RequiresSignIn("answers a missing _edoc right with JSON")
    public void removeFirstPage(HttpServletRequest request, HttpServletResponse response) throws IOException {
        mutate(Operation.REMOVE_FIRST_PAGE, request, response);
    }

    private void mutate(Operation operation, HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)) {
            writeResult(response, DocumentPageMutationResult.error(
                    HttpServletResponse.SC_FORBIDDEN, false, false, false, null, null,
                    "Document write access is required."));
            return;
        }

        String rawDocument = request.getParameter("document");
        if (!IncomingDocumentCapacityResponse.positiveId(rawDocument)) {
            writeResult(response, DocumentPageMutationResult.error(
                    HttpServletResponse.SC_BAD_REQUEST, false, false, false, null, null,
                    "A valid positive document ID is required."));
            return;
        }
        int documentId = Integer.parseInt(rawDocument);

        String[] revisionValues = request.getParameterValues("sourceRevision");
        if (revisionValues == null || revisionValues.length != 1
                || !StoredDocumentRevision.valid(revisionValues[0])) {
            writeResult(response, DocumentPageMutationResult.sourceConflict(
                    "The document revision is missing or invalid. Reload the document and try again."));
            return;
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
                    return;
                }
                queueId = rawQueue;
            }
            selections = parsePageSelections(request.getParameterValues("page"));
            if (selections == null) {
                writeResult(response, DocumentPageMutationResult.error(
                        HttpServletResponse.SC_BAD_REQUEST, false, false, false, null, null,
                        "Invalid page selection or rotation value."));
                return;
            }
        }

        DocumentPageMutationCommand command = new DocumentPageMutationCommand(
                operation,
                documentId,
                sourceRevision,
                queueId,
                selections,
                loggedInInfo);
        DocumentPageMutationResult result = mutationService.execute(command);
        writeResult(response, result);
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
}
