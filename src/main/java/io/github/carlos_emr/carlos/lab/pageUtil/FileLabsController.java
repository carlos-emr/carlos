/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.lab.service.CommonLabResultWriteService;
import io.github.carlos_emr.carlos.lab.service.LabFilingService;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Files reports out of the inbox, that of the user or those of colleagues. Every answer is JSON, for a refusal as well. The one about
 * the user's own inbox says in {@code accepted} whether something may have been filed: only when nothing was may the user try again.
 */
@Controller
@RequiresSignIn("asks for _edoc, _demographic, _hrm and _lab itself, for the patient when the request names one")
public class FileLabsController {
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final LabFilingService filing;
    private final CommonLabResultWriteService reportWrites;

    public FileLabsController(LabFilingService filing, CommonLabResultWriteService reportWrites) {
        this.filing = filing;
        this.reportWrites = reportWrites;
    }

    /** Files the ticked rows of the inbox, sent as {@code flaggedLabs={"files": ["42:DOC", "43:HL7"]}}. */
    @PostMapping(path = "/oscarMDS/FileLabs", params = "!method")
    public void fileSelection(LoggedInInfo user, HttpServletRequest request, HttpServletResponse response) {
        ArrayNode files;
        ArrayList<String[]> selection = new ArrayList<>();
        try {
            String payload = singleParameter(request, "flaggedLabs");
            var input = payload == null ? null : objectMapper.readTree(payload);
            if (input == null || !input.isObject() || !input.path("files").isArray() || input.path("files").isEmpty()) {
                throw new IllegalArgumentException("Missing filing selection");
            }
            files = (ArrayNode) input.path("files");
            for (var entry : files) {
                if (!entry.isTextual()) throw new IllegalArgumentException("Invalid filing selection");
                selection.add(entry.asText().split(":", -1));
            }
        } catch (IOException | RuntimeException invalid) {
            writeOutcome(response, 400, false, false, null, null); return;
        }
        boolean success;
        try {
            success = reportWrites.fileLabs(selection, user);
        } catch (RuntimeException failure) { writeFailure(response, failure, null); return; }
        writeOutcome(response, success ? 200 : 500, success, true, null, files);
    }

    @PostMapping("/oscarMDS/FileReport")
    public void fileReport(LoggedInInfo user, HttpServletRequest request, HttpServletResponse response) {
        Integer document = null;
        boolean success;
        try {
            String id = singleParameter(request, "flaggedLabId");
            String type = singleParameter(request, "labType");
            if (!IncomingDocumentCapacityResponse.positiveId(id)) {
                throw new IllegalArgumentException("Invalid filing selection");
            }
            if (LabResultData.DOCUMENT.equals(type)) document = Integer.valueOf(id);
            ArrayList<String[]> selection = new ArrayList<>();
            selection.add(new String[]{id, type});
            success = reportWrites.fileLabs(selection, user);
        } catch (RuntimeException failure) { writeFailure(response, failure, document); return; }
        writeOutcome(response, success ? 200 : 500, success, true, document, null);
    }

    /** Files one laboratory report for each {@code providerNo}, or for none of them. The service asks who has agreed to that. */
    @PostMapping("/oscarMDS/FileLabsOnBehalf")
    public void fileForColleagues(LoggedInInfo user, HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setHeader("Cache-Control", "no-store");
        try {
            String report = singleParameter(request, "labNo");
            String[] colleagues = request.getParameterValues("providerNo");
            if (!IncomingDocumentCapacityResponse.positiveId(report) || colleagues == null) {
                throw new IllegalArgumentException("Invalid filing selection");
            }
            String comment = request.getParameterValues("comment") == null ? null : singleParameter(request, "comment");
            int filed = filing.fileForProviders(user, Integer.parseInt(report), singleParameter(request, "labType"),
                    List.of(colleagues), comment, true);
            JsonResponseWriter.write(response, Map.of("success", true, "filed", filed));
        } catch (SecurityException _) {
            refuse(response, HttpServletResponse.SC_FORBIDDEN, "Filing was refused");
        } catch (IllegalArgumentException _) {
            refuse(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid filing selection");
        } catch (RuntimeException failure) {
            MiscUtils.getLogger().error("Filing for colleagues was not confirmed: {}", LogSafe.exceptionTrace(failure));
            refuse(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Filing was not confirmed; refresh before trying again");
        }
    }

    private static void refuse(HttpServletResponse response, int status, String reason) throws IOException {
        JsonResponseWriter.write(response, status, Map.of("success", false, "error", reason));
    }

    private String singleParameter(HttpServletRequest request, String name) {
        String[] values = request.getParameterValues(name);
        if (values == null || values.length != 1) throw new IllegalArgumentException("Missing or ambiguous filing selection");
        return values[0];
    }

    private void writeFailure(HttpServletResponse response, RuntimeException failure, Integer document) {
        boolean accepted = failure instanceof CommonLabResultData.FilingFailure filing && filing.accepted();
        Throwable cause = failure;
        while (cause instanceof CommonLabResultData.FilingFailure && cause.getCause() != null) cause = cause.getCause();
        int status = accepted ? 500 : cause instanceof SecurityException ? 403 : cause instanceof IllegalArgumentException ? 400 : 500;
        MiscUtils.getLogger().warn("Inbox filing was not confirmed: {}", LogSafe.exceptionTrace(failure));
        writeOutcome(response, status, false, accepted, document, null);
    }

    // Response errors never turn an already accepted filing into a safely retryable operation.
    private void writeOutcome(HttpServletResponse response,
            int status, boolean success, boolean accepted, Integer document, ArrayNode files) {
        ObjectNode result = objectMapper.createObjectNode().put("success", success).put("accepted", accepted).put("retryable", false);
        if (document != null) result.put("document", document);
        if (files != null) result.set("files", files);
        if (!success) result.put("error", accepted ? "Filing outcome is unconfirmed; do not submit again" : "Filing was refused");
        response.setStatus(status); response.setContentType("application/json;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");
        // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- application/json response serialized by Jackson; numeric IDs, validated filing references and fixed status/error fields, never HTML
        try { response.getOutputStream().write(result.toString().getBytes(StandardCharsets.UTF_8)); }
        catch (IOException failure) {
            MiscUtils.getLogger().error("Could not report inbox filing outcome: {}", LogSafe.exceptionTrace(failure));
            if (!response.isCommitted()) response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
    }
}
