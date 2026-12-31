/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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

import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.carlos.billing.CA.model.BillingInr;
import io.github.carlos_emr.carlos.billings.ca.on.service.InrBatchBillingService.SelectedRow;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard.Scope;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;

/** What a batch of INR bills needs: an invented row and the submission of the page. */
final class InrRowFixture {

    private InrRowFixture() {
    }

    /** The submission of a page that was just shown. */
    static FormSubmissionGuard.Claim claim() {
        MockHttpSession session = new MockHttpSession();
        String token = FormSubmissionGuard.issue(session, Scope.INR_BATCH, null);
        return FormSubmissionGuard.attempt(session, token, Scope.INR_BATCH, null, 0).claim();
    }

    /** A row that is ready to be billed, and its patient. */
    static SelectedRow row() {
        BillingInr inr = new BillingInr();
        inr.setId(7);
        inr.setDemographicNo(101);
        inr.setDemographicName("FAKE, Jane");
        inr.setProviderNo("999997");
        inr.setProviderOhipNo("123456");
        inr.setProviderRmaNo("RMA1");
        inr.setDiagnosticCode("401");
        inr.setServiceCode("G271A");
        inr.setServiceDesc("INR management");
        inr.setBillingAmount("33.70");
        inr.setBillingUnit("1");
        inr.setStatus("O");
        Demographic patient = new Demographic();
        patient.setDemographicNo(101);
        patient.setHin("9876543225");
        patient.setVer("AB");
        patient.setHcType("ON");
        patient.setSex("F");
        patient.setYearOfBirth("1985");
        patient.setMonthOfBirth("06");
        patient.setDateOfBirth("15");
        return new SelectedRow(inr, patient);
    }
}
