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

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.springframework.web.bind.annotation.PostMapping;

@PageController
public class ProviderRxInteractionWarningLevelController extends PageSupport {
    private final UserPropertyDAO propertyDao;

    public ProviderRxInteractionWarningLevelController(UserPropertyDAO propertyDao) {
        this.propertyDao = propertyDao;
    }

    @PostMapping("/provider/rxInteractionWarningLevel")
    @RequiresPrivilege(value = "_pref", level = SecurityInfoManager.WRITE)
    public String execute(HttpServletRequest request, HttpServletResponse response) throws IOException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        String value = request.getParameter("value");
        if (value == null || !value.matches("[0-4]")) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        UserProperty prop = propertyDao.getProp(providerNo, "rxInteractionWarningLevel");
        if (prop == null) {
            prop = new UserProperty();
            prop.setName("rxInteractionWarningLevel");
            prop.setProviderNo(providerNo);
        }
        prop.setValue(value);
        propertyDao.saveProp(prop);

        response.setContentType("text/plain;charset=UTF-8");
        response.getWriter().println("ok");
        return NONE;
    }
}
