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


package io.github.carlos_emr.carlos.form.pageUtil;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;



import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class FrmSetupSelectController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();


    private final SecurityInfoManager securityInfoManager;
    private final EncounterFormDao encounterFormDao;

    public FrmSetupSelectController(SecurityInfoManager securityInfoManager, EncounterFormDao encounterFormDao) {
        this.securityInfoManager = securityInfoManager;
        this.encounterFormDao = encounterFormDao;
    }

    @RequestMapping(path = "/form/setupSelect", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "continue", view = "/WEB-INF/jsp/form/formselect.jsp")
    public String execute()
            throws ServletException, IOException {
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_form", "r", null)) {
            throw new SecurityException("missing required sec object (_form)");
        }

        List<EncounterForm> forms = encounterFormDao.findAll();

        // Every shown form, by place and then name: keyed by place, forms sharing one replaced each other (issue #4945).
        List<EncounterForm> formShownVector = ShownEncounterForms.inDisplayOrder(forms);
        ArrayList<EncounterForm> formHiddenVector = new ArrayList<EncounterForm>();

        for (EncounterForm encounterForm : forms) {
            if (EctFormData.isRemovedCaisiForm(encounterForm.getFormName())) {
                continue;
            }

            if (encounterForm.isHidden()) formHiddenVector.add(encounterForm);
        }

        request.setAttribute("formShownVector", formShownVector);
        request.setAttribute("formHiddenVector", formHiddenVector);

        return "continue";
    }
}
