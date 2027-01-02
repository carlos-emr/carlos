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
 * Modifications by CARLOS Contributors, 2026: rewritten from ViewOmdDiseaseList2Action.java.
 */

package io.github.carlos_emr.carlos.common;

import java.util.Hashtable;
import java.util.List;
import java.util.Objects;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.OntarioMD;

/** The guidelines of OntarioMD: the list of diseases, and the page that opens one of them on the site of OntarioMD. */
@Controller
public class OntarioMdController {

    private final SecurityInfoManager security;
    private final UserPropertyDAO userPropertyDao;

    /**
     * Creates the OntarioMD guideline controller.
     *
     * @param security        SecurityInfoManager for privilege enforcement
     * @param userPropertyDao UserPropertyDAO for clinic OntarioMD credentials
     */
    public OntarioMdController(SecurityInfoManager security, UserPropertyDAO userPropertyDao) {
        this.security = security;
        this.userPropertyDao = userPropertyDao;
    }

    @GetMapping("/common/omdDiseaseList")
    @RequiresPrivilege("_eChart")
    public String diseases(Model model) {
        List<OntarioMdDiseaseListViewModel.Disease> diseases = ontarioMd().getDiseaseList().entrySet().stream()
                .map(entry -> new OntarioMdDiseaseListViewModel.Disease(entry.getKey(), entry.getValue()))
                .toList();
        model.addAttribute("page", new OntarioMdDiseaseListViewModel(diseases));
        return "common/omdDiseaseList";
    }

    /** The page signs in with the account of the clinic, so it asks for the administrator's right as well. */
    @GetMapping("/common/OntarioMDRedirect")
    @RequiresPrivilege("_admin")
    public String openGuideline(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String params,
            LoggedInInfo user,
            HttpServletResponse response,
            Model model) {
        if (!security.hasPrivilege(user, "_eChart", "r", null)) {
            throw new SecurityException("missing required sec object (_eChart)");
        }
        String providerNo = user.getLoggedInProviderNo();
        UserProperty username = userPropertyDao.getProp(providerNo, UserProperty.ONTARIO_MD_USERNAME);
        UserProperty password = userPropertyDao.getProp(providerNo, UserProperty.ONTARIO_MD_PASSWORD);
        if (username == null || password == null) {
            return "redirect:/viewOntarioMDId";
        }
        String uname = Objects.toString(username.getValue(), "");
        String pword = Objects.toString(password.getValue(), "");
        String requestor = OntarioMD.getIncomingRequestor();
        Hashtable<String, String> loginCreds = ontarioMd().loginToOntarioMD(uname, pword, requestor);
        if (loginCreds == null) {
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            model.addAttribute("page", OntarioMdRedirectViewModel.unavailable());
            return "common/OntarioMDRedirect";
        }
        String retCode = loginCreds.get("returnCode");
        if ("-1".equals(retCode)) {
            model.addAttribute("page", OntarioMdRedirectViewModel.invalidCredentials());
            return "common/OntarioMDRedirect";
        }
        if ("-2".equals(retCode)) {
            model.addAttribute("page", OntarioMdRedirectViewModel.invalidRequestor());
            return "common/OntarioMDRedirect";
        }
        String effectiveParams = "eCPS".equals(keyword)
                ? "&ecpsSearchValue=" + Objects.toString(params, "")
                : Objects.toString(params, "");
        model.addAttribute("page", OntarioMdRedirectViewModel.redirect(
                Objects.toString(loginCreds.get("jsessionID"), ""),
                Objects.toString(loginCreds.get("ptLoginToken"), ""),
                Objects.toString(keyword, ""),
                effectiveParams,
                Objects.toString(requestor, ""),
                uname));
        return "common/OntarioMDRedirect";
    }

    /** Test seam for creating the OntarioMD client helper. */
    protected OntarioMD ontarioMd() {
        return new OntarioMD();
    }
}
