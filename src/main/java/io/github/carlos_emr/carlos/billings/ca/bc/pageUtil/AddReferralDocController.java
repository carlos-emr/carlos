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

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.commn.dao.BillingreferralDao;
import io.github.carlos_emr.carlos.phone.PhoneColumnForm;
import io.github.carlos_emr.carlos.commn.model.Billingreferral;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.billings.ca.on.web.BillingRequestGuards;

/**
 * @author Jay Gallagher
 */

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class AddReferralDocController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();


    private final BillingreferralDao billingReferralDao;

    @RequestMapping(path = "/billing/CA/BC/AddReferralDoc", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "phoneError", view = "/WEB-INF/jsp/common/phoneFormError.jsp")
    @Outcome(view = "/WEB-INF/jsp/billing/CA/BC/billingManageReferralDoc.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/billing/CA/BC/billingAddReferralDoc.jsp")
    public String execute() {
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
        List<Billingreferral> holders = billingReferralDao.getBillingreferral(referral_no);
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
            row.setReferralNo(referral_no);
            row.setLastName(last_name);
            row.setFirstName(first_name);
            row.setAddress1(address1);
            row.setAddress2(address2);
            row.setCity(city);
            row.setProvince(province);
            row.setPostal(postal);
            row.setSpecialty(specialty);
            if (id == null) row.setCountry("Canada");
            billingReferralDao.updateBillingreferral(row);
        }, row::getBillingreferralNo);
        return SUCCESS;
    }

    public AddReferralDocController(SecurityInfoManager securityInfoManager, BillingreferralDao billingReferralDao) {
        this.securityInfoManager = securityInfoManager;
        this.billingReferralDao = billingReferralDao;
    }
    @FormField
    String referral_no;
    @FormField
    String last_name;

    @FormField
    String first_name;
    @FormField
    String specialty;
    @FormField
    String address1;
    @FormField
    String address2;
    @FormField
    String city;
    @FormField
    String province;
    @FormField
    String postal;
    @FormField
    String phone;
    @FormField
    String fax;

    /**
     * Getter for property referral_no.
     *
     * @return Value of property referral_no.
     */
    public String getReferral_no() {
        return referral_no;
    }

    /**
     * Setter for property referral_no.
     *
     * @param referral_no New value of property referral_no.
     */
    public void setReferral_no(String referral_no) {
        this.referral_no = referral_no;
    }

    /**
     * Getter for property last_name.
     *
     * @return Value of property last_name.
     */
    public String getLast_name() {
        return last_name;
    }

    /**
     * Setter for property last_name.
     *
     * @param last_name New value of property last_name.
     */
    public void setLast_name(String last_name) {
        this.last_name = last_name;
    }

    /**
     * Getter for property first_name.
     *
     * @return Value of property first_name.
     */
    public String getFirst_name() {
        return first_name;
    }

    /**
     * Setter for property first_name.
     *
     * @param first_name New value of property first_name.
     */
    public void setFirst_name(String first_name) {
        this.first_name = first_name;
    }

    /**
     * Getter for property specialty.
     *
     * @return Value of property specialty.
     */
    public String getSpecialty() {
        return specialty;
    }

    /**
     * Setter for property specialty.
     *
     * @param specialty New value of property specialty.
     */
    public void setSpecialty(String specialty) {
        this.specialty = specialty;
    }

    /**
     * Getter for property address1.
     *
     * @return Value of property address1.
     */
    public String getAddress1() {
        return address1;
    }

    /**
     * Setter for property address1.
     *
     * @param address1 New value of property address1.
     */
    public void setAddress1(String address1) {
        this.address1 = address1;
    }

    /**
     * Getter for property address2.
     *
     * @return Value of property address2.
     */
    public String getAddress2() {
        return address2;
    }

    /**
     * Setter for property address2.
     *
     * @param address2 New value of property address2.
     */
    public void setAddress2(String address2) {
        this.address2 = address2;
    }

    /**
     * Getter for property city.
     *
     * @return Value of property city.
     */
    public String getCity() {
        return city;
    }

    /**
     * Setter for property city.
     *
     * @param city New value of property city.
     */
    public void setCity(String city) {
        this.city = city;
    }

    /**
     * Getter for property province.
     *
     * @return Value of property province.
     */
    public String getProvince() {
        return province;
    }

    /**
     * Setter for property province.
     *
     * @param province New value of property province.
     */
    public void setProvince(String province) {
        this.province = province;
    }

    /**
     * Getter for property postal.
     *
     * @return Value of property postal.
     */
    public String getPostal() {
        return postal;
    }

    /**
     * Setter for property postal.
     *
     * @param postal New value of property postal.
     */
    public void setPostal(String postal) {
        this.postal = postal;
    }

    /**
     * Getter for property phone.
     *
     * @return Value of property phone.
     */
    public String getPhone() {
        return phone;
    }

    /**
     * Setter for property phone.
     *
     * @param phone New value of property phone.
     */
    public void setPhone(String phone) {
        this.phone = phone;
    }

    /**
     * Getter for property fax.
     *
     * @return Value of property fax.
     */
    public String getFax() {
        return fax;
    }

    /**
     * Setter for property fax.
     *
     * @param fax New value of property fax.
     */
    public void setFax(String fax) {
        this.fax = fax;
    }
}
