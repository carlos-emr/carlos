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
package io.github.carlos_emr.carlos.report.reportByTemplate.actions;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.model.RBTGroup;
import io.github.carlos_emr.carlos.managers.RBTGroupManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportManager;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportObjectGeneric;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The groups that the library of report templates can be filtered by.
 *
 * <p>An administrator who may also read reports uses this page. {@link RBTGroupManager} says in a sentence why it
 * refused a name; the page shows it above the list of the groups.</p>
 *
 * @since 2020-12-07
 */
@Controller
public class ReportTemplateGroupsController {

    private static final String PAGE = "oscarReport/reportByTemplate/templateGroups";

    private final RBTGroupManager groups;
    private final ReportManager templates;
    private final SecurityInfoManager securityInfoManager;

    public ReportTemplateGroupsController(RBTGroupManager groups, ReportManager templates,
            SecurityInfoManager securityInfoManager) {
        this.groups = groups;
        this.templates = templates;
        this.securityInfoManager = securityInfoManager;
    }

    @GetMapping("/oscarReport/reportByTemplate/rbtGroup")
    @RequiresPrivilege("_admin")
    public String showGroups(LoggedInInfo user, Model model) {
        requireReportReader(user);
        return groupsPage(user, model);
    }

    @GetMapping("/oscarReport/reportByTemplate/actions/tempInGroup")
    @RequiresPrivilege("_admin")
    public String showGroup(@RequestParam(required = false) String groupName, LoggedInInfo user, Model model) {
        requireReportReader(user);
        return groupPage(user, groupName, model);
    }

    @PostMapping("/oscarReport/reportByTemplate/actions/addGroup")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public String create(@RequestParam(required = false) String groupName, LoggedInInfo user, Model model) {
        requireReportReader(user);
        try {
            groups.createGroup(user, groupName);
        } catch (RBTGroupManager.GroupValidationException refused) {
            model.addAttribute("errormsg", refused.getMessage());
        }
        return groupsPage(user, model);
    }

    @PostMapping("/oscarReport/reportByTemplate/actions/delGroup")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public String delete(@RequestParam String groupName, LoggedInInfo user, Model model) {
        requireReportReader(user);
        groups.delTemplateGroup(user, groupName);
        return groupsPage(user, model);
    }

    /** @param tid the templates that were marked in the window; without one the group stays as it is */
    @PostMapping("/oscarReport/reportByTemplate/actions/rbtAddToGroup")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public String addTemplates(@RequestParam(required = false) String groupName,
            @RequestParam(required = false) List<Integer> tid, LoggedInInfo user, Model model) {
        requireReportReader(user);
        if (tid != null && !tid.isEmpty()) {
            try {
                groups.addTemplatesToGroup(user, groupName, tid);
            } catch (RBTGroupManager.GroupValidationException refused) {
                model.addAttribute("errormsg", refused.getMessage());
                return groupsPage(user, model);
            }
        }
        return groupPage(user, groupName, model);
    }

    @PostMapping("/oscarReport/reportByTemplate/actions/remFromGroup")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public String removeTemplate(@RequestParam String groupName, @RequestParam int tid, LoggedInInfo user, Model model) {
        requireReportReader(user);
        groups.remTemplateFromGroup(user, groupName, tid);
        return groupPage(user, groupName, model);
    }

    private String groupsPage(LoggedInInfo user, Model model) {
        ReportTemplateAccess.resolve(securityInfoManager, user).applyTo(model);
        model.addAttribute("rbtGroups", groups.getTemplateGroups(user));
        return PAGE;
    }

    private String groupPage(LoggedInInfo user, String groupName, Model model) {
        List<RBTGroup> members = groups.getGroup(user, groupName);
        if (members.isEmpty()) {
            model.addAttribute("errormsg", RBTGroupManager.NO_SUCH_GROUP);
            return groupsPage(user, model);
        }
        Map<Integer, ReportObjectGeneric> all = new TreeMap<>();
        for (ReportObjectGeneric template : templates.getReportTemplatesNoParam()) {
            all.put(Integer.valueOf(template.getTemplateId()), template);
        }
        Map<Integer, ReportObjectGeneric> others = new TreeMap<>(all);
        members.forEach(member -> others.remove(member.getTemplateId()));
        ReportTemplateAccess.resolve(securityInfoManager, user).applyTo(model);
        model.addAttribute("templates", all);
        model.addAttribute("templatesInGroup", members);
        model.addAttribute("templatesNotInGroup", others.values());
        return PAGE;
    }

    /** The groups are part of the reports: the right to administer alone does not open them. */
    private void requireReportReader(LoggedInInfo user) {
        if (!securityInfoManager.hasPrivilege(user, "_report", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_report)");
        }
    }
}
