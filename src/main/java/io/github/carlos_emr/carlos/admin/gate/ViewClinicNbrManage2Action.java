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

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.ClinicNbrDao;
import io.github.carlos_emr.carlos.commn.model.ClinicNbr;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

/**
 * Pattern-2 Spring prototype view gate for {@code WEB-INF/jsp/admin/clinicNbrManage.jsp}.
 *
 * <p>Enforces {@code _admin} read privilege before reading active clinic NBR codes
 * and publishes an immutable {@link ClinicNbrManageViewModel} request attribute.</p>
 *
 * @since 2026-12-18
 */
@Component(ViewClinicNbrManage2Action.SPRING_BEAN_NAME)
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class ViewClinicNbrManage2Action extends ActionSupport {

    public static final String SPRING_BEAN_NAME = "viewClinicNbrManage2Action";
    public static final String VIEW_MODEL_ATTR = "clinicNbrModel";

    private final transient SecurityInfoManager securityInfoManager;
    private final transient ClinicNbrDao clinicNbrDao;

    public ViewClinicNbrManage2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(ClinicNbrDao.class));
    }

    @Autowired
    public ViewClinicNbrManage2Action(SecurityInfoManager securityInfoManager, ClinicNbrDao clinicNbrDao) {
        this.securityInfoManager = securityInfoManager;
        this.clinicNbrDao = clinicNbrDao;
    }

    @Override
    public String execute() {
        HttpServletRequest request = ServletActionContext.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "r", null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }

        List<ClinicNbr> records = clinicNbrDao.findAll();
        List<ClinicNbrOptionDto> options = records == null
                ? List.of()
                : records.stream()
                        .map(entry -> new ClinicNbrOptionDto(
                                entry.getId(), entry.getNbrValue(), entry.getNbrString()))
                        .toList();

        java.util.Date startDate = CarlosProperties.getInstance().getStartTime();
        String startTime = startDate == null ? "" : startDate.toString();
        request.setAttribute(VIEW_MODEL_ATTR, new ClinicNbrManageViewModel(startTime, options));
        return SUCCESS;
    }
}
