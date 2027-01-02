/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.report.gate;

import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.report.service.ReportProviderRoleService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The pages with the providers of the reports: their clinical roles, and the list of those that a report offers. Read
 * access to reports never grants permission to change the role of a provider.
 *
 * @since 2026-10-17
 */
@Controller
public class ReportProvidersController {

    private final ReportProviderRoleService roles;
    private final ReportProviderRolesViewModelAssembler viewModelAssembler;
    private final ReportProviderListViewModelAssembler listViewModelAssembler;

    public ReportProvidersController(ReportProviderRoleService roles,
            ReportProviderRolesViewModelAssembler viewModelAssembler,
            ReportProviderListViewModelAssembler listViewModelAssembler) {
        this.roles = roles;
        this.viewModelAssembler = viewModelAssembler;
        this.listViewModelAssembler = listViewModelAssembler;
    }

    @GetMapping(path = "/report/ViewReportonbilledvisitprovider", params = {"!buttonUpdate", "!submit"})
    @RequiresPrivilege("_report")
    public String showRoles(LoggedInInfo user, Locale locale, Model model) {
        boolean canManage = roles.canManage(user);
        model.addAttribute("canManageProviderRoles", canManage);
        model.addAttribute("page", viewModelAssembler.assemble(user, canManage, locale));
        return "report/reportonbilledvisitprovider";
    }

    @PostMapping("/report/ProviderRoleUpdate")
    @RequiresPrivilege("_report")
    public String updateRole(@RequestParam String providerId, @RequestParam String role, LoggedInInfo user,
            Locale locale, Model model) {
        return changeRoles(user, locale, model, () -> roles.update(user, providerId, role));
    }

    /** Gives each provider of the list the role that is ticked in its row. */
    @PostMapping("/report/ProviderRoleAdd")
    @RequiresPrivilege("_report")
    public String addRoles(HttpServletRequest request, LoggedInInfo user, Locale locale, Model model) {
        return changeRoles(user, locale, model, () -> roles.add(user, ProviderRolesForm.read(request).byProvider()));
    }

    private String changeRoles(LoggedInInfo user, Locale locale, Model model, Runnable change) {
        if (!roles.canManage(user)) {
            throw new SecurityException("missing required sec object (_admin.userAdmin)");
        }
        try {
            change.run();
        } catch (IllegalArgumentException invalid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid provider role selection", invalid);
        }
        return showRoles(user, locale, model);
    }

    /** Shows the report provider checklist prepared for the requested report action. */
    @GetMapping("/oscarReport/ViewManageProvider")
    @RequiresPrivilege("_report")
    public String showList(@RequestParam(required = false) String action, Model model) {
        model.addAttribute("page", listViewModelAssembler.assemble(action));
        return "oscarReport/manageProvider";
    }
}
