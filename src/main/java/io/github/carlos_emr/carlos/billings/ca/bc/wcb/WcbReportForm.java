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
 * Modifications by CARLOS Contributors, 2026: rewritten from WcbFormForm.java and WcbFormController.java.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.wcb;

import java.util.Date;
import java.util.Objects;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import org.springframework.web.bind.annotation.BindParam;

import io.github.carlos_emr.Misc;
import io.github.carlos_emr.carlos.app.mvc.form.WholeNumber;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

/**
 * What the page of the physician's report to WorkSafeBC sends. An answer that a sender leaves out is the one that a new
 * report starts with. The texts go into one line of the claim each, so a line break in them becomes a blank.
 *
 * @param savedReport the number of a report that is open to read; nothing is saved then
 * @param physician   who bills the visit
 * @param formNeeded  {@code 1} if the box is ticked
 */
public record WcbReportForm(@NotNull @BindParam("demographic_no") Integer demographicNo,
                            @Pattern(regexp = "0?") @BindParam("wcbFormId") String savedReport,
                            @BindParam("providerNo") String physician, String formNeeded,
                            @BindParam("w_reporttype") String reportType, @BindParam("w_fname") String firstName,
                            @BindParam("w_lname") String lastName, @BindParam("w_mname") String middleName,
                            @BindParam("w_gender") String gender, @BindParam("w_dob") String dateOfBirth,
                            @BindParam("w_doi") String dateOfInjury, @BindParam("w_address") String address,
                            @BindParam("w_city") String city, @BindParam("w_postal") String postalCode, @BindParam("w_area") String area,
                            @BindParam("w_phone") String phone, @BindParam("w_phn") String healthNumber,
                            @BindParam("w_empname") String employerName, @BindParam("w_emparea") String employerArea,
                            @BindParam("w_empphone") String employerPhone, @BindParam("w_wcbno") String claimNumber,
                            @BindParam("w_opaddress") String operationAddress, @BindParam("w_opcity") String operationCity,
                            @BindParam("w_rphysician") String regularPhysician, @WholeNumber @BindParam("w_duration") String duration,
                            @BindParam("w_ftreatment") String firstTreatment, @BindParam("w_problem") String problem,
                            @BindParam("w_servicedate") String serviceDate, @BindParam("w_diagnosis") String diagnosis,
                            @BindParam("w_icd9") String diagnosisCode, @BindParam("w_bp") String bodyPart,
                            @BindParam("w_side") String side, @BindParam("w_noi") String natureOfInjury,
                            @BindParam("w_work") String disabled, @BindParam("w_workdate") String disabledSince,
                            @BindParam("w_clinicinfo") String clinicalInformation, @BindParam("w_capability") String capable,
                            @BindParam("w_capreason") String restrictions, @BindParam("w_estimate") String estimate,
                            @BindParam("w_rehab") String rehabilitation, @BindParam("w_rehabtype") String rehabilitationType,
                            @BindParam("w_estimatedate") String estimateDate, @BindParam("w_tofollow") String followUp,
                            @BindParam("w_payeeno") String payeeNumber, @BindParam("w_pracno") String practitionerNumber,
                            @BindParam("w_wcbadvisor") String advisor, @BindParam("w_feeitem") String feeItem,
                            @BindParam("w_extrafeeitem") String extraFeeItem, @BindParam("w_servicelocation") String serviceLocation) {

    public WcbReportForm {
        reportType = Objects.requireNonNullElse(reportType, "F");
        regularPhysician = Objects.requireNonNullElse(regularPhysician, "Y");
        duration = Objects.requireNonNullElse(duration, "1");
        firstTreatment = Misc.stripLineBreaks(firstTreatment);
        problem = Misc.stripLineBreaks(problem);
        diagnosis = Misc.stripLineBreaks(diagnosis);
        disabled = Objects.requireNonNullElse(disabled, "Y");
        clinicalInformation = Misc.stripLineBreaks(clinicalInformation);
        capable = Objects.requireNonNullElse(capable, "Y");
        restrictions = Misc.stripLineBreaks(restrictions);
        estimate = Objects.requireNonNullElse(estimate, "0");
        rehabilitation = Objects.requireNonNullElse(rehabilitation, "N");
        followUp = Objects.requireNonNullElse(followUp, "N");
        advisor = Objects.requireNonNullElse(advisor, "N");
    }

    /** Writes the answers into a report. */
    void fill(WCB report) {
        report.setDemographic_no(demographicNo);
        report.setFormNeeded("1".equals(formNeeded) ? 1 : 0);
        report.setW_reporttype(reportType);
        report.setW_fname(firstName);
        report.setW_lname(lastName);
        report.setW_mname(middleName);
        report.setW_gender(gender);
        report.setW_dob(day(dateOfBirth));
        report.setW_doi(day(dateOfInjury));
        report.setW_address(address);
        report.setW_city(city);
        report.setW_postal(postalCode);
        report.setW_area(area);
        report.setW_phone(phone);
        report.setW_phn(healthNumber);
        report.setW_empname(employerName);
        report.setW_emparea(employerArea);
        report.setW_empphone(employerPhone);
        report.setW_wcbno(claimNumber);
        report.setW_opaddress(operationAddress);
        report.setW_opcity(operationCity);
        report.setW_rphysician(regularPhysician);
        report.setW_duration(Integer.parseInt(duration));
        report.setW_ftreatment(firstTreatment);
        report.setW_problem(problem);
        report.setW_servicedate(day(serviceDate));
        report.setW_diagnosis(diagnosis);
        report.setW_icd9(diagnosisCode);
        report.setW_bp(bodyPart);
        report.setW_side(side);
        report.setW_noi(natureOfInjury);
        report.setW_work(disabled);
        report.setW_workdate(day(disabledSince));
        report.setW_clinicinfo(clinicalInformation);
        report.setW_capability(capable);
        report.setW_capreason(restrictions);
        report.setW_estimate(estimate);
        report.setW_rehab(rehabilitation);
        report.setW_rehabtype(rehabilitationType);
        report.setW_estimatedate(day(estimateDate));
        report.setW_tofollow(followUp);
        report.setW_payeeno(payeeNumber);
        report.setW_pracno(practitionerNumber);
        report.setW_wcbadvisor(advisor);
        report.setW_feeitem(feeItem);
        report.setW_extrafeeitem(extraFeeItem);
        report.setW_servicelocation(serviceLocation);
    }

    /** A date that is not sent at all is stored as the first day there is, one that is no date as none. */
    private static Date day(String text) {
        return UtilDateUtilities.StringToDate(text == null ? "0001-01-01" : text);
    }
}
