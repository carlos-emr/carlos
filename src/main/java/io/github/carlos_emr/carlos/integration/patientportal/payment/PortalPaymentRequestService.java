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
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalException;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalPaymentRequestDto;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalPaymentRequestRequest;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalService;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalStaffContext;
import io.github.carlos_emr.carlos.integration.patientportal.PortalJobAssertionSigner;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Objects;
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
 * owing now ({@link BillingOnInvoiceTotalsService#calculateBalanceOwing}) in whole cents and the
 * invoice's GST as its tax portion, read here when the request is sent. A request whose amount
 * would differ from the open one for the same invoice is refused: staff withdraw the old one first,
 * so the patient is never shown two amounts for one bill.
 *
 * <p><b>The portal is called outside any database transaction</b>, so a slow or failing portal never
 * holds a lock on an invoice. The local row is created first ({@code pending}) with fixed random
 * references; a lost answer is repaired by sending the same operation again, which the portal
 * answers with the original request.
 *
 * <p><b>Paying is separate from telling the portal.</b> {@link #settleLocally} marks the invoice's
 * open requests paid when the balance reaches zero, in its own transaction, and needs no portal
 * privilege; {@link #reportPaid} tells the portal and may be retried by any later call, so a portal
 * outage never undoes or delays recording a payment.
 */
@Service
public class PortalPaymentRequestService {
    private static final Logger LOGGER = MiscUtils.getLogger();
    /** The portal accepts a due date up to this many days ahead. */
    static final int MAX_DUE_DAYS_AHEAD = 365;
    private static final BigDecimal CENTS = BigDecimal.valueOf(100);

    private final PortalPaymentRequestDao requests;
    private final BillingONCHeader1Dao headers;
    private final BillingOnInvoiceTotalsService totals;
    private final BillingONExtDao extensions;
    private final TransactionTemplate transactions;
    private final Supplier<PatientPortalService> portal;
    private final Clock clock;

    /**
     * The portal client is looked up only when a call needs it, the way the staff actions do: its
     * bean is not an injection candidate, and it fails on purpose while the portal is misconfigured.
     */
    @Autowired
    public PortalPaymentRequestService(PortalPaymentRequestDao requests, BillingONCHeader1Dao headers,
            BillingOnInvoiceTotalsService totals, BillingONExtDao extensions,
            PlatformTransactionManager transactionManager) {
        this(requests, headers, totals, extensions, new TransactionTemplate(transactionManager),
                () -> SpringUtils.getBean(PatientPortalService.class), Clock.systemDefaultZone());
    }

    PortalPaymentRequestService(PortalPaymentRequestDao requests, BillingONCHeader1Dao headers,
            BillingOnInvoiceTotalsService totals, BillingONExtDao extensions, TransactionTemplate transactions,
            Supplier<PatientPortalService> portal, Clock clock) {
        this.requests = requests;
        this.headers = headers;
        this.totals = totals;
        this.extensions = extensions;
        this.transactions = transactions;
        this.portal = portal;
        this.clock = clock;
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
        if (isTerminal(sent.request().getStatus())) {
            // The portal answered the replay with a request that is already over (it expires there
            // after 90 days, long before a one-year due date): the local row is now closed, so one
            // more pass issues a request the patient can actually see.
            sent = sendOnce(staff, providerNo, demographicNo, billingNo, category, dueOn);
        }
        return sent;
    }

    private static boolean isTerminal(String status) {
        return PortalPaymentRequest.EXPIRED.equals(status) || PortalPaymentRequest.WITHDRAWN.equals(status);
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
                transactions.executeWithoutResult(status -> close(local.getId()));
            }
            throw refused;
        }
        long portalId = confirmed.request().id();
        // The portal holds the request unseen until CARLOS confirms it saved it. The portal id is
        // committed first, with the row still pending: if the confirm below is lost, the hourly job
        // (confirmSaved) confirms it, and a request CARLOS never committed is never shown.
        boolean awaitingConfirm = Boolean.TRUE.equals(transactions.execute(status ->
                holdPortalId(local.getId(), portalId, confirmed.request().state())));
        String portalState = confirmed.request().state();
        if (awaitingConfirm) {
            portalState = portal.get().confirmPaymentRequest(demographicNo, portalId, staff).state();
        }
        String state = portalState;
        boolean created = Boolean.TRUE.equals(transactions.execute(status -> confirm(local.getId(), portalId, state)));
        return new Sent(requests.find(local.getId()), created);
    }

    /**
     * Records the portal's id for the row and closes it if the portal answered with a request that
     * expired or was withdrawn there. Runs in a transaction.
     *
     * @return whether the row is still pending, and so still needs the portal to be told it was saved
     */
    private boolean holdPortalId(long id, long portalId, String portalState) {
        PortalPaymentRequest row = requests.findForUpdate(id);
        row.setPortalRequestId(portalId);
        if (!PortalPaymentRequest.PAID.equals(row.getStatus())) {
            if ("expired".equals(portalState)) {
                row.setStatus(PortalPaymentRequest.EXPIRED);
            } else if ("withdrawn".equals(portalState)) {
                row.setStatus(PortalPaymentRequest.WITHDRAWN);
            }
        }
        return PortalPaymentRequest.PENDING.equals(row.getStatus());
    }

    /** Pending rows younger than this are left to the staff send that may still be confirming them. */
    static final Duration CONFIRM_GRACE = Duration.ofMinutes(10);

    /**
     * The portal holds an unconfirmed request for at most a day (its confirm window is at most 1440
     * minutes); an older pending row has nothing left at the portal to confirm.
     */
    static final Duration CONFIRM_HORIZON = Duration.ofDays(1);

    /**
     * One page of the hourly confirm.
     *
     * @param resumeAfterId where the next run starts: {@code 0} when this page ended the pass
     * @param answered how many rows the portal answered for (confirmed, or closed there)
     * @param stopped the portal-wide failure that ended the page early, or {@code null}
     */
    public record ConfirmPass(long resumeAfterId, int answered, PatientPortalException stopped) {}

    /**
     * What the hourly job does for a send whose confirm was lost: asks the portal to show each saved,
     * still-pending request, by its operation and invoice reference. Pages through the window by id
     * from {@code afterId}, at most {@code limit} rows, like the settlement retry: the cursor moves
     * before each call, so rows the portal never received (or refuses for a reason of their own)
     * cannot keep newer lost confirms from being reached. A portal-wide failure (transport,
     * throttling, a 5xx, a refused job key, an unexpected 404) ends the page and the next run starts
     * at the row it stopped on; any other refusal of one row is skipped until the next pass.
     */
    public ConfirmPass confirmSaved(PortalJobAssertionSigner job, long afterId, int limit) {
        Instant now = clock.instant();
        List<PortalPaymentRequest> pending = Objects.requireNonNull(transactions.execute(status ->
                requests.findPendingCreatedBetween(Date.from(now.minus(CONFIRM_HORIZON)),
                        Date.from(now.minus(CONFIRM_GRACE)), afterId, limit)));
        if (pending.isEmpty()) {
            return new ConfirmPass(0, 0, null);
        }
        long lastInPage = pending.size() < limit ? pending.getLast().getId() : -1;
        int answered = 0;
        long cursor = afterId;
        for (PortalPaymentRequest row : pending) {
            long before = cursor;
            cursor = row.getId() == lastInPage ? 0 : row.getId();
            PatientPortalService.PaymentConfirmReceipt receipt;
            try {
                receipt = portal.get().confirmSavedOperation(row.getDemographicNo(), row.getOperationId(),
                        row.getInvoiceRef(), row.getPortalRequestId(), job);
            } catch (PatientPortalException refused) {
                if (portalWide(refused)) {
                    // Nothing was learnt about this row, and the failure would end the page whichever
                    // row came first: the next run starts with it again. Skipping it could push its
                    // confirm past the portal's window for unconfirmed requests during an outage.
                    return new ConfirmPass(before, answered, refused);
                }
                // The create never reached the portal (a resend replays it), or the portal refused
                // this one row: the next pass asks again.
                continue;
            }
            transactions.executeWithoutResult(status -> {
                if (holdPortalId(row.getId(), receipt.requestId(), receipt.state())) {
                    confirm(row.getId(), receipt.requestId(), receipt.state());
                }
            });
            answered++;
        }
        return new ConfirmPass(cursor, answered, null);
    }

    /** A failure that says nothing about one row: stop asking until the next run. */
    static boolean portalWide(PatientPortalException failure) {
        return failure.kind() == PatientPortalException.Kind.TRANSPORT_FAILURE
                || failure.kind() == PatientPortalException.Kind.THROTTLED
                || failure.statusCode() >= 500 || failure.statusCode() == 401 || failure.statusCode() == 403
                || (failure.statusCode() == 404
                        && !PatientPortalService.PAYMENT_REQUEST_NOT_FOUND_DETAIL.equals(failure.detail()));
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
        // Being this patient's invoice does not make the patient the payer: an OHIP claim, a WCB
        // claim, a deleted or settled invoice must never put a request in front of the patient.
        if (!patientIsPayer(header)) {
            throw new PortalPaymentRequestException(PortalPaymentRequestException.Reason.PAYER_NOT_PATIENT);
        }
        // The third-party ledger balance, the figure staff see: it counts discounts and credits.
        BigDecimal owing = totals.calculateLedgerBalance(billingNo);
        if (owing == null || owing.signum() <= 0) {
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
            if (row.getDueOn().isBefore(today)) {
                row.setStatus(PortalPaymentRequest.EXPIRED);
                continue;
            }
            unsettled.add(row);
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
        created.setStatus(PortalPaymentRequest.PENDING);
        created.setPortalSynced(false);
        created.setCreatedBy(providerNo);
        created.setCreatedAt(Date.from(clock.instant()));
        requests.persist(created);
        return created;
    }

    /** @return true when this call moved the row from pending to open */
    private boolean confirm(long id, long portalId, String portalState) {
        PortalPaymentRequest row = requests.findForUpdate(id);
        boolean created = PortalPaymentRequest.PENDING.equals(row.getStatus());
        row.setPortalRequestId(portalId);
        // The portal's own state is kept, not assumed: a replay may answer with a request that
        // expired or was withdrawn there, which the patient can no longer see or pay.
        if ("expired".equals(portalState) && !PortalPaymentRequest.PAID.equals(row.getStatus())) {
            row.setStatus(PortalPaymentRequest.EXPIRED);
            return false;
        }
        if ("withdrawn".equals(portalState) && !PortalPaymentRequest.PAID.equals(row.getStatus())) {
            row.setStatus(PortalPaymentRequest.WITHDRAWN);
            return false;
        }
        if (created) {
            row.setStatus(PortalPaymentRequest.OPEN);
        }
        return created;
    }

    private void close(long id) {
        PortalPaymentRequest row = requests.findForUpdate(id);
        if (PortalPaymentRequest.PENDING.equals(row.getStatus())) {
            row.setStatus(PortalPaymentRequest.WITHDRAWN);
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
        if (PortalPaymentRequest.WITHDRAWN.equals(row.getStatus()) || PortalPaymentRequest.EXPIRED.equals(row.getStatus())) {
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
            locked.setStatus(PortalPaymentRequest.WITHDRAWN);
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
            transactions.executeWithoutResult(status -> requests.findForUpdate(row.getId()).setPortalRequestId(id));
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
            transactions.executeWithoutResult(status -> requests.findForUpdate(row.getId()).setPortalRequestId(id));
            return id;
        } catch (PatientPortalException refused) {
            if (absentAfterDueDate(refused)) {
                return null;
            }
            throw refused;
        }
    }

    /**
     * Whether the patient is the payer of this invoice: billed to the patient (the {@code PAT} pay
     * program) and still open for payment. An OHIP, reciprocal or WCB claim, a third-party payer
     * program, a no-charge, deleted or already settled invoice is not the patient's to pay.
     */
    boolean patientIsPayer(BillingONCHeader1 header) {
        String status = header.getStatus();
        if (!"PAT".equals(header.getPayProgram())
                || !(BillingONCHeader1.OPEN.equals(status) || BillingONCHeader1.PATIENT_BILLED.equals(status))) {
            return false;
        }
        // The invoice renderer honors a stored third-party Bill-To, and the patient is then not who
        // pays: the same decision hides the control on the invoice (canRequestPayment).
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
        LocalDate today = LocalDate.now(clock);
        return (int) Objects.requireNonNull(transactions.execute(status -> requests.findByBillingNo(billingNo)))
                .stream()
                .filter(row -> row.getDemographicNo() != demographicNo
                        && (PortalPaymentRequest.OPEN.equals(row.getStatus())
                        || PortalPaymentRequest.PENDING.equals(row.getStatus()))
                        && !row.getDueOn().isBefore(today))
                .count();
    }

    /**
     * Whether staff may ask this patient to pay this invoice at all (it is the patient's invoice, and
     * the patient is the payer). The staff screen uses it to show or hide the Send control, so the
     * screen and {@link #send} cannot disagree.
     */
    public boolean canRequestPayment(int demographicNo, int billingNo) {
        BillingONCHeader1 header = transactions.execute(status -> headers.find(billingNo));
        return header != null && header.getDemographicNo() != null && header.getDemographicNo() == demographicNo
                && Boolean.TRUE.equals(transactions.execute(status -> patientIsPayer(header)));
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
            BillingONCHeader1 header = headers.find(billingNo);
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
            if (!"PAT".equals(header.getPayProgram())) {
                return 0;
            }
            BigDecimal owing = totals.calculateLedgerBalance(billingNo);
            if (owing == null || owing.signum() > 0) {
                return 0;
            }
            Date now = Date.from(clock.instant());
            for (PortalPaymentRequest row : open) {
                row.setStatus(PortalPaymentRequest.PAID);
                row.setPaidAt(now);
                row.setPortalSynced(false);
            }
            return open.size();
        }));
        return settled;
    }

    /**
     * Tells the portal about the invoice's paid requests it has not been told about. Best effort: a
     * portal that cannot be reached leaves the rows for the next call, and never throws, because the
     * payment is already recorded.
     *
     * @param staff null when the caller holds no portal privilege: nothing is sent
     * @return how many requests the portal now knows are paid
     */
    public int reportPaid(PatientPortalStaffContext staff, int billingNo) {
        if (staff == null) {
            return 0;
        }
        // The staff context was resolved for the invoice's current patient, so only that patient's
        // paid rows are told to the portal under it (a corrected invoice may carry an older patient's).
        List<PortalPaymentRequest> waiting = transactions.execute(status -> {
            BillingONCHeader1 header = headers.find(billingNo);
            List<PortalPaymentRequest> paid = requests.findPaidNotSynced(billingNo);
            if (header == null || header.getDemographicNo() == null || paid == null) {
                return List.<PortalPaymentRequest>of();
            }
            return paid.stream().filter(row -> row.getDemographicNo() == header.getDemographicNo()).toList();
        });
        int reported = 0;
        for (PortalPaymentRequest row : waiting == null ? List.<PortalPaymentRequest>of() : waiting) {
            try {
                Long portalId = portalIdOf(staff, row, false);
                if (portalId != null) {
                    portal.get().markPaymentRequestPaid(row.getDemographicNo(), portalId, staff);
                }
                markSynced(row.getId());
                reported++;
            } catch (PortalPaymentRequestException unconfirmed) {
                // A concurrent create may still arrive. The next attempt will look up the operation again.
            } catch (PatientPortalException refused) {
                if (refused.kind() == PatientPortalException.Kind.CONFLICT
                        && PatientPortalService.PAYMENT_REQUEST_STATE_CONFLICT_DETAIL.equals(refused.detail())) {
                    // The portal will never take this one as paid (it was withdrawn there while the
                    // payment was being saved): stop asking, or every later view would warn again.
                    markSynced(row.getId());
                }
                LOGGER.warn("A paid payment request was not reported to the portal; exceptionClass={}",
                        refused.getClass().getSimpleName());
            } catch (IllegalStateException unreachable) {
                // Nothing about the request is logged: the class names the failure, the row stays.
                LOGGER.warn("A paid payment request was not reported to the portal; exceptionClass={}",
                        unreachable.getClass().getSimpleName());
            }
        }
        return reported;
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
    boolean reportSettlement(PortalPaymentRequest row, PortalJobAssertionSigner job) {
        PatientPortalService.PaymentSettlementReceipt receipt;
        try {
            receipt = portal.get().reportPaidOperation(row.getDemographicNo(), row.getOperationId(),
                    row.getInvoiceRef(), row.getPortalRequestId(), job);
        } catch (PatientPortalException refused) {
            // A create that never reached the portal cannot arrive after its due date (the portal
            // refuses it as past due), so no request was ever shown to the patient and there is
            // nothing to report: stop retrying instead of asking every hour for ever.
            if (row.getPortalRequestId() == null && pastReportingWindow(row)
                    && (absentAfterDueDate(refused) || (refused.statusCode() == 404
                    && PatientPortalService.PAYMENT_REQUEST_NOT_FOUND_DETAIL.equals(refused.detail())))) {
                markSynced(row.getId());
                return false;
            }
            throw refused;
        }
        long remoteId = receipt.requestId();
        transactions.executeWithoutResult(status -> {
            PortalPaymentRequest current = requests.findForUpdate(row.getId());
            if (current != null && PortalPaymentRequest.PAID.equals(current.getStatus())
                    && row.getDemographicNo() == current.getDemographicNo()
                    && row.getInvoiceRef().equals(current.getInvoiceRef())
                    && row.getOperationId().equals(current.getOperationId())
                    && (current.getPortalRequestId() == null || current.getPortalRequestId() == remoteId)) {
                current.setPortalRequestId(remoteId);
                current.setPortalSynced(true);
            }
        });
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
     * What the hourly job does for requests that no payment screen will ever touch again: closes
     * the open requests of invoices whose balance is already cleared (a committed payment whose
     * after-save step was lost to a crash or a restart), and expires the ones past their due date.
     * Bounded: at most {@code limit} invoices after {@code afterBillingNo}; portal-free.
     *
     * @return the highest invoice number examined (0 when the pass reached the end)
     */
    public int reconcileUnsettled(int afterBillingNo, int limit) {
        List<Integer> invoices = Objects.requireNonNull(transactions.execute(
                status -> requests.findBillingNosWithUnsettled(afterBillingNo, limit)));
        for (int billingNo : invoices) {
            try {
                warnIfLiveForAnotherPatient(billingNo);
                transactions.executeWithoutResult(status -> expireDue(billingNo));
                settleLocally(billingNo);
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
        LocalDate today = LocalDate.now(clock);
        for (PortalPaymentRequest row : requests.findUnsettledForUpdate(billingNo)) {
            if (row.getDueOn().isBefore(today) && !isBalanceCleared(billingNo)) {
                row.setStatus(PortalPaymentRequest.EXPIRED);
            }
        }
    }

    /** A cleared balance means the row is settled below, not expired, even if its due date passed. */
    private boolean isBalanceCleared(int billingNo) {
        BigDecimal owing = totals.calculateLedgerBalance(billingNo);
        return owing != null && owing.signum() <= 0;
    }

    private void markSynced(long id) {
        transactions.executeWithoutResult(status -> requests.findForUpdate(id).setPortalSynced(true));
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
        // done by the payment save and the hourly job (reconcileUnsettled / reportSettlement).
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
