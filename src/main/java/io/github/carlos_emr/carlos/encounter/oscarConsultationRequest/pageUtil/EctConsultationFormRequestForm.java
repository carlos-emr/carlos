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


package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import org.apache.commons.lang3.StringUtils;

/**
 * The fields of a request to {@link EctConsultationFormRequestController}.
 *
 * @since 2026-12-29
 */
public class EctConsultationFormRequestForm {

    private String allergies;
    private String appointmentDate;
    private String appointmentHour;
    private String appointmentMinute;
    private String appointmentNotes;
    private String appointmentPm;
    private String appointmentTime;
    private String clinicalInformation;
    private String concurrentProblems;
    private String currentMedications;
    private String demographicNo;

    // Patient Will Book Field, can be either "1" or "0"
    private String patientWillBook;

    private String providerNo;
    private String reasonForConsultation;
    private String referalDate;
    private String requestId;
    private String sendTo;
    private String service;
    private String specialist;
    private String status;
    private String submission;
    private String urgency;

    //multi-site
    private String siteName;

    private String signatureImg;
    private String patientFirstName;
    private String patientLastName;
    private String patientAddress;
    private String patientPhone;
    private String patientWPhone;
    private String patientCellPhone;
    private String patientEmail;
    private String patientDOB;
    private String patientSex;
    private String patientHealthNum;
    private String patientHealthCardVersionCode;
    private String patientHealthCardType;
    private String patientAge;
    private String providerName;
    private String professionalSpecialistName;
    private String professionalSpecialistPhone;
    private String professionalSpecialistAddress;
    private String followUpDate;
    private boolean eReferral = false;
    private String eReferralService = "";
    private String eReferralId = null;
    private Integer hl7TextMessageId;
    private String letterheadName;
    private String letterheadAddress;
    private String letterheadPhone;
    private String letterheadFax;
    private Integer fdid;
    private String source;
    private String appointmentInstructions;
    private String appointmentInstructionsLabel;
    private String[] docNo;
    private String[] labNo;
	private String[] formNo;
	private String[] eFormNo;
	private String[] hrmNo;
	private String faxAccount;

    public String getProfessionalSpecialistName() {
        return professionalSpecialistName;
    }

    public void setProfessionalSpecialistName(String professionalSpecialistName) {
        this.professionalSpecialistName = professionalSpecialistName;
    }

    public String getProfessionalSpecialistPhone() {
        return professionalSpecialistPhone;
    }

    public void setProfessionalSpecialistPhone(String professionalSpecialistPhone) {
        this.professionalSpecialistPhone = professionalSpecialistPhone;
    }

    public String getProfessionalSpecialistAddress() {
        return professionalSpecialistAddress;
    }

    public void setProfessionalSpecialistAddress(String professionalSpecialistAddress) {
        this.professionalSpecialistAddress = professionalSpecialistAddress;
    }

    public boolean iseReferral() {
        return eReferral;
    }

    public void seteReferral(boolean eReferral) {
        this.eReferral = eReferral;
    }

    public String geteReferralService() {
        return eReferralService;
    }

    public void seteReferralService(String eReferralService) {
        this.eReferralService = eReferralService;
    }

    public String geteReferralId() {
        return eReferralId;
    }

    public void seteReferralId(String eReferralId) {
        this.eReferralId = eReferralId;
    }

    public String getProviderName() {
        return providerName;
    }

    public void setProviderName(String providerName) {
        this.providerName = providerName;
    }

    public String getPatientAge() {
        return patientAge;
    }

    public void setPatientAge(String patientAge) {
        this.patientAge = patientAge;
    }

    public String getAllergies() {
        return (StringUtils.trimToEmpty(allergies));
    }

    public String getAppointmentDate() {
        return (StringUtils.trimToEmpty(appointmentDate));
    }

    public String getAppointmentHour() {
        return (StringUtils.trimToEmpty(appointmentHour));
    }

    public String getAppointmentMinute() {
        return (StringUtils.trimToEmpty(appointmentMinute));
    }

    public String getAppointmentNotes() {
        return (StringUtils.trimToEmpty(appointmentNotes));
    }

    public String getAppointmentPm() {
        return (StringUtils.trimToEmpty(appointmentPm));
    }

    public String getAppointmentTime() {
        return appointmentTime;
    }

    public String getClinicalInformation() {
        return (StringUtils.trimToEmpty(clinicalInformation));
    }

