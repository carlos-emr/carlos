/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
package io.github.carlos_emr.carlos.report.reportByTemplate.actions;

import org.springframework.ui.Model;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportTemplateAuthoring;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Resolved navigation and authoring capabilities for Report by Template pages.
 *
 * <p>Evaluates template authoring, group visibility, and report execution privileges
 * independently using read-only checks so pages never invoke {@code SpringUtils} or
 * record spurious denied-access audits while rendering navigation links.</p>
 *
 * @param canAuthor boolean whether the user may create, edit, or delete templates
 * @param canViewGroups boolean whether the user may view and manage template groups
 * @param canRun boolean whether the user may run report templates
 * @param editorOnly boolean whether the user can author templates without report read access
 * @since 2027-01-01
 */
public record ReportTemplateAccess(
        boolean canAuthor,
        boolean canViewGroups,
        boolean canRun,
        boolean editorOnly) {

    /**
     * Resolves access flags for the current signed-in user. Fails closed when either
     * {@code security} or {@code user} is {@code null}.
     *
     * @param security SecurityInfoManager privilege checker, or {@code null}
     * @param user LoggedInInfo signed-in user context, or {@code null}
     * @return ReportTemplateAccess resolved capability flags
     */
    public static ReportTemplateAccess resolve(SecurityInfoManager security, LoggedInInfo user) {
        if (security == null || user == null) {
            return new ReportTemplateAccess(false, false, false, false);
        }
        boolean canAuthor = ReportTemplateAuthoring.isAllowed(security, user);
        boolean canViewGroups = security.hasPrivilegeReadOnly(user, "_admin", SecurityInfoManager.READ, null);
        boolean canRun = security.hasPrivilegeReadOnly(user, "_report", SecurityInfoManager.READ, null);
        return new ReportTemplateAccess(canAuthor, canViewGroups, canRun, canAuthor && !canRun);
    }

    /**
     * Exposes resolved access flags as model attributes consumed by Report by Template views
     * and {@code rbtTopNav.jspf}.
     *
     * @param model Model Spring MVC model to populate
     */
    public void applyTo(Model model) {
        model.addAttribute("rbtCanAuthor", canAuthor);
        model.addAttribute("rbtCanViewGroups", canViewGroups);
        model.addAttribute("rbtCanRun", canRun);
        model.addAttribute("rbtEditorOnly", editorOnly);
    }
}
