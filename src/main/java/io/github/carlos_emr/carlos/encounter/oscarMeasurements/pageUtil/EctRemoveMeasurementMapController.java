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


/*
 * EctEditMeasurementMapAction.java
 *
 * Created on September 29, 2007, 2:22 PM
 *
 * To change this template, choose Tools | Template Manager
 * and open the template in the editor.
 */

package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.io.IOException;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.encounter.oscarMeasurements.data.MeasurementMapConfig;

/**
 * @author wrighd
 */

@PageController
public class EctRemoveMeasurementMapController extends PageSupport {
    Logger logger = MiscUtils.getLogger();
    private final SecurityInfoManager securityInfoManager;

    /**
     * Creates a new instance of EctEditMeasurementMapAction
     */
    public EctRemoveMeasurementMapController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/RemoveMeasurementMap",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "continue", view = "/WEB-INF/jsp/encounter/oscarMeasurements/removeMeasurementMap.jsp")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/removeMeasurementMap.jsp?outcome=success")
    @Outcome(name = "failure",
            view = "/WEB-INF/jsp/encounter/oscarMeasurements/removeMeasurementMap.jsp?outcome=failure")
    public String removeMeasurementMap(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        return execute(request, response);
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/RemapMeasurementMap",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "continue", view = "/WEB-INF/jsp/encounter/oscarMeasurements/remapMeasurementMap.jsp")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/remapMeasurementMap.jsp?outcome=success")
    @Outcome(name = "failure",
            view = "/WEB-INF/jsp/encounter/oscarMeasurements/remapMeasurementMap.jsp?outcome=failure")
    @Outcome(name = "failedcheck",
            view = "/WEB-INF/jsp/encounter/oscarMeasurements/remapMeasurementMap.jsp?outcome=failedcheck")
    public String remapMeasurementMap(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        return execute(request, response);
    }

    public String execute(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        String id = request.getParameter("id");

        // Dual-purpose route. Customize Measurements ▸ Remove/Remap Measurement Mapping and the
        // page's Search open it by GET with no mapping row named, and it renders the table; a
        // request naming a row (id) removes or remaps it, so that must be the form's POST, never
        // a link or image tag (issue #3335). HttpMethodGuardFilter leaves this name to the action
        // for that reason; RemapMeasurementMap, POST-only, is also refused there.
        if (id != null && !"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)
                && !securityInfoManager.hasPrivilege(loggedInInfo, "_admin.measurements", "w", null)) {
            throw new SecurityException("missing required sec object (_admin.measurements)");
        }

        if (id == null) {
            return "continue";
        }
        if (!id.matches("\\d{1,9}")) {
            // No mapping row was chosen (or the id is not one): nothing to remove.
            return "failure";
        }
        // The recycle-bin entry is attributed to the signed-in provider, not to whatever
        // provider number the form carries.
        return removeOrRemap(request, id, loggedInInfo.getLoggedInProviderNo());
    }

    /**
     * Removes mapping row {@code id}. When the request also names an identifier, name, lab type
     * and code (the Remap form), that mapping is written first and the old row removed after,
     * unless the code is already mapped for that type or no code was chosen.
     *
     * @return the Struts result: {@code success}, {@code failedcheck} or {@code failure}
     */
    private String removeOrRemap(HttpServletRequest request, String id, String providerNo) {
        String identifier = request.getParameter("identifier");
        String name = request.getParameter("name");
        String type = request.getParameter("type");
        String loincCode = request.getParameter("loinc_code");
        MeasurementMapConfig mmc = new MeasurementMapConfig();

        if (identifier != null && name != null && type != null && loincCode != null) {
            if (loincCode.isBlank() || "0".equals(loincCode)) {
                // "None Selected" (the Remap list's default): there is no code to remap to, and
                // going on would store code 0 and then remove the mapping being replaced.
                return "failure";
            }
            if (mmc.checkLoincMapping(loincCode, type)) {
                return "failedcheck";
            }
            mmc.mapMeasurement(identifier, loincCode, name, type);
        }
        mmc.removeMapping(id, providerNo);
        return "success";
    }

}
