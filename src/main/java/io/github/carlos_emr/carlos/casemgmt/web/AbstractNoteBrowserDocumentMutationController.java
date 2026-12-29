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
package io.github.carlos_emr.carlos.casemgmt.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/** Applies the stored document's existing write policy and its actual chart association before mutation. */
abstract class AbstractNoteBrowserDocumentMutationController<F extends AbstractNoteBrowserDocumentMutationForm> extends PageSupport {

    private static final String METHOD_NOT_ALLOWED = "methodNotAllowed";
    private static final String GENERIC_ERROR_MESSAGE = "Document update failed.";

    private String chartContext;
    private String mutationErrorMessage = "";
    private final SecurityInfoManager securityInfoManager;
    private final CtlDocumentDao ctlDocumentDao;

    protected AbstractNoteBrowserDocumentMutationController(SecurityInfoManager securityInfoManager,
            CtlDocumentDao ctlDocumentDao) {
        this.securityInfoManager = securityInfoManager;
        this.ctlDocumentDao = ctlDocumentDao;
    }

    public String execute(HttpServletRequest request, HttpServletResponse response, F form) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_eChart", "w", null)) {
            throw new SecurityException("missing required sec object (_eChart w)");
        }

        if (!"POST".equals(request.getMethod())) {
            return METHOD_NOT_ALLOWED;
        }

        // Validate before any document change and preserve this window across the redirect.
        chartContext = ChartProgramContext.token(request);
        mutationErrorMessage = "";
        if (!hasMutationParameter(form)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, invalidParameterMessage());
            return NONE;
        }
        if (!hasValidMutationParameters(form)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, invalidParameterMessage());
            return NONE;
        }
        try {
            form.setDemographicNo(EncounterPatientContext.requireDemographicNo(request));
        } catch (IllegalArgumentException invalidPatient) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid note browser patient");
            return NONE;
        }
        String document = Integer.toString(Integer.parseInt(selectedDocumentNo(form)));
        IncomingDocumentCapacityResponse.requireStoredDocumentWriteAccess(securityInfoManager, loggedInInfo, document);
        int patient = Integer.parseInt(form.getDemographicNo());
        boolean linkedToChart = ctlDocumentDao
                .findByDocumentNoAndModule(Integer.parseInt(document), "demographic").stream()
                .anyMatch(link -> link != null && link.getId() != null
                        && "demographic".equals(link.getId().getModule())
                        && Integer.valueOf(patient).equals(link.getId().getModuleId()));
        if (!linkedToChart) throw new SecurityException("Document is not linked to this patient");
        if (targetQueueId(form) != null) {
            IncomingDocumentCapacityResponse.requireQueueAccess(securityInfoManager, loggedInInfo,
                    Integer.toString(Integer.parseInt(targetQueueId(form))));
        }
        try {
            mutateDocument(form);
        } catch (SecurityException e) {
            throw e;
        } catch (DocumentMutationException e) {
            if (!handlesMutationException()) {
                throw e;
            }
            MiscUtils.getLogger().error(logMessage(form), e);
            mutationErrorMessage = GENERIC_ERROR_MESSAGE;
        }

        return REDIRECT + LocalAddress.of("/casemgmt/ViewNoteBrowser")
                .withOptional("demographic_no", form.getDemographicNo())
                .withOptional("chartContext", chartContext)
                .withOptional("view", form.getView())
                .withOptional("viewstatus", form.getViewstatus())
                .withOptional("sortorder", form.getSortorder())
                .withOptional("errorMessage", mutationErrorMessage);
    }

    protected abstract boolean hasMutationParameter(F form);
    protected abstract boolean hasValidMutationParameters(F form);
    protected abstract String invalidParameterMessage();
    protected abstract String selectedDocumentNo(F form);
    protected abstract void mutateDocument(F form)
            throws DocumentMutationException;

    /** The refile destination, or null for operations that leave the document in place. */
    protected String targetQueueId(F form) { return null; }

    protected boolean handlesMutationException() {
        return false;
    }

    protected String logMessage(F form) {
        return getClass().getSimpleName() + " failed";
    }

    protected static boolean isPositiveInteger(String s) {
        if (s == null || !s.matches("[0-9]{1,10}")) return false;
        try { return Integer.parseInt(s) > 0; }
        catch (NumberFormatException invalidId) { return false; }
    }

    protected static class DocumentMutationException extends Exception {
        private static final long serialVersionUID = 1L;

        DocumentMutationException(Throwable cause) {
            super(cause);
        }
    }
}
