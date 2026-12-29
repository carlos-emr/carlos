/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.gate;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Gate for {@code rx/updateForm.jsp}, the drug-form editor DisplayRxRecord opens for one saved
 * drug ({@code id}).
 *
 * <p>The drug id is request input, so the drug is loaded here and the caller must be allowed to
 * read that drug's patient (patient-level {@code _rx} read and record access) before anything about
 * it is rendered. Changing the form ({@code action=update}) is POST-only (405 otherwise) and needs
 * {@code _rx} write, globally and for that patient. The JSP only renders the request attributes set
 * here ({@code drugId}, {@code drugForm}, {@code drugFormUpdated}) (#3908).</p>
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewUpdateFormController extends PageSupport {

    private final transient SecurityInfoManager securityInfoManager;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public ViewUpdateFormController() {
        this(SpringUtils.getBean(SecurityInfoManager.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     */
    public ViewUpdateFormController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/carlosrx/ViewUpdateForm", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/carlosrx/updateForm.jsp")
    public String viewUpdateForm() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/rx/ViewUpdateForm", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/rx/updateForm.jsp")
    public String rxViewUpdateForm() throws Exception {
        return execute();
    }

    /**
     * Loads and authorises the drug, applies a POSTed form change, and renders the editor.
     *
     * @return {@code success}, or {@code NONE} after an error response (400 malformed id, 404 no
     *         such drug, 405 a non-POST update)
     * @throws SecurityException when the caller may not read (or, to update, write) the drug's patient
     */
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        boolean update = "update".equals(request.getParameter("action"));
        // CSRFGuard does not check GET: a change must be a POST, refused before anything is read.
        if (update && !"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
            return NONE;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_rx", update ? "w" : "r", null)) {
            throw new SecurityException("missing required sec object (_rx)");
        }

        String id = request.getParameter("id");
        if (id == null || !id.matches("\\d{1,9}")) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        DrugDao drugDao = SpringUtils.getBean(DrugDao.class);
        Drug drug = drugDao.find(Integer.parseInt(id));
        if (drug == null || drug.getDemographicId() == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        // Authorised against the patient the drug actually belongs to, never a request-supplied one.
        RxRequestedPatientAccess.requirePatient(securityInfoManager, loggedInInfo, drug.getDemographicId(),
                "_rx", update ? "w" : "r");

        if (update) {
            String form = request.getParameter("drugForm");
            if (request.getParameter("originalVersion") == null) {
                // Older callers retain their existing contract; current editors always submit a version.
                drug.setDrugForm(form);
                drugDao.merge(drug);
            } else {
                try {
                    Long original = io.github.carlos_emr.carlos.managers.RxSourceVersionValidator.originalVersion(request.getParameter("originalVersion"));
                    if (form == null || form.length() > 50) throw new IllegalArgumentException();
                    long version = SpringUtils.getBean(io.github.carlos_emr.carlos.managers.RxSourceVersionValidator.class)
                            .updateForm(loggedInInfo.getLoggedInProviderNo(), drug.getDemographicId(), drug.getId(), original, form);
                    drug.setDrugForm(form);
                    drug.setRowVersion(version);
                } catch (io.github.carlos_emr.carlos.managers.RxSourceVersionValidator.Conflict conflict) {
                    response.setStatus(HttpServletResponse.SC_CONFLICT);
                    request.setAttribute("drugFormConflict", Boolean.TRUE);
                    request.setAttribute("drugId", drug.getId());
                    var current = SpringUtils.getBean(io.github.carlos_emr.carlos.managers.RxSourceVersionValidator.class)
                            .currentForm(drug.getDemographicId(), drug.getId());
                    if (current == null) { response.sendError(HttpServletResponse.SC_NOT_FOUND); return NONE; }
                    request.setAttribute("rejectedDrugForm", form);
                    request.setAttribute("drugForm", current.form());
                    request.setAttribute("drugFormVersion", current.version());
                    return SUCCESS;
                } catch (IllegalArgumentException invalid) {
                    response.sendError(HttpServletResponse.SC_BAD_REQUEST); return NONE;
                }
            }
            request.setAttribute("drugFormUpdated", Boolean.TRUE);
        }
        request.setAttribute("drugId", drug.getId());
        request.setAttribute("drugForm", drug.getDrugForm());
        request.setAttribute("drugFormVersion", drug.getRowVersion());
        return SUCCESS;
    }
}
