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

import io.github.carlos_emr.carlos.managers.ProfessionalSpecialistsManager;
import io.github.carlos_emr.carlos.phone.PhoneColumnForm;
import io.github.carlos_emr.carlos.phone.PhoneFormResult;

import java.io.IOException;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.Locale;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.CarlosProperties;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.interceptor.parameter.StrutsParameter;

public class EctConAddSpecialist2Action extends ActionSupport {
    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();


    private static final Logger logger = MiscUtils.getLogger();

    private ProfessionalSpecialistDao professionalSpecialistDao = (ProfessionalSpecialistDao) SpringUtils.getBean(ProfessionalSpecialistDao.class);
    private final SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    @Override
    public String execute()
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

        ProfessionalSpecialist professionalSpecialist = null;
        //EctConAddSpecialistForm addSpecailistForm = (EctConAddSpecialistForm) form;

        int whichType = this.getwhichType();
        if (whichType == 1) //create
        {
            professionalSpecialist = new ProfessionalSpecialist();
            var phones = phoneForm(professionalSpecialist);
            var checked = phones.check();
            if (checked.refused()) return phones.refuse(checked, response);
            populateFields(professionalSpecialist);
            if (lastNameMissing() || anyValueTooLong(professionalSpecialist)) return showFormAgain();
            if (professionalSpecialist.getReferralNo() != null && professionalSpecialist.getReferralNo().length() > 0) {
                if (referralNoValid(professionalSpecialist.getReferralNo())) {
                    if (referralNoInUse(professionalSpecialist.getReferralNo())) {
                        request.setAttribute("refnoinuse", true);
                        return showFormAgain();
                    }
                } else {
                    request.setAttribute("refnoinvalid", true);
                    return showFormAgain();
                }
            }
            if (!saveSpecialist(professionalSpecialist, phones, checked)) return NONE;
        } else if (whichType == 2) // update
        {
            request.setAttribute("upd", true);

            Integer specId = Integer.parseInt(this.getSpecId());
            professionalSpecialist = professionalSpecialistDao.find(specId);
            if (professionalSpecialist == null) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND);
                return NONE;
            }
            // Validation must not dirty a managed entity before the transactional save.
            professionalSpecialistDao.detach(professionalSpecialist);
            var phones = phoneForm(professionalSpecialist);
            var checked = phones.check();
            if (checked.refused()) return phones.refuse(checked, response);
            populateFields(professionalSpecialist);
            if (lastNameMissing() || anyValueTooLong(professionalSpecialist)) return showFormAgain();
            if (professionalSpecialist.getReferralNo() != null && professionalSpecialist.getReferralNo().length() > 0) {
                if (referralNoValid(professionalSpecialist.getReferralNo())) {
                    if (referralNoInUse(professionalSpecialist.getReferralNo(), specId)) {
                        request.setAttribute("refnoinuse", true);
                        return showFormAgain();
                    }
                } else {
                    request.setAttribute("refnoinvalid", true);
                    return showFormAgain();
                }
            }
            if (!saveSpecialist(professionalSpecialist, phones, checked)) return NONE;
        } else {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        boolean editing = whichType == 2;
        this.resetForm();

        String added = (StringUtils.trimToEmpty(professionalSpecialist.getFirstName()) + " "
                + professionalSpecialist.getLastName()).trim();
        request.setAttribute("Added", added);
        // An emptied form in update mode names no specialist, so its next Update could only fail.
        return editing ? "edited" : SUCCESS;
    }

    /** The form keeps what was typed. It reads these two names here and every other entry from this action. */
    private String showFormAgain() {
        request.setAttribute("fName", getFirstName());
        request.setAttribute("lName", getLastName());
        request.setAttribute("actionErrors", new ArrayList<>(getActionErrors()));
        return SUCCESS;
    }

    /** The lists show a specialist by the last name, so one without it cannot be found or opened again. */
    private boolean lastNameMissing() {
        if (!StringUtils.isBlank(getLastName())) return false;
        addActionError(LocaleUtils.getMessage(LocaleUtils.resolveBundleLocale(request),
                "encounter.oscarConsultationRequest.config.AddSpecialist.msgLastNameRequired"));
        return true;
    }

    /**
     * Refuses a value that is wider than its {@code professionalSpecialists} column. The packaged database
     * cuts such a value without an error, and a shortened referral number can belong to another doctor.
     */
    private boolean anyValueTooLong(ProfessionalSpecialist specialist) {
        requireFits("firstName", specialist.getFirstName(), 32);
        requireFits("lastName", specialist.getLastName(), 32);
        requireFits("professionalLetters", specialist.getProfessionalLetters(), 20);
        requireFits("address", specialist.getStreetAddress(), 255);
        requireFits("website", specialist.getWebSite(), 128);
        requireFits("email", specialist.getEmailAddress(), 128);
        requireFits("referralNo", specialist.getReferralNo(), 6);
        return hasActionErrors();
    }

    private void requireFits(String label, String value, int width) {
        if (value == null || value.codePointCount(0, value.length()) <= width) return;
        Locale locale = LocaleUtils.resolveBundleLocale(request);
        addActionError(MessageFormat.format(LocaleUtils.getMessage(locale, "Appointment.textTooLong"),
                LocaleUtils.getMessage(locale, "encounter.oscarConsultationRequest.config.AddSpecialist." + label), width));
    }

    private boolean saveSpecialist(ProfessionalSpecialist specialist, PhoneColumnForm phones, PhoneFormResult checked) throws IOException {
        try {
            phones.save(checked, () -> SpringUtils.getBean(ProfessionalSpecialistsManager.class).saveProfessionalSpecialist(
                    LoggedInInfo.getLoggedInInfoFromSession(request), specialist), specialist::getId);
            return true;
        } catch (IllegalArgumentException e) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid consultation specialty");
            return false;
        }
    }

    private PhoneColumnForm phoneForm(ProfessionalSpecialist row) {
        var form = new PhoneColumnForm(request, "professionalSpecialists",
                "encounter.oscarConsultationRequest.config.EditSpecialists.Annotation");
        String label = "encounter.oscarConsultationRequest.config.AddSpecialist.";
        form.add("phone", "phone", label + "phone", row.getPhoneNumber(),
                row::setPhoneNumber, () -> row.getPhoneNumber() == null ? null : row.phoneNumberAsNumber().stored());
        form.add("fax", "fax", label + "fax", row.getFaxNumber(),
                row::setFaxNumber, () -> row.getFaxNumber() == null ? null : row.faxNumberAsNumber().stored());
        form.add("privatePhoneNumber", "privatePhoneNumber", label + "privatePhoneNumber", row.getPrivatePhoneNumber(),
                row::setPrivatePhoneNumber, () -> row.getPrivatePhoneNumber() == null ? null : row.privatePhoneNumberAsNumber().stored());
        form.add("cellPhoneNumber", "cellPhoneNumber", label + "cellPhoneNumber", row.getCellPhoneNumber(),
                row::setCellPhoneNumber, () -> row.getCellPhoneNumber() == null ? null : row.cellPhoneNumberAsNumber().stored());
        form.add("pagerNumber", "pagerNumber", label + "pagerNumber", row.getPagerNumber(),
                row::setPagerNumber, () -> row.getPagerNumber() == null ? null : row.pagerNumberAsNumber().stored());
        return form;
    }

    private boolean referralNoInUse(String referralNo) {
        return professionalSpecialistDao.getByReferralNo(referralNo) != null;
    }

    private boolean referralNoInUse(String referralNo, Integer specId) {
        ProfessionalSpecialist specialist = professionalSpecialistDao.getByReferralNo(referralNo);
        return (specialist != null && (specialist.getId().intValue() != specId.intValue()));
    }

    private boolean referralNoValid(String referralNo) {

        String pattern = CarlosProperties.getInstance().getProperty("referral_no.pattern", "^[a-zA-Z0-9]*$");

        try {
            if (referralNo.matches(pattern))
                return true;
        } catch (Exception e) {
            MiscUtils.getLogger().info("Specified referral number invalid (" + referralNo + ")", e);
        }

        return false;
    }

    private void populateFields(ProfessionalSpecialist professionalSpecialist) {
        professionalSpecialist.setFirstName(this.getFirstName());
        professionalSpecialist.setLastName(this.getLastName());
        professionalSpecialist.setProfessionalLetters(this.getProLetters());

        professionalSpecialist.setStreetAddressFromForm(this.getAddress());

        professionalSpecialist.setWebSite(this.getWebsite());
        professionalSpecialist.setEmailAddress(this.getEmail());
        professionalSpecialist.setSpecialtyType(this.getSpecType());
        professionalSpecialist.setAnnotation(this.getAnnotation());
        professionalSpecialist.setReferralNo(this.getReferralNo());
        // The browser posts nothing for a list that has no option for the stored value, for example a department
        // that was removed from the institution. That value is kept; only a chosen "0" clears it.
        if (StringUtils.isBlank(getInstitution())) setInstitution(storedId(professionalSpecialist.getInstitutionId()));
        if (StringUtils.isBlank(getDepartment())) setDepartment(storedId(professionalSpecialist.getDepartmentId()));
        professionalSpecialist.setInstitutionId(Integer.parseInt(this.getInstitution()));
        professionalSpecialist.setDepartmentId(Integer.parseInt(this.getDepartment()));
        professionalSpecialist.setSalutation(this.getSalutation());
        professionalSpecialist.setHideFromView(this.getHideFromView());
        professionalSpecialist.setEformId(this.getEformId());
    }

    private static String storedId(Integer id) {
        return id == null ? "0" : id.toString();
    }

    String fName;
    String lName;
    String proLetters;
    String address;
    String phone;
    String fax;
    String website;
    String email;
    String specType;
    String transType;
    String specId;
    int whichType;
    String annotation;
    String institution;
    String department;
    String privatePhoneNumber;
    String cellPhoneNumber;
    String pagerNumber;
    String salutation;
    Boolean hideFromView;
    Integer eformId;

    private String referralNo;

    public int getwhichType() {
        return whichType;
    }

    public String getTransType() {
        if (transType == null) transType = new String();
        return transType;
    }

    @StrutsParameter
    public void setTransType(String str) {
        transType = str;
    }

    public String getFirstName() {
        if (fName == null) fName = new String();
        return fName;
    }

    @StrutsParameter
    public void setFirstName(String str) {
        fName = str;
    }

    public String getLastName() {
        if (lName == null) lName = new String();
        return lName;
    }

    @StrutsParameter
    public void setLastName(String str) {
        lName = str;
    }

    public String getProLetters() {
        if (proLetters == null) proLetters = new String();
        return proLetters;
    }

    @StrutsParameter
    public void setProLetters(String str) {
        proLetters = str;
    }

    public String getAddress() {
        if (address == null) address = new String();
        return address;
    }

    @StrutsParameter
    public void setAddress(String str) {
        address = str;
    }

    public String getPhone() {
        if (phone == null) phone = new String();
        return phone;
    }

    @StrutsParameter
    public void setPhone(String str) {
        phone = str;
    }

    public String getFax() {
        if (fax == null) fax = new String();
        return fax;
    }

    @StrutsParameter
    public void setFax(String str) {
        fax = str;
    }

    public String getWebsite() {
        if (website == null) website = new String();
        return website;
    }

    @StrutsParameter
    public void setWebsite(String str) {
        website = str;
    }

    public String getEmail() {
        if (email == null) email = new String();
        return email;
    }

    @StrutsParameter
    public void setEmail(String str) {
        email = str;
    }

    public String getSpecType() {
        if (specType == null) specType = new String();
        return specType;
    }

    @StrutsParameter
    public void setSpecType(String str) {
        specType = str;
    }

    public String getSpecId() {
        if (specId == null) specId = new String();
        return specId;
    }

    @StrutsParameter
    public void setSpecId(String str) {
        specId = str;
    }

    public void reset() {
        resetForm();
    }

    public void resetForm() {
        fName = null;
        lName = null;
        proLetters = null;
        address = null;
        phone = null;
        fax = null;
        website = null;
        email = null;
        specType = null;
        transType = null;
        specId = null;
        annotation = null;
        referralNo = null;
        privatePhoneNumber = null;
        cellPhoneNumber = null;
        pagerNumber = null;
        salutation = null;
        whichType = 0;
    }

    /**
     * Returns the whichType.
     *
     * @return int
     */
    public int getWhichType() {
        return whichType;
    }

    /**
     * Sets the whichType.
     *
     * @param whichType The whichType to set
     */
    @StrutsParameter
    public void setWhichType(int whichType) {
        this.whichType = whichType;
    }

    public String getAnnotation() {
        return annotation;
    }

    @StrutsParameter
    public void setAnnotation(String annotation) {
        this.annotation = annotation;
    }

    @StrutsParameter
    public void setReferralNo(String referralNo) {
        this.referralNo = referralNo;
    }

    public String getReferralNo() {
        return referralNo;
    }

    public String getInstitution() {
        return institution;
    }

    @StrutsParameter
    public void setInstitution(String institution) {
        this.institution = institution;
    }

    public String getDepartment() {
        return department;
    }

    @StrutsParameter
    public void setDepartment(String department) {
        this.department = department;
    }

    public String getPrivatePhoneNumber() {
        return privatePhoneNumber;
    }

    @StrutsParameter
    public void setPrivatePhoneNumber(String privatePhoneNumber) {
        this.privatePhoneNumber = privatePhoneNumber;
    }

    public String getCellPhoneNumber() {
        return cellPhoneNumber;
    }

    @StrutsParameter
    public void setCellPhoneNumber(String cellPhoneNumber) {
        this.cellPhoneNumber = cellPhoneNumber;
    }

    public String getPagerNumber() {
        return pagerNumber;
    }

    @StrutsParameter
    public void setPagerNumber(String pagerNumber) {
        this.pagerNumber = pagerNumber;
    }

    public String getSalutation() {
        return salutation;
    }

    @StrutsParameter
    public void setSalutation(String salutation) {
        this.salutation = salutation;
    }

    public Boolean getHideFromView() {
        return hideFromView;
    }

    @StrutsParameter
    public void setHideFromView(Boolean hideFromView) {
        this.hideFromView = hideFromView;
    }

    public Integer getEformId() {
        return eformId;
    }

    @StrutsParameter
    public void setEformId(Integer eformId) {
        this.eformId = eformId;
    }

}
