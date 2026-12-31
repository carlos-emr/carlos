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
 * Modifications by CARLOS Contributors, 2026: rewritten from ViewOmdDiseaseList2Action.java.
 */

package io.github.carlos_emr.carlos.common;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** The guidelines of OntarioMD: the list of diseases, and the page that opens one of them on the site of OntarioMD. */
@Controller
public class OntarioMdController {

    private final SecurityInfoManager security;

    public OntarioMdController(SecurityInfoManager security) {
        this.security = security;
    }

    @GetMapping("/common/omdDiseaseList")
    @RequiresPrivilege("_eChart")
    public String diseases() {
        return "common/omdDiseaseList";
    }

    /** The page signs in with the account of the clinic, so it asks for the administrator's right as well. */
    @GetMapping("/common/OntarioMDRedirect")
    @RequiresPrivilege("_admin")
    public String openGuideline(LoggedInInfo user) {
        if (!security.hasPrivilege(user, "_eChart", "r", null)) {
            throw new SecurityException("missing required sec object (_eChart)");
        }
        return "common/OntarioMDRedirect";
    }
}
