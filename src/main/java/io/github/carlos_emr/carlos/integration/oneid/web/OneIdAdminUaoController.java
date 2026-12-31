/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.integration.oneid.web;

import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince.Province;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdUaoAuthorityDao;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdUaoAssignmentService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdUaoAssignmentService.Assignment;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdUaoAssignmentService.Author;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdUaoAssignmentService.Outcome;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The organisations under whose authority (UAO) the clinicians use the provincial services. Every change shows the
 * list again with its outcome; the rules are those of {@link OneIdUaoAssignmentService}.
 *
 * @since 2026-12-05
 */
@Controller
@OnlyInProvince(Province.ONTARIO)
public class OneIdAdminUaoController {

    private static final String ERROR = "oneIdUaoError";
    private static final String ERROR_KEY = "oneIdUaoErrorKey";
    private static final String VALUES_REQUIRED = "Provider number, UAO UPI, and friendly name are required.";

    // The services need the key of the ONE ID store, so each is created with the first request that uses it.
    private final ObjectProvider<OneIdProfileRuntimeLoader> profiles;
    private final ObjectProvider<OneIdUaoAuthorityDao> assignments;
    private final ObjectProvider<OneIdUaoAssignmentService> changes;

    public OneIdAdminUaoController(ObjectProvider<OneIdProfileRuntimeLoader> profiles,
            ObjectProvider<OneIdUaoAuthorityDao> assignments, ObjectProvider<OneIdUaoAssignmentService> changes) {
        this.profiles = profiles;
        this.assignments = assignments;
        this.changes = changes;
    }

    @GetMapping(value = "/admin/oneId/uao", params = "!operation")
    @RequiresPrivilege(OneIdPrivileges.ADMIN_CONFIG)
    public String show(Model model, HttpServletResponse response) {
        return page(model, response);
    }

    @PostMapping("/admin/oneId/uaoSave")
    @RequiresPrivilege(value = OneIdPrivileges.ADMIN_CONFIG, level = SecurityInfoManager.WRITE)
    public String save(@RequestParam(defaultValue = "") String providerNo,
            @RequestParam(defaultValue = "") String uaoUpi, @RequestParam(defaultValue = "") String friendlyName,
            @RequestParam(defaultValue = "false") boolean defaultAuthority, LoggedInInfo user, Model model,
            HttpServletRequest request, HttpServletResponse response) {
        if (StringUtils.isAnyBlank(providerNo, uaoUpi, friendlyName)) {
            model.addAttribute(ERROR, VALUES_REQUIRED);
            return page(model, response);
        }
        return page(changes.getObject().save(new Assignment(providerNo.trim(), uaoUpi.trim()), friendlyName.trim(),
                defaultAuthority, author(user, request)), model, response);
    }

    /** Ends the clinician's ONE ID grants for the organisation too. */
    @PostMapping("/admin/oneId/uaoDeactivate")
    @RequiresPrivilege(value = OneIdPrivileges.ADMIN_CONFIG, level = SecurityInfoManager.WRITE)
    public String deactivate(@RequestParam(defaultValue = "") String providerNo,
            @RequestParam(defaultValue = "") String uaoUpi, LoggedInInfo user, Model model,
            HttpServletRequest request, HttpServletResponse response) {
        if (StringUtils.isAnyBlank(providerNo, uaoUpi)) {
            model.addAttribute(ERROR, VALUES_REQUIRED);
            return page(model, response);
        }
        return page(changes.getObject().deactivate(new Assignment(providerNo.trim(), uaoUpi.trim()),
                author(user, request)), model, response);
    }

    private Author author(LoggedInInfo user, HttpServletRequest request) {
        return new Author(profiles.getObject().getTrustRoots().getDeploymentId(),
                user.getLoggedInSecurity() == null ? null : user.getLoggedInSecurity().getSecurityNo(),
                request.getRemoteAddr());
    }

    private String page(Outcome outcome, Model model, HttpServletResponse response) {
        switch (outcome.refusal()) {
            case null -> {
                model.addAttribute("oneIdUaoSuccess", Boolean.TRUE);
                model.addAttribute("oneIdSupportRef", outcome.supportRef());
            }
            case IN_OTHER_NOTATION -> model.addAttribute(ERROR, "This provider already has this organization, entered as "
                    + outcome.existingEntry() + ". Update or deactivate that entry instead.");
            case PROVIDER_UNKNOWN -> model.addAttribute(ERROR_KEY, "oneid.admin.uao.error.providerUnknown");
            case UAO_UPI_TOO_LONG -> model.addAttribute(ERROR_KEY, "oneid.admin.uao.error.uaoUpiTooLong");
            case FRIENDLY_NAME_TOO_LONG -> model.addAttribute(ERROR_KEY, "oneid.admin.uao.error.friendlyNameTooLong");
            case ASSIGNMENT_NOT_FOUND -> model.addAttribute(ERROR_KEY, "oneid.admin.uao.error.assignmentNotFound");
        }
        return page(model, response);
    }

    private String page(Model model, HttpServletResponse response) {
        OneIdControllerSupport.applySensitiveHeaders(response);
        model.addAttribute("oneIdUaoList", assignments.getObject().findAllOrdered());
        return "admin/oneid/uao";
    }
}
