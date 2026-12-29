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


package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import java.io.IOException;
import java.text.SimpleDateFormat;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;


/**
 * Gate action for the Consultations list page ({@code encounter/ViewConsultation}).
 *
 * <p>Checks {@code _con r}, parses the date filters, and resolves the optional Consultant
 * ({@code consultantId}, a specialist specId) and Provider ({@code filterProviderNo}, the
 * patient's MRP) filters added for issue #3976 through {@link ConsultationListFilterResolver}
 * before forwarding to {@code ViewConsultationRequests.jsp}.</p>
 */
@PageController
public class EctViewConsultationRequestsController extends PageSupport {

    private static final Logger logger = MiscUtils.getLogger();

    private final SecurityInfoManager securityInfoManager;
    private final ConsultationListFilterResolver filterResolver;

    EctViewConsultationRequestsController(SecurityInfoManager securityInfoManager,
                                       ConsultationListFilterResolver filterResolver) {
        this.securityInfoManager = securityInfoManager;
        this.filterResolver = filterResolver;
    }

    @RequestMapping(path = "/encounter/ViewConsultation", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/ViewConsultationRequests.jsp")
    public String execute(HttpServletRequest request, @ModelAttribute EctViewConsultationRequestsForm form) throws ServletException, IOException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_con", "r", null)) {
            throw new SecurityException("missing required sec object (_con)");
        }

        String defaultPattern = "yyyy-MM-dd";
        String includeCompleted = null;
        boolean includedComp = false;

        if (includeCompleted != null && includeCompleted.equals("include")) {
            includedComp = true;
        }

        SimpleDateFormat simpleDateFormat = null;

        try {
            if (form.getStartDate() != null && !form.getStartDate().isEmpty()) {
                simpleDateFormat = new SimpleDateFormat(defaultPattern);
                request.setAttribute("startDate", simpleDateFormat.parse(form.getStartDate()));
            }

            if (form.getEndDate() != null && !form.getEndDate().isEmpty()) {
                if (simpleDateFormat == null) {
                    simpleDateFormat = new SimpleDateFormat(defaultPattern);
                }
                request.setAttribute("endDate", simpleDateFormat.parse(form.getEndDate()));
            }
        } catch (Exception e) {
            logger.error("Cannot parse start date " + form.getStartDate() + " and/or end date " + form.getEndDate() + " for consultation request report. ", e);
        }

        request.setAttribute("includeCompleted", Boolean.valueOf(includedComp));
        request.setAttribute("teamVar", form.getSendTo());
        request.setAttribute("orderby", form.getOrderby());
        request.setAttribute("desc", form.getDesc());
        request.setAttribute("searchDate", form.getSearchDate());

        filterResolver.publish(request, loggedInInfo, form.getConsultantId(), form.getFilterProviderNo());
        return SUCCESS;
    }
}
