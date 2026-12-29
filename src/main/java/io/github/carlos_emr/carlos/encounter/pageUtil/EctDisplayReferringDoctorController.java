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
 */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.encounter.display.EchartPatientDoctorResolver;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

/**
 * The eChart's Referring Doctor panel at the top of the left navigation column (OSCAR 19's "rDoc" widget),
 * shown to providers whose eChart preferences turn it on. See {@link EctDisplayPatientDoctorController}.
 *
 * @since 2026-10-16
 */
@PageController
public class EctDisplayReferringDoctorController extends EctDisplayPatientDoctorController {

    static final String CMD = "rDoc";

    EctDisplayReferringDoctorController(DemographicManager demographicManager, EchartPatientDoctorResolver doctorResolver,
            SecurityInfoManager securityInfoManager, OscarAppointmentDao oscarAppointmentDao) {
        super(demographicManager, doctorResolver, securityInfoManager, oscarAppointmentDao);
    }

    @Override
    protected String headingKey() {
        return "demographic.procontact.role.referringDoctor";
    }

    @Override
    protected String doctorName(EchartPatientDoctorResolver resolver, LoggedInInfo loggedInInfo, Demographic demographic) {
        return resolver.referringDoctorName(loggedInInfo, demographic);
    }

    @Override
    public String getCmd() {
        return CMD;
    }

    @GetOrPostMapping("/encounter/displayReferringDoctor")
    @RequiresSignIn("checks _eChart for the patient; a box that needs a right the user lacks stays empty")
    @Outcome(view = "/WEB-INF/jsp/encounter/LeftNavBarDisplay.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/encounter/LeftNavBarError.jsp", onFailure = true)
    public String displayReferringDoctor(HttpServletRequest request, HttpServletResponse response, PageMessages messages)
            throws IOException, ServletException {
        return execute(request, response, messages);
    }
}
