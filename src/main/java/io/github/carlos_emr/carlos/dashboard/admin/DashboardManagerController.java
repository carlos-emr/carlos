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
 */
package io.github.carlos_emr.carlos.dashboard.admin;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.model.Dashboard;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** The Dashboard Manager: makes indicator dashboards, renames them and says which of them are in use. */
@Controller
@RequiresSignIn("asks for _dashboardManager itself and records the refusal")
public class DashboardManagerController {

    private static final String PAGE = "web/dashboard/admin/DashboardManager";
    private static final String LIST = "/web/dashboard/admin/DashboardManager";

    private final DashboardManager dashboardManager;
    private final SecurityInfoManager securityInfoManager;
    private final TransactionOperations transactions;

    public DashboardManagerController(DashboardManager dashboardManager, SecurityInfoManager securityInfoManager,
            PlatformTransactionManager transactionManager) {
        this.dashboardManager = dashboardManager;
        this.securityInfoManager = securityInfoManager;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    /** Lists the dashboards. The form below the list is for a new one or, with {@code dashboardId}, for that one. */
    @GetMapping(path = "/web/dashboard/admin/DashboardManager", params = "!operation")
    public String show(@RequestParam(required = false) Integer dashboardId, LoggedInInfo user,
            HttpServletRequest request, Model model) {
        requireRight(user, SecurityInfoManager.READ, "Dashboard read access denied");
        return page(user, dashboardId, request, model);
    }

    @PostMapping("/web/dashboard/admin/DashboardManagerSave")
    public String save(@ModelAttribute DashboardForm form, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response, Model model) {
        requireRightToChange(user);
        return form.dashboardId() == null
                ? create(form, user, request, response, model) : change(form, user, request, response, model);
    }

    /** Sets the state the form names instead of turning it round, so that a second click does not undo the first. */
    @PostMapping("/web/dashboard/admin/DashboardManagerSetActive")
    public String setActive(@RequestParam Integer dashboardId, @RequestParam String active,
            @RequestParam String dashboardRevision, LoggedInInfo user) {
        requireRightToChange(user);
        requireChangeable(user, dashboardId, dashboardRevision);
        // A boolean argument would take every other word for false.
        if (!"true".equals(active) && !"false".equals(active)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        if (!dashboardManager.toggleDashboardActive(user, dashboardId, Boolean.valueOf(active), dashboardRevision)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        return "redirect:" + LIST;
    }

    private String create(DashboardForm form, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response, Model model) {
        FormSubmissionGuard.Attempt attempt = FormSubmissionGuard.attempt(request.getSession(),
                request.getParameter(FormSubmissionGuard.PARAMETER), FormSubmissionGuard.Scope.DASHBOARD_CREATE,
                null, FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        if (attempt.verdict() == FormSubmissionGuard.Verdict.ALREADY_SAVED) {
            return "redirect:" + LIST;
        }
        if (attempt.verdict() != FormSubmissionGuard.Verdict.PROCEED) {
            FormSubmissionGuard.refuse(request, response, attempt.verdict());
            return "common/formSubmissionRefused";
        }
        try (FormSubmissionGuard.Claim claim = attempt.claim()) {
            if (!form.isValid()) {
                return refused(HttpStatus.BAD_REQUEST, "dashboard.dashboardmanager.invalid", form, user, request, response, model);
            }
            boolean created = Boolean.TRUE.equals(transactions.execute(status -> {
                claim.storageStarted();
                boolean saved = dashboardManager.addDashboard(user, form.toDashboard());
                if (!saved) {
                    status.setRollbackOnly();
                }
                return saved;
            }));
            if (!created) {
                return refused(HttpStatus.INTERNAL_SERVER_ERROR, "dashboard.dashboardmanager.saveFailed",
                        form, user, request, response, model);
            }
            claim.saved(LIST);
            return "redirect:" + LIST;
        }
    }

    private String change(DashboardForm form, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response, Model model) {
        requireChangeable(user, form.dashboardId(), form.dashboardRevision());
        if (!form.isValid()) {
            return refused(HttpStatus.BAD_REQUEST, "dashboard.dashboardmanager.invalid", form, user, request, response, model);
        }
        if (!dashboardManager.addDashboard(user, form.toDashboard(), form.dashboardRevision())) {
            return refused(HttpStatus.CONFLICT, "dashboard.dashboardmanager.conflict", form, user, request, response, model);
        }
        return "redirect:" + LIST;
    }

    private String refused(HttpStatus status, String reason, DashboardForm form, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response, Model model) {
        response.setStatus(status.value());
        model.addAttribute("dashboardManagerError", reason);
        return page(user, form.dashboardId(), request, model);
    }

    private String page(LoggedInInfo user, Integer dashboardId, HttpServletRequest request, Model model) {
        List<Dashboard> dashboards = dashboards(user);
        boolean canWrite = mayChange(user);
        model.addAttribute("dashboards", dashboards);
        model.addAttribute("dashboardCanWrite", canWrite);
        if (dashboardId != null) {
            model.addAttribute("editedDashboard", find(dashboards, dashboardId));
        } else if (canWrite) {
            model.addAttribute("dashboardCreateParameter", FormSubmissionGuard.PARAMETER);
            model.addAttribute("dashboardCreateToken",
                    FormSubmissionGuard.issue(request.getSession(), FormSubmissionGuard.Scope.DASHBOARD_CREATE, null));
        }
        return PAGE;
    }

    private void requireChangeable(LoggedInInfo user, Integer dashboardId, String revision) {
        if (find(dashboards(user), dashboardId).isLocked()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        // Without one the change would overwrite what somebody else has saved in the meantime.
        if (StringUtils.isEmpty(revision)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
    }

    private static Dashboard find(List<Dashboard> dashboards, Integer dashboardId) {
        return dashboards.stream().filter(dashboard -> dashboardId.equals(dashboard.getId())).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private List<Dashboard> dashboards(LoggedInInfo user) {
        List<Dashboard> dashboards = dashboardManager.getDashboards(user);
        if (dashboards == null) {
            throw new SecurityException("missing required sec object (_dashboardManager)");
        }
        return dashboards;
    }

    private void requireRightToChange(LoggedInInfo user) {
        requireRight(user, SecurityInfoManager.READ, "Dashboard read access denied");
        requireRight(user, SecurityInfoManager.WRITE, "Dashboard write access denied");
    }

    private void requireRight(LoggedInInfo user, String level, String refusal) {
        if (!securityInfoManager.hasPrivilege(user, "_dashboardManager", level, null)) {
            LogAction.addLog(user, "DashboardManager2Action", "Dashboard", null, null, refusal);
            throw new SecurityException("missing required sec object (_dashboardManager)");
        }
    }

    private boolean mayChange(LoggedInInfo user) {
        return securityInfoManager.hasPrivilege(user, "_dashboardManager", SecurityInfoManager.WRITE, null);
    }
}
