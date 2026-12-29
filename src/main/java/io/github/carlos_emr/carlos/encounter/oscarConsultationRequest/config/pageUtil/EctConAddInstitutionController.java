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
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.phone.PhoneColumnForm;
import java.io.IOException;
import java.util.ResourceBundle;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.commn.dao.InstitutionDao;
import io.github.carlos_emr.carlos.commn.model.Institution;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class EctConAddInstitutionController extends PageSupport {
    private final InstitutionDao institutionDao;
    private final SecurityInfoManager securityInfoManager;

    public EctConAddInstitutionController(InstitutionDao institutionDao, SecurityInfoManager securityInfoManager) {
        this.institutionDao = institutionDao;
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/encounter/AddInstitution", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "phoneError", view = "/WEB-INF/jsp/common/phoneFormError.jsp")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/AddInstitution.jsp")
    @Outcome(name = "edited", view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/EditInstitutions.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response, Model model, PageMessages messages)
            throws ServletException, IOException {

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_admin,_admin.consult", "w", null)) {
            throw new SecurityException("missing required sec object (_admin.consult)");
        }

        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        int whichType = getWhichType();
        if (whichType != 1 && whichType != 2) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        boolean editing = whichType == 2;
        if (editing) request.setAttribute("upd", true);
        Institution institution = editing ? institutionDao.find(Integer.valueOf(getId())) : new Institution();
        if (institution == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        // The lists show the name as the link to edit an entry, so one without a name cannot be opened again.
        if (getName() == null || getName().isBlank()) {
            messages.addErrorText(ResourceBundle.getBundle("oscarResources", request.getLocale())
                    .getString("encounter.oscarConsultationRequest.config.msgNameRequired"));
            showForm(model);
            return SUCCESS;
        }
        var phones = new PhoneColumnForm(request, "Institution",
                "encounter.oscarConsultationRequest.config.EditSpecialists.Annotation");
        phones.add("phone", "phone", "appointment.addappointment.msgPhone", institution.getPhone(), institution::setPhone,
                () -> institution.phoneAsNumber().stored());
        phones.add("fax", "fax", "admin.provider.formFax", institution.getFax(), institution::setFax,
                () -> institution.faxAsNumber().stored());
        var checked = phones.check();
        if (checked.refused()) return phones.refuse(checked, response);
        phones.save(checked, () -> {
            populateFields(institution);
            if (editing) institutionDao.merge(institution);
            else institutionDao.persist(institution);
        }, institution::getId);

        this.resetForm();
        // An emptied form that still names this entry would store its empty boxes on the next Update.
        if (editing) return "edited";

        String added = "" + institution.getName();
        request.setAttribute("Added", added);
        showForm(model);
        return SUCCESS;
    }

    /** What the form of the page shows. */
    private void showForm(Model model) {
        model.addAttribute("name", getName());
        model.addAttribute("address", getAddress());
        model.addAttribute("city", getCity());
        model.addAttribute("province", getProvince());
        model.addAttribute("postal", getPostal());
        model.addAttribute("phone", getPhone());
        model.addAttribute("fax", getFax());
        model.addAttribute("website", getWebsite());
        model.addAttribute("email", getEmail());
        model.addAttribute("annotation", getAnnotation());
        model.addAttribute("id", getId());
    }

    private void populateFields(Institution institution) {
        institution.setName(this.getName());
        institution.setAddress(this.getAddress());
        institution.setCity(this.getCity());
        institution.setProvince(this.getProvince());
        institution.setPostal(this.getPostal());
        institution.setCountry(this.getCountry());
        institution.setWebsite(this.getWebsite());
        institution.setEmail(this.getEmail());
        institution.setAnnotation(this.getAnnotation());
    }

    @FormField
    private String id;

    @FormField
    private String name;
    @FormField
    private String address;
    @FormField
    private String city;
    @FormField
    private String province;
    @FormField
    private String country;
    @FormField
    private String postal;
    @FormField
    private String phone;
    @FormField
    private String fax;
    @FormField
    private String website;
    @FormField
    private String email;
    @FormField
    int whichType;
    @FormField
    private String annotation;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getAddress() {
        return address;
    }

    public void setAddress(String address) {
        this.address = address;
    }

    public String getCity() {
        return city;
    }

    public void setCity(String city) {
        this.city = city;
    }

    public String getProvince() {
        return province;
    }

    public void setProvince(String province) {
        this.province = province;
    }

    public String getCountry() {
        return country;
    }

    public void setCountry(String country) {
        this.country = country;
    }

    public String getPostal() {
        return postal;
    }

    public void setPostal(String postal) {
        this.postal = postal;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getFax() {
        return fax;
    }

    public void setFax(String fax) {
        this.fax = fax;
    }

    public String getWebsite() {
        return website;
    }

    public void setWebsite(String website) {
        this.website = website;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public int getWhichType() {
        return whichType;
    }

    public void setWhichType(int whichType) {
        this.whichType = whichType;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getAnnotation() {
        return annotation;
    }

    public void setAnnotation(String annotation) {
        this.annotation = annotation;
    }

    public void resetForm() {
        name = null;

        address = null;
        phone = null;
        fax = null;
        website = null;
        email = null;
        city = null;
        province = null;
        country = null;
        postal = null;

        whichType = 0;
    }
}
