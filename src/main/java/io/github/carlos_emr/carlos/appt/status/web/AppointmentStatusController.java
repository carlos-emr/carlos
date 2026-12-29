/**
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.appt.status.web;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageAttribute;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.commn.model.AppointmentStatus;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.support.WebApplicationContextUtils;

import io.github.carlos_emr.carlos.appt.status.service.AppointmentStatusMgr;

import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

@PageController
public class AppointmentStatusController extends PageSupport {
    private static final String EDIT = "edit";
    private static final String SCHEDULE_ADMIN_SECURITY_OBJECT = "_admin.schedule";
    private static final String READ = "r";
    private static final String WRITE = "w";
    private static final int DESCRIPTION_MAX_LENGTH = 30;
    private static final String HEX_COLOR_PATTERN = "^#[0-9A-Fa-f]{6}$";
    private static final String DEFAULT_COLOR = "#FFFFFF";

    private final transient SecurityInfoManager securityInfoManager;
    private final transient AppointmentStatusMgr appointmentStatusMgr;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public AppointmentStatusController() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(AppointmentStatusMgr.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager authorization manager
     * @param appointmentStatusMgr AppointmentStatusMgr appointment status service
     */
    public AppointmentStatusController(SecurityInfoManager securityInfoManager,
            AppointmentStatusMgr appointmentStatusMgr) {
        this.securityInfoManager = securityInfoManager;
        this.appointmentStatusMgr = appointmentStatusMgr;
    }

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    private static final Logger logger = MiscUtils.getLogger();

    @RequestMapping(path = "/appointment/apptStatusSetting", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/appointment/appointmentstatussetting.jsp")
    @Outcome(name = "edit", view = "/WEB-INF/jsp/appointment/appointmentstatusedit.jsp")
    public String execute() {
        String dispatch = request.getParameter("dispatch");
        boolean mutation = isMutation(dispatch);
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String requiredPrivilege = mutation ? WRITE : READ;
        if (!securityInfoManager.hasPrivilege(
                loggedInInfo, SCHEDULE_ADMIN_SECURITY_OBJECT, requiredPrivilege, null)) {
            throw new SecurityException("missing required sec object (_admin.schedule)");
        }

        if (mutation && !"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        if ("view".equals(dispatch)) {
            return view();
        } else if ("reset".equals(dispatch)) {
            return reset();
        } else if ("changestatus".equals(dispatch)) {
            return changestatus();
        } else if ("modify".equals(dispatch)) {
            return modify();
        } else if ("update".equals(dispatch)) {
            return update();
        }
        return view();
    }

    public String view() {
        logger.warn("view");
        populateAllStatus(request);
        return SUCCESS;
    }

    public String reset() {
        logger.warn("reset");
        AppointmentStatusMgr apptStatusMgr = getApptStatusMgr();
        apptStatusMgr.reset();
        addActionMessage(getText("admin.appt.status.mgr.message.reset"));
        populateAllStatus(request);
        return SUCCESS;
    }

    @SuppressWarnings("java:S3516") // Struts actions must return a configured result name on every branch.
    public String changestatus() {
        logger.warn("changestatus");
        AppointmentStatusMgr apptStatusMgr = getApptStatusMgr();
        AppointmentStatus appointmentStatus = getExistingStatus(apptStatusMgr);
        if (appointmentStatus == null || appointmentStatus.getEditable() != 1
                || (active == null || (active != 0 && active != 1))) {
            if (appointmentStatus != null && appointmentStatus.getEditable() != 1) {
                addActionError(getText("admin.appt.status.mgr.error.notEditable"));
            } else if (appointmentStatus != null) {
                addActionError(getText("admin.appt.status.mgr.error.invalidActive"));
            }
            populateAllStatus(request);
            return SUCCESS;
        }

        apptStatusMgr.changeStatus(id, active);
        addActionMessage(getText("admin.appt.status.mgr.message.activationUpdated"));
        populateAllStatus(request);
        return SUCCESS;
    }

    public String modify() {
        logger.warn("modify");
        AppointmentStatusMgr apptStatusMgr = getApptStatusMgr();
        AppointmentStatus appt = getExistingStatus(apptStatusMgr);
        if (appt == null) {
            populateAllStatus(request);
            return SUCCESS;
        }

        populateEditFields(appt, true);

        return EDIT;
    }

    public String update() {
        logger.warn("update");
        AppointmentStatusMgr apptStatusMgr = getApptStatusMgr();
        AppointmentStatus appointmentStatus = getExistingStatus(apptStatusMgr);
        if (appointmentStatus == null) {
            populateAllStatus(request);
            return SUCCESS;
        }

        validateUpdate();
        if (hasActionErrors()) {
            populateEditFields(appointmentStatus, false);
            return EDIT;
        }

        String colorToPersist = apptColor;
        if (!replaceLegacyColor && !isValidColor(appointmentStatus.getColor())
                && DEFAULT_COLOR.equals(apptColor)) {
            colorToPersist = appointmentStatus.getColor();
        }
        apptStatusMgr.modifyStatus(id, apptDesc.trim(), colorToPersist);
        addActionMessage(getText("admin.appt.status.mgr.message.updated"));
        populateAllStatus(request);
        return SUCCESS;
    }

    private boolean isMutation(String dispatch) {
        return "reset".equals(dispatch) || "changestatus".equals(dispatch) || "update".equals(dispatch);
    }

    private AppointmentStatus getExistingStatus(AppointmentStatusMgr apptStatusMgr) {
        if (id == null || id <= 0) {
            addActionError(getText("admin.appt.status.mgr.error.invalidId"));
            return null;
        }

        AppointmentStatus appointmentStatus = apptStatusMgr.getStatus(id);
        if (appointmentStatus == null) {
            addActionError(getText("admin.appt.status.mgr.error.notFound"));
        }
        return appointmentStatus;
    }

    private void validateUpdate() {
        if (apptDesc == null || apptDesc.trim().isEmpty()) {
            addActionError(getText("admin.appt.status.mgr.error.descriptionRequired"));
        } else if (apptDesc.trim().length() > DESCRIPTION_MAX_LENGTH) {
            addActionError(getText("admin.appt.status.mgr.error.descriptionLength"));
        }

        if (!isValidColor(apptColor)) {
            addActionError(getText("admin.appt.status.mgr.error.color"));
        }
    }

    private boolean isValidColor(String color) {
        return color != null && color.matches(HEX_COLOR_PATTERN);
    }

    private void populateEditFields(AppointmentStatus appointmentStatus, boolean includeEditableFields) {
        id = appointmentStatus.getId();
        apptStatus = appointmentStatus.getStatus();
        apptOldColor = appointmentStatus.getColor();
        if (includeEditableFields) {
            apptDesc = appointmentStatus.getDescription();
            apptColor = isValidColor(appointmentStatus.getColor())
                    ? appointmentStatus.getColor() : DEFAULT_COLOR;
        }
    }

    public WebApplicationContext getApptContext() {
        return WebApplicationContextUtils.getRequiredWebApplicationContext(CurrentRequest.getServletContext());
    }

    public AppointmentStatusMgr getApptStatusMgr() {
        return this.appointmentStatusMgr;
    }

    private void populateAllStatus(HttpServletRequest request) {
        AppointmentStatusMgr apptStatusMgr = getApptStatusMgr();
        List<AppointmentStatus> allStatus = apptStatusMgr.getAllStatus();
        request.setAttribute("allStatus", allStatus);
        int usedStatusIndex = apptStatusMgr.checkStatusUsuage(allStatus);
        if (usedStatusIndex >= 0 && usedStatusIndex < allStatus.size()) {
            request.setAttribute("useStatus", allStatus.get(usedStatusIndex).getStatus());
        }
    }

    @FormField
    private Integer id;
    @FormField
    private Integer active;
    private String apptStatus;
    @FormField
    private String apptDesc;
    private String apptOldColor;
    @FormField
    private String apptColor;
    @FormField
    private boolean replaceLegacyColor;

    @PageAttribute
    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public Integer getActive() {
        return active;
    }

    public void setActive(Integer active) {
        this.active = active;
    }

    @PageAttribute
    public String getApptStatus() {
        return apptStatus;
    }

    @PageAttribute
    public String getApptDesc() {
        return apptDesc;
    }

    public void setApptDesc(String apptDesc) {
        this.apptDesc = apptDesc;
    }

    @PageAttribute
    public String getApptOldColor() {
        return apptOldColor;
    }

    @PageAttribute
    public String getApptColor() {
        return apptColor;
    }

    public void setApptColor(String apptColor) {
        this.apptColor = apptColor;
    }

    @PageAttribute
    public boolean isLegacyColor() {
        return !isValidColor(apptOldColor);
    }

    public boolean isReplaceLegacyColor() {
        return replaceLegacyColor;
    }

    public void setReplaceLegacyColor(boolean replaceLegacyColor) {
        this.replaceLegacyColor = replaceLegacyColor;
    }
}
