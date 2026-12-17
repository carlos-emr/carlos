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

import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnInvoiceTotalsService;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONExt;
import io.github.carlos_emr.carlos.commn.model.PortalPaymentRequest;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalConfigurationException;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalException;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalPaymentRequestDto;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalPaymentRequestRequest;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalService;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalStaffContext;
import io.github.carlos_emr.carlos.integration.patientportal.PortalJob;
import io.github.carlos_emr.carlos.integration.patientportal.PortalJobAssertionSigner;
import io.github.carlos_emr.carlos.integration.patientportal.PortalJobKey;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Asks a patient, through the portal, to pay an Ontario invoice, and closes the request when the
 * invoice is paid (billing through the portal, Phase 0). The portal takes no payment: staff record
 * it in CARLOS's own third-party payment screen.
 *
 * <p><b>The amount is the invoice's, never the browser's.</b> The request carries the balance
 * owing now ({@link BillingOnInvoiceTotalsService#calculateLedgerBalance}, the figure the staff
 * payments screen shows) in whole cents and the
 * invoice's GST as its tax portion, read here when the request is sent. A request whose amount
 * would differ from the open one for the same invoice is refused: staff withdraw the old one first,
 * so the patient is never shown two amounts for one bill.
 *
 * <p><b>The portal is never called in a payment transaction.</b> Only the background paid report
 * holds an invoice lock during its call, to serialize it with patient reassignment.
 * The local row is created first ({@code pending}) with fixed random
 * references; a lost answer is repaired by sending the same operation again, which the portal
 * answers with the original request.
 *
 * <p><b>Paying is separate from telling the portal.</b> {@link #settleLocally} marks the invoice's
 * open requests paid when the balance reaches zero, in its own transaction, and needs no portal
 * privilege; {@link #reportPaid} then tells the portal as CARLOS itself (the payment settlement job
 * key), never under the clerk's portal rights. Every payment path asks for both after its commit
 * ({@link PortalPaymentSettlementService}), and an always-on retry ({@link PortalPaymentRetryJob})
 * repeats them, so a portal outage never undoes or delays recording a payment.
 *
 * <p><b>No request is sent that CARLOS could not later report paid.</b> Without the settlement key
 * nothing can tell the portal that an invoice was paid, so {@link #send} refuses with
 * {@link PortalPaymentRequestException.Reason#SETTLEMENT_UNAVAILABLE} and the patient is never left
 * with an unpaid request for a paid invoice.
 */
@Service
public class PortalPaymentRequestService {
    private static final Logger LOGGER = MiscUtils.getLogger();
    /** The portal accepts a due date up to this many days ahead. */
    static final int MAX_DUE_DAYS_AHEAD = 365;
    private static final Duration LATE_CREATE_WINDOW = Duration.ofDays(1);
    private static final BigDecimal CENTS = BigDecimal.valueOf(100);

    private final PortalPaymentRequestDao requests;
    private final BillingONCHeader1Dao headers;
    private final BillingOnInvoiceTotalsService totals;
    private final BillingONExtDao extensions;
    private final TransactionTemplate transactions;
    private final Supplier<PatientPortalService> portal;
    private final Clock clock;
    private final Supplier<Optional<PortalJobAssertionSigner>> settlementSigner;

    /**
     * The portal client is looked up only when a call needs it, the way the staff actions do: its
     * bean is not an injection candidate, and it fails on purpose while the portal is misconfigured.
     */
    @Autowired
    public PortalPaymentRequestService(PortalPaymentRequestDao requests, BillingONCHeader1Dao headers,
            BillingOnInvoiceTotalsService totals, BillingONExtDao extensions,
            PlatformTransactionManager transactionManager) {
        this(requests, headers, totals, extensions, new TransactionTemplate(transactionManager),
                () -> SpringUtils.getBean(PatientPortalService.class), Clock.systemDefaultZone(),
                PortalPaymentRequestService::settlementSignerFromProperties);
    }

    PortalPaymentRequestService(PortalPaymentRequestDao requests, BillingONCHeader1Dao headers,
            BillingOnInvoiceTotalsService totals, BillingONExtDao extensions, TransactionTemplate transactions,
            Supplier<PatientPortalService> portal, Clock clock,
            Supplier<Optional<PortalJobAssertionSigner>> settlementSigner) {
        this.requests = requests;
        this.headers = headers;
        this.totals = totals;
        this.extensions = extensions;
        this.transactions = transactions;
        this.portal = portal;
        this.clock = clock;
        this.settlementSigner = settlementSigner;
    }

    /**
     * The key CARLOS reports payments with, as itself rather than as a member of staff: present when
     * the payment settlement job key is set up and valid. Read on each call.
     */
    public Optional<PortalJobAssertionSigner> settlementSigner() {
        return settlementSigner.get();
    }

    private static Optional<PortalJobAssertionSigner> settlementSignerFromProperties() {
        try {
            return PortalJobKey.fromCarlosProperties(PortalJob.PAYMENT_SETTLEMENT).map(PortalJobAssertionSigner::from);
        } catch (PatientPortalConfigurationException invalid) {
            // A half-set or unreadable key reports nothing: the same as no key, never a guess.
            LOGGER.warn("The portal payment settlement key is invalid, so payments cannot be reported to the portal");
            return Optional.empty();
        }
    }

    /** What {@link #send} did: the stored request, and whether this call created it. */
    public record Sent(PortalPaymentRequest request, boolean created) {}

    /**
     * Sends a request for the invoice's balance owing now. A repeat for the same open request
     * returns it (the portal's operation is idempotent).
     *
     * @throws PortalPaymentRequestException the invoice is not this patient's, has nothing owing,
     *     the amount or due date cannot be sent, or a different request is already open
     * @throws PatientPortalException the portal refused or could not be reached; a patient without
     *     a portal account is {@link PatientPortalException#isAccountAbsent()} and leaves nothing behind
     */
    public Sent send(PatientPortalStaffContext staff, String providerNo, int demographicNo, int billingNo,
            String category, LocalDate dueOn) {
        Sent sent = sendOnce(staff, providerNo, demographicNo, billingNo, category, dueOn);
        if (PortalPaymentRequest.EXPIRED.equals(sent.request().getStatus())) {
            // Only expiry permits an automatic resend. A concurrent withdrawal must stand.
            sent = sendOnce(staff, providerNo, demographicNo, billingNo, category, dueOn);
        }
        return sent;
    }

    private Sent sendOnce(PatientPortalStaffContext staff, String providerNo, int demographicNo, int billingNo,
            String category, LocalDate dueOn) {
        PortalPaymentRequest local = transactions.execute(status -> prepare(
                providerNo, demographicNo, billingNo, category, dueOn));
        PatientPortalPaymentRequestRequest wire = wireRequest(local);
        PatientPortalPaymentRequestDto.Creation confirmed;
        try {
            confirmed = portal.get().createPaymentRequest(demographicNo, wire, staff);
        } catch (PatientPortalException refused) {
            if ((refused.isAccountAbsent() || absentAfterDueDate(refused)) && PortalPaymentRequest.PENDING.equals(local.getStatus())
                    && local.getPortalRequestId() == null) {
                // The portal stored nothing for a patient with no account: close the local row so a
                // later send, once the patient has an account, starts clean.
                transactions.executeWithoutResult(status -> close(local.getId(), providerNo));
            }
            throw refused;
        }
        boolean created = Boolean.TRUE.equals(transactions.execute(status ->
                confirm(local.getId(), confirmed.request(), providerNo)));
        return new Sent(requests.find(local.getId()), created);
    }

    /** Reads the invoice, and creates or reuses the pending row. Runs in a transaction. */
    private PortalPaymentRequest prepare(String providerNo, int demographicNo, int billingNo, String category,
            LocalDate dueOn) {
        // The invoice's own row is locked first (the payment save locks it too): two sends for one
        // invoice, a double click or two staff, queue here, so the second finds the first request
        // below instead of both inserting an open request with its own reference.
        BillingONCHeader1 header = headers.findForUpdate(billingNo);
        if (header == null || header.getDemographicNo() == null || header.getDemographicNo() != demographicNo) {
            throw new PortalPaymentRequestException(PortalPaymentRequestException.Reason.INVOICE_NOT_FOUND);
        }
        // Without the settlement key nothing could ever tell the portal this invoice was paid, and
        // the patient could keep seeing it unpaid after paying: send no request at all.
        if (settlementSigner().isEmpty()) {
            throw new PortalPaymentRequestException(PortalPaymentRequestException.Reason.SETTLEMENT_UNAVAILABLE);
        }
        // Being this patient's invoice does not make the patient the payer: an OHIP claim, a WCB
        // claim, a deleted or settled invoice must never put a request in front of the patient.
        if (!patientIsPayer(header)) {
            throw new PortalPaymentRequestException(PortalPaymentRequestException.Reason.PAYER_NOT_PATIENT);
        }
        // The third-party ledger balance, the figure staff see: it counts discounts and credits.
        BigDecimal owing = totals.calculateLedgerBalance(billingNo);
        if (owing == null || cleared(owing)) {
            throw new PortalPaymentRequestException(PortalPaymentRequestException.Reason.NOTHING_OWING);
        }
        long amountCents = cents(owing);
        if (amountCents < PatientPortalPaymentRequestRequest.MIN_AMOUNT_CENTS
                || amountCents > PatientPortalPaymentRequestRequest.MAX_AMOUNT_CENTS) {
            throw new PortalPaymentRequestException(PortalPaymentRequestException.Reason.AMOUNT_OUT_OF_RANGE);
        }
        long taxCents = taxCentsOf(extensions.getAccountVal(billingNo, BillingONExtDao.KEY_GST),
                header.getTotal(), owing, amountCents);
        // At most one unsettled request exists per invoice, so only the first is compared. Only this
        // patient's rows count: a billing correction can move an invoice to another patient, and the
        // previous patient's request must neither be reused nor block a request for the new one.
        // A request whose due date has passed is expired, not "sent": it closes here so a repeat of
        // the same send is a new request, never a replay of a request the patient can no longer pay.
        LocalDate today = LocalDate.now(clock);
        List<PortalPaymentRequest> unsettled = new ArrayList<>();
        for (PortalPaymentRequest row : requests.findUnsettledForUpdate(billingNo)) {
            if (row.getDemographicNo() != demographicNo) {
                continue;
            }
            // A request being replaced still has to be withdrawn at the portal: it is not expired here.
            if (!row.needsWithdrawal() && row.pastExpiry(clock)) {
                updateStatus(row, PortalPaymentRequest.EXPIRED, providerNo);
                continue;
            }
            unsettled.add(row);
        }
        if (unsettled.stream().anyMatch(PortalPaymentRequest::needsWithdrawal)) {
            // CARLOS is withdrawing the request for the old balance and will ask for the new one
            // itself: a staff send now would race it to a second request.
            throw new PortalPaymentRequestException(PortalPaymentRequestException.Reason.REPLACEMENT_PENDING);
        }
        if (!unsettled.isEmpty()) {
            PortalPaymentRequest open = unsettled.getFirst();
            if (open.getAmountCents() == amountCents && open.getTaxCents() == taxCents
                    && open.getCategory().equals(category) && open.getDueOn().equals(dueOn)) {
                return open;
            }
            throw new PortalPaymentRequestException(PortalPaymentRequestException.Reason.OPEN_REQUEST_DIFFERS);
        }
        if (dueOn == null || dueOn.isBefore(today) || dueOn.isAfter(today.plusDays(MAX_DUE_DAYS_AHEAD))) {
            throw new PortalPaymentRequestException(PortalPaymentRequestException.Reason.DUE_DATE_INVALID);
        }
        // Only an unsettled (pending or open) request is ever reused above. After a withdrawal, a
        // resend is a NEW request with a NEW random reference and operation id: the portal keeps
        // invoice_ref unique per clinic for good, even for a withdrawn request, so reusing the old
        // reference would be refused as a different request.
        PortalPaymentRequest created = new PortalPaymentRequest();
        created.setInvoiceRef(UUID.randomUUID().toString());
        created.setOperationId(UUID.randomUUID().toString());
        created.setBillingNo(billingNo);
        created.setDemographicNo(demographicNo);
        created.setAmountCents(amountCents);
        created.setTaxCents(taxCents);
        created.setCategory(category);
        created.setDueOn(dueOn);
        updateStatus(created, PortalPaymentRequest.PENDING, providerNo);
        created.setPortalSynced(false);
        created.setCreatedBy(providerNo);
        created.setCreatedAt(Date.from(clock.instant()));
        requests.persist(created);
        return created;
    }

    private void updateStatus(PortalPaymentRequest row, String status, String actor) {
        row.setStatus(status);
        row.recordUpdate(actor, clock.instant());
    }

    /** @return true when this call moved the row from pending to open */
    private boolean confirm(long id, PatientPortalPaymentRequestDto receipt, String actor) {
        PortalPaymentRequest row = requests.findForUpdate(id);
        boolean created = PortalPaymentRequest.PENDING.equals(row.getStatus());
        row.setPortalRequestId(receipt.id());
        row.setPortalExpiresAt(Date.from(receipt.expiresAt()));
        row.recordUpdate(actor, clock.instant());
        // A late answer may supply the id for a withdrawal or settlement already in progress.
        // Never overwrite the state owned by that operation.
        if (!created && !PortalPaymentRequest.OPEN.equals(row.getStatus())) {
            return false;
        }
        if ("expired".equals(receipt.state()) || "withdrawn".equals(receipt.state())) {
            row.setStatus(receipt.state());
            return false;
        }
        if ("paid".equals(receipt.state())) {
            row.setStatus(PortalPaymentRequest.PAID);
            row.setPaidAt(Date.from(receipt.paidAt() == null ? clock.instant() : receipt.paidAt()));
            row.setPortalSynced(true);
            return false;
        }
        if (created) {
            row.setStatus(PortalPaymentRequest.OPEN);
        }
        return created;
    }

    private void close(long id, String actor) {
        PortalPaymentRequest row = requests.findForUpdate(id);
        if (PortalPaymentRequest.PENDING.equals(row.getStatus())) {
            updateStatus(row, PortalPaymentRequest.WITHDRAWN, actor);
        }
    }

    /**
     * Withdraws a request that has not been paid; a repeat is a no-op. The portal is told first, so
     * a request is never withdrawn here while the patient can still read it.
     *
     * @throws PortalPaymentRequestException not found for this invoice, or already paid
     */
    public PortalPaymentRequest withdraw(PatientPortalStaffContext staff, int demographicNo, int billingNo,
            long requestId) {
        PortalPaymentRequest row = transactions.execute(status -> requests.find(requestId));
        if (row == null || row.getBillingNo() != billingNo || row.getDemographicNo() != demographicNo) {
            throw new PortalPaymentRequestException(PortalPaymentRequestException.Reason.REQUEST_NOT_FOUND);
        }
        if (PortalPaymentRequest.PAID.equals(row.getStatus())) {
            throw new PortalPaymentRequestException(PortalPaymentRequestException.Reason.REQUEST_PAID);
        }
        if (PortalPaymentRequest.REPLACING.equals(row.getStatus())) {
            throw new PortalPaymentRequestException(PortalPaymentRequestException.Reason.REPLACEMENT_PENDING);
        }
        if (PortalPaymentRequest.WITHDRAWN.equals(row.getStatus()) || PortalPaymentRequest.EXPIRED.equals(row.getStatus())
                || PortalPaymentRequest.REPLACED.equals(row.getStatus())) {
            return row;
        }
        // A send whose answer was lost left a row the portal may or may not hold. Withdrawing it must
        // not send staff back to "send again" (which, after a partial payment, sends them back here):
        // the same operation is sent once more, which the portal answers with the original request
        // or creates, and that request is then withdrawn. The saved operation is cancelled either way.
        Long portalId = portalIdOf(staff, row, true);
        if (portalId != null) {
            portal.get().withdrawPaymentRequest(demographicNo, portalId, staff);
        }
        transactions.executeWithoutResult(status -> {
            PortalPaymentRequest locked = requests.findForUpdate(requestId);
            if (PortalPaymentRequest.PAID.equals(locked.getStatus())) {
                throw new PortalPaymentRequestException(PortalPaymentRequestException.Reason.REQUEST_PAID);
            }
            if (PortalPaymentRequest.REPLACING.equals(locked.getStatus())
                    || PortalPaymentRequest.REPLACED.equals(locked.getStatus())) {
                throw new PortalPaymentRequestException(PortalPaymentRequestException.Reason.REPLACEMENT_PENDING);
            }
            updateStatus(locked, PortalPaymentRequest.WITHDRAWN, staff.providerId());
        });
        return requests.find(requestId);
    }

    /**
     * Null only when the portal serialized the lookup with creates and confirmed the due date passed.
     */
    private Long portalIdOf(PatientPortalStaffContext staff, PortalPaymentRequest row, boolean replayCreate) {
        if (row.getPortalRequestId() != null) {
            return row.getPortalRequestId();
        }
        try {
            long id = portal.get().lookupPaymentOperation(row.getDemographicNo(), wireRequest(row), staff).id();
            rememberPortalId(row, id, staff.providerId());
            return id;
        } catch (PatientPortalException refused) {
            if (absentAfterDueDate(refused)) {
                return null;
            }
            if (refused.statusCode() == 404 && PatientPortalService.PAYMENT_REQUEST_NOT_FOUND_DETAIL.equals(refused.detail())) {
                if (!replayCreate) {
                    throw new PortalPaymentRequestException(PortalPaymentRequestException.Reason.REQUEST_UNCONFIRMED);
                }
                return replayCreateOf(staff, row);
            }
            throw refused;
        }
    }

    /**
     * Sends a saved, unconfirmed operation again (the portal is idempotent on it) so that it can be
     * withdrawn by id. A due date that has passed means the portal will never hold it: null.
     */
    private Long replayCreateOf(PatientPortalStaffContext staff, PortalPaymentRequest row) {
        try {
            long id = portal.get().createPaymentRequest(row.getDemographicNo(), wireRequest(row), staff).request().id();
            rememberPortalId(row, id, staff.providerId());
            return id;
        } catch (PatientPortalException refused) {
            if (absentAfterDueDate(refused)) {
                return null;
            }
            throw refused;
        }
    }

    private void rememberPortalId(PortalPaymentRequest row, long portalId, String actor) {
        transactions.executeWithoutResult(status -> {
            PortalPaymentRequest locked = requests.findForUpdate(row.getId());
            locked.setPortalRequestId(portalId);
            locked.recordUpdate(actor, clock.instant());
        });
    }

    /**
     * Whether the patient is the payer of this invoice: billed to the patient (the {@code PAT} pay
     * program) and still open for payment. An OHIP, reciprocal or WCB claim, a third-party payer
     * program, a no-charge, deleted or already settled invoice is not the patient's to pay.
     */
    boolean patientIsPayer(BillingONCHeader1 header) {
        String status = header.getStatus();
        return (BillingONCHeader1.OPEN.equals(status) || BillingONCHeader1.PATIENT_BILLED.equals(status))
                && billedToPatient(header);
    }

    /** Settlement itself can close an invoice. Check the responsible payer independently of status. */
    private boolean billedToPatient(BillingONCHeader1 header) {
        if (!"PAT".equals(header.getPayProgram())) {
            return false;
        }
        // The invoice renderer honors a stored third-party Bill-To, and the patient is then not who
        // pays: the same decision hides the control on the invoice (sendRefusal).
        BillingONExt billTo = extensions.getBillTo(header);
        return billTo == null || billTo.getValue() == null || billTo.getValue().isBlank();
    }

    /**
     * How many requests for this invoice are still live at the portal for a patient other than the
     * invoice's current one: a billing correction moved the invoice, and the previous patient can still
     * read (and pay) a request for a bill that is no longer theirs. CARLOS neither settles nor reports
     * against such a request; staff are told on the invoice so it is withdrawn at the portal.
     */
    public int countOpenForOtherPatients(int demographicNo, int billingNo) {
        return (int) Objects.requireNonNull(transactions.execute(status -> requests.findByBillingNo(billingNo)))
                .stream()
                .filter(row -> row.getDemographicNo() != demographicNo)
                .filter(row -> row.needsWithdrawal() || ((PortalPaymentRequest.OPEN.equals(row.getStatus())
                        || PortalPaymentRequest.PENDING.equals(row.getStatus())) && !row.pastExpiry(clock)))
                .count();
    }

    /**
     * Whether staff may ask this patient to pay this invoice now: {@link #sendRefusal} finds nothing
     * {@link #send} would refuse. No production caller since the staff screen reads the reason
     * itself; kept as the yes/no form the scenario tests assert.
     */
    public boolean canRequestPayment(int demographicNo, int billingNo) {
        return sendRefusal(demographicNo, billingNo).isEmpty();
    }

    /**
     * Why {@link #send} would refuse this invoice for this patient now, or empty when it would not.
     * These are send()'s own checks, in its order: the patient's invoice, a settlement key to report
     * the payment with later, the patient as the payer, something owing, an amount the portal takes, and no request of
     * this patient's being replaced after a balance change. The staff screen hides the Send control and
     * says this reason, so it never offers a control that can only be refused; before this, a paid-off
     * invoice still showed Send and only the server's {@code nothing_owing} stopped it.
     *
     * <p>Kept in step with {@code prepare} (a test compares the two for each refusal). It reads without
     * send()'s lock, so it only decides what the screen offers: a payment saved after the screen was
     * drawn is still refused by send() itself.
     *
     * <p>These are the invoice's own refusals. The ones that depend on what staff enter are left to
     * send(): a due date out of range, and an open request that differs from this one (after a part
     * payment, the open request's amount no longer matches the balance). That open row is already on
     * the screen with its Withdraw button, and send() says to withdraw it first.
     */
    public Optional<PortalPaymentRequestException.Reason> sendRefusal(int demographicNo, int billingNo) {
        return Optional.ofNullable(transactions.execute(status -> {
            BillingONCHeader1 header = headers.find(billingNo);
            if (header == null || header.getDemographicNo() == null || header.getDemographicNo() != demographicNo) {
                return PortalPaymentRequestException.Reason.INVOICE_NOT_FOUND;
            }
            if (settlementSigner().isEmpty()) {
                return PortalPaymentRequestException.Reason.SETTLEMENT_UNAVAILABLE;
            }
            if (!patientIsPayer(header)) {
                return PortalPaymentRequestException.Reason.PAYER_NOT_PATIENT;
            }
            BigDecimal owing = totals.calculateLedgerBalance(billingNo);
            if (owing == null || cleared(owing)) {
                return PortalPaymentRequestException.Reason.NOTHING_OWING;
            }
            long amountCents = cents(owing);
            if (amountCents < PatientPortalPaymentRequestRequest.MIN_AMOUNT_CENTS
                    || amountCents > PatientPortalPaymentRequestRequest.MAX_AMOUNT_CENTS) {
                return PortalPaymentRequestException.Reason.AMOUNT_OUT_OF_RANGE;
            }
            // CARLOS is replacing this patient's request after a balance change: send() refuses meanwhile.
            for (PortalPaymentRequest row : requests.findByBillingNo(billingNo)) {
                if (row.getDemographicNo() == demographicNo && row.needsWithdrawal()) {
                    return PortalPaymentRequestException.Reason.REPLACEMENT_PENDING;
                }
            }
            return null;
        }));
    }

    private static boolean absentAfterDueDate(PatientPortalException refused) {
        return refused.statusCode() == 422 && PatientPortalService.PAYMENT_REQUEST_PAST_DUE_DETAIL.equals(refused.detail());
    }

    private static PatientPortalPaymentRequestRequest wireRequest(PortalPaymentRequest row) {
        return new PatientPortalPaymentRequestRequest(row.getOperationId(), row.getInvoiceRef(), row.getCategory(),
                row.getAmountCents(), row.getTaxCents(), row.getDueOn());
    }

    /**
     * Marks the invoice's unsettled requests paid once its balance is zero or less. Runs in its own
     * transaction after the payment was saved, needs no portal privilege, and does not call the
     * portal. Safe to repeat.
     *
     * @return how many requests it closed
     */
    public int settleLocally(int billingNo) {
        // The callback below always returns a count, so the template never hands back null.
        Integer settled = Objects.requireNonNull(transactions.execute(status -> {
            BillingONCHeader1 header = headers.findForUpdate(billingNo);
            if (header == null || header.getDemographicNo() == null) {
                return 0;
            }
            // Only the invoice's current patient's requests: after a billing correction moved the
            // invoice, the previous patient's request is not this payment's to close.
            List<PortalPaymentRequest> open = new ArrayList<>();
            for (PortalPaymentRequest row : requests.findUnsettledForUpdate(billingNo)) {
                if (row.getDemographicNo() == header.getDemographicNo()) {
                    open.add(row);
                }
            }
            if (open.isEmpty()) {
                return 0;
            }
            // A payment that clears an invoice the patient is no longer the payer of (it was
            // corrected to an OHIP claim, say) is not the patient's payment: nothing is marked paid.
            // (Settling the invoice is how a payment closes it, so its status is not checked here.)
            if (!billedToPatient(header)) {
                return 0;
            }
            BigDecimal owing = totals.calculateLedgerBalance(billingNo);
            if (!cleared(owing)) {
                return 0;
            }
            Date now = Date.from(clock.instant());
            for (PortalPaymentRequest row : open) {
                updateStatus(row, PortalPaymentRequest.PAID, Provider.SYSTEM_PROVIDER_NO);
                row.setPaidAt(now);
                row.setPortalSynced(false);
            }
            return open.size();
        }));
        return settled;
    }

    /**
     * Tells the portal about the invoice's paid requests it has not been told about, as CARLOS itself
     * (the payment settlement job key), so it never depends on whose payment save triggered it. Best
     * effort: a row the portal does not confirm stays unsynced for the always-on retry, and this never
     * throws, because the payment is already recorded.
     *
     * @param job the settlement key; null (no key) reports nothing
     * @return how many requests the portal now knows are paid
     */
    public int reportPaid(PortalJobAssertionSigner job, int billingNo) {
        if (job == null) {
            return 0;
        }
        // Only the invoice's current patient's paid rows: a corrected invoice may carry an older
        // patient's request, which is not this payment's to report.
        List<PortalPaymentRequest> waiting = transactions.execute(status -> {
            BillingONCHeader1 header = headers.find(billingNo);
            List<PortalPaymentRequest> paid = requests.findPaidNotSynced(billingNo);
            if (header == null || header.getDemographicNo() == null || paid == null) {
                return List.<PortalPaymentRequest>of();
            }
            return paid.stream().filter(row -> row.getDemographicNo() == header.getDemographicNo()).toList();
        });
        int reported = 0;
        for (PortalPaymentRequest row : waiting) {
            try {
                // The same report the retry sends: by operation, so a request whose create answer
                // was lost is still found, and a request withdrawn at the portal stops retrying.
                if (reportSettlement(row, job)) {
                    reported++;
                }
            } catch (RuntimeException unconfirmed) {
                // Nothing about the request is logged: the class names the failure, the row stays
                // unsynced and the always-on retry reports it.
                LOGGER.warn("A paid payment request was not reported to the portal; exceptionClass={}",
                        unconfirmed.getClass().getSimpleName());
            }
        }
        return reported;
    }

    /**
     * After a payment changed the invoice's balance (Ben, 14 Dec 2026: withdraw and resend): an open
     * request still asking for the old amount is withdrawn at the portal and, when money is still
     * owing, a request for the new balance is sent, both as CARLOS itself (the settlement job key),
     * so it never depends on the rights of whoever saved the payment. A zero balance is
     * {@link #settleLocally}'s, not this. Best effort and safe to repeat: a step the portal did not
     * answer stays recorded ({@code replacing}, or a {@code pending} system request) and the
     * always-on retry finishes it, the withdraw always before the new send.
     *
     * <p>At most one unsettled request per invoice holds throughout: the old one is marked
     * {@code replacing} under the invoice's lock, nothing else is sent while it is, and the new one is
     * created in the same transaction that records the withdraw, after the portal confirmed it. A new
     * balance the portal cannot take (over its maximum) is only withdrawn: staff see the old request
     * as replaced and the invoice's own "cannot be requested" reason. (The minimum is one cent and the
     * ledger is in whole cents, so less than that is a paid invoice, {@link #settleLocally}'s.)
     *
     * @param job the settlement key, or null to record the need for withdrawal without portal I/O
     * @return how many requests were withdrawn at the portal by this call
     */
    public int replaceChangedRequests(PortalJobAssertionSigner job, int billingNo) {
        List<PortalPaymentRequest> replacing = Objects.requireNonNull(
                transactions.execute(status -> markReplacing(billingNo, job != null)));
        if (job == null) {
            return 0;
        }
        int withdrawn = 0;
        for (PortalPaymentRequest row : replacing) {
            Boolean done;
            try {
                done = withdrawForReplacement(job, row);
            } catch (RuntimeException deferred) {
                if (deferred instanceof PatientPortalException failure && PortalPaymentRetryJob.stopPortalCalls(failure)) {
                    throw failure;
                }
                // The portal did not answer (down, or refused for a reason a retry may clear): the
                // row stays "replacing", so nothing new is sent, and the retry withdraws it later.
                LOGGER.warn("A changed portal payment request was not withdrawn yet; exceptionClass={}",
                        deferred.getClass().getSimpleName());
                continue;
            }
            if (Boolean.TRUE.equals(done)) {
                withdrawn++;
            }
        }
        sendSystemPending(job, billingNo);
        return withdrawn;
    }

    /**
     * Marks the current patient's unsettled requests whose amount no longer matches the balance (or
     * whose invoice the patient no longer pays) as replacing, under the invoice's lock, and returns
     * every replacing row of that patient, including ones an earlier pass left. Runs in a transaction.
     */
    private List<PortalPaymentRequest> markReplacing(int billingNo, boolean canWithdraw) {
        BillingONCHeader1 header = headers.findForUpdate(billingNo);
        if (header == null || header.getDemographicNo() == null) {
            return List.of();
        }
        List<PortalPaymentRequest> rows = requests.findUnsettledForUpdate(billingNo);
        if (rows.isEmpty()) {
            return List.of();
        }
        BigDecimal owing = totals.calculateLedgerBalance(billingNo);
        List<PortalPaymentRequest> replacing = new ArrayList<>();
        for (PortalPaymentRequest row : rows) {
            if (row.getDemographicNo() != header.getDemographicNo()) {
                continue;
            }
            if (!row.needsWithdrawal() && (!needsReplacement(header, row, owing) || row.pastExpiry(clock))) {
                continue;
            }
            if (canWithdraw) {
                if (!PortalPaymentRequest.REPLACING.equals(row.getStatus())) {
                    updateStatus(row, PortalPaymentRequest.REPLACING, Provider.SYSTEM_PROVIDER_NO);
                }
                replacing.add(row);
            } else if (!row.needsWithdrawal()) {
                // Staff can still withdraw with their own authorization while the job has no key.
                updateStatus(row, PortalPaymentRequest.WITHDRAW_NEEDED, Provider.SYSTEM_PROVIDER_NO);
            }
        }
        return replacing;
    }

    private boolean needsReplacement(BillingONCHeader1 header, PortalPaymentRequest row, BigDecimal owing) {
        if (cleared(owing)) {
            // Only a payment by the responsible payer goes to settlement. A third-party payment
            // requires a withdrawal even when it cleared the balance.
            return !billedToPatient(header);
        }
        if (!patientIsPayer(header)) {
            return true;
        }
        if (owing == null) {
            return false;
        }
        long amount = cents(owing);
        return row.getAmountCents() != amount || row.getTaxCents() != taxCentsOf(
                extensions.getAccountVal(row.getBillingNo(), BillingONExtDao.KEY_GST), header.getTotal(), owing, amount);
    }

    /**
     * Withdraws one replacing row at the portal and records it replaced, creating the request for the
     * new balance in the same transaction.
     *
     * @return true when the portal withdrew it, false when it was already paid there (kept paid, no
     *     replacement), null when the row changed meanwhile and nothing was recorded
     * @throws RuntimeException the portal did not confirm; the row stays replacing for the retry
     */
    private Boolean withdrawForReplacement(PortalJobAssertionSigner job, PortalPaymentRequest row) {
        PatientPortalService.PaymentWithdrawalReceipt receipt;
        try {
            receipt = portal.get().withdrawPaymentOperation(row.getDemographicNo(), row.getOperationId(),
                    row.getInvoiceRef(), row.getPortalRequestId(), job);
        } catch (PatientPortalException refused) {
            if (row.getPortalRequestId() != null || !isOperationNotFound(refused)) {
                throw refused;
            }
            // The portal waits for creates already processing, but a delayed send can still arrive.
            // Retry the same withdrawal for a day. Never replay a staff create with the job key.
            return recordReplaced(row, null);
        }
        if (receipt.paid()) {
            // Paid at the portal already: the payment stands, so no replacement is sent.
            recordPaidAtPortal(row.getId(), receipt.requestId());
            return false;
        }
        return recordReplaced(row, receipt.requestId());
    }

    private static boolean isOperationNotFound(PatientPortalException refused) {
        return refused.statusCode() == 404 && PatientPortalService.PAYMENT_REQUEST_NOT_FOUND_DETAIL.equals(refused.detail());
    }

    /** The portal's lasting refusal of a job replacement that does not match the request it names. */
    private static boolean isReplacementMismatch(PatientPortalException refused) {
        return refused.statusCode() == 409
                && PatientPortalService.PAYMENT_REQUEST_REPLACEMENT_MISMATCH_DETAIL.equals(refused.detail());
    }

    /**
     * Records the withdraw and, in the same transaction and under the invoice's lock, creates the
     * request for the new balance when one may be sent.
     *
     * @return true when this call recorded it; null when the row is no longer replacing (another pass
     *     recorded it, or a payment cleared the balance and closed it as paid)
     */
    private Boolean recordReplaced(PortalPaymentRequest candidate, Long portalId) {
        return transactions.execute(status -> {
            // The invoice first, then the row: the order send() and the payment save lock them in.
            BillingONCHeader1 header = headers.findForUpdate(candidate.getBillingNo());
            PortalPaymentRequest current = requests.findForUpdate(candidate.getId());
            if (!PortalPaymentRequest.REPLACING.equals(current.getStatus())) {
                return null;
            }
            if (portalId == null) {
                // A late confirmation may have supplied an id since the 404. Retry with that id.
                if (current.getPortalRequestId() != null || awaitLateCreate(current)) {
                    return null;
                }
            }
            updateStatus(current, PortalPaymentRequest.REPLACED, Provider.SYSTEM_PROVIDER_NO);
            current.setWithdrawRetryUntil(null);
            if (current.getPortalRequestId() == null && portalId != null) {
                current.setPortalRequestId(portalId);
            }
            createReplacement(header, current);
            return Boolean.TRUE;
        });
    }

    private boolean awaitLateCreate(PortalPaymentRequest current) {
        if (pastReportingWindow(current)) {
            return false;
        }
        if (current.getWithdrawRetryUntil() == null) {
            current.setWithdrawRetryUntil(Date.from(clock.instant().plus(LATE_CREATE_WINDOW)));
            current.recordUpdate(Provider.SYSTEM_PROVIDER_NO, clock.instant());
        }
        return current.getWithdrawRetryUntil().toInstant().isAfter(clock.instant());
    }

    private void recordPaidAtPortal(long id, long portalId) {
        transactions.executeWithoutResult(status -> {
            PortalPaymentRequest current = requests.findForUpdate(id);
            if (PortalPaymentRequest.REPLACING.equals(current.getStatus())) {
                updateStatus(current, PortalPaymentRequest.PAID, Provider.SYSTEM_PROVIDER_NO);
                current.setWithdrawRetryUntil(null);
                current.setPaidAt(Date.from(clock.instant()));
                current.setPortalRequestId(portalId);
                current.setPortalSynced(true);
            }
        });
    }

    /**
     * The request for the new balance, as a pending row the job sends next. None while another
     * request of the patient is still unsettled (never two open requests), when the patient no longer
     * pays the invoice, nothing is owing, the new balance is outside what the portal takes (the
     * withdraw stands alone and staff see why), or the old request's due date passed.
     * The category and due date are the old request's: staff chose them.
     *
     * <p>The portal takes a job create only as the replacement of a request the job withdrew, asking
     * no more than it did (Ben, 15 Dec 2026). So there is none when the portal never held the old
     * request, or when the balance rose above what it asked (a refund, or a payment reversed): staff
     * send that one, as a person.
     */
    private void createReplacement(BillingONCHeader1 header, PortalPaymentRequest replaced) {
        int billingNo = replaced.getBillingNo();
        if (replaced.getPortalRequestId() == null || replaced.pastExpiry(clock)) {
            return;
        }
        if (header == null || header.getDemographicNo() == null
                || header.getDemographicNo() != replaced.getDemographicNo() || !patientIsPayer(header)) {
            return;
        }
        // Defensive only: today recordReplaced's replacing check is what keeps one open request (a
        // second pass finds the row recorded and returns), but a new path that reaches here with
        // another request still unsettled must not add a second.
        for (PortalPaymentRequest row : requests.findUnsettledForUpdate(billingNo)) {
            if (row.getDemographicNo() == replaced.getDemographicNo()) {
                return;
            }
        }
        BigDecimal owing = totals.calculateLedgerBalance(billingNo);
        if (owing == null || cleared(owing)) {
            return;
        }
        long amountCents = cents(owing);
        if (amountCents < PatientPortalPaymentRequestRequest.MIN_AMOUNT_CENTS
                || amountCents > PatientPortalPaymentRequestRequest.MAX_AMOUNT_CENTS
                || amountCents > replaced.getAmountCents()) {
            return;
        }
        PortalPaymentRequest created = new PortalPaymentRequest();
        created.setInvoiceRef(UUID.randomUUID().toString());
        created.setOperationId(UUID.randomUUID().toString());
        created.setBillingNo(billingNo);
        created.setDemographicNo(replaced.getDemographicNo());
        created.setAmountCents(amountCents);
        created.setTaxCents(taxCentsOf(extensions.getAccountVal(billingNo, BillingONExtDao.KEY_GST),
                header.getTotal(), owing, amountCents));
        created.setCategory(replaced.getCategory());
        created.setDueOn(replaced.getDueOn());
        updateStatus(created, PortalPaymentRequest.PENDING, Provider.SYSTEM_PROVIDER_NO);
        created.setPortalSynced(false);
        // CARLOS asked, not a person: the system provider, as the portal's audit row says the job.
        created.setCreatedBy(Provider.SYSTEM_PROVIDER_NO);
        created.setCreatedAt(Date.from(clock.instant()));
        requests.persist(created);
    }

    /**
     * Sends the invoice's pending requests that CARLOS itself created (the replacements), as the job.
     * A request the portal did not answer stays pending for the retry; one for a patient without an
     * account, or past its due date, is closed like a staff send's.
     */
    private void sendSystemPending(PortalJobAssertionSigner job, int billingNo) {
        List<PortalPaymentRequest> invoiceRows = Objects.requireNonNull(transactions.execute(status ->
                requests.findByBillingNo(billingNo)));
        List<PortalPaymentRequest> pending = invoiceRows.stream()
                .filter(row -> PortalPaymentRequest.PENDING.equals(row.getStatus())
                        && Provider.SYSTEM_PROVIDER_NO.equals(row.getCreatedBy()))
                .toList();
        for (PortalPaymentRequest candidate : pending) {
            PatientPortalPaymentRequestRequest wire = transactions.execute(status ->
                    pendingReplacement(billingNo, candidate.getId()));
            if (wire == null) {
                continue;
            }
            PatientPortalService.ReplacedRequest replaces = replacedBy(invoiceRows, candidate);
            if (replaces == null) {
                // Not a replacement of a request the portal held: the portal would refuse it, so
                // it is closed rather than sent on every pass.
                LOGGER.warn("A system portal payment request names no withdrawn request; closed unsent");
                transactions.executeWithoutResult(status -> close(candidate.getId(), Provider.SYSTEM_PROVIDER_NO));
                continue;
            }
            try {
                PatientPortalPaymentRequestDto.Creation confirmed = portal.get().createPaymentRequestAsJob(
                        candidate.getDemographicNo(), wire, replaces, job);
                transactions.execute(status ->
                        confirm(candidate.getId(), confirmed.request(), Provider.SYSTEM_PROVIDER_NO));
            } catch (PatientPortalException refused) {
                if ((refused.isAccountAbsent() || absentAfterDueDate(refused)) && candidate.getPortalRequestId() == null) {
                    transactions.executeWithoutResult(status -> close(candidate.getId(), Provider.SYSTEM_PROVIDER_NO));
                } else if ((isOperationNotFound(refused) || isReplacementMismatch(refused))
                        && candidate.getPortalRequestId() == null) {
                    // The portal did not take it as the replacement of the request named (no such
                    // withdrawn request, or one it does not match: more than it asked, other terms, or
                    // already replaced): it never will, so it is closed rather than sent on every pass.
                    // The panel then lists it as withdrawn beside the replaced request; staff may send anew.
                    LOGGER.warn("The portal refused a replacement payment request; closed unsent");
                    transactions.executeWithoutResult(status -> close(candidate.getId(), Provider.SYSTEM_PROVIDER_NO));
                } else {
                    // The detail is an allow-listed contract text or null, never request content.
                    LOGGER.warn("A replacement portal payment request was not sent yet; kind={}, detail={}",
                            refused.kind(), refused.detail());
                    if (PortalPaymentRetryJob.stopPortalCalls(refused)) {
                        throw refused;
                    }
                }
            } catch (RuntimeException deferred) {
                LOGGER.warn("A replacement portal payment request was not sent yet; exceptionClass={}",
                        deferred.getClass().getSimpleName());
            }
        }
    }

    /** Recheck the candidate under the same locks as a payment save, immediately before sending. */
    private PatientPortalPaymentRequestRequest pendingReplacement(int billingNo, long id) {
        BillingONCHeader1 header = headers.findForUpdate(billingNo);
        PortalPaymentRequest row = requests.findForUpdate(id);
        if (header == null || header.getDemographicNo() == null || row == null
                || row.getBillingNo() != billingNo || row.getDemographicNo() != header.getDemographicNo()
                || !PortalPaymentRequest.PENDING.equals(row.getStatus())
                || !Provider.SYSTEM_PROVIDER_NO.equals(row.getCreatedBy())) {
            return null;
        }
        if (row.pastExpiry(clock)) {
            updateStatus(row, PortalPaymentRequest.EXPIRED, Provider.SYSTEM_PROVIDER_NO);
            return null;
        }
        BigDecimal owing = totals.calculateLedgerBalance(billingNo);
        if (owing == null || cleared(owing) || needsReplacement(header, row, owing)) {
            // A prior create could have lost its reply. Leave this operation for reconciliation.
            return null;
        }
        return wireRequest(row);
    }

    /**
     * The request a pending system row replaces, as the portal knows it: the same patient's newest
     * replaced request of the invoice older than the row. {@link #createReplacement} makes the
     * pending row in the transaction that records that request replaced, and only for one the
     * portal held, so no other replaced row comes between them. Null when there is none the portal
     * held.
     */
    static PatientPortalService.ReplacedRequest replacedBy(List<PortalPaymentRequest> invoiceRows,
            PortalPaymentRequest pending) {
        return invoiceRows.stream()
                .filter(row -> PortalPaymentRequest.REPLACED.equals(row.getStatus())
                        && row.getDemographicNo() == pending.getDemographicNo()
                        && row.getId() < pending.getId())
                .max(Comparator.comparingLong(PortalPaymentRequest::getId))
                .filter(row -> row.getPortalRequestId() != null)
                .map(row -> new PatientPortalService.ReplacedRequest(row.getOperationId(), row.getInvoiceRef(),
                        row.getPortalRequestId()))
                .orElse(null);
    }

    long lastPaidRequestId() {
        return transactions.execute(status -> requests.lastPaidRequestId());
    }

    List<PortalPaymentRequest> paidPageAfter(long afterId, long throughId, int limit) {
        return transactions.execute(status -> requests.paidPageAfter(afterId, throughId, limit));
    }

    /**
     * Keep the durable row pending until the portal acknowledges the same paid or withdrawn request.
     * A withdrawn request is a terminal answer, so the row stops retrying like the staff path does, but
     * it is not a payment the portal shows: the result is true only when the portal state is paid.
     */
    boolean reportSettlement(PortalPaymentRequest candidate, PortalJobAssertionSigner job) {
        // Both the queue and the retry can carry stale rows. Serialize this single background
        // report with invoice corrections, after the original payment transaction has committed.
        return Boolean.TRUE.equals(transactions.execute(status -> {
            BillingONCHeader1 header = headers.findForUpdate(candidate.getBillingNo());
            if (header == null || header.getDemographicNo() == null
                    || header.getDemographicNo() != candidate.getDemographicNo() || !billedToPatient(header)) {
                return false;
            }
            PortalPaymentRequest current = requests.findForUpdate(candidate.getId());
            if (current == null || !PortalPaymentRequest.PAID.equals(current.getStatus()) || current.isPortalSynced()
                    || current.getBillingNo() != candidate.getBillingNo()
                    || current.getDemographicNo() != candidate.getDemographicNo()
                    || !current.getInvoiceRef().equals(candidate.getInvoiceRef())
                    || !current.getOperationId().equals(candidate.getOperationId())) {
                return false;
            }
            return reportLocked(current, job);
        }));
    }

    private boolean reportLocked(PortalPaymentRequest row, PortalJobAssertionSigner job) {
        PatientPortalService.PaymentSettlementReceipt receipt;
        try {
            receipt = portal.get().reportPaidOperation(row.getDemographicNo(), row.getOperationId(),
                    row.getInvoiceRef(), row.getPortalRequestId(), job);
        } catch (PatientPortalException refused) {
            // A create that never reached the portal cannot arrive after its due date (the portal
            // refuses it as past due), so no request was ever shown to the patient and there is
            // nothing to report: stop retrying instead of asking on every pass for ever.
            if (row.getPortalRequestId() == null && pastReportingWindow(row)
                    && (absentAfterDueDate(refused) || isOperationNotFound(refused))) {
                row.setPortalSynced(true);
                row.recordUpdate(Provider.SYSTEM_PROVIDER_NO, clock.instant());
                return false;
            }
            throw refused;
        }
        if (row.getPortalRequestId() != null && row.getPortalRequestId() != receipt.requestId()) {
            return false;
        }
        row.setPortalRequestId(receipt.requestId());
        row.setPortalSynced(true);
        // Keep paidAt as the local payment record. The request itself is withdrawn at the portal.
        updateStatus(row, receipt.paid() ? PortalPaymentRequest.PAID : PortalPaymentRequest.WITHDRAWN,
                Provider.SYSTEM_PROVIDER_NO);
        return receipt.paid();
    }

    /**
     * A day after the due date, whatever the portal's own clock: by then a create that was never
     * delivered can no longer be delivered.
     */
    private boolean pastReportingWindow(PortalPaymentRequest row) {
        return row.getDueOn().plusDays(1).isBefore(LocalDate.now(clock));
    }

    /**
     * What the always-on retry ({@link PortalPaymentRetryJob}) does for requests that no payment
     * screen will ever touch again: closes the open requests of invoices whose balance is already
     * cleared (a committed payment whose after-save step was lost to a crash or a restart), and, when
     * {@code expire} is set, expires the ones past their due date. Bounded: at most {@code limit}
     * invoices after {@code afterBillingNo}; portal-free.
     *
     * @return the highest invoice number examined (0 when the pass reached the end)
     */
    public int reconcileUnsettled(int afterBillingNo, int limit, boolean expire) {
        return reconcileUnsettled(afterBillingNo, limit, expire, null);
    }

    /**
     * As {@link #reconcileUnsettled(int, int, boolean)}, and with the settlement key it also
     * finishes replacing requests whose balance changed ({@link #replaceChangedRequests}): a payment
     * whose after-save step was lost, a withdraw the portal did not answer, or a replacement not yet
     * sent.
     */
    public int reconcileUnsettled(int afterBillingNo, int limit, boolean expire, PortalJobAssertionSigner job) {
        List<Integer> invoices = Objects.requireNonNull(transactions.execute(
                status -> requests.findBillingNosWithUnsettled(afterBillingNo, limit)));
        boolean portalAvailable = job != null;
        for (int billingNo : invoices) {
            try {
                warnIfLiveForAnotherPatient(billingNo);
                if (expire) {
                    transactions.executeWithoutResult(status -> expireDue(billingNo));
                }
                settleLocally(billingNo);
                replaceChangedRequests(portalAvailable ? job : null, billingNo);
            } catch (PatientPortalException refused) {
                // Keep reconciling locally, but don't spend a timeout on every invoice in the page.
                if (PortalPaymentRetryJob.stopPortalCalls(refused)) {
                    portalAvailable = false;
                }
                LOGGER.warn("Portal payment replacement deferred; kind={}", refused.kind());
            } catch (RuntimeException failed) {
                LOGGER.warn("A portal payment request could not be reconciled; exceptionClass={}",
                        failed.getClass().getSimpleName());
            }
        }
        return invoices.size() < limit ? 0 : invoices.getLast();
    }

    /** Logs (a count only, never an id) that an invoice moved to another patient still has a live request. */
    private void warnIfLiveForAnotherPatient(int billingNo) {
        BillingONCHeader1 header = transactions.execute(status -> headers.find(billingNo));
        if (header != null && header.getDemographicNo() != null) {
            int live = countOpenForOtherPatients(header.getDemographicNo(), billingNo);
            if (live > 0) {
                LOGGER.warn("{} portal payment request(s) are still live for a previous patient of a moved invoice; "
                        + "withdraw them at the portal", live);
            }
        }
    }

    private void expireDue(int billingNo) {
        for (PortalPaymentRequest row : requests.findUnsettledForUpdate(billingNo)) {
            // A request being replaced is withdrawn at the portal by the replace step, not expired here.
            if (!row.needsWithdrawal() && row.pastExpiry(clock) && !cleared(totals.calculateLedgerBalance(billingNo))) {
                updateStatus(row, PortalPaymentRequest.EXPIRED, Provider.SYSTEM_PROVIDER_NO);
            }
        }
    }

    /** Compare at the same precision as the amount sent to the portal. Unknown is never paid. */
    private static boolean cleared(BigDecimal owing) {
        return owing != null && owing.setScale(2, RoundingMode.HALF_UP).signum() <= 0;
    }

    /**
     * This patient's requests for the invoice, newest first. Read-only: it changes nothing locally
     * and tells the portal nothing.
     */
    public List<PortalPaymentRequest> listForInvoice(PatientPortalStaffContext staff, int demographicNo,
            int billingNo) {
        // The staff context was resolved for this patient only, so the invoice must be theirs before
        // anything is settled or reported for it.
        BillingONCHeader1 header = transactions.execute(status -> headers.find(billingNo));
        if (header == null || header.getDemographicNo() == null || header.getDemographicNo() != demographicNo) {
            throw new PortalPaymentRequestException(PortalPaymentRequestException.Reason.INVOICE_NOT_FOUND);
        }
        // Read-only: listing needs only read privileges, so it never settles a request or tells the
        // portal anything under the viewer's identity. Settling after a payment, and reporting it, are
        // done by every payment save and the always-on retry (reconcileUnsettled / reportSettlement).
        // The DAO returns a list (empty when there is none), so the template never hands back null.
        List<PortalPaymentRequest> all = Objects.requireNonNull(
                transactions.execute(status -> requests.findByBillingNo(billingNo)));
        return all.stream().filter(row -> row.getDemographicNo() == demographicNo).toList();
    }

    /**
     * The tax portion of the amount due now: the invoice's GST scaled by the share of the invoice
     * still owing, rounded half even to the cent, so an invoice of 100.00 plus 13.00 GST with 56.50
     * owing says 6.50, not 13.00. Nothing paid yet gives the whole GST. Never more than the amount
     * itself, and 0 when the invoice total or GST is unknown or not positive.
     */
    static long taxCentsOf(BigDecimal gst, BigDecimal invoiceTotal, BigDecimal owing, long amountCents) {
        if (gst == null || invoiceTotal == null || gst.signum() <= 0 || invoiceTotal.signum() <= 0) {
            return 0;
        }
        BigDecimal share = gst.multiply(owing).divide(invoiceTotal, 2, RoundingMode.HALF_EVEN);
        return Math.min(amountCents, Math.max(0, cents(share)));
    }

    /** Whole cents of a money amount, rounded half up to the cent. */
    static long cents(BigDecimal money) {
        return money.setScale(2, RoundingMode.HALF_UP).multiply(CENTS).longValueExact();
    }
}
