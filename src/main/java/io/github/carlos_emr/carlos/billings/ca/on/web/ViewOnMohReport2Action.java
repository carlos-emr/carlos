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
import java.io.IOException;

import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnMohReportViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnEdtFolder;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

/**
 * Struts 7 action for {@code billing/CA/ON/billingLreport}.
 *
 * <p>Enforces {@code _admin.billing} write privilege, validates the MOH report filename,
 * and delegates read-only model preparation to {@link OnMohReportViewModelAssembler}.</p>
 *
 * @since 2026-12-18
 */
@Component
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class ViewOnMohReport2Action extends ActionSupport {

    public static final String MODEL_ATTRIBUTE = "lreportModel";
    public static final String READ_ERROR_ATTRIBUTE = "readError";
    public static final String INVALID_FILENAME_ERROR = "Invalid report filename.";

    private final transient SecurityInfoManager securityInfoManager;
    private final transient OnMohReportViewModelAssembler viewModelAssembler;

    @Autowired
    public ViewOnMohReport2Action(
            SecurityInfoManager securityInfoManager,
            OnMohReportViewModelAssembler viewModelAssembler) {
        this.securityInfoManager = securityInfoManager;
        this.viewModelAssembler = viewModelAssembler;
    }

    @Override
    public String execute() throws IOException {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin.billing", "w", null)) {
            throw new SecurityException("missing required sec object (_admin.billing)");
        }

        String filename = resolveFilename(request);
        if (!viewModelAssembler.isValidReportFilename(filename)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, INVALID_FILENAME_ERROR);
            return NONE;
        }

        OnEdtFolder folder = OnEdtFolder.parse(request.getParameter("folder")).orElse(OnEdtFolder.INBOX);
        OnMohReportViewModelAssembler.AssemblyResult result = viewModelAssembler.assemble(filename, folder);
        request.setAttribute(MODEL_ATTRIBUTE, result.viewModel());
        if (result.readError() != null) {
            request.setAttribute(READ_ERROR_ATTRIBUTE, result.readError());
        }
        return SUCCESS;
    }

    private static String resolveFilename(HttpServletRequest request) {
        Object attrValue = request.getAttribute("filename");
        if (attrValue != null) {
            return attrValue.toString();
        }
        String paramValue = request.getParameter("filename");
        return paramValue != null ? paramValue : "";
    }
}
