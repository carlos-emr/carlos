/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.integration.patientportal.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.billings.ca.on.BillingPaymentLedger;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnCorrectionViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnInvoiceTotalsService;
import io.github.carlos_emr.carlos.billings.ca.on.web.UpdateBillingOnCorrection2Action;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONPaymentDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONExt;
import io.github.carlos_emr.carlos.commn.model.BillingONPayment;
import io.github.carlos_emr.carlos.commn.model.PortalPaymentRequest;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalException;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalPaymentRequestDto;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalService;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalStaffContext;
import io.github.carlos_emr.carlos.integration.patientportal.PortalJobAssertionSigner;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.apache.struts2.ServletActionContext;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The money lifecycle of an Ontario portal payment request, end to end through the real
 * {@link PortalPaymentRequestService} and the real {@link BillingOnInvoiceTotalsService} over actual
 * payment-row values, with an in-memory store in place of the table and a scripted portal. One test
 * per finding of the #6430 review (the review's point numbers are in each name's comment): each failed
 * before the fix. Only synthetic invoices; no patient data.
 */
@Tag("unit")
@Tag("patient-portal")
class PortalPaymentRequestScenarioUnitTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-01T15:00:00Z"), ZoneOffset.UTC);
    private static final LocalDate DUE = LocalDate.parse("2026-12-20");
    private static final int INVOICE = 55;
    private static final int PATIENT = 123;
    private static final PatientPortalStaffContext STAFF = new PatientPortalStaffContext("999998", "FAKE Provider",
            Set.of(PatientPortalStaffContext.PERMISSION_PAYMENT_MANAGE));

    /**
     * The table, in memory: the same queries the DAO answers, over rows kept in a map. Also used by
     * {@code PortalPaymentRequestReplaceScenarioUnitTest}.
     */
    static final class MemoryDao extends PortalPaymentRequestDao {
        final Map<Long, PortalPaymentRequest> rows = new TreeMap<>();
        private long next = 1;

        @Override public PortalPaymentRequest find(long id) { return rows.get(id); }
        @Override public PortalPaymentRequest findForUpdate(long id) { return rows.get(id); }
        @Override public void persist(PortalPaymentRequest request) {
            request.setId(next++);
            rows.put(request.getId(), request);
        }
        @Override public List<PortalPaymentRequest> findByBillingNo(int billingNo) {
            List<PortalPaymentRequest> found = new ArrayList<>();
            rows.values().forEach(row -> { if (row.getBillingNo() == billingNo) { found.add(row); } });
            return found.reversed();
        }
        @Override public List<PortalPaymentRequest> findUnsettledForUpdate(int billingNo) {
            return findByBillingNo(billingNo).reversed().stream().filter(row -> unsettled(row)).toList();
        }
        @Override public List<Integer> findBillingNosWithUnsettled(int afterBillingNo, int limit) {
            return rows.values().stream().filter(row -> row.getBillingNo() > afterBillingNo && unsettled(row))
                    .map(PortalPaymentRequest::getBillingNo).distinct().sorted().limit(limit).toList();
        }
        /** The DAO's "unsettled": pending, open, or being replaced after the balance changed. */
        private static boolean unsettled(PortalPaymentRequest row) {
            return PortalPaymentRequest.PENDING.equals(row.getStatus()) || PortalPaymentRequest.OPEN.equals(row.getStatus())
                    || row.needsWithdrawal();
        }
        @Override public List<PortalPaymentRequest> findPaidNotSynced(int billingNo) {
            return rows.values().stream().filter(row -> row.getBillingNo() == billingNo
                    && PortalPaymentRequest.PAID.equals(row.getStatus()) && !row.isPortalSynced()).toList();
        }
        @Override public long lastPaidRequestId() {
            return rows.values().stream().filter(row -> PortalPaymentRequest.PAID.equals(row.getStatus())
                    && !row.isPortalSynced()).mapToLong(PortalPaymentRequest::getId).max().orElse(0);
        }
        @Override public List<PortalPaymentRequest> paidPageAfter(long afterId, long throughId, int limit) {
            return rows.values().stream().filter(row -> row.getId() > afterId && row.getId() <= throughId
                    && PortalPaymentRequest.PAID.equals(row.getStatus()) && !row.isPortalSynced())
                    .limit(limit).toList();
        }
    }

    private final MemoryDao dao = new MemoryDao();
    private final BillingONCHeader1Dao headers = mock(BillingONCHeader1Dao.class);
    private final BillingONPaymentDao payments = mock(BillingONPaymentDao.class);
    private final BillingONExtDao extensions = mock(BillingONExtDao.class);
    private final PatientPortalService portal = mock(PatientPortalService.class);
    private final BillingONCHeader1 invoice = new BillingONCHeader1();
    private final List<BillingONPayment> ledger = new ArrayList<>();
    /** The payment settlement key: CARLOS reports paid requests with it, as itself. Emptied to model no key. */
    private final PortalJobAssertionSigner settlementKey = mock(PortalJobAssertionSigner.class);
    private Optional<PortalJobAssertionSigner> key = Optional.of(settlementKey);
    private PortalPaymentRequestService service;

    @BeforeEach
    void setUp() {
        invoice.setDemographicNo(PATIENT);
        invoice.setTotal(new BigDecimal("100.00"));
        invoice.setPayProgram("PAT");
        invoice.setStatus("P");
        // The service calls find(int); the totals service calls find(Object) with a boxed number.
        when(headers.find(INVOICE)).thenReturn(invoice);
        when(headers.find((Object) Integer.valueOf(INVOICE))).thenReturn(invoice);
        when(headers.findForUpdate(INVOICE)).thenReturn(invoice);
        when(payments.find3rdPartyPaymentsByBillingNoWithExtItems(INVOICE)).thenAnswer(call -> List.copyOf(ledger));
        when(extensions.getAccountVal(INVOICE, BillingONExtDao.KEY_GST)).thenReturn(BigDecimal.ZERO);
        BillingOnInvoiceTotalsService totals = new BillingOnInvoiceTotalsService(headers, payments);
        service = new PortalPaymentRequestService(dao, headers, totals, extensions,
                new TransactionTemplate(mock(PlatformTransactionManager.class)), () -> portal, CLOCK, () -> key);
        when(portal.createPaymentRequest(eq(PATIENT), any(), same(STAFF))).thenAnswer(call -> {
            var wire = call.<io.github.carlos_emr.carlos.integration.patientportal.PatientPortalPaymentRequestRequest>getArgument(1);
            return confirmation(100L + dao.rows.size(), wire.amountCents(), wire.dueOn(), "sent", true);
        });
    }

    private static PatientPortalPaymentRequestDto.Creation confirmation(long id, long cents, LocalDate due,
            String state, boolean created) {
        return new PatientPortalPaymentRequestDto.Creation(new PatientPortalPaymentRequestDto(id, PATIENT, "ref",
                "uninsured_service", "clinic_instructions", "CAD", cents, 0, due, state, "FAKE staff",
                CLOCK.instant(), CLOCK.instant().plus(java.time.Duration.ofDays(90)), null, null, null, null), created);
    }

    /** One third-party payment row with the actual values staff saved. */
    private void payment(String paid, String discount, String credit, String refund) {
        BillingONPayment row = new BillingONPayment();
        row.setTotal_payment(new BigDecimal(paid));
        row.setTotal_discount(new BigDecimal(discount));
        row.setTotal_credit(new BigDecimal(credit));
        row.setTotal_refund(new BigDecimal(refund));
        ledger.add(row);
    }

    private PortalPaymentRequest sendRequest() {
        return service.send(STAFF, "999998", PATIENT, INVOICE, "uninsured_service", DUE).request();
    }

    private PortalPaymentRequest storedRow(String status, LocalDate due, int patient) {
        PortalPaymentRequest row = new PortalPaymentRequest();
        row.setInvoiceRef("ref-" + dao.rows.size());
        row.setOperationId("op-" + dao.rows.size());
        row.setBillingNo(INVOICE);
        row.setDemographicNo(patient);
        row.setAmountCents(2000);
        row.setTaxCents(0);
        row.setCategory("uninsured_service");
        row.setDueOn(due);
        row.setStatus(status);
        row.setCreatedBy("999998");
        row.setCreatedAt(java.util.Date.from(CLOCK.instant()));
        dao.persist(row);
        return row;
    }

    // ---- #6430 review: the balance is the third-party ledger's (point: PortalPaymentRequestService:156)

    @Test
    void shouldNotAskForMoney_whenADiscountClearsTheInvoice() {
        payment("80.00", "20.00", "0.00", "0.00");

        assertThatThrownBy(this::sendRequest).isInstanceOfSatisfying(PortalPaymentRequestException.class,
                ex -> assertThat(ex.reason()).isEqualTo(PortalPaymentRequestException.Reason.NOTHING_OWING));
        verifyNoInteractions(portal);
    }

    @Test
    void shouldAskForTheLedgerBalance_whenAPaymentAndADiscountLeaveSomeOwing() {
        payment("50.00", "20.00", "0.00", "0.00");

        assertThat(sendRequest().getAmountCents()).isEqualTo(3000);
    }

    @Test
    void shouldAddACredit_toWhatIsOwing() {
        payment("100.00", "0.00", "12.50", "0.00");

        assertThat(sendRequest().getAmountCents()).isEqualTo(1250);
    }

    @Test
    void shouldAgreeWithTheStaffScreen_acrossPaymentsDiscountsCreditsAndRefunds() {
        payment("40.00", "10.00", "0.00", "0.00");
        payment("20.00", "0.00", "5.00", "15.00");
        // total - payments - discounts + credits, exactly the figure the payments screen shows.
        BigDecimal expected = new BigDecimal("100.00").subtract(new BigDecimal("60.00"))
                .subtract(new BigDecimal("10.00")).add(new BigDecimal("5.00"));
        assertThat(BillingOnInvoiceTotalsService.ledgerBalance(invoice.getTotal(), BillingPaymentLedger.of(invoice, ledger)))
                .isEqualByComparingTo(expected);
        assertThat(sendRequest().getAmountCents()).isEqualTo(3500);
    }

    @Test
    void shouldCountAnOscar19Payment_thatOnlyItsLinkedRowRecords() {
        // OSCAR 19's correction page left a payment row's totals at zero and kept the amount in a
        // linked billing_on_ext row. The staff screen counts it through the ledger, and the request
        // must ask for the same balance: 100.00 - 60.00, not the whole invoice.
        BillingONPayment imported = new BillingONPayment();
        imported.setId(7);
        imported.setBillingNo(INVOICE);
        BillingONExt linked = new BillingONExt();
        linked.setBillingNo(INVOICE);
        linked.setPaymentId(7);
        linked.setKeyVal(BillingONExtDao.KEY_PAYMENT);
        linked.setValue("60.00");
        imported.getBillingONExtItems().add(linked);
        ledger.add(imported);
        invoice.setPaid(new BigDecimal("60.00"));

        assertThat(sendRequest().getAmountCents()).isEqualTo(4000);
    }

    @Test
    void shouldCloseAnOpenRequest_whenALaterDiscountClearsTheBalance() {
        PortalPaymentRequest open = sendRequest();
        assertThat(open.getAmountCents()).isEqualTo(10000);
        payment("80.00", "20.00", "0.00", "0.00");

        assertThat(service.settleLocally(INVOICE)).isEqualTo(1);

        assertThat(open.getStatus()).isEqualTo(PortalPaymentRequest.PAID);
    }

    // ---- who owes the bill (PortalPaymentRequestService:153)

    @Test
    void shouldRefuseAnOhipClaim_andNeverCallThePortal() {
        invoice.setPayProgram("HCP");

        assertThatThrownBy(this::sendRequest).isInstanceOfSatisfying(PortalPaymentRequestException.class,
                ex -> assertThat(ex.reason()).isEqualTo(PortalPaymentRequestException.Reason.PAYER_NOT_PATIENT));
        verifyNoInteractions(portal);
        assertThat(dao.rows).isEmpty();
    }

    @Test
    void shouldRefuseEveryInvoiceThePatientIsNotThePayerOf() {
        for (String program : List.of("HCP", "RMB", "WCB", "NOT", "OCF", "ODS", "CPP", "STD", "IFH")) {
            invoice.setPayProgram(program);
            assertThat(service.canRequestPayment(PATIENT, INVOICE)).as(program).isFalse();
        }
        invoice.setPayProgram("PAT");
        for (String status : List.of("D", "S", "B", "N", "I", "W")) {
            invoice.setStatus(status);
            assertThat(service.canRequestPayment(PATIENT, INVOICE)).as(status).isFalse();
        }
        for (String status : List.of("O", "P")) {
            invoice.setStatus(status);
            assertThat(service.canRequestPayment(PATIENT, INVOICE)).as(status).isTrue();
        }
    }

    @Test
    void shouldRefuseAnInvoiceWithAStoredThirdPartyBillTo_andShowNoControlForIt() {
        BillingONExt billTo = new BillingONExt();
        billTo.setValue("FAKE Insurance Co, 1 Example Road");
        when(extensions.getBillTo(invoice)).thenReturn(billTo);

        assertThat(service.canRequestPayment(PATIENT, INVOICE)).isFalse();
        assertThatThrownBy(this::sendRequest).isInstanceOfSatisfying(PortalPaymentRequestException.class,
                ex -> assertThat(ex.reason()).isEqualTo(PortalPaymentRequestException.Reason.PAYER_NOT_PATIENT));

        BillingONExt blank = new BillingONExt();
        blank.setValue("  ");
        when(extensions.getBillTo(invoice)).thenReturn(blank);
        assertThat(service.canRequestPayment(PATIENT, INVOICE)).isTrue();
    }

    @Test
    void shouldNotShowTheControl_forAnotherPatientsInvoice() {
        assertThat(service.canRequestPayment(PATIENT + 1, INVOICE)).isFalse();
    }

    // ---- The real-stack check (money9 run 3, S1): a paid-off invoice still showed Send

    @Test
    void shouldHideTheControlAndSayNothingOwing_whenTheInvoiceIsPaidOff() {
        payment("100.00", "0.00", "0.00", "0.00");

        assertThat(service.canRequestPayment(PATIENT, INVOICE)).isFalse();
        assertThat(service.sendRefusal(PATIENT, INVOICE)).contains(PortalPaymentRequestException.Reason.NOTHING_OWING);
        verifyNoInteractions(portal);
    }

    @Test
    void shouldOfferTheControlExactlyWhenSendWouldAccept_forEveryRefusalSendMakes() {
        // Each case: how the invoice stands, the patient and invoice asked about, and send()'s own
        // answer, which sendRefusal must give before anything is sent (null: send accepts). Every
        // branch of sendRefusal has a case, so dropping any one of them fails here.
        record Case(String name, Runnable arrange, int patient, int billing, PortalPaymentRequestException.Reason expected) {
            Case(String name, Runnable arrange, int patient, PortalPaymentRequestException.Reason expected) {
                this(name, arrange, patient, INVOICE, expected);
            }
        }
        List<Case> cases = List.of(
                new Case("an invoice CARLOS has no record of", () -> { }, PATIENT, INVOICE + 7,
                        PortalPaymentRequestException.Reason.INVOICE_NOT_FOUND),
                new Case("another patient's invoice", () -> { }, PATIENT + 1,
                        PortalPaymentRequestException.Reason.INVOICE_NOT_FOUND),
                // Without the settlement key nothing could tell the portal the invoice was paid later.
                new Case("no settlement key", () -> key = Optional.empty(), PATIENT,
                        PortalPaymentRequestException.Reason.SETTLEMENT_UNAVAILABLE),
                new Case("an OHIP claim", () -> invoice.setPayProgram("HCP"), PATIENT,
                        PortalPaymentRequestException.Reason.PAYER_NOT_PATIENT),
                new Case("a settled invoice", () -> invoice.setStatus("S"), PATIENT,
                        PortalPaymentRequestException.Reason.PAYER_NOT_PATIENT),
                new Case("paid off", () -> payment("100.00", "0.00", "0.00", "0.00"), PATIENT,
                        PortalPaymentRequestException.Reason.NOTHING_OWING),
                new Case("overpaid", () -> payment("120.00", "0.00", "0.00", "0.00"), PATIENT,
                        PortalPaymentRequestException.Reason.NOTHING_OWING),
                // A discount lowers what is owing; a credit adds to it (shouldAddACredit_toWhatIsOwing).
                new Case("cleared by a discount", () -> payment("60.00", "40.00", "0.00", "0.00"), PATIENT,
                        PortalPaymentRequestException.Reason.NOTHING_OWING),
                // The invoice total can carry a fraction of a cent. A balance rounding to zero
                // is settled, just as when the ledger rounds the payment below.
                new Case("less than a cent owing", () -> {
                    invoice.setTotal(new BigDecimal("100.004"));
                    payment("100.00", "0.00", "0.00", "0.00");
                }, PATIENT,
                        PortalPaymentRequestException.Reason.NOTHING_OWING),
                // A payment saved as 99.996 is 100.00 in the ledger's whole cents, as on the staff
                // screen: the invoice is paid off, so nothing is owing (not "less than a cent").
                new Case("paid 99.996 on 100.00", () -> payment("99.996", "0.00", "0.00", "0.00"), PATIENT,
                        PortalPaymentRequestException.Reason.NOTHING_OWING),
                new Case("more than the portal takes", () -> invoice.setTotal(new BigDecimal("100000.01")), PATIENT,
                        PortalPaymentRequestException.Reason.AMOUNT_OUT_OF_RANGE),
                new Case("part paid", () -> payment("40.00", "0.00", "0.00", "0.00"), PATIENT, null));

        for (Case c : cases) {
            invoice.setPayProgram("PAT");
            invoice.setStatus("P");
            invoice.setTotal(new BigDecimal("100.00"));
            ledger.clear();
            key = Optional.of(settlementKey);
            c.arrange().run();

            assertThat(service.sendRefusal(c.patient(), c.billing())).as(c.name()).isEqualTo(Optional.ofNullable(c.expected()));
            assertThat(service.canRequestPayment(c.patient(), c.billing())).as(c.name()).isEqualTo(c.expected() == null);
            if (c.expected() == null) {
                assertThat(service.send(STAFF, "999998", c.patient(), c.billing(), "uninsured_service", DUE).created())
                        .as(c.name()).isTrue();
            } else {
                assertThatThrownBy(() -> service.send(STAFF, "999998", c.patient(), c.billing(), "uninsured_service", DUE))
                        .as(c.name()).isInstanceOfSatisfying(PortalPaymentRequestException.class,
                                ex -> assertThat(ex.reason()).isEqualTo(c.expected()));
            }
        }
    }

    @Test
    void shouldNotMarkARequestPaid_whenTheInvoiceBecameAnOhipClaim() {
        PortalPaymentRequest open = sendRequest();
        invoice.setPayProgram("HCP");
        payment("100.00", "0.00", "0.00", "0.00");

        assertThat(service.settleLocally(INVOICE)).isZero();

        assertThat(open.getStatus()).isEqualTo(PortalPaymentRequest.OPEN);
    }

    // ---- a committed payment that was never settled (BillingOnPayments2Action:571)

    @Test
    void shouldCloseAnOpenRequestOfAPaidInvoice_inTheHourlyReconciliation() {
        PortalPaymentRequest open = sendRequest();
        payment("100.00", "0.00", "0.00", "0.00");
        // The after-save step never ran (a stop between the commit and the settle, or a disabled portal).
        assertThat(open.getStatus()).isEqualTo(PortalPaymentRequest.OPEN);

        service.reconcileUnsettled(0, 100, true);

        assertThat(open.getStatus()).isEqualTo(PortalPaymentRequest.PAID);
        assertThat(open.isPortalSynced()).isFalse();
        // The paid row is now in the queue the job reports from.
        assertThat(dao.findPaidNotSynced(INVOICE)).containsExactly(open);
    }

    @Test
    void shouldFlagTheOldAmountForWithdrawal_whenOnlyLocalReconciliationIsAvailable() {
        PortalPaymentRequest open = sendRequest();
        payment("40.00", "0.00", "0.00", "0.00");

        service.reconcileUnsettled(0, 100, true);

        assertThat(open.getStatus()).isEqualTo(PortalPaymentRequest.WITHDRAW_NEEDED);
    }

    @Test
    void shouldSettleAndReportAPaidInvoicesOpenRequest_inOneHourlyPassAfterTheAfterSaveStepWasLost() {
        // The payment committed and the step after it never ran. No staff screen settles it any more
        // (listing is read-only), so the hourly job itself must close the request and tell the portal.
        PortalPaymentRequest open = sendRequest();
        payment("100.00", "0.00", "0.00", "0.00");
        PortalJobAssertionSigner job = mock(PortalJobAssertionSigner.class);
        when(portal.reportPaidOperation(PATIENT, open.getOperationId(), open.getInvoiceRef(), open.getPortalRequestId(), job))
                .thenReturn(new PatientPortalService.PaymentSettlementReceipt(open.getPortalRequestId(), true));

        new PortalPaymentRetryJob(service, () -> true, () -> false).runSafely(job);

        assertThat(open.getStatus()).isEqualTo(PortalPaymentRequest.PAID);
        assertThat(open.isPortalSynced()).isTrue();
    }

    @Test
    void shouldStillCloseThePaidInvoicesRequestLocally_whenThePortalIsDownForTheHourlyPass() {
        PortalPaymentRequest open = sendRequest();
        payment("100.00", "0.00", "0.00", "0.00");
        PortalJobAssertionSigner job = mock(PortalJobAssertionSigner.class);
        when(portal.reportPaidOperation(eq(PATIENT), any(), any(), any(), same(job)))
                .thenThrow(PatientPortalException.ofTransportFailure("/payment-settlements", new java.io.IOException()));

        new PortalPaymentRetryJob(service, () -> true, () -> false).runSafely(job);

        // Recorded as paid here at once; the report waits for the next pass.
        assertThat(open.getStatus()).isEqualTo(PortalPaymentRequest.PAID);
        assertThat(open.isPortalSynced()).isFalse();
        assertThat(dao.findPaidNotSynced(INVOICE)).containsExactly(open);
    }

    @Test
    void shouldPageTheReconciliation_acrossInvoicesWithoutRepeating() {
        sendRequest();
        assertThat(service.reconcileUnsettled(0, 1, true)).isEqualTo(INVOICE);
        assertThat(service.reconcileUnsettled(INVOICE, 1, true)).isZero();
    }

    // ---- patient scope after a billing correction (PortalPaymentRequestDao:64)

    @Test
    void shouldNotReuseOrSettleOrReportAFormerPatientsRequest_afterTheInvoiceMoved() {
        PortalPaymentRequest former = storedRow(PortalPaymentRequest.OPEN, DUE, PATIENT + 1);
        PortalPaymentRequest formerPaid = storedRow(PortalPaymentRequest.PAID, DUE, PATIENT + 1);

        // A new request for the current patient is its own, not the former patient's.
        PortalPaymentRequest mine = sendRequest();
        assertThat(mine).isNotSameAs(former);
        assertThat(mine.getDemographicNo()).isEqualTo(PATIENT);
        // Clearing the invoice settles the current patient's request only.
        payment("100.00", "0.00", "0.00", "0.00");
        assertThat(service.settleLocally(INVOICE)).isEqualTo(1);
        assertThat(former.getStatus()).isEqualTo(PortalPaymentRequest.OPEN);
        // And what is reported for the invoice's payment is the current patient's alone.
        when(portal.reportPaidOperation(eq(PATIENT), any(), any(), any(), same(settlementKey)))
                .thenAnswer(call -> new PatientPortalService.PaymentSettlementReceipt(mine.getPortalRequestId(), true));
        assertThat(service.reportPaid(settlementKey, INVOICE)).isEqualTo(1);
        verify(portal, never()).reportPaidOperation(eq(PATIENT + 1), any(), any(), any(), any());
        assertThat(formerPaid.isPortalSynced()).isFalse();
        assertThat(service.listForInvoice(STAFF, PATIENT, INVOICE)).containsExactly(mine);
        // The request still live for the previous patient is flagged on the invoice, not left silent.
        assertThat(service.countOpenForOtherPatients(PATIENT, INVOICE)).isEqualTo(1);
        former.setStatus(PortalPaymentRequest.WITHDRAWN);
        assertThat(service.countOpenForOtherPatients(PATIENT, INVOICE)).isZero();
    }

    // ---- listing is read-only (PortalPaymentRequestService:402)

    @Test
    void shouldChangeNothingAndTellThePortalNothing_whenAReaderListsTheRequests() {
        PortalPaymentRequest open = sendRequest();
        payment("100.00", "0.00", "0.00", "0.00");
        org.mockito.Mockito.clearInvocations(portal);

        assertThat(service.listForInvoice(STAFF, PATIENT, INVOICE)).containsExactly(open);

        assertThat(open.getStatus()).isEqualTo(PortalPaymentRequest.OPEN);
        verifyNoInteractions(portal);
    }

    // ---- expired and terminal portal states (PortalPaymentRequestService:142)

    @Test
    void shouldSkipTheFormerPatientsPaidReport_whenTheRetryReadsAnInvoiceAfterReassignment() {
        PortalPaymentRequest former = storedRow(PortalPaymentRequest.PAID, DUE, PATIENT);
        invoice.setDemographicNo(PATIENT + 1);

        new PortalPaymentRetryJob(service, () -> true, () -> false).runOnce();

        verifyNoInteractions(portal);
        assertThat(former.isPortalSynced()).isFalse();
    }

    @Test
    void shouldWarnAboutOverdueReplacementOnly_whenTheInvoiceChangedPatients() {
        LocalDate yesterday = LocalDate.now(CLOCK).minusDays(1);
        storedRow(PortalPaymentRequest.REPLACING, yesterday, PATIENT + 1);
        storedRow(PortalPaymentRequest.OPEN, yesterday, PATIENT + 1);
        storedRow(PortalPaymentRequest.PENDING, yesterday, PATIENT + 1);
        assertThat(service.countOpenForOtherPatients(PATIENT, INVOICE)).isOne();
    }

    @Test
    void shouldLeaveAReplayedWithdrawalClosed_untilStaffExplicitlySendAgain() {
        PortalPaymentRequest old = storedRow(PortalPaymentRequest.OPEN, DUE, PATIENT);
        old.setAmountCents(10000);
        when(portal.createPaymentRequest(eq(PATIENT), any(), same(STAFF)))
                .thenReturn(confirmation(7, 10000, DUE, "withdrawn", false))
                .thenReturn(confirmation(8, 10000, DUE, "sent", true));

        assertThat(sendRequest().getStatus()).isEqualTo(PortalPaymentRequest.WITHDRAWN);
        verify(portal).createPaymentRequest(eq(PATIENT), any(), same(STAFF));
        assertThat(dao.rows).hasSize(1);
        assertThat(sendRequest().getPortalRequestId()).isEqualTo(8L);
    }

    @Test
    void shouldIssueANewRequest_whenTheOpenOneIsPastItsDueDate() {
        PortalPaymentRequest stale = storedRow(PortalPaymentRequest.OPEN, LocalDate.parse("2026-11-30"), PATIENT);
        stale.setAmountCents(10000);

        PortalPaymentRequestService.Sent sent = service.send(STAFF, "999998", PATIENT, INVOICE, "uninsured_service", DUE);

        assertThat(stale.getStatus()).isEqualTo(PortalPaymentRequest.EXPIRED);
        assertThat(sent.created()).isTrue();
        assertThat(sent.request().getOperationId()).isNotEqualTo(stale.getOperationId());
    }

    @Test
    void shouldIssueANewRequest_whenThePortalReplaysAnExpiredOne() {
        // The portal expires a request 90 days after it was made, long before a one-year due date.
        PortalPaymentRequest old = storedRow(PortalPaymentRequest.PENDING, DUE, PATIENT);
        old.setAmountCents(10000);
        when(portal.createPaymentRequest(eq(PATIENT), any(), same(STAFF)))
                .thenReturn(confirmation(7, 10000, DUE, "expired", false))
                .thenReturn(confirmation(8, 10000, DUE, "sent", true));

        PortalPaymentRequestService.Sent sent = service.send(STAFF, "999998", PATIENT, INVOICE, "uninsured_service", DUE);

        assertThat(old.getStatus()).isEqualTo(PortalPaymentRequest.EXPIRED);
        assertThat(sent.created()).isTrue();
        assertThat(sent.request().getStatus()).isEqualTo(PortalPaymentRequest.OPEN);
        assertThat(sent.request().getPortalRequestId()).isEqualTo(8L);
        verify(portal, times(2)).createPaymentRequest(eq(PATIENT), any(), same(STAFF));
    }

    @Test
    void shouldCloseARequestTheHourlyJobFindsPastDue() {
        PortalPaymentRequest stale = storedRow(PortalPaymentRequest.OPEN, LocalDate.parse("2026-11-30"), PATIENT);
        stale.setAmountCents(10000);

        service.reconcileUnsettled(0, 100, true);

        assertThat(stale.getStatus()).isEqualTo(PortalPaymentRequest.EXPIRED);
    }

    @Test
    void shouldStillSettleAPastDueRequest_whenThePatientPaidLate() {
        PortalPaymentRequest stale = storedRow(PortalPaymentRequest.OPEN, LocalDate.parse("2026-11-30"), PATIENT);
        stale.setAmountCents(10000);
        payment("100.00", "0.00", "0.00", "0.00");

        service.reconcileUnsettled(0, 100, true);

        assertThat(stale.getStatus()).isEqualTo(PortalPaymentRequest.PAID);
    }

    // ---- a repeated withdrawal whose answer was lost

    @Test
    void shouldWithdrawTwice_whenTheFirstAnswerWasLost() {
        PortalPaymentRequest open = sendRequest();
        when(portal.withdrawPaymentRequest(eq(PATIENT), any(Long.class), same(STAFF)))
                .thenThrow(PatientPortalException.ofTransportFailure("/payment-requests/%d/withdraw", new java.io.IOException()))
                .thenReturn(confirmation(open.getPortalRequestId(), 10000, DUE, "withdrawn", false).request());

        assertThatThrownBy(() -> service.withdraw(STAFF, PATIENT, INVOICE, open.getId()))
                .isInstanceOf(PatientPortalException.class);
        assertThat(open.getStatus()).isEqualTo(PortalPaymentRequest.OPEN);

        service.withdraw(STAFF, PATIENT, INVOICE, open.getId());

        assertThat(open.getStatus()).isEqualTo(PortalPaymentRequest.WITHDRAWN);
    }

    // ---- a create that never arrived, paid after its due date (PortalPaymentRetryJob:139)

    @Test
    void shouldStopReporting_aPaidRowWhoseCreateNeverArrivedAndCannotAnyMore() {
        PortalPaymentRequest lost = storedRow(PortalPaymentRequest.PAID, LocalDate.parse("2026-11-20"), PATIENT);
        PortalJobAssertionSigner job = mock(PortalJobAssertionSigner.class);
        when(portal.reportPaidOperation(PATIENT, lost.getOperationId(), lost.getInvoiceRef(), null, job))
                .thenThrow(PatientPortalException.ofStatus(404, "/payment-settlements",
                        PatientPortalService.PAYMENT_REQUEST_NOT_FOUND_DETAIL));

        assertThat(service.reportSettlement(lost, job)).isFalse();

        assertThat(lost.isPortalSynced()).isTrue();
    }

    @Test
    void shouldKeepRetrying_aPaidRowWhoseCreateMayStillBeInFlight() {
        PortalPaymentRequest inFlight = storedRow(PortalPaymentRequest.PAID, DUE, PATIENT);
        PortalJobAssertionSigner job = mock(PortalJobAssertionSigner.class);
        when(portal.reportPaidOperation(PATIENT, inFlight.getOperationId(), inFlight.getInvoiceRef(), null, job))
                .thenThrow(PatientPortalException.ofStatus(404, "/payment-settlements",
                        PatientPortalService.PAYMENT_REQUEST_NOT_FOUND_DETAIL));

        assertThatThrownBy(() -> service.reportSettlement(inFlight, job)).isInstanceOf(PatientPortalException.class);

        assertThat(inFlight.isPortalSynced()).isFalse();
    }

    // ---- every payment path settles, as CARLOS itself, and a failed report is retried (review F1)

    @Test
    void shouldCloseAndReportTheRequest_whenTheCorrectionPageSettlesTheInvoice() {
        // Staff mark the invoice settled on the billing correction page, which records the balance
        // as a payment. Nothing here gives the clerk a portal context: the clerk may hold no portal
        // object at all, and the request still closes and the portal is still told.
        PortalPaymentRequest open = sendRequest();
        BillingCorrectionService corrections = mock(BillingCorrectionService.class);
        when(corrections.updateInvoice(any(), any())).thenAnswer(call -> {
            payment("100.00", "0.00", "0.00", "0.00"); // the settle's payment row (createPaymentAndMergeHeader)
            return "submitClose";
        });
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_billing"), eq("w"), any())).thenReturn(true);
        when(portal.reportPaidOperation(eq(PATIENT), eq(open.getOperationId()), eq(open.getInvoiceRef()), any(),
                same(settlementKey))).thenReturn(new PatientPortalService.PaymentSettlementReceipt(open.getPortalRequestId(), true));
        PortalPaymentSettlementService settlement = new PortalPaymentSettlementService(service, () -> true, Runnable::run);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/billing/CA/ON/UpdateBillingONCorrection");
        request.setParameter("xml_billing_no", String.valueOf(INVOICE));
        try (MockedStatic<ServletActionContext> context = mockStatic(ServletActionContext.class);
             MockedStatic<LoggedInInfo> session = mockStatic(LoggedInInfo.class)) {
            context.when(ServletActionContext::getRequest).thenReturn(request);
            context.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());
            session.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(jakarta.servlet.http.HttpServletRequest.class)))
                    .thenReturn(mock(LoggedInInfo.class));

            assertThat(new UpdateBillingOnCorrection2Action(security, mock(BillingOnCorrectionViewModelAssembler.class),
                    corrections, settlement).execute()).isEqualTo("submitClose");
        }

        assertThat(open.getStatus()).isEqualTo(PortalPaymentRequest.PAID);
        assertThat(open.isPortalSynced()).isTrue();
        verify(portal).reportPaidOperation(eq(PATIENT), eq(open.getOperationId()), eq(open.getInvoiceRef()), any(),
                same(settlementKey));
    }

    @Test
    void shouldReportAPaymentWhoseReportFailedAtSave_inTheAlwaysOnRetry_withTheOptInFlagOff() {
        PortalPaymentRequest open = sendRequest();
        payment("100.00", "0.00", "0.00", "0.00");
        when(portal.reportPaidOperation(eq(PATIENT), any(), any(), any(), same(settlementKey)))
                .thenThrow(PatientPortalException.ofTransportFailure("/payment-settlements", new java.io.IOException()))
                .thenReturn(new PatientPortalService.PaymentSettlementReceipt(open.getPortalRequestId(), true));

        // The save closes the request here; the portal is down, so the report fails.
        new PortalPaymentSettlementService(service, () -> true, Runnable::run).afterPaymentSaved(INVOICE);
        assertThat(open.getStatus()).isEqualTo(PortalPaymentRequest.PAID);
        assertThat(open.isPortalSynced()).isFalse();

        // Portal configured, the opt-in hourly flag off: the retry still runs, and reports it.
        new PortalPaymentRetryJob(service, () -> true, () -> false, () -> false).runOnce();

        assertThat(open.isPortalSynced()).isTrue();
    }

    @Test
    void shouldScheduleTheRetry_wheneverThePortalIsConfigured_evenWithTheOptInFlagOff() {
        PortalPaymentRetryJob retry = new PortalPaymentRetryJob(service, () -> true, () -> false, () -> false);
        try {
            retry.start();
            assertThat(retry.isRunning()).isTrue();
        } finally {
            retry.shutdown();
        }
        PortalPaymentRetryJob unconfigured = new PortalPaymentRetryJob(service, () -> false, () -> true, () -> false);
        try {
            unconfigured.start();
            assertThat(unconfigured.isRunning()).isTrue();
            PortalPaymentRequest open = sendRequest();
            payment("100.00", "0.00", "0.00", "0.00");
            unconfigured.runOnce();
            assertThat(open.getStatus()).isEqualTo(PortalPaymentRequest.PAID);
            assertThat(open.isPortalSynced()).isFalse();
            verify(portal, never()).reportPaidOperation(eq(PATIENT), any(), any(), any(), any());
        } finally {
            unconfigured.shutdown();
        }
    }

    @Test
    void shouldLeaveAPastDueRequestOpen_whenExpiryIsNotOptedIn() {
        PortalPaymentRequest stale = storedRow(PortalPaymentRequest.OPEN, LocalDate.parse("2026-11-30"), PATIENT);
        stale.setAmountCents(10000);

        service.reconcileUnsettled(0, 100, false);

        assertThat(stale.getStatus()).isEqualTo(PortalPaymentRequest.OPEN);
    }

    @Test
    void shouldCloseLocallyAndReportNothing_whenThereIsNoSettlementKey() {
        // A row sent before the key was removed: it still closes here; nothing can be reported.
        PortalPaymentRequest open = storedRow(PortalPaymentRequest.OPEN, DUE, PATIENT);
        open.setAmountCents(10000);
        payment("100.00", "0.00", "0.00", "0.00");
        key = Optional.empty();

        new PortalPaymentSettlementService(service, () -> true, Runnable::run).afterPaymentSaved(INVOICE);
        new PortalPaymentRetryJob(service, () -> true, () -> false, () -> false).runOnce();

        assertThat(open.getStatus()).isEqualTo(PortalPaymentRequest.PAID);
        assertThat(open.isPortalSynced()).isFalse();
        verify(portal, never()).reportPaidOperation(any(Integer.class), any(), any(), any(), any());
    }
}
