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
package io.github.carlos_emr.carlos.schedule.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplateCode;

/**
 * Gate action for the appointment template code settings page.
 * Enforces schedule admin write privilege before forwarding to the JSP.
 * Write operations require POST; GET is permitted for initial popup display and Edit reads.
 *
 * @since 2026-04-05
 */
@PageController
public final class ScheduleTemplateCodeSettingController extends PageSupport {

    private final ScheduleTemplateCodeDao scheduleTemplateCodeDao;

    public ScheduleTemplateCodeSettingController(ScheduleTemplateCodeDao scheduleTemplateCodeDao) {
        this.scheduleTemplateCodeDao = scheduleTemplateCodeDao;
    }

    /**
     * Validates schedule admin write privilege and POST-only enforcement for mutations.
     *
     * @return String {@link #SUCCESS} when access is allowed, {@link #NONE} when a mutation arrived via non-POST
     * @throws Exception if writing the 405 response fails
     * @since 2026-04-05
     */
    @GetOrPostMapping("/schedule/TemplateCodeSetting")
    @RequiresPrivilege(value = "_admin.schedule", level = SecurityInfoManager.WRITE)
    @Outcome(view = "/WEB-INF/jsp/schedule/scheduletemplatecodesetting.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        String op = request.getParameter("dboperation");
        if (op == null || op.isBlank() || "Edit".equals(op)) return SUCCESS;
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        String value = request.getParameter("code");
        if (!("Save".equals(op) || "Delete".equals(op)) || value == null || value.length() != 1
                || Character.isISOControl(value.charAt(0))) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        if ("Delete".equals(op)) {
            ScheduleTemplateCode existing = scheduleTemplateCodeDao.getByCode(value.charAt(0));
            if (existing != null) scheduleTemplateCodeDao.remove(existing.getId());
            return SUCCESS;
        }
        String colour = request.getParameter("color");
        int limit;
        try {
            limit = Integer.parseInt(request.getParameter("bookinglimit"));
        } catch (NumberFormatException invalid) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        if (limit < 0) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        if (!ScheduleTemplateCodeColour.validColour(colour)) {
            // A mistyped colour is an ordinary form error: show the page again with the hint
            // rather than a bare container error page.
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            request.setAttribute("colourRefused", Boolean.TRUE);
            return SUCCESS;
        }
        ScheduleTemplateCode existing = scheduleTemplateCodeDao.getByCode(value.charAt(0));
        var code = existing == null ? new ScheduleTemplateCode() : ScheduleTemplateCode.copyOf(existing);
        code.setCode(value.charAt(0));
        code.setDescription(request.getParameter("description"));
        code.setDuration(request.getParameter("duration"));
        code.setColor(ScheduleTemplateCodeColour.normalizedColour(colour));
        code.setConfirm(request.getParameter("confirm"));
        code.setBookinglimit(limit);
        if (existing == null) scheduleTemplateCodeDao.persist(code);
        else scheduleTemplateCodeDao.merge(code);
        return SUCCESS;
    }
}
