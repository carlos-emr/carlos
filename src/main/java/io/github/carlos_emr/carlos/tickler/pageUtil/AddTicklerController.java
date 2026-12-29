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


package io.github.carlos_emr.carlos.tickler.pageUtil;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.tickler.TicklerData;

/**
 * @author Jay Gallagher
 */

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class AddTicklerController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();


    private final transient TicklerManager ticklerManager;
    private final transient SecurityInfoManager securityInfoManager;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public AddTicklerController() {
        this(SpringUtils.getBean(TicklerManager.class),
                SpringUtils.getBean(SecurityInfoManager.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param ticklerManager TicklerManager the injected collaborator
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     */
    public AddTicklerController(TicklerManager ticklerManager, SecurityInfoManager securityInfoManager) {
        this.ticklerManager = ticklerManager;
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/tickler/AddTickler", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "close", view = "/close.html")
    public String execute() {
        LoggedInInfo actor = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(actor, "_tickler", "w", null)) {
            throw new SecurityException("missing required sec object (_tickler)");
        }

        String[] demos = request.getParameterValues("demo");
        String message = request.getParameter("message");
        String status = request.getParameter("status");
        String service_date = request.getParameter("date");
        String creator = actor.getLoggedInProviderNo();
        String priority = request.getParameter("priority");
        String task_assigned_to = request.getParameter("assignedTo");

        if (status == null) {
            status = TicklerData.ACTIVE;
        }
        if (service_date == null) {
            service_date = "now()";
        }
        if (priority == null) {
            priority = TicklerData.NORMAL;
        }
        if (task_assigned_to == null) {
            task_assigned_to = creator;
        }

        Tickler.STATUS tStatus = Tickler.STATUS.A;
        if (status.equals(TicklerData.COMPLETED)) {
            tStatus = Tickler.STATUS.C;
        }
        if (status.equals(TicklerData.DELETED)) {
            tStatus = Tickler.STATUS.D;
        }

        Tickler.PRIORITY tPriority = Tickler.PRIORITY.Normal;
        if (priority.equals(TicklerData.HIGH)) {
            tPriority = Tickler.PRIORITY.High;
        }
        if (priority.equals(TicklerData.LOW)) {
            tPriority = Tickler.PRIORITY.Low;
        }

        if (demos != null) {
            // Check the entire selection before creating even the first tickler.
            for (String patient : demos) {
                PatientRecordAccess.require(securityInfoManager, actor, patient, "_tickler", "w");
            }
            java.util.Date serviceDate = "now()".equals(service_date)
                    ? new java.util.Date() : java.sql.Date.valueOf(java.time.LocalDate.parse(service_date));
            for (String patient : demos) {
                Tickler tickler = new Tickler();
                tickler.setDemographicNo(Integer.valueOf(patient));
                tickler.setMessage(message);
                tickler.setStatus(tStatus);
                tickler.setPriority(tPriority);
                tickler.setCreator(creator);
                tickler.setTaskAssignedTo(task_assigned_to);
                tickler.setServiceDate(serviceDate);
                tickler.setUpdateDate(new java.util.Date());
                if (!ticklerManager.addTickler(actor, tickler)) {
                    throw new IllegalArgumentException("Invalid tickler");
                }
            }
        }
        return "close";
    }
}
