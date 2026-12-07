/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.demographic.PatientReadAccess;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.tickler.TicklerData;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

/**
 * Struts2 mutator action for bulk tickler creation ({@code POST /tickler/AddTickler}).
 *
 * <p>Rejects every non-POST verb with HTTP 405 and {@code Allow: POST}, requires global
 * {@code _tickler w} and per-patient write/record access via {@link PatientReadAccess#requirePatient},
 * and persists each tickler through the authenticated {@link TicklerManager#addTickler(LoggedInInfo, Tickler)}
 * boundary.</p>
 */
public class AddTickler2Action extends ActionSupport {
    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();


    private final transient TicklerManager ticklerManager;
    private final transient SecurityInfoManager securityInfoManager;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public AddTickler2Action() {
        this(SpringUtils.getBean(TicklerManager.class),
                SpringUtils.getBean(SecurityInfoManager.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param ticklerManager TicklerManager the injected collaborator
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     */
    public AddTickler2Action(TicklerManager ticklerManager, SecurityInfoManager securityInfoManager) {
        this.ticklerManager = ticklerManager;
        this.securityInfoManager = securityInfoManager;
    }

    @Override
    public String execute() {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_tickler", "w", null) || loggedInInfo == null) {
            throw new SecurityException("missing required sec object (_tickler)");
        }

        String[] demos = request.getParameterValues("demo");
        String message = request.getParameter("message");
        String status = request.getParameter("status");
        String service_date = request.getParameter("date");
        String creator = loggedInInfo.getLoggedInProviderNo();
        if (creator == null || creator.isBlank()) {
            creator = (String) request.getSession().getAttribute("user");
        }
        String priority = request.getParameter("priority");
        String task_assigned_to = request.getParameter("assignedTo");

        if (status == null) {
            status = TicklerData.ACTIVE;
        }
        if (priority == null) {
            priority = TicklerData.NORMAL;
        }
        if (task_assigned_to == null) {
            task_assigned_to = creator;
        }

        Date parsedServiceDate;
        if (service_date == null || service_date.trim().isEmpty() || "now()".equals(service_date.trim())) {
            parsedServiceDate = new Date();
        } else {
            try {
                parsedServiceDate = TicklerFormDate.parse(service_date.trim());
            } catch (IllegalArgumentException invalidDate) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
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
            List<Integer> parsedDemos = new ArrayList<>(demos.length);
            for (String demo : demos) {
                if (demo == null || demo.trim().isEmpty()) {
                    response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                    return NONE;
                }
                final int demoId;
                try {
                    demoId = Integer.parseInt(demo.trim());
                } catch (NumberFormatException invalidDemo) {
                    response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                    return NONE;
                }
                if (demoId <= 0) {
                    response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                    return NONE;
                }
                parsedDemos.add(demoId);
            }

            // Validate every target patient's lockouts and _tickler write rights before persisting any row.
            for (Integer demoId : parsedDemos) {
                PatientReadAccess.requirePatient(securityInfoManager, loggedInInfo, demoId,
                        "_tickler", SecurityInfoManager.WRITE);
            }

            Date now = new Date();
            for (Integer demoId : parsedDemos) {
                Tickler tickler = new Tickler();
                tickler.setDemographicNo(demoId);
                tickler.setMessage(message);
                tickler.setStatus(tStatus);
                tickler.setServiceDate(parsedServiceDate);
                tickler.setCreateDate(now);
                tickler.setUpdateDate(now);
                tickler.setCreator(creator);
                tickler.setPriority(tPriority);
                tickler.setTaskAssignedTo(task_assigned_to);
                ticklerManager.addTickler(loggedInInfo, tickler);
            }
        }
        return "close";
    }
}
