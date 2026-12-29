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

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplateCode;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Gate action for the appointment template code settings page.
 * Enforces schedule admin write privilege before forwarding to the JSP.
 * Write operations require POST; GET is permitted for initial popup display and Edit reads.
 *
 * @since 2026-04-05
 */
@PageController
public final class ScheduleTemplateCodeSettingController extends PageSupport {

    private final transient SecurityInfoManager securityInfoManager;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public ScheduleTemplateCodeSettingController() {
        this(SpringUtils.getBean(SecurityInfoManager.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     */
    public ScheduleTemplateCodeSettingController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Validates schedule admin write privilege and POST-only enforcement for mutations.
     *
     * @return String {@link #SUCCESS} when access is allowed, {@link #NONE} when a mutation arrived via non-POST
     * @throws SecurityException when the required privilege is missing
     * @throws Exception if writing the 405 response fails
     * @since 2026-04-05
     */
    @RequestMapping(path = "/schedule/TemplateCodeSetting", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/schedule/scheduletemplatecodesetting.jsp")
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin.schedule", "w", null)) {
            throw new SecurityException("missing required sec object (_admin.schedule)");
        }

        String op = request.getParameter("dboperation");
        if (op == null || op.isBlank() || "Edit".equals(op)) return SUCCESS;
        var response = CurrentRequest.getResponse();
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
            var dao = SpringUtils.getBean(ScheduleTemplateCodeDao.class);
            ScheduleTemplateCode existing = dao.getByCode(value.charAt(0));
            if (existing != null) dao.remove(existing.getId());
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
        if (!validColour(colour)) {
            // A mistyped colour is an ordinary form error: show the page again with the hint
            // rather than a bare container error page.
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            request.setAttribute("colourRefused", Boolean.TRUE);
            return SUCCESS;
        }
        var dao = SpringUtils.getBean(ScheduleTemplateCodeDao.class);
        ScheduleTemplateCode existing = dao.getByCode(value.charAt(0));
        var code = existing == null ? new ScheduleTemplateCode() : ScheduleTemplateCode.copyOf(existing);
        code.setCode(value.charAt(0));
        code.setDescription(request.getParameter("description"));
        code.setDuration(request.getParameter("duration"));
        code.setColor(normalizedColour(colour));
        code.setConfirm(request.getParameter("confirm"));
        code.setBookinglimit(limit);
        if (existing == null) dao.persist(code);
        else dao.merge(code);
        return SUCCESS;
    }

    private static final java.util.regex.Pattern HEX_COLOUR =
            java.util.regex.Pattern.compile("#?[a-fA-F0-9]{3}(?:[a-fA-F0-9]{3})?");
    /** CSS colour names are letters only; {@code scheduletemplatecode.color} is varchar(10). */
    private static final java.util.regex.Pattern NAMED_COLOUR = java.util.regex.Pattern.compile("[a-zA-Z]{3,10}");

    /**
     * Empty selects the default background. A colour is CSS hex ({@code #1b2c3d}), the bare hex
     * the Ontario seed stores ({@code EED2EE}), or a colour name ({@code green}, {@code ivory}),
     * which the form's own hint offers. Every accepted value is letters and digits after at most
     * one leading {@code #}, so it cannot leave the {@code background-color} declaration or the
     * {@code bgcolor} attribute the schedule pages write it into.
     *
     * @param value the posted or stored colour
     * @return whether the value may be stored and rendered
     */
    public static boolean validColour(String value) {
        return value != null && (value.isEmpty() || HEX_COLOUR.matcher(value).matches()
                || NAMED_COLOUR.matcher(value).matches());
    }

    /**
     * Gives bare hex its {@code #}. The schedule's {@code bgcolor} attribute reads either form,
     * but the editor's CSS preview reads only the prefixed one. A name that happens to be spelt
     * with hex letters ({@code fed}) is hex to a browser as well.
     *
     * @param value a colour {@link #validColour} accepts
     * @return the value to store and preview
     */
    public static String normalizedColour(String value) {
        return value != null && !value.startsWith("#") && HEX_COLOUR.matcher(value).matches() ? "#" + value : value;
    }
}
