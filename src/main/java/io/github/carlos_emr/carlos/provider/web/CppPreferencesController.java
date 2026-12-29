/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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


package io.github.carlos_emr.carlos.provider.web;

import java.util.HashMap;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.access.SignedInUser;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.log.LogAction;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

@PageController
public class CppPreferencesController extends PageSupport {
    @GetOrPostMapping("/provider/CppPreferences")
    @RequiresPrivilege(value = "_pref", level = SecurityInfoManager.WRITE)
    @Outcome(name = "form", view = "/WEB-INF/jsp/provider/cpp_preferences.jsp")
    @Outcome(name = "exit", view = "/WEB-INF/jsp/encounter/close.jsp")
    public String execute(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = SignedInUser.require(request);
        if ("save".equals(request.getParameter("method"))) {
            return save(request, loggedInInfo);
        }
        return view(request, loggedInInfo);
    }

    public String view(HttpServletRequest request, LoggedInInfo loggedInInfo) {
        CppPreferencesUIBean bean = new CppPreferencesUIBean(loggedInInfo.getLoggedInProviderNo());
        bean.loadValues();
        request.setAttribute("bean", bean);
        return "form";
    }

    public String save(HttpServletRequest request, LoggedInInfo loggedInInfo) {
        @SuppressWarnings("unchecked")
        HashMap<String, String[]> parameters = new HashMap<String, String[]>(request.getParameterMap());
        CppPreferencesUIBean bean = new CppPreferencesUIBean(loggedInInfo.getLoggedInProviderNo());
        bean.deserializeParams(parameters);
        bean.saveValues();
        bean.loadValues();

        OscarLog oscarLog = new OscarLog();
        oscarLog.setAction("SAVE_CUSTOM_CPP");
        oscarLog.setContent("");
        oscarLog.setContentId(null);
        oscarLog.setData(bean.toString());
        oscarLog.setDemographicId(null);
        oscarLog.setIp(request.getRemoteAddr());
        oscarLog.setProviderNo(loggedInInfo.getLoggedInProviderNo());
        LogAction.addLogSynchronous(oscarLog);

        request.setAttribute("bean", bean);
        return "exit";
    }
}
