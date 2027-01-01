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
import java.util.Date;
import java.util.Objects;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.carlos.billing.CA.dao.BillingDetailDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillingDetail;
import io.github.carlos_emr.carlos.billing.CA.model.BillingInr;
import io.github.carlos_emr.carlos.billings.ca.on.service.InrBatchBillingService.SelectedRow;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.util.ConversionUtils;

/**
 * Stores the bill of an INR row in the tables of a clinic that does not use the Ontario billing (isNewONbilling).
 *
 * @since 2026-12-29
 */
@Service
public class InrBillPersister {

    private final BillingDao bills;
    private final BillingDetailDao lines;

    public InrBillPersister(BillingDao bills, BillingDetailDao lines) {
        this.bills = bills;
        this.lines = lines;
    }

    /**
     * @param clinicNo the number of the clinic, as the page sends it
     * @param shownOn  the day on which the page was shown, as it sends it
     * @throws BillingValidationException if the clinic has no number
     */
    @Transactional
    public void persist(SelectedRow row, LocalDate serviceDate, String clinicNo, String clinicRefCode, String creator,
                        String shownOn) {
        BillingInr inr = row.billing();
        Demographic patient = row.demographic();
        Date serviceDay = java.sql.Date.valueOf(serviceDate);
        // These tables have the amount in cents.
        String amount = inr.getBillingAmount().replaceFirst("\\.", "");

        Billing bill = new Billing();
        bill.setClinicNo(number(clinicNo));
        bill.setDemographicNo(inr.getDemographicNo());
        // A row need not have a provider, but a bill must, or the whole batch fails: "null" is what such a bill gets.
        bill.setProviderNo(String.valueOf(inr.getProviderNo()));
        bill.setAppointmentNo(0);
        bill.setOrganizationSpecCode("V03");
        bill.setDemographicName(inr.getDemographicName());
        bill.setHin(Objects.toString(patient.getHin(), "") + Objects.toString(patient.getVer(), ""));
        bill.setUpdateDate(MyDateFormat.getSysDate(shownOn));
        bill.setUpdateTime(ConversionUtils.fromTimeStringNoSeconds("00:00"));
        bill.setBillingDate(serviceDay);
        bill.setBillingTime(ConversionUtils.fromTimeStringNoSeconds("00:00"));
        bill.setClinicRefCode(clinicRefCode);
        bill.setContent("");
        bill.setTotal(amount);
        bill.setStatus("O");
        bill.setDob(patient.getYearOfBirth() + patient.getMonthOfBirth() + patient.getDateOfBirth());
        bill.setVisitDate(serviceDay);
        bill.setVisitType("00");
        bill.setProviderOhipNo(inr.getProviderOhipNo());
        bill.setProviderRmaNo(inr.getProviderRmaNo());
        bill.setApptProviderNo("");
        bill.setAsstProviderNo("");
        bill.setCreator(creator);
        bills.persist(bill);

        BillingDetail line = new BillingDetail();
        // Not looked up by patient and appointment: a patient can have several bills without an appointment.
        line.setBillingNo(bill.getId());
        line.setServiceCode(inr.getServiceCode());
        line.setServiceDesc(inr.getServiceDesc());
        line.setBillingAmount(amount);
        line.setDiagnosticCode(inr.getDiagnosticCode());
        line.setAppointmentDate(serviceDay);
        line.setStatus("O");
        line.setBillingUnit(inr.getBillingUnit());
        lines.persist(line);
    }

    private static int number(String clinicNo) {
        try {
            return Integer.parseInt(clinicNo);
        } catch (NumberFormatException noNumber) {
            throw new BillingValidationException("Missing or invalid numeric field: clinic_no", noNumber);
        }
    }
}
