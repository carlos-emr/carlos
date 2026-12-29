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
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.PrescriptionDao;
import io.github.carlos_emr.carlos.commn.model.Prescription;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.util.Objects;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Mutation gate for prescription Additional Notes. Enforces {@code _rx} w,
 * prescription ownership, and POST-only. GET returns 405.
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewAddRxCommentController extends PageSupport {
    private static final String ORIGINAL_COMMENT_HASH = "originalCommentHash";


    private final transient SecurityInfoManager securityInfoManager;
    private final transient PrescriptionDao prescriptionDao;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public ViewAddRxCommentController() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(PrescriptionDao.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     * @param prescriptionDao PrescriptionDao the injected collaborator
     */
    public ViewAddRxCommentController(SecurityInfoManager securityInfoManager, PrescriptionDao prescriptionDao) {
        this.securityInfoManager = securityInfoManager;
        this.prescriptionDao = prescriptionDao;
    }

    @RequestMapping(path = {"/carlosrx/ViewAddRxComment", "/rx/ViewAddRxComment"},
            method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            throw new SecurityException("missing required sec object (_rx)");
        }
        // Establish the coarse role before parsing attacker-controlled parameters. Unauthorized
        // callers must receive the same denial whether those parameters are valid or malformed.
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_rx", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_rx)");
        }

        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        int scriptNo;
        try {
            scriptNo = Integer.parseInt(request.getParameter("scriptNo"));
        } catch (NumberFormatException e) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        String comment = request.getParameter("comment");
        if (scriptNo <= 0 || comment == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        Prescription prescription = prescriptionDao.find(scriptNo);
        if (prescription == null || prescription.getDemographicId() == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        String loggedInProvider = loggedInInfo.getLoggedInProviderNo();
        // Additional Notes are rendered beneath the persisted prescriber's signature. Patient-level
        // _rx write alone must not let a covering provider alter somebody else's signed document.
        if (!Objects.equals(loggedInProvider, prescription.getProviderNo())
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_rx", SecurityInfoManager.WRITE,
                        String.valueOf(prescription.getDemographicId()))) {
            throw new SecurityException("missing required sec object (_rx)");
        }

        if (request.getParameter("originalVersion") != null || request.getParameter("originalComment") != null || request.getParameter(ORIGINAL_COMMENT_HASH) != null) {
            try {
                Long original = io.github.carlos_emr.carlos.managers.RxSourceVersionValidator.originalVersion(request.getParameter("originalVersion"));
                var validator = SpringUtils.getBean(io.github.carlos_emr.carlos.managers.RxSourceVersionValidator.class);
                long version = request.getParameter(ORIGINAL_COMMENT_HASH) != null
                        ? validator.updateCommentDigest(loggedInProvider, prescription.getDemographicId(), scriptNo, original,
                                request.getParameter(ORIGINAL_COMMENT_HASH), comment)
                        : validator.updateComment(loggedInProvider, prescription.getDemographicId(), scriptNo, original,
                                request.getParameter("originalComment"), request.getParameter("originalComment") != null, comment);
                response.setHeader("X-Carlos-Rx-Comment-Hash", io.github.carlos_emr.carlos.managers.RxSourceVersionValidator.commentDigest(comment));
                response.setHeader("X-Carlos-Rx-Comment", "written");
                response.setHeader("X-Carlos-Rx-Comment-Version", Long.toString(version));
                response.setStatus(HttpServletResponse.SC_NO_CONTENT);
                return NONE;
            } catch (io.github.carlos_emr.carlos.managers.RxSourceVersionValidator.Conflict conflict) {
                response.sendError(HttpServletResponse.SC_CONFLICT); return NONE;
            } catch (IllegalArgumentException invalid) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST); return NONE;
            }
        }
        int updated = prescriptionDao.updatePrescriptionsByScriptNo(scriptNo, comment);
        // Driver configurations that count changed rather than matched rows return zero
        // for a no-op retry. Confirm the exact stored value with a fresh scalar read; the
        // entity loaded for authorization above may be stale after the bulk update.
        if (updated != 1 && !(updated == 0 && prescriptionDao.hasExactComments(scriptNo, comment))) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }
        response.setHeader("X-Carlos-Rx-Comment", "written");
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);
        return NONE;
    }
}
