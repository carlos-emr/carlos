/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.launch.web;

import java.util.Locale;

import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince.Province;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.integration.launch.service.ContextualLaunchService;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.utility.OptionalBean;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.server.ResponseStatusException;

/**
 * The page that ONE ID returns a window to when the user has connected or signed in again for OTNhub.
 *
 * <p>Launches nothing itself. A clinician can have eConsult open for several patients in several windows of one
 * session, and only the window knows which of them it left with. The script of the page ({@code econsult-resume.js})
 * reads the note the window kept and sends it back to {@code /econsult} for that patient, where the access check
 * runs.</p>
 *
 * @since 2026-12-21
 */
@Controller
@OnlyInProvince(Province.ONTARIO)
public class EConsultLaunchController {

    // Needs the services of ONE ID, which can be missing or without their key; then there is no launch to go on with.
    private final ObjectProvider<ContextualLaunchService> launches;

    public EConsultLaunchController(ObjectProvider<ContextualLaunchService> launches) {
        this.launches = launches;
    }

    @GetMapping("/econsult/resume")
    @RequiresPrivilege({SmartPrivileges.EREFERRAL, SmartPrivileges.CON})
    public String resume(HttpServletResponse response, Locale locale, Model model) {
        ContextualLaunchService launch = OptionalBean.orNull(launches);
        if (launch == null || !launch.isEnabled()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Referrer-Policy", "no-referrer");
        response.setHeader("X-Frame-Options", "DENY");
        model.addAttribute("econsultResumeLocale", locale);
        model.addAttribute("econsultResumeStatus", "CONNECTED");
        return "launch/econsultResume";
    }
}
