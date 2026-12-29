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

package io.github.carlos_emr.carlos.eform;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.documentManager.data.LabAttachmentReference;

import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;


/**
 * Handles Rich Text Letter attachment submissions for saved eForms.
 *
 * <p>The action validates the saved eForm identifier and demographic number, then fans the
 * incoming checkbox selections back out across the five attachment families supported by the
 * popup: documents, labs, HRM reports, eForms, and encounter forms.</p>
 */
@PageController
public class EFormAttachDocsController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;
    private final DocumentAttachmentManager documentAttachmentManager;
    private final PlatformTransactionManager platformTransactionManager;

    public EFormAttachDocsController(SecurityInfoManager securityInfoManager,
            DocumentAttachmentManager documentAttachmentManager,
            PlatformTransactionManager platformTransactionManager) {
        this.securityInfoManager = securityInfoManager;
        this.documentAttachmentManager = documentAttachmentManager;
        this.platformTransactionManager = platformTransactionManager;
    }

    /**
     * Validates the request identifiers and persists the selected attachment ids for each
     * supported document family.
     *
     * @return {@link ActionSupport#NONE} after writing the HTTP response directly
     */
    @RequestMapping(path = "/eform/attachDoc", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        // HTTP method tokens are case-sensitive (RFC 9110 §9.1), so a plain equals is the
        // correct guard and keeps FindSecBugs IMPROPER_UNICODE out of the request path.
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
            return NONE;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_eform", "u", null)) {
            throw new SecurityException("missing required sec object (_eform)");
        }

        if (StringUtils.isBlank(requestId) || !StringUtils.isNumeric(requestId)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Missing requestId");
            return NONE;
        }
        if (StringUtils.isBlank(demoNo) || !StringUtils.isNumeric(demoNo)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Missing demoNo");
            return NONE;
        }

        String effectiveProviderNo = loggedInInfo.getLoggedInProviderNo();
        Integer requestIdInt;
        Integer demographicNoInt;
        try {
            requestIdInt = Integer.valueOf(requestId);
            demographicNoInt = Integer.valueOf(demoNo);
        } catch (NumberFormatException e) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid requestId or demoNo");
            return NONE;
        }

        try {
            String[] documents = collectDocIds(request);
            String[] labs = collectTypedIds(request, "labNo", 'L');
            String[] reports = collectTypedIds(request, "hrmNo", 'H');
            String[] eforms = collectTypedIds(request, "eFormNo", 'E');
            String[] forms = collectTypedIds(request, "formNo", 'F');
            // All five families are one clinical selection. A later failure must roll back earlier changes.
            new TransactionTemplate(
                    platformTransactionManager)
                    .executeWithoutResult(status -> {
                        // A visible eForm selection takes the patient lock. Do this before
                        // any other family locks the parent, even for an empty selection.
                        attachSelections(request,
                                loggedInInfo, DocumentType.EFORM, eforms, "_eform", effectiveProviderNo, requestIdInt, demographicNoInt);
                        attachSelections(request,
                                loggedInInfo, DocumentType.DOC, documents, "_edoc", effectiveProviderNo, requestIdInt, demographicNoInt);
                        attachSelections(request,
                                loggedInInfo, DocumentType.LAB, labs, "_lab", effectiveProviderNo, requestIdInt, demographicNoInt);
                        attachSelections(request,
                                loggedInInfo, DocumentType.HRM, reports, "_hrm", effectiveProviderNo, requestIdInt, demographicNoInt);
                        attachSelections(request,
                                loggedInInfo, DocumentType.FORM, forms, "_form", effectiveProviderNo, requestIdInt, demographicNoInt);
                    });
        } catch (org.springframework.dao.OptimisticLockingFailureException e) {
            response.sendError(HttpServletResponse.SC_CONFLICT, "Attachments changed. Reload the form and review the current selection.");
            return NONE;
        } catch (DocumentAttachmentManager.AmbiguousLabLinksException e) {
            // Production error pages suppress sendError details. Show only the fixed review guidance.
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            response.setContentType("text/plain;charset=UTF-8");
            response.setHeader("Cache-Control", "no-store");
            response.setHeader("X-Content-Type-Options", "nosniff");
            response.getWriter().write("Attachments were not changed. "
                    + DocumentAttachmentManager.AmbiguousLabLinksException.REVIEW_MESSAGE);
            return NONE;
        } catch (IllegalArgumentException e) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid attachment selection; reload and select the attachments again");
            return NONE;
        }

        writeOkResponse(response);
        return NONE;
    }

    private void attachSelections(HttpServletRequest request,
            LoggedInInfo loggedInInfo, DocumentType documentType, String[] submittedIds,
            String requiredReadPrivilege, String effectiveProviderNo, Integer requestIdInt, Integer demographicNoInt) {
        if (securityInfoManager.hasPrivilege(loggedInInfo, requiredReadPrivilege, "r", null)) {
            if (documentType == DocumentType.LAB) {
                String[] shown = request.getParameterValues("shownLabNo");
                // Omission cannot clear unseen labs, even if access changed after the picker opened.
                if (submittedIds.length == 0 && (shown == null
                        || !securityInfoManager.hasPrivilege(loggedInInfo, requiredReadPrivilege, "r", demographicNoInt))) {
                    return;
                }
                documentAttachmentManager.requireUnchangedEFormLabs(loggedInInfo, requestIdInt, demographicNoInt,
                        shown == null ? Set.of() : Set.copyOf(List.of(shown)));
            }
            documentAttachmentManager.attachToEForm(loggedInInfo, documentType, submittedIds,
                    effectiveProviderNo, requestIdInt, demographicNoInt);
        }
    }

    private String[] collectDocIds(HttpServletRequest request) {
        Set<String> values = new LinkedHashSet<>();
        addTypedValues(values, request.getParameterValues("docNo"));
        if (attachedDocs != null) {
            for (String value : attachedDocs) {
                String docId = normalizeAttachedDocId(value);
                if (docId != null) {
                    values.add(docId);
                }
            }
        }
        return values.toArray(new String[0]);
    }

    private String normalizeAttachedDocId(String value) {
        if (StringUtils.isBlank(value)) {
            return null;
        }
        if (!Character.isLetter(value.charAt(0))) {
            return numericIdOrNull(value);
        }
        return value.charAt(0) == 'D' && value.length() > 1 ? numericIdOrNull(value.substring(1)) : null;
    }

    private String[] collectTypedIds(HttpServletRequest request, String parameterName, char legacyPrefix) {
        Set<String> values = new LinkedHashSet<>();
        if ("labNo".equals(parameterName)) {
            String[] submitted = request.getParameterValues(parameterName);
            if (submitted != null) {
                for (String value : submitted) {
                    if (StringUtils.isNumeric(value)) values.add(value);
                    else values.add(LabAttachmentReference.parse(value).key());
                }
            }
        } else {
            addTypedValues(values, request.getParameterValues(parameterName));
        }
        if (attachedDocs != null) {
            for (String value : attachedDocs) {
                if (StringUtils.isBlank(value) || value.length() < 2) {
                    continue;
                }
                if (value.charAt(0) == legacyPrefix) {
                    String normalizedId = numericIdOrNull(value.substring(1));
                    if (normalizedId != null) {
                        values.add(normalizedId);
                    }
                }
            }
        }
        return values.toArray(new String[0]);
    }

    private void addTypedValues(Set<String> values, String[] parameters) {
        if (parameters == null) {
            return;
        }
        for (String value : parameters) {
            String normalizedId = numericIdOrNull(value);
            if (normalizedId != null) {
                values.add(normalizedId);
            }
        }
    }

    private String numericIdOrNull(String value) {
        return StringUtils.isNumeric(value) ? value : null;
    }

    private void writeOkResponse(HttpServletResponse response) throws IOException {
        response.setContentType("text/plain");
        response.getWriter().write("ok");
        response.getWriter().flush();
    }

    @FormField
    private String requestId;
    @FormField
    private String demoNo;
    @FormField
    private String providerNo;
    @FormField
    private String[] attachedDocs;

    public String getRequestId() {
        return requestId;
    }

    public void setRequestId(String requestId) {
        this.requestId = requestId;
    }

    public String getDemoNo() {
        return demoNo;
    }

    public void setDemoNo(String demoNo) {
        this.demoNo = demoNo;
    }

    public String getProviderNo() {
        return providerNo;
    }

    public void setProviderNo(String providerNo) {
        this.providerNo = providerNo;
    }

    public String[] getAttachedDocs() {
        return attachedDocs;
    }

    public void setAttachedDocs(String[] attachedDocs) {
        this.attachedDocs = attachedDocs;
    }
}
