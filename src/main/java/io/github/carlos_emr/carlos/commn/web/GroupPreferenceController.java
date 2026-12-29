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

package io.github.carlos_emr.carlos.commn.web;

import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.model.MyGroup;

/**
 * @author mweston4
 */
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class GroupPreferenceController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();
    private final MyGroupDao myGroupDao;
    private final UserAdminTargetValidator targetValidator;

    public GroupPreferenceController(SecurityInfoManager securityInfoManager, MyGroupDao myGroupDao,
            UserAdminTargetValidator targetValidator) {
        this.securityInfoManager = securityInfoManager;
        this.myGroupDao = myGroupDao;
        this.targetValidator = targetValidator;
    }


    @RequestMapping(path = "/admin/GroupPreference", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "saved", view = "/WEB-INF/jsp/admin/groupPreferences.jsp")
    @Outcome(name = "changedForm", view = "/WEB-INF/jsp/admin/groupPreferences.jsp")
    public String execute() {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }

        if ("save".equals(request.getParameter("method"))) {
            if (!"POST".equals(request.getMethod())) {
                response.setHeader("Allow", "POST");
                response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
                return NONE;
            }
            return save();
        }
        return setDefaultBillingForm();
    }

    public String save() {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        String billingForm = request.getParameter("chosenForm");

        if (billingForm != null && !billingForm.isEmpty()) {

            String selectedGroups[] = request.getParameterValues("data");

            if (selectedGroups != null) {
                boolean siteScoped = targetValidator.isSiteScoped(loggedInInfo);
                List<MyGroup> rowsToUpdate = new ArrayList<>();
                List<Boolean> clearFormFlags = new ArrayList<>();
                for (int i = 0; i < selectedGroups.length; i++) {
                    List<MyGroup> myGroups = myGroupDao.getGroupByGroupNo(selectedGroups[i]);
                    if (myGroups == null) {
                        continue;
                    }
                    boolean clearForm = selectedGroups[i].isEmpty();
                    for (MyGroup myGroup : myGroups) {
                        if (siteScoped && (myGroup.getId() == null
                                || !targetValidator.sharesActiveSiteWith(loggedInInfo, myGroup.getId().getProviderNo()))) {
                            throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
                        }
                        rowsToUpdate.add(myGroup);
                        clearFormFlags.add(clearForm);
                    }
                }
                for (int i = 0; i < rowsToUpdate.size(); i++) {
                    MyGroup myGroup = rowsToUpdate.get(i);
                    if (clearFormFlags.get(i)) {
                        myGroup.setDefaultBillingForm(null);
                    } else {
                        myGroup.setDefaultBillingForm(billingForm);
                    }
                    myGroupDao.merge(myGroup);
                }
            }
        }
        request.setAttribute("saved", true);
        return "saved";
    }

    public String setDefaultBillingForm() {

        return "changedForm";
    }

}
