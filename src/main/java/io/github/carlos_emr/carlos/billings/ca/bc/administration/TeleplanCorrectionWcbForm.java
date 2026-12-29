/**
 * Copyright (c) 2001-2002. Andromedia. All Rights Reserved.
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
 * This software was written for
 * Andromedia, to be provided as
 * part of the OSCAR McMaster
 * EMR System
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.billings.ca.bc.administration;

import io.github.carlos_emr.Misc;

/**
 * The fields of a request to {@link TeleplanCorrectionWcbController}.
 *
 * @since 2026-12-29
 */
public class TeleplanCorrectionWcbForm {

    private String id = "";
    private String demographicNumber = "";
    private String lastName = "";
    private String firstName = "";
    private String yearOfBirth = "";
    private String monthOfBirth = "";
    private String dayOfBirth = "";
    private String address = "";
    private String city = "";
    private String province = "";
    private String postal = "";
    private String hin = "";
    private String practitioner = "";
    private String billingUnit = "";
    private String billingCode = "";
    private String billingAmount = "";
    private String serviceLocation = "";
    private String date = "";
    private String billingNo = "";
    private String dataSeqNo = "";
    private String w_mname = "";
    private String w_gender = "";
    private String w_doi = "";
    private String w_area = "";
    private String w_phone = "";
    private String w_empname = "";
    private String w_emparea = "";
    private String w_empphone = "";
    private String w_wcbno = "";
    private String w_opaddress = "";
    private String w_opcity = "";
    private String w_rphysician = "";
    private String w_duration = "";
    private String w_ftreatment = "";
    private String w_problem = "";
    private String w_servicedate = "";
    private String w_diagnosis = "";
    private String w_side = "";
    private String w_work = "";
    private String w_workdate = "";
    private String w_clinicinfo = "";
    private String w_capability = "";
    private String w_capreason = "";
    private String w_estimate = "";
    private String w_rehab = "";
    private String w_rehabtype = "";
    private String w_tofollow = "";
    private String w_wcbadvisor = "";
    private String w_feeitem = "";
    private String status = "";
    private String formNeeded = "";
    private String providerNo = "";
    private String w_payeeno = "";
    private String w_pracno = "";

    // The earlier JSP omitted unchecked code fields. Keep omitted values, while accepting an
    // explicit edit (including clearing a text field).
    private String legacyReportType;

    private String w_reporttype;
    private String w_icd9;
    private String w_bp;
    private String w_noi;
    private String w_extrafeeitem;
    private String w_estimatedate;
    private String xml_status;
    private String adjType;
    private String adjAmount;

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getDemographicNumber() {
        return demographicNumber;
    }

    public void setDemographicNumber(String demographicNumber) {
        this.demographicNumber = demographicNumber;
    }

    public String getLastName() {
        return lastName;
    }

    public void setLastName(String lastName) {
        this.lastName = lastName;
    }

    public String getFirstName() {
        return firstName;
    }

    public void setFirstName(String firstName) {
        this.firstName = firstName;
    }

    public String getYearOfBirth() {
        return yearOfBirth;
    }

    public void setYearOfBirth(String yearOfBirth) {
        this.yearOfBirth = yearOfBirth;
    }

    public String getMonthOfBirth() {
        return monthOfBirth;
    }

    public void setMonthOfBirth(String monthOfBirth) {
        this.monthOfBirth = monthOfBirth;
    }

    public String getDayOfBirth() {
        return dayOfBirth;
    }

