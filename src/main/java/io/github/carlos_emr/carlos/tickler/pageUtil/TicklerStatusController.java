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
 * Modifications by CARLOS Contributors, 2026.
 */

package io.github.carlos_emr.carlos.tickler.pageUtil;

import java.util.Objects;

import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpServletRequest;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.tickler.service.TicklerStatusService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Completes or deletes the ticklers ticked in the list of a provider ({@code ticklerMain.jsp}) or of a patient
 * ({@code ticklerDemoMain.jsp}).
 *
 * <p>The list that follows says how many ticklers failed, and names once those that somebody else had changed in the
 * meantime ({@link TicklerRenderedStatus}).</p>
 */
@Controller
public class TicklerStatusController {

    private static final String LIST = "/tickler/ViewTicklerMain";

    private final TicklerStatusService ticklerStatusService;

    public TicklerStatusController(TicklerStatusService ticklerStatusService) {
        this.ticklerStatusService = ticklerStatusService;
    }

    @PostMapping("/tickler/CompleteTicklers")
    @RequiresPrivilege(value = "_tickler", level = SecurityInfoManager.UPDATE)
    public String completeTicklers(@ModelAttribute TickedTicklersForm form, LoggedInInfo user, HttpServletRequest request) {
        return changeList(form, Tickler.STATUS.C, user, request.getSession(false));
    }

    @PostMapping("/tickler/DeleteTicklers")
    @RequiresPrivilege(value = "_tickler", level = SecurityInfoManager.UPDATE)
    public String deleteTicklers(@ModelAttribute TickedTicklersForm form, LoggedInInfo user, HttpServletRequest request) {
        return changeList(form, Tickler.STATUS.D, user, request.getSession(false));
    }

    @PostMapping("/tickler/CompletePatientTicklers")
    @RequiresPrivilege(value = "_tickler", level = SecurityInfoManager.UPDATE)
    public String completePatientTicklers(@ModelAttribute TickedTicklersForm form, LoggedInInfo user,
            HttpServletRequest request) {
        return changePatientList(form, Tickler.STATUS.C, user, request.getSession(false));
    }

    @PostMapping("/tickler/DeletePatientTicklers")
    @RequiresPrivilege(value = "_tickler", level = SecurityInfoManager.UPDATE)
    public String deletePatientTicklers(@ModelAttribute TickedTicklersForm form, LoggedInInfo user,
            HttpServletRequest request) {
        return changePatientList(form, Tickler.STATUS.D, user, request.getSession(false));
    }

    private String changeList(TickedTicklersForm form, Tickler.STATUS status, LoggedInInfo user, HttpSession session) {
        LocalAddress list = LocalAddress.of(LIST);
        if (form.checkbox() == null) {
            list.with("sort_column", Objects.requireNonNullElse(form.sort_column(), TicklerManager.SERVICE_DATE))
                    .with("sort_order", Objects.requireNonNullElse(form.sort_order(), TicklerManager.SORT_ASC));
        }
        if ("1".equals(form.scheduleNav())) {
            list.with("scheduleNav", "1");
        }
        return "redirect:" + change(form, status, user, session, list);
    }

    private String changePatientList(TickedTicklersForm form, Tickler.STATUS status, LoggedInInfo user, HttpSession session) {
        LocalAddress list = LocalAddress.of(LIST)
                .with("demoview", Objects.requireNonNullElse(form.demoview(), "all"))
                .with("parentAjaxId", form.parentAjaxId())
                .with("updateParent", Objects.requireNonNullElse(form.updateParent(), "false"));
        return "redirect:" + change(form, status, user, session, list);
    }

    /** @return the address of the list, with the number of failures if there are any */
    private LocalAddress change(TickedTicklersForm form, Tickler.STATUS status, LoggedInInfo user, HttpSession session,
            LocalAddress list) {
        if (form.checkbox() == null) {
            return list;
        }
        TicklerStatusService.Result result = ticklerStatusService.setStatus(user, form.checkbox(),
                TicklerRenderedStatus.read(form.ticklerRendered()), status);
        TicklerRenderedStatus.rememberRefused(session, result.changedByOthers());
        return result.failed() > 0 ? list.with("failCount", result.failed()) : list;
    }
}
