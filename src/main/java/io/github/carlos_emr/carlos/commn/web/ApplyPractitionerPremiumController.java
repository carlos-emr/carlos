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

import java.util.HashMap;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.service.PractitionerPremiumService;
import io.github.carlos_emr.carlos.commn.service.PractitionerPremiumService.Choice;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/** Stores which premiums of a remittance advice belong to which provider, and shows the remittance again. */
@Controller
public class ApplyPractitionerPremiumController {

    private static final String PROVIDER = "providerNo";
    private static final String CHOSEN = "choosePremium";

    private final PractitionerPremiumService premiums;

    public ApplyPractitionerPremiumController(PractitionerPremiumService premiums) {
        this.premiums = premiums;
    }

    /** Reads two fields for each premium from the request itself, because their names end with the number of the premium. */
    @PostMapping("/billing/CA/ON/ApplyPractitionerPremium")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String apply(@RequestParam("rano") int remittance, HttpServletRequest request) {
        Map<String, Choice> choices = new HashMap<>();
        request.getParameterMap().forEach((name, values) -> {
            if (name.startsWith(PROVIDER) && StringUtils.isNotEmpty(values[0])) {
                String premium = name.substring(PROVIDER.length());
                choices.put(premium, new Choice(values[0], "Y".equals(request.getParameter(CHOSEN + premium))));
            }
        });
        return premiums.apply(remittance, choices) ? "forward:/billing/CA/ON/ViewGenRADesc" : "error/failure";
    }
}
