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


package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.util.Collection;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;


import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctTypeDisplayNameBeanHandler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctValidationsBeanHandler;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

@PageController
public final class EctSetupAddMeasuringInstructionController extends PageSupport {
    @GetOrPostMapping("/encounter/oscarMeasurements/SetupAddMeasuringInstruction")
    @RequiresPrivilege(value = "_admin.measurements", level = SecurityInfoManager.WRITE)
    @Outcome(name = "continue", view = "/WEB-INF/jsp/encounter/oscarMeasurements/AddMeasuringInstruction.jsp")
    public String execute(HttpServletRequest request)
            throws Exception {
        EctTypeDisplayNameBeanHandler typeHd = new EctTypeDisplayNameBeanHandler();
        Collection typeDisplayName = typeHd.getTypeDisplayNameVector();

        EctValidationsBeanHandler validationHd = new EctValidationsBeanHandler();
        Collection validations = validationHd.getValidationsVector();

        HttpSession session = request.getSession();
        session.setAttribute("typeDisplayNames", typeDisplayName); // nosemgrep: tainted-session-from-http-request -- DAO result list from EctTypeDisplayNameBeanHandler
        session.setAttribute("validations", validations); // nosemgrep: tainted-session-from-http-request -- DAO result list from EctValidationsBeanHandler
        return "continue";
    }
}
