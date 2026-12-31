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
 */
package io.github.carlos_emr.carlos.demographic.cdsimport.web;

import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsImportException;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsUploadException;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsImportDiagnosticDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsImportJobDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsImportPatientDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportAccessService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.List;
import java.util.Collection;
import java.time.temporal.TemporalAccessor;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.validation.BindingResult;

/** HTTP-only safe projection. Physical storage paths and protected exception chains never enter JSON. */
@Service
public class CdsWebService {
    private static final Logger LOG = LogManager.getLogger(CdsWebService.class);
    /** The number of the contract with the page. A page that names another one is told to load again. */
    public static final int API_VERSION = 3;
    public static final String API_VERSION_PARAMETER = "apiVersion";
    public static final String API_VERSION_HEADER = "X-CARLOS-CDS-API-Version";
    /** Says that the page asks by itself, so that the request does not prolong the session. */
    static final String BACKGROUND = "autoRefresh";
    private static final ObjectMapper JSON = new ObjectMapper();
    private final CdsImportAccessService access;

    public CdsWebService(CdsImportAccessService access) {
        this.access = access;
    }

    /** What an address answers an operator whose request is accepted. */
    @FunctionalInterface
    interface Answer {
        Map<String, ?> to(LoggedInInfo actor) throws Exception;
    }

    /** The second right of every address of the import, beside the one that the page declares. */
    static void requireImportRight(LoggedInInfo user, SecurityInfoManager security) {
        if (!security.hasPrivilege(user, "_admin", "w", (String) null)
                && !security.hasPrivilege(user, "_cds_import", "w", (String) null)) {
            throw new SecurityException("missing required sec object (_cds_import)");
        }
    }

    /** {@link #answer(HttpServletRequest, HttpServletResponse, int, Set, BindingResult, Answer)} without a form. */
    void answer(HttpServletRequest request, HttpServletResponse response, Set<String> accepted, Answer answer)
            throws IOException {
        answer(request, response, accepted, null, answer);
    }

    void answer(HttpServletRequest request, HttpServletResponse response, Set<String> accepted,
            BindingResult problems, Answer answer) throws IOException {
        answer(request, response, 200, accepted, problems, answer);
    }

    /**
     * Answers with JSON, a refusal and a failure as well. The account comes first, then the number of the
     * contract, so that an old page learns that it has to load again, and then the parameters.
     *
     * @param status int the status of an accepted request
     * @param accepted Set the parameters this address knows; any other one and a repeated one are refused
     * @param problems BindingResult what could not be read into the form, or {@code null} without a form
     */
    void answer(HttpServletRequest request, HttpServletResponse response, int status, Set<String> accepted,
            BindingResult problems, Answer answer) throws IOException {
        try {
            var actor = authorize(request);
            parameters(request, accepted);
            String background = request.getParameter(BACKGROUND);
            if (background != null && !Set.of("true", "false").contains(background)
                    || problems != null && problems.hasErrors()) {
                throw new CdsUploadException("IMPORT_PARAMETERS_INVALID", 400);
            }
            json(response, status, answer.to(actor));
        } catch (Exception failure) {
            failure(response, failure);
        }
    }

    public LoggedInInfo authorize(HttpServletRequest request) {
        LoggedInInfo actor = authenticated(request);
        access.requireOperatorSession(actor);
        return actor;
    }

    public LoggedInInfo authenticated(HttpServletRequest request) {
        var session = request.getSession(false);
        if (session == null)
            throw new CdsUploadException("AUTHENTICATION_REQUIRED", 401);
        LoggedInInfo actor = LoggedInInfo.getLoggedInInfoFromSession(session);
        if (actor == null
                || actor.getLoggedInSecurity() == null
                || actor.getLoggedInSecurity().getId() == null
                || actor.getLoggedInProviderNo() == null)
            throw new CdsUploadException("AUTHENTICATION_REQUIRED", 401);
        return actor;
    }

