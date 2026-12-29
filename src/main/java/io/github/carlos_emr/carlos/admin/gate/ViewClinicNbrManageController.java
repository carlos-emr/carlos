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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.gate;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.admin.gate.ClinicNbrManageViewModel.ClinicNbrOptionDto;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.ClinicNbrDao;
import io.github.carlos_emr.carlos.commn.model.ClinicNbr;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts 7 Pattern-2 view gate for {@code /WEB-INF/jsp/admin/clinicNbrManage.jsp}.
 *
 * <p>Verifies {@code _admin} read privilege before reading {@link ClinicNbrDao} and projects active
 * clinic NBR entities into an immutable {@link ClinicNbrManageViewModel}.</p>
 *
 * @since 2026-12-19
 */
@PageController
public class ViewClinicNbrManageController extends PageSupport {

    /** Request attribute name holding the immutable view model. */
    public static final String VIEW_MODEL_ATTR = "clinicNbrManageViewModel";

    /** Request attribute name holding the session-derived role identifier for JSP checks. */
    public static final String ROLE_NAME_ATTR = "roleName";

    /** Request attribute name holding the resolved ISO language code for {@code <html lang>}. */
    public static final String PAGE_LANG_ATTR = "pageLang";

    private final transient SecurityInfoManager securityInfoManager;
    private final transient ClinicNbrDao clinicNbrDao;

    /**
     * Fallback no-arg constructor for Struts instantiation paths without Spring constructor wiring.
     */
    public ViewClinicNbrManageController() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(ClinicNbrDao.class));
    }

    /**
     * Constructor-injected entry point for Spring prototype creation and unit testing.
     *
     * @param securityInfoManager SecurityInfoManager privilege verification collaborator
     * @param clinicNbrDao ClinicNbrDao clinic NBR repository
     */
    @Autowired
    public ViewClinicNbrManageController(
            SecurityInfoManager securityInfoManager,
            ClinicNbrDao clinicNbrDao) {
        this.securityInfoManager = securityInfoManager;
        this.clinicNbrDao = clinicNbrDao;
    }

    /**
     * Authorizes the viewer, assembles the immutable {@link ClinicNbrManageViewModel}, and forwards
     * to the clinic NBR administration view.
     *
     * @return String {@link #SUCCESS} when authorized
     * @throws SecurityException if the viewer lacks {@code _admin} read privilege
     */
    @RequestMapping(path = "/admin/ViewClinicNbrManage", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/admin/clinicNbrManage.jsp")
    public String execute() {
        HttpServletRequest request = CurrentRequest.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "r", null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }

        List<ClinicNbr> records = clinicNbrDao.findAll();
        List<ClinicNbrOptionDto> options = new ArrayList<>();
        if (records != null) {
            for (ClinicNbr record : records) {
                if (record != null && record.getId() != null) {
                    options.add(new ClinicNbrOptionDto(
                            record.getId(),
                            record.getNbrValue(),
                            record.getNbrString()));
                }
            }
        }

        java.util.Date startTimeDate = CarlosProperties.getInstance().getStartTime();
        String startTime = startTimeDate != null ? startTimeDate.toString() : "";
        ClinicNbrManageViewModel viewModel = new ClinicNbrManageViewModel(startTime, options);
        request.setAttribute(VIEW_MODEL_ATTR, viewModel);

        HttpSession session = request.getSession(false);
        Object userRole = session != null ? session.getAttribute("userrole") : null;
        Object user = session != null ? session.getAttribute("user") : null;
        String roleName = (userRole != null ? userRole.toString() : "")
                + ","
                + (user != null ? user.toString() : "");
        request.setAttribute(ROLE_NAME_ATTR, roleName);

        Locale locale = LocaleUtils.resolveBundleLocale(request);
        request.setAttribute(PAGE_LANG_ATTR, locale.getLanguage());

        return SUCCESS;
    }
}
