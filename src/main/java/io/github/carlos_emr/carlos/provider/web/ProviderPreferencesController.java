/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.provider.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.provider.service.AppointmentQuickLinkService;
import io.github.carlos_emr.carlos.utility.AppointmentQuickLinks;
import io.github.carlos_emr.carlos.utility.AppointmentQuickLinks.Validation;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RefusalNotice;

/**
 * The preferences page of the provider who is signed in.
 *
 * @since 2026-12-31
 */
@Controller
@RequiresPrivilege(value = "_pref", level = SecurityInfoManager.WRITE)
public class ProviderPreferencesController {

    private static final String PREFERENCES = "redirect:/provider/ViewProviderPreference";

    private final AppointmentQuickLinkService quickLinks;

    public ProviderPreferencesController(AppointmentQuickLinkService quickLinks) {
        this.quickLinks = quickLinks;
    }

    @PostMapping("/provider/ProviderPreferenceQuickLinkAdd")
    public String addQuickLink(@RequestParam String name, @RequestParam String url, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        Validation address = AppointmentQuickLinks.validate(url);
        if (address == Validation.INVALID) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        if (address == Validation.HTTPS_REQUIRED) {
            RefusalNotice.send(request, response, HttpServletResponse.SC_BAD_REQUEST,
                    "provider.providerpreference.js.quickLinkHttpsRequired",
                    "External quick links with a health number or version code require HTTPS");
            return null;
        }
        if (!AppointmentQuickLinks.fits(name, url)) {
            RefusalNotice.send(request, response, HttpServletResponse.SC_BAD_REQUEST,
                    "provider.providerpreference.js.quickLinkTooLong", "Quick link name or address too long");
            return null;
        }
        quickLinks.add(user.getLoggedInProviderNo(), name, url);
        return PREFERENCES;
    }

    @PostMapping("/provider/ProviderPreferenceQuickLinkRemove")
    public String removeQuickLink(@RequestParam String name, LoggedInInfo user) {
        quickLinks.remove(user.getLoggedInProviderNo(), name);
        return PREFERENCES;
    }
}
