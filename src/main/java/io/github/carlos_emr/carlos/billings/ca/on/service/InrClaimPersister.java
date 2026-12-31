/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.billing.CA.model.BillingInr;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingClaimHeaderDto;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingClaimItemDto;
import io.github.carlos_emr.carlos.billings.ca.on.service.InrBatchBillingService.SelectedRow;
import io.github.carlos_emr.carlos.billings.ca.on.support.BillingOnConstants;
import io.github.carlos_emr.carlos.commn.model.Demographic;

/**
 * Stores the bill of an INR row as a claim for the Ministry.
 *
 * @since 2026-12-29
 */
@Service
public class InrClaimPersister {

    private static final DateTimeFormatter UPDATED_AT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final BillingOnClaimPersister claims;

    public InrClaimPersister(BillingOnClaimPersister claims) {
        this.claims = claims;
    }

    /** @param clinicRefCode the number of the place where the patient was seen */
    public void persist(SelectedRow row, LocalDate serviceDate, String clinicNo, String clinicRefCode,
                        String creator) {
        BillingInr inr = row.billing();
        Demographic patient = row.demographic();
        int claimNo = claims.addOneClaimHeaderRecord(new BillingClaimHeaderDto()
                .withTransactionId(BillingOnConstants.CLAIMHEADER1_TRANSACTIONIDENTIFIER)
                .withRecordId(BillingOnConstants.CLAIMHEADER1_REORDIDENTIFICATION)
                .withHin(patient.getHin())
                .withVer(patient.getVer())
                .withDob(patient.getYearOfBirth() + patient.getMonthOfBirth() + patient.getDateOfBirth())
                .withPayProgram("ON".equals(patient.getHcType()) ? "HCP" : "RMB")
                .withPayee(BillingOnConstants.CLAIMHEADER1_PAYEE)
                .withReferralNumber("")
                .withFacilityNumber(clinicRefCode)
                .withAdmissionDate("")
                .withReferringLabNumber("")
                .withManualReview("")
                .withLocation(clinicNo)
                .withDemographicNo(patient.getDemographicNo().toString())
                // "null" for a row without a provider: the column must not be empty.
                .withProviderNo(String.valueOf(inr.getProviderNo()))
                .withAppointmentNo("0")
                .withDemographicName(inr.getDemographicName())
                .withSex(patient.getSex())
                .withProvince(patient.getHcType())
                .withBillingDate(serviceDate.toString())
                .withBillingTime("00:00:00")
                .withUpdateDateTime(LocalDateTime.now(ZoneId.systemDefault()).format(UPDATED_AT))
                .withTotal(inr.getBillingAmount())
                .withPaid("")
                .withStatus("O")
                .withComment("")
                .withVisitType("00")
                .withProviderOhipNo(inr.getProviderOhipNo())
                .withProviderRmaNo(inr.getProviderRmaNo())
                .withAppointmentProviderNo("")
                .withAssistantProviderNo("")
                .withCreator(creator));
        // Not List.of(...) alone: addItemRecord writes the number of the stored line back into the list.
        claims.addItemRecord(new ArrayList<>(List.of(new BillingClaimItemDto()
                .withTransactionId(BillingOnConstants.ITEM_TRANSACTIONIDENTIFIER)
                .withRecordId(BillingOnConstants.ITEM_REORDIDENTIFICATION)
                .withServiceCode(inr.getServiceCode())
                .withFee(inr.getBillingAmount())
                .withServiceNumber(inr.getBillingUnit())
                .withServiceDate(serviceDate.toString())
                .withDx(inr.getDiagnosticCode())
                .withDx1("")
                .withDx2("")
                .withStatus("O"))), claimNo);
    }
}
