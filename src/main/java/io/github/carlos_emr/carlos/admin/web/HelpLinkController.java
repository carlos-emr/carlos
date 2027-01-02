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
/*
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
package io.github.carlos_emr.carlos.admin.web;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.admin.service.HelpLinkService;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.HelpHtmlSanitizer;

/**
 * Sets what Help opens for the whole clinic: a web site or a text of its own.
 *
 * @since 2026-04-05
 */
@Controller
@RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
public class HelpLinkController {

    private final HelpLinkService help;

    public HelpLinkController(HelpLinkService help) {
        this.help = help;
    }

    @GetMapping(value = "/admin/ResourceBaseUrl", params = {"!websiteSave", "!detailsSave"})
    public String show(Model model) {
        return page(help.details(), model);
    }

    @PostMapping("/admin/ResourceBaseUrlWebsiteSave")
    public String saveWebsite(@RequestParam("resource_baseurl") String address, Model model) {
        help.saveWebsite(address);
        model.addAttribute("websiteSaved", true);
        return show(model);
    }

    /** A text that is too long stays in the editor. */
    @PostMapping("/admin/ResourceBaseUrlDetailsSave")
    public String saveDetails(@RequestParam("resource_helpHtml") String html, HttpServletResponse response, Model model) {
        String details = HelpHtmlSanitizer.sanitizeForStorage(html);
        if (!HelpHtmlSanitizer.fitsInStorage(details)) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            model.addAttribute("detailsTooLong", true);
            return page(details, model);
        }
        help.saveDetails(details);
        model.addAttribute("detailsSaved", true);
        return show(model);
    }

    private String page(String details, Model model) {
        model.addAttribute("website", help.website());
        model.addAttribute("details", details);
        return "admin/helpLink";
    }
}
