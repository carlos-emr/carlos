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

/**
 * The fields of a request to {@link BillingReProcessBillController}.
 *
 * @since 2026-12-29
 */
public class BillingReProcessBillForm {

    private String billingmasterNo = null;
    private String insurerCode = null;
    private String provider_no = null;
    private String demoNo = null;
    private String dependentNo = null;
    private String afterHours = null;
    private String status = null;
    private String submit = null;
    private String billNumber = null;
    private String locationVisit = null;
    private String anatomicalArea = null;
    private String newProgram = null;
    private String service_code = null;
    private String billing_unit = null;
    private String billing_amount = null;
    private String billingUnit = null;
    private String billingAmount = null;
    private String dx1 = null;
    private String dx2 = null;
    private String dx3 = null;
    private String paymentMode = null;
    private String submissionCode = null;
    private String serviceDate = null;
    private String serviceToDay = null;
    private String serviceLocation = null;
    private String referalPracCD1 = null;
    private String referalPrac1 = null;
    private String referalPracCD2 = null;
    private String referalPrac2 = null;
    private String timeCallRec = null;
    private String startTime = null;
    private String finishTime = null;
    private String correspondenceCode = null;
    private String mvaClaim = null;
    private String shortComment = null;
    private String icbcClaim = null;
    private String facilityNum = null;
    private String facilitySubNum = null;
    private String notes = null;
    private String dependent = null;
    private String messageNotes = null;
    private String debitRequestSeqNum = null;
    private String debitRequestDate = null;
    private String adjAmount;
    private String adjType;

    public String getBillingmasterNo() {
        return billingmasterNo;
    }

    public void setBillingmasterNo(String billingmasterNo) {
        this.billingmasterNo = billingmasterNo;
    }

    public String getInsurerCode() {
        return insurerCode;
    }

    public void setInsurerCode(String insurerCode) {
        this.insurerCode = insurerCode;
    }

    public String getProvider_no() {
        return provider_no;
    }

    public void setProvider_no(String provider_no) {
        this.provider_no = provider_no;
    }

    /** The adjust bill page's billing physician select is named {@code providerNo}. */
    public void setProviderNo(String providerNo) {
        this.provider_no = providerNo;
    }

    public String getDemoNo() {
        return demoNo;
    }

    public void setDemoNo(String demoNo) {
        this.demoNo = demoNo;
    }

    public String getDependentNo() {
        return dependentNo;
    }

    public void setDependentNo(String dependentNo) {
        this.dependentNo = dependentNo;
    }

    public String getAfterHours() {
        return afterHours;
    }

