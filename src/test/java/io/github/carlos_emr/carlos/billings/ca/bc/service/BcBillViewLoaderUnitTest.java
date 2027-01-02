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
 * Modifications by CARLOS Contributors, 2026: rewritten from BillingView2ActionUnitTest.java.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillRecipientsDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.BillRecipients;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillViewModel;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillViewModel.Diagnosis;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillViewModel.Line;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillViewModel.Names;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillViewModel.Recipient;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Invoice 101 of patient 1101 with the claim lines 9001 and 9002, and invoice 102 of the same receipt.
 *
 * @since 2026-12-31
 */
@DisplayName("A stored BC bill for its pages")
@Tag("unit")
@Tag("billing")
class BcBillViewLoaderUnitTest {

    private static final int PATIENT = 1101;

    private final BillingDao invoices = mock(BillingDao.class);
    private final BcBillLineLoader lines = mock(BcBillLineLoader.class);
    private final BillRecipientsDao recipients = mock(BillRecipientsDao.class);
    private final BcClaimNoteService notes = mock(BcClaimNoteService.class);
    private final BillingPreferencesService preferences = mock(BillingPreferencesService.class);
    private final DemographicManager patients = mock(DemographicManager.class);
    private final BcBillTextLoader texts = mock(BcBillTextLoader.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final BcBillViewLoader loader =
            new BcBillViewLoader(invoices, lines, recipients, notes, preferences, patients, texts);
    private final Billing invoice = new Billing();
    private final Demographic patient = new Demographic();

    @BeforeEach
    void store() {
        invoice.setDemographicNo(PATIENT);
        invoice.setApptProviderNo("111");
        invoice.setProviderNo("222");
        invoice.setCreator("333");
        invoice.setBillingDate(new Date(0));
        patient.setDemographicNo(PATIENT);
        patient.setFirstName("FAKE-First");
        patient.setLastName("FAKE-Lastname");
        patient.setAddress("1 FAKE Street");
        patient.setCity("Victoria");
        patient.setProvince("CA-BC");
        patient.setPostal("V8W 1A1");
        when(patients.getDemographic(user, PATIENT)).thenReturn(patient);
        when(invoices.findBillings(101)).thenReturn(List.of(new Object[] {claim(9001), invoice},
                new Object[] {claim(9002), invoice}));
        when(lines.ofInvoice(101)).thenReturn(List.of(line(9001, 101, 20.10), line(9002, 101, 30.20)));
        when(lines.ofInvoice(102)).thenReturn(List.of(line(9003, 102, 0.05)));
        when(texts.practitioner(any())).thenReturn("");
        when(texts.diagnosis(any())).thenReturn("");
    }

    private static Billingmaster claim(int number) {
        Billingmaster claim = new Billingmaster();
        claim.setBillingmasterNo(number);
        claim.setBillingNo(101);
        claim.setDxCode1("250");
        claim.setDxCode2("401");
        return claim;
    }

    private static Line line(int claim, int invoice, double amount) {
        return new Line(claim, invoice, "00110", "FAKE CONSULTATION", 1, amount);
    }

    private BcBillViewModel load(Integer... numbers) {
        return loader.load(user, List.of(numbers)).orElseThrow();
    }

    /** A private bill is stored as one invoice for each service, and "Update Invoice" has to name them all again. */
    @Test
    void shouldAddTheLinesOfAllInvoices_whenTheReceiptCombinesSeveral() {
        BcBillViewModel receipt = load(101, 102);

        assertThat(receipt.numbers()).containsExactly(101, 102);
        assertThat(receipt.lines()).extracting(Line::claim).containsExactly(9001, 9002, 9003);
        assertThat(receipt.shownTotal()).isEqualTo("50.35");
        assertThat(receipt.invoice()).isSameAs(invoice);
    }

    @Test
    void shouldTakeNotesAndDiagnoses_fromTheLastClaimOfTheInvoice() {
        when(notes.forTheClinic(9002)).thenReturn("Paid by cheque");
        when(notes.toMsp(9002)).thenReturn("FAKE correspondence");
        when(texts.diagnosis("250")).thenReturn("FAKE DIABETES");

        BcBillViewModel bill = load(101);

        assertThat(bill.claim().getBillingmasterNo()).isEqualTo(9002);
        assertThat(bill.note()).isEqualTo("Paid by cheque");
        assertThat(bill.noteToMsp()).isEqualTo("FAKE correspondence");
        assertThat(bill.names().diagnoses()).containsExactly(new Diagnosis("250", "FAKE DIABETES"),
                new Diagnosis("401", ""), new Diagnosis("", ""));
    }

    @Test
    void shouldNameEachPerson_byTheirPartInTheBill() {
        when(texts.practitioner("111")).thenReturn("FAKE, Practitioner");
        when(texts.practitioner("222")).thenReturn("FAKE, Biller");
        when(texts.practitioner("333")).thenReturn("FAKE, Creator");
        when(preferences.payeeOfReceipts("222")).thenReturn("FAKE Clinic Ltd.");

        BcBillViewModel bill = load(101);

        assertThat(bill.names()).extracting(Names::practitioner, Names::billingProvider, Names::creator)
                .containsExactly("FAKE, Practitioner", "FAKE, Biller", "FAKE, Creator");
        assertThat(bill.payee()).isEqualTo("FAKE Clinic Ltd.");
    }

    /** The page once showed these boxes empty, and "Update Invoice" then saved the empty values (#6938). */
    @Test
    void shouldSendTheBill_toTheStoredRecipient() {
        BillRecipients stored = new BillRecipients();
        stored.setName("Acme Insurance");
        stored.setAddress("1 Test Street");
        stored.setCity("Victoria");
        // Saved by an earlier version, which took over the code of the province list.
        stored.setProvince("CA-BC");
        stored.setPostal("V8V1A1");
        when(recipients.findByBillingNo(101)).thenReturn(List.of(stored));

        assertThat(load(101).recipient())
                .isEqualTo(new Recipient("Acme Insurance", "1 Test Street", "Victoria", "BC", "V8V1A1"));
    }

    @Test
    void shouldSendTheBill_toThePatientWhenNobodyElseWasEntered() {
        assertThat(load(101).recipient()).isEqualTo(
                new Recipient("FAKE-First FAKE-Lastname", "1 FAKE Street", "Victoria", "BC", "V8W 1A1"));
    }

    @Test
    void shouldShowTheHealthNumberAlone_whenTheCardHasNoVersion() {
        patient.setHin("9000000001");
        patient.setVer(null);
        patient.setHcType("BC");

        assertThat(load(101).healthNumber()).isEqualTo("9000000001");
    }

    @Test
    void shouldFindNothing_forAnUnknownInvoice() {
        assertThat(loader.load(user, List.of(999, 101))).isEmpty();
    }

    @Test
    void shouldFindNothing_whenThePatientIsGone() {
        when(patients.getDemographic(eq(user), eq(PATIENT))).thenReturn(null);

        assertThat(loader.load(user, List.of(101))).isEmpty();
    }
}
