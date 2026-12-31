/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.io.IOException;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.demographic.DemographicExtensionScript;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The script that a clinic adds to the page of a patient and to the registration, from the clinic's settings.
 *
 * @since 2026-04-13
 */
@Controller
public class DemographicExtensionScriptController {

    private final SecurityInfoManager rights;

    public DemographicExtensionScriptController(SecurityInfoManager rights) {
        this.rights = rights;
    }

    /** The registration needs the right to write and the page of a patient the right to read: one of them is enough. */
    @GetMapping("/demographic/DemographicExtensionScript")
    @RequiresSignIn("The handler checks _demographic: reading or writing is enough")
    public void send(LoggedInInfo user, HttpServletResponse response) throws IOException {
        if (!rights.hasPrivilege(user, "_demographic", SecurityInfoManager.READ, null)
                && !rights.hasPrivilege(user, "_demographic", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        byte[] script = DemographicExtensionScript.from(CarlosProperties.getInstance()).bytes();
        response.setContentType("application/javascript; charset=UTF-8");
        response.setHeader("Cache-Control", "private, no-store");
        response.getOutputStream().write(script);
    }
}