    public void setDayOfBirth(String dayOfBirth) {
        this.dayOfBirth = dayOfBirth;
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

    public String getPostal() {
        return postal;
    }

    public void setPostal(String postal) {
        this.postal = postal;
    }

    public String getHin() {
        return hin;
    }

    public void setHin(String hin) {
        this.hin = hin;
    }

    public String getPractitioner() {
        return practitioner;
    }

    public void setPractitioner(String practitioner) {
        this.practitioner = practitioner;
    }

    public String getBillingUnit() {
        return billingUnit;
    }

    public void setBillingUnit(String billingUnit) {
        this.billingUnit = billingUnit;
    }

    public String getBillingCode() {
        return billingCode;
    }

    public void setBillingCode(String billingCode) {
        this.billingCode = billingCode;
    }

    public String getBillingAmount() {
        return billingAmount;
    }

    public void setBillingAmount(String billingAmount) {
        this.billingAmount = billingAmount;
    }

    public String getServiceLocation() {
        return serviceLocation;
    }

    public void setServiceLocation(String serviceLocation) {
        this.serviceLocation = serviceLocation;
    }

    public String getDate() {
        return date;
    }

    public void setDate(String date) {
        this.date = date;
    }

    public String getBillingNo() {
        return billingNo;
    }

    public void setBillingNo(String billingNo) {
        this.billingNo = billingNo;
    }

    public String getDataSeqNo() {
        return dataSeqNo;
    }

    public void setDataSeqNo(String dataSeqNo) {
        this.dataSeqNo = dataSeqNo;
    }

    // Older correction callers use the original one-t property. Always prefer the
    // current form field, including an explicit clear, regardless of binding order.
    public String getW_reportype() {
        return getW_reporttype();
    }

    public void setW_reportype(String value) {
        legacyReportType = value;
    }

    public String getW_reporttype() {
        return w_reporttype != null ? w_reporttype : legacyReportType;
    }

    public void setW_reporttype(String w_reporttype) {
        this.w_reporttype = w_reporttype;
    }

    public String getW_mname() {
        return w_mname;
    }

    public void setW_mname(String w_mname) {
        this.w_mname = w_mname;
    }

    public String getW_gender() {
        return w_gender;
    }

    public void setW_gender(String w_gender) {
        this.w_gender = w_gender;
    }

    public String getW_doi() {
        return w_doi;
    }

    public void setW_doi(String w_doi) {
        this.w_doi = w_doi;
    }

    public String getW_area() {
        return w_area;
    }

    public void setW_area(String w_area) {
        this.w_area = w_area;
    }

    public String getW_phone() {
        return w_phone;
    }

    public void setW_phone(String w_phone) {
        this.w_phone = w_phone;
    }

    public String getW_empname() {
        return w_empname;
    }

    public void setW_empname(String w_empname) {
        this.w_empname = w_empname;
    }

    public String getW_emparea() {
        return w_emparea;
    }

    public void setW_emparea(String w_emparea) {
        this.w_emparea = w_emparea;
    }

    public String getW_empphone() {
        return w_empphone;
    }

    public void setW_empphone(String w_empphone) {
        this.w_empphone = w_empphone;
    }

    public String getW_wcbno() {
        return w_wcbno;
    }

    public void setW_wcbno(String w_wcbno) {
        this.w_wcbno = w_wcbno;
    }

    public String getW_opaddress() {
        return w_opaddress;
    }

    public void setW_opaddress(String w_opaddress) {
        this.w_opaddress = w_opaddress;
    }

    public String getW_opcity() {
        return w_opcity;
    }

    public void setW_opcity(String w_opcity) {
        this.w_opcity = w_opcity;
    }

    public String getW_rphysician() {
        return w_rphysician;
    }

    public void setW_rphysician(String w_rphysician) {
        this.w_rphysician = w_rphysician;
    }

    public String getW_duration() {
        return w_duration;
    }

    public void setW_duration(String w_duration) {
        this.w_duration = w_duration;
    }

    public String getW_ftreatment() {
        return w_ftreatment;
    }

    public void setW_ftreatment(String w_ftreatment) {
        this.w_ftreatment = Misc.stripLineBreaks(w_ftreatment);
    }

    public String getW_problem() {
        return w_problem;
    }

    public void setW_problem(String w_problem) {
        this.w_problem = Misc.stripLineBreaks(w_problem);
    }

    public String getW_servicedate() {
        return w_servicedate;
    }

    public void setW_servicedate(String w_servicedate) {
        this.w_servicedate = w_servicedate;
    }

    public String getW_diagnosis() {
        return w_diagnosis;
    }

    public void setW_diagnosis(String w_diagnosis) {
        this.w_diagnosis = Misc.stripLineBreaks(w_diagnosis);
    }

    public String getW_icd9() {
        return w_icd9;
    }

    public void setW_icd9(String w_icd9) {
        this.w_icd9 = w_icd9;
    }

    public String getW_bp() {
        return w_bp;
    }

    public void setW_bp(String w_bp) {
        this.w_bp = w_bp;
    }

    public String getW_side() {
        return w_side;
    }

    public void setW_side(String w_side) {
        this.w_side = w_side;
    }

    public String getW_noi() {
        return w_noi;
    }

    public void setW_noi(String w_noi) {
        this.w_noi = w_noi;
    }

    public String getW_work() {
        return w_work;
    }

    public void setW_work(String w_work) {
        this.w_work = w_work;
    }

    public String getW_workdate() {
        return w_workdate;
    }

    public void setW_workdate(String w_workdate) {
        this.w_workdate = w_workdate;
    }

    public String getW_clinicinfo() {
        return w_clinicinfo;
    }

    public void setW_clinicinfo(String w_clinicinfo) {
        this.w_clinicinfo = Misc.stripLineBreaks(w_clinicinfo);
    }

    public String getW_capability() {
        return w_capability;
    }

    public void setW_capability(String w_capability) {
        this.w_capability = w_capability;
    }

    public String getW_capreason() {
        return w_capreason;
    }

    public void setW_capreason(String w_capreason) {
        this.w_capreason = Misc.stripLineBreaks(w_capreason);
    }

    public String getW_estimate() {
        return w_estimate;
    }

    public void setW_estimate(String w_estimate) {
        this.w_estimate = w_estimate;
    }

    public String getW_rehab() {
        return w_rehab;
    }

    public void setW_rehab(String w_rehab) {
        this.w_rehab = w_rehab;
    }

    public String getW_rehabtype() {
        return w_rehabtype;
    }

    public void setW_rehabtype(String w_rehabtype) {
        this.w_rehabtype = w_rehabtype;
    }

    public String getW_estimatedate() {
        return w_estimatedate;
    }

    public void setW_estimatedate(String w_estimatedate) {
        this.w_estimatedate = w_estimatedate;
    }

    public String getW_tofollow() {
        return w_tofollow;
    }

    public void setW_tofollow(String w_tofollow) {
        this.w_tofollow = w_tofollow;
    }

    public String getW_wcbadvisor() {
        return w_wcbadvisor;
    }

    public void setW_wcbadvisor(String w_wcbadvisor) {
        this.w_wcbadvisor = w_wcbadvisor;
    }

    public String getW_feeitem() {
        return w_feeitem;
    }

    public void setW_feeitem(String w_feeitem) {
        this.w_feeitem = w_feeitem;
    }

    public String getW_extrafeeitem() {
        return w_extrafeeitem;
    }

    public void setW_extrafeeitem(String w_extrafeeitem) {
        this.w_extrafeeitem = w_extrafeeitem;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getFormNeeded() {
        return formNeeded;
    }

    public void setFormNeeded(String formNeeded) {
        this.formNeeded = formNeeded;
    }

    public String getProviderNo() {
        return providerNo;
    }

    public void setProviderNo(String providerNo) {
        this.providerNo = providerNo;
    }

    public String getW_payeeno() {
        return w_payeeno;
    }

    public void setW_payeeno(String w_payeeno) {
        this.w_payeeno = w_payeeno;
    }

    public String getW_pracno() {
        return w_pracno;
    }

    public void setW_pracno(String w_pracno) {
        this.w_pracno = w_pracno;
    }

    public String getXml_status() {
        return xml_status;
    }

    public void setXml_status(String xml_status) {
        this.xml_status = xml_status;
    }

    public String getAdjType() {
        return adjType;
    }

    public void setAdjType(String adjType) {
        this.adjType = adjType;
    }

    public String getAdjAmount() {
        return adjAmount;
    }

    public void setAdjAmount(String adjAmount) {
        this.adjAmount = adjAmount;
    }
}
