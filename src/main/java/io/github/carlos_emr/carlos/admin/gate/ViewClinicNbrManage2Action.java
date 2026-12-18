/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.admin.gate;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.util.List;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.ClinicNbrDao;
import io.github.carlos_emr.carlos.commn.model.ClinicNbr;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

/**
 * View gate for {@code /WEB-INF/jsp/admin/clinicNbrManage.jsp}. Enforces {@code _admin}
 * {@code r} privilege before loading active clinic NBR entries into {@code clinicNbrModel}.
 *
 * @since 2026-04-13
 */
public final class ViewClinicNbrManage2Action extends ActionSupport {

    public static final String MODEL_ATTRIBUTE = "clinicNbrModel";
    public static final String ROLE_NAME_ATTRIBUTE = "__roleName";

    private final transient SecurityInfoManager securityInfoManager;
    private final transient ClinicNbrDao clinicNbrDao;

    public ViewClinicNbrManage2Action() {
        this.securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
        this.clinicNbrDao = SpringUtils.getBean(ClinicNbrDao.class);
    }

    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "r", null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }

        List<ClinicNbr> activeCodes = clinicNbrDao.findAll();
        java.util.Date startTimeDate = CarlosProperties.getInstance().getStartTime();
        String startTime = startTimeDate != null ? startTimeDate.toString() : "";
        String roleName = buildRoleName(request.getSession(false));

        ClinicNbrManageViewModel model = new ClinicNbrManageViewModel(activeCodes, startTime, roleName);
        request.setAttribute(MODEL_ATTRIBUTE, model);
        request.setAttribute(ROLE_NAME_ATTRIBUTE, roleName);

        return SUCCESS;
    }

    private static String buildRoleName(HttpSession session) {
        if (session == null) {
            return ",";
        }
        Object userRole = session.getAttribute("userrole");
        Object user = session.getAttribute("user");
        return (userRole != null ? userRole.toString() : "") + "," + (user != null ? user.toString() : "");
    }
}