    public String getConcurrentProblems() {
        return (StringUtils.trimToEmpty(concurrentProblems));
    }

    public String getCurrentMedications() {
        return (StringUtils.trimToEmpty(currentMedications));
    }

    public String getDemographicNo() {
        return (StringUtils.trimToEmpty(demographicNo));
    }

    public String getPatientWillBook() {
        return patientWillBook;
    }

    public String getProviderNo() {
        return (StringUtils.trimToEmpty(providerNo));
    }

    public String getReasonForConsultation() {
        return (StringUtils.trimToEmpty(reasonForConsultation));
    }

    public String getReferalDate() {
        return (StringUtils.trimToEmpty(referalDate));
    }

    public String getRequestId() {
        return (StringUtils.trimToEmpty(requestId));
    }

    public String getSendTo() {
        return (StringUtils.trimToEmpty(sendTo));
    }

    public String getService() {
        return (StringUtils.trimToEmpty(service));
    }

    public String getSpecialist() {
        return (StringUtils.trimToEmpty(specialist));
    }

    public String getStatus() {
        return (StringUtils.trimToEmpty(status));
    }

    public String getSubmission() {
        return (StringUtils.trimToEmpty(submission));
    }

    public String getUrgency() {
        return (StringUtils.trimToEmpty(urgency));
    }

    public void setAllergies(String str) {
        allergies = str;
    }

    public void setAppointmentDate(String str) {
        appointmentDate = str;
    }

    public void setAppointmentHour(String str) {
        appointmentHour = str;
    }

    public void setAppointmentMinute(String str) {
        appointmentMinute = str;
    }

    public void setAppointmentNotes(String str) {
        appointmentNotes = str;
    }

    public void setAppointmentPm(String str) {
        appointmentPm = str;
    }

    public void setAppointmentTime(String str) {
        appointmentTime = str;
    }

    public void setClinicalInformation(String str) {
        clinicalInformation = str;
    }

    public void setConcurrentProblems(String str) {
        concurrentProblems = str;
    }

    public void setCurrentMedications(String str) {
        currentMedications = str;
    }

    public void setDemographicNo(String str) {
        demographicNo = str;
    }

    public void setPatientWillBook(String str) {
        this.patientWillBook = str;
    }

    public void setProviderNo(String str) {
        providerNo = str;
    }

    public void setReasonForConsultation(String str) {
        reasonForConsultation = str;
    }

    public void setReferalDate(String str) {
        referalDate = str;
    }

    public void setRequestId(String str) {
        requestId = str;
    }

    public void setSendTo(String str) {
        sendTo = str;
    }

    public void setService(String str) {
        service = str;
    }

    public void setSpecialist(String str) {
        specialist = str;
    }

    public void setStatus(String str) {
        status = str;
    }

    public void setSubmission(String str) {
        submission = str;
    }

    public void setUrgency(String str) {
        urgency = str;
    }

    public String getPatientName() {
        return (StringUtils.trimToEmpty(patientLastName + ", " + patientFirstName));
    }

    public String getPatientAddress() {
        return patientAddress;
    }

    public void setPatientAddress(String patientAddress) {
        this.patientAddress = patientAddress;
    }

    public String getPatientPhone() {
        return patientPhone;
    }

    public void setPatientPhone(String patientPhone) {
        this.patientPhone = patientPhone;
    }

    public String getPatientWPhone() {
        return patientWPhone;
    }

    public void setPatientWPhone(String patientWPhone) {
        this.patientWPhone = patientWPhone;
    }

    public String getPatientCellPhone() {
        return patientCellPhone;
    }

    public void setPatientCellPhone(String patientCellPhone) {
        this.patientCellPhone = patientCellPhone;
    }

    public void setPatientEmail(String patientEmail) {
        this.patientEmail = patientEmail;
    }

    public String getPatientEmail() {
        return patientEmail;
    }

    public String getPatientDOB() {
        return patientDOB;
    }

    public void setPatientDOB(String patientDOB) {
        this.patientDOB = patientDOB;
    }

    public String getPatientSex() {
        return patientSex;
    }

    public void setPatientSex(String patientSex) {
        this.patientSex = patientSex;
    }

    public String getPatientHealthNum() {
        return patientHealthNum;
    }

    public void setPatientHealthNum(String patientHealthNum) {
        this.patientHealthNum = patientHealthNum;
    }

