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
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.model.AppointmentStatus;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import io.github.carlos_emr.carlos.appt.status.service.AppointmentStatusMgr;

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
     * Creates the controller with its collaborators.
     *
     * @param securityInfoManager SecurityInfoManager authorization manager
     * @param appointmentStatusMgr AppointmentStatusMgr appointment status service
     */
    public AppointmentStatusController(SecurityInfoManager securityInfoManager,
            AppointmentStatusMgr appointmentStatusMgr) {
        this.securityInfoManager = securityInfoManager;
        this.appointmentStatusMgr = appointmentStatusMgr;
    }

    private static final Logger logger = MiscUtils.getLogger();

    @RequestMapping(path = "/appointment/apptStatusSetting", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/appointment/appointmentstatussetting.jsp")
    @Outcome(name = "edit", view = "/WEB-INF/jsp/appointment/appointmentstatusedit.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response, @ModelAttribute AppointmentStatusForm form,
            Model model,
            PageMessages messages) {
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
            return view(request);
        } else if ("reset".equals(dispatch)) {
            return reset(request, messages);
        } else if ("changestatus".equals(dispatch)) {
            return changestatus(request, form, messages);
        } else if ("modify".equals(dispatch)) {
            return modify(request, form, model, messages);
        } else if ("update".equals(dispatch)) {
            return update(request, form, model, messages);
        }
        return view(request);
    }

    public String view(HttpServletRequest request) {
        logger.warn("view");
        populateAllStatus(request);
        return SUCCESS;
    }

    public String reset(HttpServletRequest request, PageMessages messages) {
        logger.warn("reset");
        AppointmentStatusMgr apptStatusMgr = getApptStatusMgr();
        apptStatusMgr.reset();
        messages.addNote("admin.appt.status.mgr.message.reset");
        populateAllStatus(request);
        return SUCCESS;
    }

    @SuppressWarnings("java:S3516") // Struts actions must return a configured result name on every branch.
    public String changestatus(HttpServletRequest request, AppointmentStatusForm form, PageMessages messages) {
        logger.warn("changestatus");
        AppointmentStatusMgr apptStatusMgr = getApptStatusMgr();
        AppointmentStatus appointmentStatus = getExistingStatus(form, messages, apptStatusMgr);
        if (appointmentStatus == null || appointmentStatus.getEditable() != 1
                || (form.getActive() == null || (form.getActive() != 0 && form.getActive() != 1))) {
            if (appointmentStatus != null && appointmentStatus.getEditable() != 1) {
                messages.addError("admin.appt.status.mgr.error.notEditable");
            } else if (appointmentStatus != null) {
                messages.addError("admin.appt.status.mgr.error.invalidActive");
            }
            populateAllStatus(request);
            return SUCCESS;
        }

        apptStatusMgr.changeStatus(form.getId(), form.getActive());
        messages.addNote("admin.appt.status.mgr.message.activationUpdated");
        populateAllStatus(request);
        return SUCCESS;
    }

    public String modify(HttpServletRequest request, AppointmentStatusForm form, Model model, PageMessages messages) {
        logger.warn("modify");
        AppointmentStatusMgr apptStatusMgr = getApptStatusMgr();
        AppointmentStatus appt = getExistingStatus(form, messages, apptStatusMgr);
        if (appt == null) {
            populateAllStatus(request);
            return SUCCESS;
        }

        populateEditFields(form, model, appt, true);

        return EDIT;
    }

    public String update(HttpServletRequest request, AppointmentStatusForm form, Model model, PageMessages messages) {
        logger.warn("update");
        AppointmentStatusMgr apptStatusMgr = getApptStatusMgr();
        AppointmentStatus appointmentStatus = getExistingStatus(form, messages, apptStatusMgr);
        if (appointmentStatus == null) {
            populateAllStatus(request);
            return SUCCESS;
        }

        validateUpdate(form, messages);
        if (!messages.errors().isEmpty()) {
            populateEditFields(form, model, appointmentStatus, false);
            return EDIT;
        }

        String colorToPersist = form.getApptColor();
        if (!form.isReplaceLegacyColor() && !isValidColor(appointmentStatus.getColor())
                && DEFAULT_COLOR.equals(form.getApptColor())) {
            colorToPersist = appointmentStatus.getColor();
        }
        apptStatusMgr.modifyStatus(form.getId(), form.getApptDesc().trim(), colorToPersist);
        messages.addNote("admin.appt.status.mgr.message.updated");
        populateAllStatus(request);
        return SUCCESS;
    }

    private boolean isMutation(String dispatch) {
        return "reset".equals(dispatch) || "changestatus".equals(dispatch) || "update".equals(dispatch);
    }

    private AppointmentStatus getExistingStatus(AppointmentStatusForm form,
            PageMessages messages, AppointmentStatusMgr apptStatusMgr) {
        if (form.getId() == null || form.getId() <= 0) {
            messages.addError("admin.appt.status.mgr.error.invalidId");
            return null;
        }

        AppointmentStatus appointmentStatus = apptStatusMgr.getStatus(form.getId());
        if (appointmentStatus == null) {
            messages.addError("admin.appt.status.mgr.error.notFound");
        }
        return appointmentStatus;
    }

    private void validateUpdate(AppointmentStatusForm form, PageMessages messages) {
        if (form.getApptDesc() == null || form.getApptDesc().trim().isEmpty()) {
            messages.addError("admin.appt.status.mgr.error.descriptionRequired");
        } else if (form.getApptDesc().trim().length() > DESCRIPTION_MAX_LENGTH) {
            messages.addError("admin.appt.status.mgr.error.descriptionLength");
        }

        if (!isValidColor(form.getApptColor())) {
            messages.addError("admin.appt.status.mgr.error.color");
        }
    }

    private boolean isValidColor(String color) {
        return color != null && color.matches(HEX_COLOR_PATTERN);
    }

    private void populateEditFields(AppointmentStatusForm form,
            Model model, AppointmentStatus appointmentStatus, boolean includeEditableFields) {
        form.setId(appointmentStatus.getId());
        if (includeEditableFields) {
            form.setApptDesc(appointmentStatus.getDescription());
            form.setApptColor(isValidColor(appointmentStatus.getColor())
                    ? appointmentStatus.getColor() : DEFAULT_COLOR);
        }
        model.addAttribute("id", form.getId());
        model.addAttribute("apptStatus", appointmentStatus.getStatus());
        model.addAttribute("apptDesc", form.getApptDesc());
        model.addAttribute("apptOldColor", appointmentStatus.getColor());
        model.addAttribute("apptColor", form.getApptColor());
        model.addAttribute("legacyColor", !isValidColor(appointmentStatus.getColor()));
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
}
