/**
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.commn.web;

import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.commn.service.SitePersister;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/** Administration > Satellite-sites Admin, which the menu shows with {@code multisites=on}: lists, adds and changes sites. */
@Controller
@RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
public class SitesManageController {

    private static final String DETAILS = "admin/sitesAdminDetail";

    private final SiteDao siteDao;
    private final SitePersister persister;

    public SitesManageController(SiteDao siteDao, SitePersister persister) {
        this.siteDao = siteDao;
        this.persister = persister;
    }

    @GetMapping(value = "/admin/ManageSites", params = "!method")
    public String list(Model model) {
        model.addAttribute("sites", siteDao.getAllSites());
        return "admin/sitesAdmin";
    }

    @GetMapping("/admin/ManageSitesNew")
    public String newSite(Model model) {
        model.addAttribute("site", new Site());
        return DETAILS;
    }

    @GetMapping("/admin/ManageSitesEdit")
    public String edit(@RequestParam int siteId, Model model) {
        Site site = siteDao.getById(siteId);
        if (site == null) {
            throw noSuchSite();
        }
        model.addAttribute("site", site);
        return DETAILS;
    }

    /** Without a name, a short name or a colour nothing is stored, and the form comes back with what was typed. */
    @PostMapping("/admin/ManageSitesSave")
    public String save(@ModelAttribute SiteForm form, HttpServletRequest request, Model model) {
        List<String> missing = missingLabels(form);
        if (!missing.isEmpty()) {
            model.addAttribute("missingFields", missing);
            model.addAttribute("site", form.typed());
            return DETAILS;
        }

        if (form.siteId() == null) {
            persister.add(form::copyTo, request);
        } else if (!persister.change(form.siteId(), form::copyTo, request)) {
            throw noSuchSite();
        }
        return "redirect:/admin/ManageSites";
    }

    private static List<String> missingLabels(SiteForm form) {
        List<String> labels = new ArrayList<>();
        if (StringUtils.isBlank(form.name())) {
            labels.add("admin.sitesAdminDetail.label.siteName");
        }
        if (StringUtils.isBlank(form.shortName())) {
            labels.add("admin.sitesAdminDetail.label.shortName");
        }
        if (StringUtils.isBlank(form.bgColor())) {
            labels.add("admin.sitesAdminDetail.label.themeColor");
        }
        return labels;
    }

    private static ResponseStatusException noSuchSite() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Site not found");
    }
}