    public void setAfterHours(String afterHours) {
        this.afterHours = afterHours;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getSubmit() {
        return submit;
    }

    public void setSubmit(String submit) {
        this.submit = submit;
    }

    public String getBillNumber() {
        return billNumber;
    }

    public void setBillNumber(String billNumber) {
        this.billNumber = billNumber;
    }

    public String getLocationVisit() {
        return locationVisit;
    }

    public void setLocationVisit(String locationVisit) {
        this.locationVisit = locationVisit;
    }

    public String getAnatomicalArea() {
        return anatomicalArea;
    }

    public void setAnatomicalArea(String anatomicalArea) {
        this.anatomicalArea = anatomicalArea;
    }

    public String getNewProgram() {
        return newProgram;
    }

    public void setNewProgram(String newProgram) {
        this.newProgram = newProgram;
    }

    public String getService_code() {
        return service_code;
    }

    public void setService_code(String service_code) {
        this.service_code = service_code;
    }

    public String getBilling_unit() {
        return billing_unit;
    }

    public void setBilling_unit(String billing_unit) {
        this.billing_unit = billing_unit;
    }

    public String getBilling_amount() {
        return billing_amount;
    }

    public void setBilling_amount(String billing_amount) {
        this.billing_amount = billing_amount;
    }

    public String getBillingUnit() {
        return billingUnit;
    }

    public void setBillingUnit(String billingUnit) {
        this.billingUnit = billingUnit;
    }

    public String getBillingAmount() {
        return billingAmount;
    }

    public void setBillingAmount(String billingAmount) {
        this.billingAmount = billingAmount;
    }

    public String getDx1() {
        return dx1;
    }

    public void setDx1(String dx1) {
        this.dx1 = dx1;
    }

    public String getDx2() {
        return dx2;
    }

    public void setDx2(String dx2) {
        this.dx2 = dx2;
    }

    public String getDx3() {
        return dx3;
    }

    public void setDx3(String dx3) {
        this.dx3 = dx3;
    }

    public String getPaymentMode() {
        return paymentMode;
    }

    public void setPaymentMode(String paymentMode) {
        this.paymentMode = paymentMode;
    }

    public String getSubmissionCode() {
        return submissionCode;
    }

    public void setSubmissionCode(String submissionCode) {
        this.submissionCode = submissionCode;
    }

    public String getServiceDate() {
        return serviceDate;
    }

    public void setServiceDate(String serviceDate) {
        this.serviceDate = serviceDate;
    }

    public String getServiceToDay() {
        return serviceToDay;
    }

    public void setServiceToDay(String serviceToDay) {
        this.serviceToDay = serviceToDay;
    }

    public String getServiceLocation() {
        return serviceLocation;
    }

    public void setServiceLocation(String serviceLocation) {
        this.serviceLocation = serviceLocation;
    }

    public String getReferalPracCD1() {
        return referalPracCD1;
    }

    public void setReferalPracCD1(String referalPracCD1) {
        this.referalPracCD1 = referalPracCD1;
    }

    public String getReferalPrac1() {
        return referalPrac1;
    }

    public void setReferalPrac1(String referalPrac1) {
        this.referalPrac1 = referalPrac1;
    }

    public String getReferalPracCD2() {
        return referalPracCD2;
    }

    public void setReferalPracCD2(String referalPracCD2) {
        this.referalPracCD2 = referalPracCD2;
    }

    public String getReferalPrac2() {
        return referalPrac2;
    }

    public void setReferalPrac2(String referalPrac2) {
        this.referalPrac2 = referalPrac2;
    }

    public String getTimeCallRec() {
        return timeCallRec;
    }

    public void setTimeCallRec(String timeCallRec) {
        this.timeCallRec = timeCallRec;
    }

    public String getStartTime() {
        return startTime;
    }

    public void setStartTime(String startTime) {
        this.startTime = startTime;
    }

    public String getFinishTime() {
        return finishTime;
    }

    public void setFinishTime(String finishTime) {
        this.finishTime = finishTime;
    }

    public String getCorrespondenceCode() {
        return correspondenceCode;
    }

    public void setCorrespondenceCode(String correspondenceCode) {
        this.correspondenceCode = correspondenceCode;
    }

    public String getMvaClaim() {
        return mvaClaim;
    }

    public void setMvaClaim(String mvaClaim) {
        this.mvaClaim = mvaClaim;
    }

    public String getShortComment() {
        return shortComment;
    }

    public void setShortComment(String shortComment) {
        this.shortComment = shortComment;
    }

    public String getIcbcClaim() {
        return icbcClaim;
    }

    public void setIcbcClaim(String icbcClaim) {
        this.icbcClaim = icbcClaim;
    }

    public String getFacilityNum() {
        return facilityNum;
    }

    public void setFacilityNum(String facilityNum) {
        this.facilityNum = facilityNum;
    }

    public String getFacilitySubNum() {
        return facilitySubNum;
    }

    public void setFacilitySubNum(String facilitySubNum) {
        this.facilitySubNum = facilitySubNum;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

    public String getDependent() {
        return dependent;
    }

    public void setDependent(String dependent) {
        this.dependent = dependent;
    }

    public String getMessageNotes() {
        return messageNotes;
    }

    public void setMessageNotes(String messageNotes) {
        this.messageNotes = messageNotes;
    }

    public String getDebitRequestSeqNum() {
        return debitRequestSeqNum;
    }

    public void setDebitRequestSeqNum(String debitRequestSeqNum) {
        this.debitRequestSeqNum = debitRequestSeqNum;
    }

    public String getDebitRequestDate() {
        return debitRequestDate;
    }

    public void setDebitRequestDate(String debitRequestDate) {
        this.debitRequestDate = debitRequestDate;
    }

    public String getAdjAmount() {
        return adjAmount;
    }

    public void setAdjAmount(String adjAmount) {
        this.adjAmount = adjAmount;
    }

    public String getAdjType() {
        return adjType;
    }

    public void setAdjType(String adjType) {
        this.adjType = adjType;
    }
}
