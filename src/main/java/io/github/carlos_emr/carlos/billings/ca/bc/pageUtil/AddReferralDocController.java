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


package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.BillingreferralDao;
import io.github.carlos_emr.carlos.phone.PhoneColumnForm;
import io.github.carlos_emr.carlos.commn.model.Billingreferral;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.billings.ca.on.web.BillingRequestGuards;

/**
 * @author Jay Gallagher
 */

import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class AddReferralDocController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;

    private final BillingreferralDao billingReferralDao;

    @RequestMapping(path = "/billing/CA/BC/AddReferralDoc", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "phoneError", view = "/WEB-INF/jsp/common/phoneFormError.jsp")
    @Outcome(view = "/WEB-INF/jsp/billing/CA/BC/billingManageReferralDoc.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/billing/CA/BC/billingAddReferralDoc.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response, @ModelAttribute AddReferralDocForm form) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }
        // The referral doctor form posts; a GET or HEAD is refused before a doctor is added or changed.
        if (!BillingRequestGuards.requirePost(request, response)) {
            return NONE;
        }

        String id = request.getParameter("id");
        Billingreferral row = id == null ? new Billingreferral() : billingReferralDao.getById(Integer.parseInt(id));
        if (row == null) return SUCCESS;
        List<Billingreferral> holders = billingReferralDao.getBillingreferral(form.getReferral_no());
        if (holders != null && (id == null || holders.stream()
                .anyMatch(holder -> !row.getBillingreferralNo().equals(holder.getBillingreferralNo())))) {
            request.setAttribute("Error", "Billing # already in use");
            return ERROR;
        }

        var phones = new PhoneColumnForm(request, "billingreferral", null);
        phones.add("phone", "phone", "admin.billingreferralAdmin.col.phone", row.getPhone(), row::setPhone,
                () -> row.phoneAsNumber().stored());
        phones.add("fax", "fax", "admin.billingreferralAdmin.col.fax", row.getFax(), row::setFax,
                () -> row.faxAsNumber().stored());
        var checked = phones.check();
        if (checked.refused()) return phones.refuse(checked, response);
        phones.save(checked, () -> {
            row.setReferralNo(form.getReferral_no());
            row.setLastName(form.getLast_name());
            row.setFirstName(form.getFirst_name());
            row.setAddress1(form.getAddress1());
            row.setAddress2(form.getAddress2());
            row.setCity(form.getCity());
            row.setProvince(form.getProvince());
            row.setPostal(form.getPostal());
            row.setSpecialty(form.getSpecialty());
            if (id == null) row.setCountry("Canada");
            billingReferralDao.updateBillingreferral(row);
        }, row::getBillingreferralNo);
        return SUCCESS;
    }

    public AddReferralDocController(SecurityInfoManager securityInfoManager, BillingreferralDao billingReferralDao) {
        this.securityInfoManager = securityInfoManager;
        this.billingReferralDao = billingReferralDao;
    }
}
