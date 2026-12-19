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
package io.github.carlos_emr.carlos.encounter.oceanEReferal.pageUtil;

import java.io.IOException;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDao;
import io.github.carlos_emr.carlos.commn.model.EReferAttachment;
import io.github.carlos_emr.carlos.commn.model.EReferAttachmentData;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.AttachmentOwnershipService;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Clean-room Struts 7 action handling {@code encounter/eRefer} Ocean eReferral attachment
 * queueing and consultation attachment editing.
 *
 * <p>Enforces POST-only dispatch ({@code 405 Method Not Allowed} with {@code Allow: POST} prior
 * to authorization or persistence), role- and patient-scoped {@code _con} write privileges,
 * strict pipe-delimited token parsing, and cross-patient attachment ownership verification
 * returning empty-body {@code 400}/{@code 403} responses with {@code X-Content-Type-Options: nosniff}.</p>
 *
 * @since 2026-12-19
 */
@Component
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class OceanEReferralAttachment2Action extends ActionSupport {

    private static final String METHOD_ATTACH = "attachOceanEReferralConsult";
    private static final String METHOD_EDIT = "editOceanEReferralConsult";
    private static final Pattern TOKEN_PATTERN = Pattern.compile("^[A-Za-z]\\d{1,10}$");
    private static final List<DocumentType> EDITABLE_TYPES = List.of(
            DocumentType.DOC, DocumentType.LAB, DocumentType.EFORM, DocumentType.HRM);

    private final transient SecurityInfoManager securityInfoManager;
    private final transient DocumentAttachmentManager documentAttachmentManager;
    private final transient EReferAttachmentDao eReferAttachmentDao;
    private final transient AttachmentOwnershipService attachmentOwnershipService;

    /**
     * Constructs the action with its required Spring collaborators.
     *
     * @param securityInfoManager privilege and patient-access enforcement manager
     * @param documentAttachmentManager consultation attachment persistence manager
     * @param eReferAttachmentDao pending Ocean eReferral batch repository
     * @param attachmentOwnershipService cross-patient attachment ownership verifier
     */
    @Autowired
    public OceanEReferralAttachment2Action(SecurityInfoManager securityInfoManager,
                                           DocumentAttachmentManager documentAttachmentManager,
                                           EReferAttachmentDao eReferAttachmentDao,
                                           AttachmentOwnershipService attachmentOwnershipService) {
        this.securityInfoManager = securityInfoManager;
        this.documentAttachmentManager = documentAttachmentManager;
        this.eReferAttachmentDao = eReferAttachmentDao;
        this.attachmentOwnershipService = attachmentOwnershipService;
    }

    /**
     * Enforces HTTP POST and {@code _con} write gates, then dispatches by {@code method} parameter.
     *
     * @return {@link ActionSupport#NONE} on all code paths
     * @throws Exception if an I/O error occurs while writing the response
     */
    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();

        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_con)");
        }

        String method = request.getParameter("method");
        if (METHOD_ATTACH.equalsIgnoreCase(method)) {
            handleAttach(request, response, loggedInInfo);
        } else if (METHOD_EDIT.equalsIgnoreCase(method)) {
            handleEdit(request, response, loggedInInfo);
        }
        return NONE;
    }

    private void handleAttach(HttpServletRequest request, HttpServletResponse response,
                              LoggedInInfo loggedInInfo) throws IOException {
        String demoParam = request.getParameter("demographicNo");
        String documentsParam = request.getParameter("documents");
        if (isBlank(demoParam) || isBlank(documentsParam)) {
            return;
        }

        Integer demographicNo = parseStrictInt(demoParam);
        if (demographicNo == null) {
            writeBareStatus(response, HttpServletResponse.SC_BAD_REQUEST);
            return;
        }

        Map<DocumentType, Set<Integer>> parsed = parseDocumentTokens(documentsParam);
        if (parsed == null) {
            writeBareStatus(response, HttpServletResponse.SC_BAD_REQUEST);
            return;
        }

        requirePatientAccess(loggedInInfo, demographicNo);

        if (parsed.isEmpty()) {
            return;
        }

        if (!attachmentOwnershipService.allBelongToDemographic(parsed, demographicNo)) {
            writeBareStatus(response, HttpServletResponse.SC_FORBIDDEN);
            return;
        }

        EReferAttachment batch = new EReferAttachment(demographicNo);
        List<EReferAttachmentData> children = new ArrayList<>();
        for (Map.Entry<DocumentType, Set<Integer>> entry : parsed.entrySet()) {
            String typeCode = entry.getKey().getType();
            for (Integer docId : entry.getValue()) {
                children.add(new EReferAttachmentData(batch, docId, typeCode));
            }
        }
        batch.setAttachments(children);
        eReferAttachmentDao.persist(batch);

        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setContentType("text/plain; charset=UTF-8");
        PrintWriter writer = response.getWriter();
        writer.print(String.valueOf(batch.getId()));
        writer.flush();
    }

    private void handleEdit(HttpServletRequest request, HttpServletResponse response,
                            LoggedInInfo loggedInInfo) {
        String demoParam = request.getParameter("demographicNo");
        String requestIdParam = request.getParameter("requestId");
        String documentsParam = request.getParameter("documents");
        if (isBlank(demoParam) || isBlank(requestIdParam) || isBlank(documentsParam)) {
            return;
        }

        Integer demographicNo = parseStrictInt(demoParam);
        Integer requestId = parseStrictInt(requestIdParam);
        if (demographicNo == null || requestId == null) {
            writeBareStatus(response, HttpServletResponse.SC_BAD_REQUEST);
            return;
        }

        Map<DocumentType, Set<Integer>> parsed = parseDocumentTokens(documentsParam);
        if (parsed == null) {
            writeBareStatus(response, HttpServletResponse.SC_BAD_REQUEST);
            return;
        }

        requirePatientAccess(loggedInInfo, demographicNo);

        if (!attachmentOwnershipService.consultationRequestBelongsToDemographic(requestId, demographicNo)) {
            writeBareStatus(response, HttpServletResponse.SC_FORBIDDEN);
            return;
        }

        Map<DocumentType, String[]> idStringsByType = new EnumMap<>(DocumentType.class);
        for (DocumentType type : EDITABLE_TYPES) {
            Set<Integer> ids = parsed.get(type);
            if (ids == null || ids.isEmpty()) {
                idStringsByType.put(type, new String[0]);
            } else {
                String[] arr = new String[ids.size()];
                int idx = 0;
                for (Integer id : ids) {
                    arr[idx++] = String.valueOf(id);
                }
                idStringsByType.put(type, arr);
            }
        }

        try {
            documentAttachmentManager.verifyConsultAttachments(
                    loggedInInfo, requestId, demographicNo, idStringsByType);
        } catch (SecurityException ex) {
            writeBareStatus(response, HttpServletResponse.SC_FORBIDDEN);
            return;
        }

        String providerNo = loggedInInfo != null ? loggedInInfo.getLoggedInProviderNo() : null;
        for (DocumentType type : EDITABLE_TYPES) {
            documentAttachmentManager.attachToConsult(
                    loggedInInfo, type, idStringsByType.get(type), providerNo,
                    requestId, demographicNo, Boolean.TRUE);
        }
    }

    private void requirePatientAccess(LoggedInInfo loggedInInfo, Integer demographicNo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.WRITE, demographicNo)
                || !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicNo)) {
            throw new SecurityException("missing required sec object (_con)");
        }
    }

    static Map<DocumentType, Set<Integer>> parseDocumentTokens(String rawDocuments) {
        Map<DocumentType, Set<Integer>> grouped = new EnumMap<>(DocumentType.class);
        String[] segments = rawDocuments.split("\\|", -1);
        for (String segment : segments) {
            if (segment.isEmpty()) {
                continue;
            }
            if (!TOKEN_PATTERN.matcher(segment).matches()) {
                return null;
            }
            String letter = segment.substring(0, 1).toUpperCase(Locale.ROOT);
            DocumentType type = DocumentType.fromType(letter);
            if (type == null) {
                return null;
            }
            Integer parsedId = parseNonNegativeInt(segment.substring(1));
            if (parsedId == null) {
                return null;
            }
            if (type == DocumentType.FORM) {
                // Validate numeric ID above, then omit FORM entries (unsupported by Ocean eReferral).
                continue;
            }
            grouped.computeIfAbsent(type, k -> new LinkedHashSet<>()).add(parsedId);
        }
        return grouped;
    }

    private static Integer parseNonNegativeInt(String digits) {
        try {
            long value = Long.parseLong(digits);
            if (value < 0 || value > Integer.MAX_VALUE) {
                return null;
            }
            return (int) value;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static Integer parseStrictInt(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        try {
            return Integer.valueOf(trimmed);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static void writeBareStatus(HttpServletResponse response, int statusCode) {
        response.setStatus(statusCode);
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setContentLength(0);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
