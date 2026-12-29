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
package io.github.carlos_emr.carlos.webserv.rest.conversion;

import io.github.carlos_emr.carlos.commn.model.ConsultationResponse;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.to.model.ConsultationResponseTo1;
import org.springframework.stereotype.Component;

@Component
public class ConsultationResponseConverter extends AbstractConverter<ConsultationResponse, ConsultationResponseTo1> {

    /**
     * Applies submitted fields after validating the response's patient and referring doctor.
     * An existing response retains its patient when the demographic object is omitted; a
     * submitted patient cannot move that response or its existing clinical attachments.
     *
     * @param loggedInInfo authenticated caller context
     * @param t submitted response fields
     * @param d existing response, or a new unsaved response
     * @return the updated response
     * @throws IllegalArgumentException if required metadata is missing or ownership changes
     * @throws ConversionException if conversion cannot complete
     */
    public ConsultationResponse getAsDomainObject(LoggedInInfo loggedInInfo, ConsultationResponseTo1 t, ConsultationResponse d) throws ConversionException {
        if (t == null || d == null) throw new IllegalArgumentException("Consultation response is unavailable");
        Integer patient = t.getDemographic() == null ? d.getDemographicNo() : t.getDemographic().getDemographicNo();
        if (patient == null || patient <= 0
                || (d.getId() != null && !patient.equals(d.getDemographicNo()))) {
            throw new IllegalArgumentException("Invalid consultation response patient");
        }
        if (t.getReferringDoctor() == null || t.getReferringDoctor().getId() == null) {
            throw new IllegalArgumentException("Consultation response requires a referring doctor");
        }
        d.setResponseDate(t.getResponseDate());
        d.setReferralDate(t.getReferralDate());
        d.setReferringDocId(t.getReferringDoctor().getId());
        d.setAppointmentDate(t.getAppointmentDate());
        d.setAppointmentTime(t.getAppointmentTime());
        d.setAppointmentNote(t.getAppointmentNote());
        d.setFollowUpDate(t.getFollowUpDate());
        d.setReferralReason(t.getReferralReason());
        d.setExamination(t.getExamination());
        d.setImpression(t.getImpression());
        d.setPlan(t.getPlan());
        d.setClinicalInfo(t.getClinicalInfo());
        d.setCurrentMeds(t.getCurrentMeds());
        d.setConcurrentProblems(t.getConcurrentProblems());
        d.setAllergies(t.getAllergies());
        d.setProviderNo(t.getProviderNo());
        d.setDemographicNo(patient);
        d.setStatus(t.getStatus());
        d.setSendTo(t.getSendTo());
        d.setUrgency(t.getUrgency());
        d.setSignatureImg(t.getSignatureImg());
        d.setLetterheadName(t.getLetterheadName());
        d.setLetterheadAddress(t.getLetterheadAddress());
        d.setLetterheadPhone(t.getLetterheadPhone());
        d.setLetterheadFax(t.getLetterheadFax());

        return d;
    }

    @Override
    public ConsultationResponse getAsDomainObject(LoggedInInfo loggedInInfo, ConsultationResponseTo1 t) throws ConversionException {
        return getAsDomainObject(loggedInInfo, t, new ConsultationResponse());
    }

    @Override
    public ConsultationResponseTo1 getAsTransferObject(LoggedInInfo loggedInInfo, ConsultationResponse d) throws ConversionException {
        ConsultationResponseTo1 t = new ConsultationResponseTo1();

        /* cannot set the following 2 fields from domain object
         * t.setDemographic(...);
         * t.setReferringDoctor(...);
         */
        t.setId(d.getId());
        t.setResponseDate(d.getResponseDate());
        t.setReferralDate(d.getReferralDate());
        t.setAppointmentDate(d.getAppointmentDate());
        t.setAppointmentTime(d.getAppointmentTime());
        t.setAppointmentNote(d.getAppointmentNote());
        t.setFollowUpDate(d.getFollowUpDate());
        t.setReferralReason(d.getReferralReason());
        t.setExamination(d.getExamination());
        t.setImpression(d.getImpression());
        t.setPlan(d.getPlan());
        t.setClinicalInfo(d.getClinicalInfo());
        t.setCurrentMeds(d.getCurrentMeds());
        t.setConcurrentProblems(d.getConcurrentProblems());
        t.setAllergies(d.getAllergies());
        t.setProviderNo(d.getProviderNo());
        t.setStatus(d.getStatus());
        t.setSendTo(d.getSendTo());
        t.setUrgency(d.getUrgency());
        t.setSignatureImg(d.getSignatureImg());
        t.setLetterheadName(d.getLetterheadName());
        t.setLetterheadAddress(d.getLetterheadAddress());
        t.setLetterheadPhone(d.getLetterheadPhone());
        t.setLetterheadFax(d.getLetterheadFax());

        return t;
    }
}