    public String getPatientHealthCardVersionCode() {
        return patientHealthCardVersionCode;
    }

    public void setPatientHealthCardVersionCode(String patientHealthCardVersionCode) {
        this.patientHealthCardVersionCode = patientHealthCardVersionCode;
    }

    public String getPatientHealthCardType() {
        return patientHealthCardType;
    }

    public void setPatientHealthCardType(String patientHealthCardType) {
        this.patientHealthCardType = patientHealthCardType;
    }

    public Integer getHl7TextMessageId() {
        return hl7TextMessageId;
    }

    public void setHl7TextMessageId(Integer hl7TextMessageId) {
        this.hl7TextMessageId = hl7TextMessageId;
    }

    public String getPatientFirstName() {
        return patientFirstName;
    }

    public void setPatientFirstName(String patientFirstName) {
        this.patientFirstName = patientFirstName;
    }

    public String getPatientLastName() {
        return patientLastName;
    }

    public void setPatientLastName(String patientLastName) {
        this.patientLastName = patientLastName;
    }

    /**
     * Returns the follow-up date for the consultation request.
     *
     * @return String the follow-up date in yyyy-MM-dd or yyyy/MM/dd format
     */
    public String getFollowUpDate() {
        return followUpDate;
    }

    /**
     * Sets the follow-up date for the consultation request.
     *
     * @param followUpDate String the follow-up date in yyyy-MM-dd or yyyy/MM/dd format
     */
    public void setFollowUpDate(String followUpDate) {
        this.followUpDate = followUpDate;
    }

    public String getSiteName() {
        if (siteName == null) {
            siteName = new String();
        }
        return siteName;
    }

    public void setSiteName(String str) {
        this.siteName = str;
    }

    public String getSignatureImg() {
        return signatureImg;
    }

    public void setSignatureImg(String signatureImg) {
        this.signatureImg = signatureImg;
    }

    public String getLetterheadName() {
        return letterheadName;
    }

    public void setLetterheadName(String letterheadName) {
        this.letterheadName = letterheadName;
    }

    public String getLetterheadAddress() {
        return letterheadAddress;
    }

    public void setLetterheadAddress(String letterheadAddress) {
        this.letterheadAddress = letterheadAddress;
    }

    public String getLetterheadPhone() {
        return letterheadPhone;
    }

    public void setLetterheadPhone(String letterheadPhone) {
        this.letterheadPhone = letterheadPhone;
    }

    public String getLetterheadFax() {
        return letterheadFax;
    }

    public void setLetterheadFax(String letterheadFax) {
        this.letterheadFax = letterheadFax;
    }

    public Integer getFdid() {
        return fdid;
    }

    public void setFdid(Integer fdid) {
        this.fdid = fdid;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public String getAppointmentInstructions() {
        return appointmentInstructions;
    }

    public void setAppointmentInstructions(String appointmentInstructions) {
        this.appointmentInstructions = appointmentInstructions;
    }

    public String getAppointmentInstructionsLabel() {
        return appointmentInstructionsLabel;
    }

    public void setAppointmentInstructionsLabel(String appointmentInstructionsLabel) {
        this.appointmentInstructionsLabel = appointmentInstructionsLabel;
    }

    public String[] getDocNo() {
        if (docNo == null) {
            return new String[]{};
        }
        return docNo;
    }

    public void setDocNo(String[] docNo) {
        this.docNo = docNo;
    }

    public String[] getLabNo() {
        if (labNo == null) {
            return new String[]{};
        }
        return labNo;
    }

    public void setLabNo(String[] labNo) {
        this.labNo = labNo;
    }

    public String[] getFormNo() {
        if (formNo == null) {
            return new String[]{};
        }
        return formNo;
    }

    public void setFormNo(String[] formNo) {
        this.formNo = formNo;
    }

    public String[] geteFormNo() {
        if (eFormNo == null) {
            return new String[]{};
        }
        return eFormNo;
    }

    public void seteFormNo(String[] eFormNo) {
        this.eFormNo = eFormNo;
    }

	public String[] getHrmNo() {
		if (hrmNo == null) {
			return new String[]{};
		}
		return hrmNo;
	}

	public void setHrmNo(String[] hrmNo) {
		this.hrmNo = hrmNo;
	}

	public String getFaxAccount() {
		return faxAccount;
	}

	public void setFaxAccount(String faxAccount) {
		this.faxAccount = faxAccount;
	}
}
