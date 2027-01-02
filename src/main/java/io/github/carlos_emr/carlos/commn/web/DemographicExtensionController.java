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
 * Modifications by CARLOS Contributors, 2026: rewritten from DemographicExtService2Action.java.
 */

package io.github.carlos_emr.carlos.commn.web;

import java.io.IOException;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.service.DemographicExtensionService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.LabelValueBean;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Stores one additional value of a master record for the script of the chart.
 *
 * @since 2026-12-31
 */
@Controller
public class DemographicExtensionController {

    private final DemographicExtensionService extensions;
    private final SecurityInfoManager rights;

    public DemographicExtensionController(DemographicExtensionService extensions, SecurityInfoManager rights) {
        this.extensions = extensions;
        this.rights = rights;
    }

    @PostMapping("/DemographicExtService")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    public void save(@RequestParam int demographicNo, @RequestParam(required = false) String key,
                     @RequestParam(required = false) String value, LoggedInInfo user, HttpServletResponse response)
            throws IOException {
        PatientRecordAccess.require(rights, user, String.valueOf(demographicNo), "_demographic", "w");
        String id = extensions.save(demographicNo, key, value, user.getLoggedInProviderNo()).map(String::valueOf).orElse("");
        JsonResponseWriter.write(response, new LabelValueBean("id", id));
    }
}
