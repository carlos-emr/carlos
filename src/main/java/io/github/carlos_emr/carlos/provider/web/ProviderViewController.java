/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * Originally written for Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada.
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.provider.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.provider.service.ProviderViewPersister;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Keeps how a provider has set the filters of a page, such as the list of ticklers.
 *
 * @since 2006-04-12
 */
@Controller
public class ProviderViewController {

    private final ProviderViewPersister views;

    public ProviderViewController(ProviderViewPersister views) {
        this.views = views;
    }

    /** The settings are kept for the role of the session. The page only looks whether the answer is a success. */
    @PostMapping("/saveWorkView")
    @RequiresPrivilege(value = "_pref", level = SecurityInfoManager.WRITE)
    public void save(@ModelAttribute WorkViewForm form, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) {
        String role = (String) request.getSession().getAttribute("userrole");
        if (!form.isKnown() || StringUtils.isBlank(role)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        views.save(form.view(), role, user.getLoggedInProviderNo(), form.settings());
        response.setStatus(HttpServletResponse.SC_OK);
    }
}
