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

import java.io.IOException;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupStyleDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementGroupStyle;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.MiscUtils;



import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

@PageController
public class EctEditMeasurementStyleController extends PageSupport {
    private final MeasurementGroupStyleDao dao;

    public EctEditMeasurementStyleController(MeasurementGroupStyleDao dao) {
        this.dao = dao;
    }

    @PostMapping("/encounter/oscarMeasurements/EditMeasurementStyle")
    @RequiresPrivilege(value = {"_admin", "_admin.measurements"}, level = SecurityInfoManager.WRITE)
    @Outcome(name = "continue", forward = "/encounter/oscarMeasurements/SetupGroupList")
    public String execute(HttpServletRequest request,
            @RequestParam(required = false) String groupName, @RequestParam(required = false) String styleSheet)
            throws ServletException, IOException {
        // CWE-501: validate groupName BEFORE any use or session storage
        if (groupName != null && (groupName.length() > 100 || !groupName.matches("[^\\p{Cntrl}]+"))) {
            throw new SecurityException("Invalid measurement group name");
        }

        changeCSS(groupName, styleSheet);

        MiscUtils.getLogger().debug("The selected style sheet is: {}", styleSheet);
        HttpSession session = request.getSession();
        // nosemgrep: tainted-session-from-http-request -- groupName validated via regex [^\\p{Cntrl}]+, length-capped to 100; admin-only action guarded by _admin/_admin.measurements write privilege
        session.setAttribute("groupName", groupName);

        return "continue";
    }

    /*****************************************************************************************
     * change CSSID to the associated group
     *
     * @return
     ******************************************************************************************/
    private void changeCSS(String inputGroupName, String styleSheet) {

        for (MeasurementGroupStyle m : dao.findByGroupName(inputGroupName)) {
            m.setCssId(Integer.parseInt(styleSheet));
            dao.merge(m);
        }

    }
}
