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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.billings.ca.on.service.OnMohReportLoadResult;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnMohReportViewModelAssembler;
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
 * Struts 7 action for Ontario MOH "L"-report viewing ({@code billing/CA/ON/billingLreport}).
 *
 * <p>Enforces {@code _admin.billing} write privilege before validating folder/filename inputs
 * and assembling the immutable {@code lreportModel} request attribute.</p>
 *
 * @since 2026-12-18
 */
@Component(ViewOnMohReport2Action.SPRING_BEAN_NAME)
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class ViewOnMohReport2Action extends ActionSupport {

    public static final String SPRING_BEAN_NAME = "viewOnMohReport2Action";
    public static final String MODEL_ATTRIBUTE = "lreportModel";
    public static final String READ_ERROR_ATTRIBUTE = "readError";

    private final transient SecurityInfoManager securityInfoManager;
    private final transient OnMohReportViewModelAssembler assembler;

    public ViewOnMohReport2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(OnMohReportViewModelAssembler.class));
    }

    @Autowired
    public ViewOnMohReport2Action(
            SecurityInfoManager securityInfoManager,
            OnMohReportViewModelAssembler assembler) {
        this.securityInfoManager = securityInfoManager;
        this.assembler = assembler;
    }

    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin.billing", "w", null)) {
            throw new SecurityException("missing required sec object (_admin.billing)");
        }

        Object attrFilename = request.getAttribute("filename");
        String filename = attrFilename != null ? attrFilename.toString() : request.getParameter("filename");
        String folder = request.getParameter("folder");

        OnMohReportLoadResult result = assembler.assemble(filename, folder);
        if (!result.valid()) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid MOH report request");
            return NONE;
        }

        request.setAttribute(MODEL_ATTRIBUTE, result.viewModel());
        if (result.readError() != null) {
            request.setAttribute(READ_ERROR_ATTRIBUTE, result.readError());
        }
        return SUCCESS;
    }
}
