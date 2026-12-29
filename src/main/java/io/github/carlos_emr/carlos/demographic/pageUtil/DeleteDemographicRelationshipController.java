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


package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.io.IOException;
import java.io.UncheckedIOException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.demographic.service.DemographicRelationshipService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RefusalNotice;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/** Removes a legacy relationship from its authorized patient chart. */
@PageController
public class DeleteDemographicRelationshipController extends PageSupport {
    private final transient SecurityInfoManager securityInfoManager;
    private final transient DemographicRelationshipService relationships;

    /**
     * Creates the per-request action for legacy relationship removal.
     *
     * @param securityInfoManager the demographic module access policy
     * @param relationships the service that validates and archives the relationship pair
     */
    public DeleteDemographicRelationshipController(SecurityInfoManager securityInfoManager, DemographicRelationshipService relationships) {
        this.securityInfoManager = securityInfoManager;
        this.relationships = relationships;
    }

    /**
     * Processes a POST to remove a relationship owned by the selected chart.
     *
     * @return success to render the contact form or none after setting an HTTP error status
     * @throws SecurityException when either chart denies the write or the relationship belongs elsewhere
     */
    @RequestMapping(path = "/demographic/DeleteRelation", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/demographic/AddAlternateContact.jsp")
    public String execute() {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (login == null || !securityInfoManager.hasPrivilege(login, "_demographic", "w", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }

        Integer owner;
        Integer id;
        try {
            owner = Integer.valueOf(request.getParameter("origDemo"));
            id = Integer.valueOf(request.getParameter("id"));
            if (owner <= 0 || id <= 0) throw new NumberFormatException();
        } catch (NumberFormatException invalid) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        var result = relationships.delete(login, owner, id);
        if (result == DemographicRelationshipService.Result.MISSING_PATIENT) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        if (result != DemographicRelationshipService.Result.SAVED) {
            try {
                RefusalNotice.send(request, response, HttpServletResponse.SC_CONFLICT,
                        "error.refusal.demographicRelationshipConflict", "Reconcile the relationship entries before retrying.");
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
            return NONE;
        }
        request.setAttribute("demo", owner.toString());
        return SUCCESS;
    }
}