    public String operator(LoggedInInfo actor) {
        return "web-" + actor.getLoggedInSecurity().getId();
    }

    public void parameters(HttpServletRequest request, Set<String> accepted) {
        requireApiVersion(request, false);
        acceptedParameters(request, accepted);
    }

    /** Only explicitly selected read-only HTML/binary callers preserve durable versionless links. */
    public void readOnlyParameters(HttpServletRequest request, Set<String> accepted) {
        if (!Set.of("GET", "HEAD").contains(request.getMethod())) {
            throw new CdsUploadException("IMPORT_PARAMETERS_INVALID", 405);
        }
        requireApiVersion(request, true);
        acceptedParameters(request, accepted);
    }

    private void requireApiVersion(HttpServletRequest request, boolean versionlessReadOnly) {
        String[] versions = request.getParameterValues(API_VERSION_PARAMETER);
        if (versionlessReadOnly && versions == null) return;
        if (versions == null
                || versions.length != 1
                || !Integer.toString(API_VERSION).equals(versions[0])) {
            throw new CdsUploadException("IMPORT_CLIENT_REFRESH_REQUIRED", 409);
        }
    }

    private void acceptedParameters(HttpServletRequest request, Set<String> accepted) {
        request.getParameterMap()
                .forEach(
                        (key, values) -> {
                            if (!(accepted.contains(key)
                                            || "CSRF-TOKEN".equals(key)
                                            || API_VERSION_PARAMETER.equals(key))
                                    || values == null
                                    || values.length != 1) {
                                throw new CdsUploadException("IMPORT_PARAMETERS_INVALID", 400);
                            }
                        });
    }

    public void json(HttpServletResponse response, int status, Object data) throws IOException {
        if (!(data instanceof Map<?, ?> fields))
            throw new IllegalArgumentException("IMPORT_JSON_ENVELOPE_INVALID");
        Map<String, Object> envelope = new LinkedHashMap<>();
        for (var entry : fields.entrySet()) {
            if (!(entry.getKey() instanceof String key))
                throw new IllegalArgumentException("IMPORT_JSON_ENVELOPE_INVALID");
            envelope.put(key, entry.getValue());
        }
        envelope.put(API_VERSION_PARAMETER, API_VERSION);
        response.setStatus(status);
        response.setCharacterEncoding("UTF-8");
        response.setContentType("application/json");
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader(API_VERSION_HEADER, Integer.toString(API_VERSION));
        JSON.writeValue(response.getOutputStream(), envelope);
    }

    public void failure(HttpServletResponse response, Exception failure) throws IOException {
        if (response.isCommitted()) {
            throw new IOException("CDS response failed after commitment", failure);
        }
        // Discard a buffered download while preserving the filter's security headers.
        response.resetBuffer();
        response.setContentLengthLong(-1);
        response.setHeader("Content-Disposition", null);
        int status = 503;
        String code = "IMPORT_REQUEST_UNAVAILABLE";
        if (failure instanceof CdsUploadException upload) {
            status = upload.status();
            code = upload.code();
        } else if (failure instanceof SecurityException) {
            status = 403;
            code = "IMPORT_ACCESS_DENIED";
        } else if (failure instanceof IllegalArgumentException) {
            status = 400;
            code = "IMPORT_PARAMETERS_INVALID";
        } else if (failure instanceof CdsImportException problem) {
            status = 409;
            String candidate = problem.getCode();
            if (candidate != null && candidate.matches("[A-Z][A-Z0-9_]{0,79}")) code = candidate;
        } else {
            LOG.error("A request of the CDS import failed: {}", LogSafe.exceptionTrace(failure));
        }
        json(
                response,
                status,
                Map.of(
                        "ok",
                        false,
                        "code",
                        code,
                        "message",
                        "The request did not complete. Check the durable upload/run status before retrying. No success is implied."));
    }

