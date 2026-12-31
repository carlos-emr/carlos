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

package io.github.carlos_emr.carlos.report.pageUtil;

import java.util.List;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.service.ReportProviderListService;
import io.github.carlos_emr.carlos.report.service.ReportProviderListService.Member;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.server.ResponseStatusException;

/**
 * Saves which providers a report lists.
 *
 * @since 2026-04-05
 */
@Controller
public class DbManageProviderController {

    private final ReportProviderListService lists;

    public DbManageProviderController(ReportProviderListService lists) {
        this.lists = lists;
    }

    /**
     * Puts the ticked providers in the place of those that the report lists. That list stays when the request lacks the
     * field with the providers or an entry cannot be read.
     */
    @PostMapping("/oscarReport/DbManageProvider")
    // An administrator who is also a doctor has "o" on _admin.reporting from the role doctor, so _admin counts too.
    @RequiresPrivilege(value = {"_admin", "_admin.reporting"}, level = SecurityInfoManager.WRITE)
    public String save(@ModelAttribute ReportProvidersForm form, Model model) {
        if (form.action() == null || form.action().isBlank() || form.provider() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        lists.replace(form.action(), members(form.provider()));
        model.addAttribute("action", form.action());
        return "oscarReport/dbManageProvider";
    }

    private static List<Member> members(List<String> ticked) {
        try {
            return ticked.stream().filter(entry -> !entry.isEmpty()).map(Member::parse).toList();
        } catch (IllegalArgumentException unreadable) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, null, unreadable);
        }
    }
}