    public Map<String, Object> job(CdsImportJobDto row) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", row.id());
        result.put("state", row.state());
        result.put("sourceNamespace", row.sourceNamespace());
        result.put("profile", row.profile());
        result.put("expectedPatients", row.expectedPatients());
        result.put("expectedUnits", row.expectedUnits());
        result.put("ownerEpoch", row.ownerEpoch());
        result.put("cancelRequested", row.cancelRequested());
        result.put("createdAt", String.valueOf(row.createdAt()));
        result.put("updatedAt", String.valueOf(row.updatedAt()));
        result.put("manifestDigest", row.manifestDigest());
        result.put("sourceDigest", row.sourceDigest());
        result.put("optionsDigest", row.optionsDigest());
        result.put("rulesetDigest", row.rulesetDigest());
        result.put("reportGeneration", row.reportGeneration());
        result.put("reportsAvailable", row.reportGeneration() > 0);
        return result;
    }

    public Map<String, Object> patient(CdsImportPatientDto row) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("patientKey", row.patientKey());
        result.put("sourcePatientId", row.sourcePatientId());
        result.put("copyKey", row.copyKey());
        result.put("targetDemographicNo", row.targetDemographicNo());
        result.put("state", row.state());
        result.put("held", row.held());
        result.put("expectedUnits", row.expectedUnits());
        return result;
    }

    public Map<String, Object> diagnostic(CdsImportDiagnosticDto row) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", row.id());
        result.put("patientKey", row.patientKey());
        result.put("unitKey", row.unitKey());
        result.put("severity", row.severity());
        result.put("code", row.code());
        result.put("stage", row.stage());
        result.put("sourceXPath", row.sourcePath());
        result.put("summary", row.safeSummary());
        result.put("blocking", row.blocking());
        result.put("resolved", row.resolved());
        String detail = row.protectedDetailLocation();
        result.put(
                "hasEvidence",
                detail != null
                        && detail.replace('\\', '/')
                                .matches(".*/diagnostics/failure-[0-9]+-[0-9a-f-]{36}\\.json"));
        result.put("createdAt", String.valueOf(row.createdAt()));
        return result;
    }

    private boolean sensitiveSummaryKey(String key) {
        String lower = key.toLowerCase(java.util.Locale.ROOT);
        return lower.contains("location")
                || lower.contains("directory")
                || lower.contains("password")
                || lower.contains("secret")
                || lower.contains("path");
    }

    /** Bounded scalar/count projection also removes Java-time serializer dependence from JSON. */
    public Object summary(Object value) {
        return summary(value, 0);
    }

    private Object summary(Object value, int depth) {
        if (depth > 6) throw new CdsUploadException("IMPORT_SUMMARY_INVALID", 503);
        if (value == null || value instanceof Number || value instanceof Boolean) return value;
        if (value instanceof TemporalAccessor) return value.toString();
        if (value instanceof String string) {
            if (string.length() > 2048) throw new CdsUploadException("IMPORT_SUMMARY_INVALID", 503);
            return string;
        }
        if (value instanceof Map<?, ?> map) {
            if (map.size() > 200) throw new CdsUploadException("IMPORT_SUMMARY_INVALID", 503);
            Map<String, Object> result = new LinkedHashMap<>();
            for (var entry : map.entrySet()) {
                if (!(entry.getKey() instanceof String key)
                        || key.length() > 128
                        || sensitiveSummaryKey(key)) {
                    throw new CdsUploadException("IMPORT_SUMMARY_INVALID", 503);
                }
                result.put(key, summary(entry.getValue(), depth + 1));
            }
            return java.util.Collections.unmodifiableMap(result);
        }
        if (value instanceof Collection<?> collection) {
            if (collection.size() > 200)
                throw new CdsUploadException("IMPORT_SUMMARY_INVALID", 503);
            List<Object> result = new java.util.ArrayList<>(collection.size());
            for (Object item : collection) result.add(summary(item, depth + 1));
            return java.util.Collections.unmodifiableList(result);
        }
        throw new CdsUploadException("IMPORT_SUMMARY_INVALID", 503);
    }
}
