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


package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.appt.ApptStatusData;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.RedirectValidationUtils;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.sec.UnauthenticatedRejectionResolver;
import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPBillingNote;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPReconcile;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.TeleplanClaimFields;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingHistoryDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingNote;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Saves the BC bill under review ({@code billingCreated.jsp}): one invoice header and one claim
 * line per service line, with their archive rows and notes, and the linked appointment's status.
 *
 * <p>Each rendering of the review is saved once (issue #7115). Its {@link FormSubmissionGuard} token
 * ({@link FormSubmissionGuard.Scope#BILLING_BC_SAVE}, bound to the bill's {@link BcBillStaging} key)
 * is claimed before anything is read or written; a double click, a reload of the saved page or a
 * resent request ends as the first save did and bills nothing again. A post without a token is
 * refused: every review page issues one. Two reviews of the same bill carry different tokens, so
 * the bill itself is also taken for the save ({@link BcBillStaging#beginSave}): a second save of it
 * is refused while the first runs, and a review older than the bill's last change (another review
 * of it, or one already saved with "Another Bill") is refused instead of billing it again.
 * Everything the save writes commits in one transaction, so a failure part-way leaves nothing
 * stored and the review can be submitted again. A finished bill is closed
 * ({@link BcBillStaging#finish}), so Back to its form and Save cannot bill it again either;
 * "Another Bill" keeps it open for the next bill.</p>
 */
@PageController
public class BillingSaveBillingController extends PageSupport {
    /** Recorded for a repeat of a save that ended on the saved page. */
    static final String SAVED_RESULT = "saved";
    /** Recorded for a repeat of a save that went on to the next bill of the same patient. */
    static final String ANOTHER_BILL_RESULT = "anotherBill";
    /** Recorded, with the saved invoice numbers, for a repeat of a save that opened the receipt. */
    static final String RECEIPT_RESULT_PREFIX = "receipt:";
    /** The private bill review's receipt button (billingCreated.jsp). */
    static final String RECEIPT_SUBMIT = "Save and Print Receipt";
    /** The button's value before #4439; the packaged WAF refuses it, but a direct Tomcat request may still send it. */
    static final String LEGACY_RECEIPT_SUBMIT = "Save & Print Receipt";
    private static final String BILLING_SESSION_EXPIRED_KEY = "billing.billingSave.sessionExpired";
    private static final String BILLING_SESSION_EXPIRED_FALLBACK = "Billing session expired.";
    private static final String MALFORMED_BILLING_REQUEST_KEY = "billing.billingSave.malformedBillingRequest";
    private static final String MALFORMED_BILLING_REQUEST_FALLBACK =
            "Malformed billing request. Please return to billing and retry.";
    private static final String MALFORMED_APPOINTMENT_NO_KEY = "billing.billingSave.malformedAppointmentNo";
    /** MessageFormat pattern consumed by {@link #formatMalformedAppointmentMessage(String, String)}. */
    private static final String MALFORMED_APPOINTMENT_NO_FALLBACK = "Malformed appointment number \"{0}\". "
            + "Please return to billing and re-select the appointment.";
    private static final String X_CONTENT_TYPE_OPTIONS = "X-Content-Type-Options";
    private static final String NOSNIFF = "nosniff";

    private final SecurityInfoManager securityInfoManager;

    private static Logger log = MiscUtils.getLogger();
    private final AppointmentArchiveDao appointmentArchiveDao;
    private final OscarAppointmentDao appointmentDao;

    private final BillingmasterDAO billingmasterDAO;
    private final BillingServiceDao billingServiceDao;
    private final PlatformTransactionManager platformTransactionManager;

    public BillingSaveBillingController(SecurityInfoManager securityInfoManager,
            AppointmentArchiveDao appointmentArchiveDao, OscarAppointmentDao appointmentDao,
            @Qualifier("billingmasterDAO") BillingmasterDAO billingmasterDAO, BillingServiceDao billingServiceDao,
            PlatformTransactionManager platformTransactionManager) {
        this.securityInfoManager = securityInfoManager;
        this.appointmentArchiveDao = appointmentArchiveDao;
        this.appointmentDao = appointmentDao;
        this.billingmasterDAO = billingmasterDAO;
        this.billingServiceDao = billingServiceDao;
        this.platformTransactionManager = platformTransactionManager;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @RequestMapping(path = "/billing/CA/BC/SaveBilling", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/billing/CA/BC/billingSaved.jsp")
    @Outcome(name = "anotherBill", view = "/WEB-INF/jsp/billing/CA/BC/billingBC.jsp")
    @Outcome(name = "submissionRefused", view = "/WEB-INF/jsp/common/formSubmissionRefused.jsp")
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String execute() throws IOException, ServletException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();

        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        LoggedInInfo loggedInInfo = authenticatedBillingUser(request);
        if (loggedInInfo == null) {
            rejectUnauthenticatedBillingSave(request, response);
            return NONE;
        }

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }

        // One save per rendered review (issue #7115), claimed before the bill is read or validated.
        // A repeat of a saved review ends as the first save did and writes nothing.
        FormSubmissionGuard.Attempt attempt = FormSubmissionGuard.attempt(request.getSession(),
                request.getParameter(FormSubmissionGuard.PARAMETER), FormSubmissionGuard.Scope.BILLING_BC_SAVE,
                request.getParameter(BcBillStaging.KEY_PARAMETER), FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        switch (attempt.verdict()) {
            case PROCEED -> {
                try (FormSubmissionGuard.Claim claim = attempt.claim()) {
                    return saveReviewedBill(request, response, loggedInInfo, claim);
                }
            }
            case ALREADY_SAVED -> {
                return answerSavedRepeat(request, response, attempt.result());
            }
            // Every review page issues a token, so a post without one came from no review page.
            case ABSENT -> {
                return FormSubmissionGuard.refuse(request, response, FormSubmissionGuard.Verdict.STALE);
            }
            default -> {
                return FormSubmissionGuard.refuse(request, response, attempt.verdict());
            }
        }
    }

    /**
     * Takes the bill the review names for this request alone and saves it. Another review of the
     * same bill holds another token, so without this both could bill it.
     */
    private String saveReviewedBill(HttpServletRequest request, HttpServletResponse response, LoggedInInfo loggedInInfo,
                                    FormSubmissionGuard.Claim claim) throws IOException {
        BcBillStaging.SaveAttempt start = BcBillStaging.beginSave(request,
                request.getParameter(BcBillStaging.REVISION_PARAMETER));
        switch (start.outcome()) {
            case STARTED -> {
                try {
                    return saveBill(request, response, loggedInInfo, claim, start.bill());
                } finally {
                    BcBillStaging.endSave(request);
                }
            }
            case BUSY -> {
                return FormSubmissionGuard.refuse(request, response, FormSubmissionGuard.Verdict.IN_PROGRESS);
            }
            case STALE -> {
                return FormSubmissionGuard.refuse(request, response, FormSubmissionGuard.Verdict.STALE);
            }
            default -> {
                rejectExpiredBillingSession(request, response);
                return NONE;
            }
        }
    }

    /**
     * Validates and saves the bill, then routes to the page the pressed button asks for. Returns
     * before writing anything when a value is unusable.
     *
     * @param claim the review's claim
     * @param bean the bill, taken for this request by {@link BcBillStaging#beginSave}
     */
    private String saveBill(HttpServletRequest request, HttpServletResponse response, LoggedInInfo loggedInInfo,
                            FormSubmissionGuard.Claim claim, BillingSessionBean bean) throws IOException {

        // Recheck mandatory rule availability at the write boundary, including submissions whose review was bypassed.
        try {
            if (billingServiceDao.findTimeRules() == null || billingServiceDao.findAllConditionRules() == null) {
                throw new org.springframework.dao.DataRetrievalFailureException("Billing rules are unavailable");
            }
        } catch (jakarta.persistence.PersistenceException | org.springframework.dao.DataAccessException
                | org.springframework.transaction.TransactionException unavailable) {
            response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE, "Billing validation rules are unavailable. Retry before saving.");
            return NONE;
        }

        bean.setCreator(loggedInInfo.getLoggedInProviderNo());

        MiscUtils.getLogger().debug("BC billing appointment link present={}", bean.getApptNo() != null);

        ArrayList<BillingBillingManager.BillingItem> billItem = bean.getBillItem();

        int appointmentNo;
        int paymentMethod;
        Integer wcbId = null;
        Map<String, Double> priceOverrides;
        try {
            appointmentNo = parseOptionalAppointmentNo(bean.getApptNo());
        } catch (IllegalArgumentException malformedAppointmentNo) {
            rejectMalformedAppointmentNo(request, response, bean.getApptNo(), malformedAppointmentNo);
            return NONE;
        }
        try {
            paymentMethod = parseRequiredInteger(bean.getPaymentType(), "payment type");
            if ("WCB".equals(bean.getBillingType())) {
                wcbId = parseRequiredInteger(bean.getWcbId(), "WCB id");
            }
            priceOverrides = parsePriceOverrides(request, billItem);
        } catch (IllegalArgumentException malformedBillingValue) {
            rejectMalformedBillingValue(request, response, malformedBillingValue);
            return NONE;
        }

        // The appointment, every line's header and claim, their archive rows and the notes commit
        // together (issue #7115): BillingmasterDAO.save joins this transaction, so a failure part-way
        // leaves nothing stored and the review can be submitted again without billing a line twice.
        Integer claimWcbId = wcbId;
        List<String> savedBillingIds = new TransactionTemplate(platformTransactionManager)
                .execute(status -> {
                    claim.storageStarted();
                    updateAppointmentStatus(bean, appointmentNo);
                    return writeLines(bean, billItem, appointmentNo, paymentMethod, claimWcbId, priceOverrides);
                });

        if (bean.getBillingType().equals("WCB")) {
            // Legacy WCB billing still records the WCB id on each Billingmaster row above. Keep
            // this branch as the existing operational marker until WCB linkage is redesigned as a
            // dedicated model/migration rather than an inline billing-save concern.
            MiscUtils.getLogger().debug("BC billing save includes WCB linkage");
        }

        boolean anotherBill = "Another Bill".equals(submit);
        // The button posts a machine value. Retain both former display-label values: "& Print" in a request value is CRS rule 932115's Windows
        // "print" command, so the packaged front door answered every Save & Print Receipt with 403 (#4439). The old
        // value is still accepted from a review page rendered before the change.
        boolean receipt = !anotherBill && ("saveAndPrintReceipt".equals(submit)
                || RECEIPT_SUBMIT.equals(submit) || LEGACY_RECEIPT_SUBMIT.equals(submit));
        // Committed: a repeat of this review now ends where this request does.
        if (anotherBill) {
            claim.saved(ANOTHER_BILL_RESULT);
            // The same bill stays open for the next one; store its updated state again. Storing it
            // gives it a new revision, so no other review rendered before this save can bill it.
            BcBillStaging.save(request, bean);
            return ANOTHER_BILL_RESULT;
        }
        claim.saved(receipt ? RECEIPT_RESULT_PREFIX + String.join(",", savedBillingIds) : SAVED_RESULT);
        // Saved and finished with: nothing can bill this bill again.
        BcBillStaging.finish(request);
        if (receipt) {
            String redirectUrl = receiptRedirectUrl(request.getContextPath(), savedBillingIds);
            sendReceiptRedirect(response, redirectUrl);
            return NONE;
        }

        return SUCCESS;
    }

    /**
     * Writes one invoice header and one claim line per service line, with each line's archive row
     * and notes, inside the caller's transaction.
     *
     * @return the new invoice numbers, in line order
     */
    private List<String> writeLines(BillingSessionBean bean, List<BillingBillingManager.BillingItem> billItem,
                                    int appointmentNo, int paymentMethod, Integer wcbId,
                                    Map<String, Double> priceOverrides) {
        Date curDate = new Date();
        String dataCenterId = CarlosProperties.getInstance().getProperty("dataCenterId");
        char billingAccountStatus = getBillingAccountStatus(bean);
        char paymentMode = (bean.getEncounter().equals("E") && !bean.getBillingType().equals("ICBC") && !bean.getBillingType().equals("Pri") && !bean.getBillingType().equals("WCB")) ? 'E' : '0';
        List<String> savedBillingIds = new ArrayList<>();

        for (BillingBillingManager.BillingItem bItem : billItem) {

            Billing billing = getBillingObj(bean, curDate, billingAccountStatus, appointmentNo);
            if (priceOverrides.containsKey(bItem.getServiceCode())) {
                Double updatedPrice = priceOverrides.get(bItem.getServiceCode());
                log.debug("Applying BC billing price override for serviceCode={}",
                        LogSafe.sanitize(bItem.getServiceCode()));
                bItem.price = updatedPrice;
                bItem.getLineTotal();
            }

            billingmasterDAO.save(billing);
            String billingid = "" + billing.getId();

            savedBillingIds.add(billingid);
            String billedAmount = paymentMode == 'E' ? "0.00" : bItem.getDispLineTotal();

            Billingmaster billingmaster = saveBill(billingid, "" + billingAccountStatus, dataCenterId,
                    billedAmount, "" + paymentMode, bean, bItem, appointmentNo, paymentMethod);

            if (bean.getBillingType().equals("WCB")) {
                billingmaster.setWcbId(wcbId);
            }
            billingmasterDAO.save(billingmaster);
            String billingMasterId = "" + billingmaster.getBillingmasterNo();
            this.createBillArchive(billingMasterId);

            //Changed March 8th to be included side this loop,  before only one billing would get this information.
            if (bean.getCorrespondenceCode().equals("N") || bean.getCorrespondenceCode().equals("B")) {

                MSPBillingNote n = new MSPBillingNote();
                n.addNote(billingMasterId, bean.getCreator(), bean.getNotes());

            }
            if (bean.getMessageNotes() != null && !bean.getMessageNotes().trim().equals("")) {
                BillingNote n = new BillingNote();
                n.addNote(billingMasterId, bean.getCreator(), bean.getMessageNotes());
            }
        }
        return savedBillingIds;
    }

    /**
     * Ends a repeat of a saved review where its first save ended, without writing: the saved page,
     * the bill form for the next bill, or the receipt of the invoices that save stored.
     */
    private String answerSavedRepeat(HttpServletRequest request, HttpServletResponse response, String result)
            throws IOException {
        if (result.startsWith(RECEIPT_RESULT_PREFIX)) {
            List<String> savedIds = Arrays.asList(result.substring(RECEIPT_RESULT_PREFIX.length()).split(","));
            sendReceiptRedirect(response, receiptRedirectUrl(request.getContextPath(), savedIds));
            return NONE;
        }
        if (ANOTHER_BILL_RESULT.equals(result)) {
            // The bill was kept open for the next one; show its form again.
            if (billingSessionBean(request) == null) {
                rejectExpiredBillingSession(request, response);
                return NONE;
            }
            return ANOTHER_BILL_RESULT;
        }
        return SUCCESS;
    }

    /**
     * Returns the logged-in billing user without creating a new session.
     *
     * <p>BC billing save is a mutator, so missing session or missing {@code user} must be rejected
     * before any privilege checks or DAO writes occur.</p>
     */
    private LoggedInInfo authenticatedBillingUser(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute("user") == null) {
            return null;
        }
        return LoggedInInfo.getLoggedInInfoFromSession(request);
    }

    /**
     * The bill this window's review form belongs to, named by its key ({@link BcBillStaging}),
     * without assuming the session is still valid, for answering a repeat of an "Another Bill" save
     * with the bill form again. It used to be the login-wide session bill, so a save in one window
     * billed the patient and appointment of whichever bill another window had opened last (issue
     * #4673).
     */
    private BillingSessionBean billingSessionBean(HttpServletRequest request) {
        return BcBillStaging.resume(request);
    }

    /**
     * Sends a bad-request response for a BC billing request whose bill is no longer open: an
     * expired session, a replayed submit, or a window whose bill was dropped for newer ones
     * ({@link BcBillStaging}). The bill form and its review answer the same way.
     *
     * <p>The response body is written directly instead of using {@code sendError}; otherwise the
     * servlet error-page mapping replaces the localized operator guidance.</p>
     */
    static void rejectExpiredBillingSession(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        log.warn("Rejected a BC billing request because its bill is no longer open: method={}, uri={}, remote={}",
                LogSafe.sanitize(request.getMethod()),
                LogSafe.sanitizeUri(request.getRequestURI()),
                LogSafe.sanitize(request.getRemoteAddr()));
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        preparePlainTextRejection(response);
        writeBody(request, response,
                message(request.getLocale(), BILLING_SESSION_EXPIRED_KEY, BILLING_SESSION_EXPIRED_FALLBACK));
    }

    /**
     * Resolves short direct-response messages from the same resource bundle used by the billing JSPs.
     *
     * <p>Resolution mirrors the login action: preferred locale, then English, then the supplied
     * hardcoded fallback. A missing key should not turn a rejected billing submit into a server
     * error. Callers that feed the result to {@link MessageFormat} must remember that single quotes
     * are escape characters in translated patterns.</p>
     */
    // Package-private so direct-response fallback behavior can be pinned without servlet plumbing.
    static String message(Locale locale, String key, String fallback) {
        Locale effectiveLocale = locale == null ? Locale.ENGLISH : locale;
        String localized = messageFromBundle(effectiveLocale, key);
        if (localized != null) {
            return localized;
        }

        if (!Locale.ENGLISH.getLanguage().equals(effectiveLocale.getLanguage())) {
            String english = messageFromBundle(Locale.ENGLISH, key);
            if (english != null) {
                return english;
            }
        }
        return fallback;
    }

    /**
     * Looks up one resource-bundle message for a non-null locale.
     */
    private static String messageFromBundle(Locale locale, String key) {
        ResourceBundle bundle;
        try {
            bundle = ResourceBundle.getBundle("oscarResources", locale);
        } catch (MissingResourceException e) {
            log.warn("Missing billing save resource bundle: locale={}",
                    LogSafe.sanitize(String.valueOf(locale)));
            return null;
        }

        try {
            return bundle.getString(key);
        } catch (MissingResourceException e) {
            log.warn("Missing billing save resource bundle key: key={}, locale={}",
                    LogSafe.sanitize(key), LogSafe.sanitize(String.valueOf(locale)));
            return null;
        }
    }

    /**
     * Rejects non-empty appointment numbers that cannot be parsed before any billing writes occur.
     *
     * <p>Dropping malformed values to appointment {@code 0} would silently save an unlinked bill.
     * A direct bad-request response keeps the operator-visible contract clear and avoids mutating
     * billing state when the appointment linkage is ambiguous. This writes the localized body
     * explicitly instead of using {@code sendError}, because the container error page would otherwise
     * replace the response body.</p>
     */
    private void rejectMalformedAppointmentNo(
            HttpServletRequest request,
            HttpServletResponse response,
            String rawAppointmentNo,
            IllegalArgumentException malformedAppointmentNo) throws IOException {

        log.warn("Rejected BC billing save because appointment number is malformed: "
                        + "method={}, uri={}, remote={}, apptNo={}",
                LogSafe.sanitize(request.getMethod()),
                LogSafe.sanitizeUri(request.getRequestURI()),
                LogSafe.sanitize(request.getRemoteAddr()),
                LogSafe.sanitize(rawAppointmentNo),
                malformedAppointmentNo);
        String messagePattern = message(request.getLocale(),
                MALFORMED_APPOINTMENT_NO_KEY, MALFORMED_APPOINTMENT_NO_FALLBACK);
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        preparePlainTextRejection(response);
        writeBody(request, response, formatMalformedAppointmentMessage(messagePattern, rawAppointmentNo));
    }

    /**
     * Rejects malformed required billing fields before any database mutation occurs.
     */
    private void rejectMalformedBillingValue(
            HttpServletRequest request,
            HttpServletResponse response,
            IllegalArgumentException malformedBillingValue) throws IOException {

        log.warn("Rejected BC billing save because a required numeric field is malformed: "
                        + "method={}, uri={}, remote={}, reason={}",
                LogSafe.sanitize(request.getMethod()),
                LogSafe.sanitizeUri(request.getRequestURI()),
                LogSafe.sanitize(request.getRemoteAddr()),
                LogSafe.sanitize(malformedBillingValue.getMessage()),
                malformedBillingValue);
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        preparePlainTextRejection(response);
        writeBody(request, response,
                message(request.getLocale(),
                        MALFORMED_BILLING_REQUEST_KEY,
                        MALFORMED_BILLING_REQUEST_FALLBACK));
    }

    /**
     * Formats the localized malformed-appointment response body.
     *
     * <p>{@link MessageFormat} treats single quotes as escape delimiters. Translators often write
     * natural-language apostrophes without doubling them, which can make {@code {0}} render
     * literally. The first pass preserves correctly escaped translations; if the appointment
     * placeholder survives and the pattern has an unescaped quote, the second pass escapes only those
     * unescaped quotes. Invalid patterns skip recovery and use the appointment-specific fallback so
     * operator logs do not imply quote recovery was attempted.</p>
     */
    static String formatMalformedAppointmentMessage(String messagePattern, String rawAppointmentNo) {
        String sanitizedAppointmentNo = LogSafe.sanitizeForDisplay(rawAppointmentNo);
        MessagePatternResult result = formatMessagePatternOnce(
                messagePattern, sanitizedAppointmentNo, MALFORMED_APPOINTMENT_NO_FALLBACK);
        if (result.usedFallback()) {
            return result.message();
        }

        String formatted = result.message();
        if (containsUnsubstitutedAppointmentPlaceholder(formatted, sanitizedAppointmentNo)) {
            if (!hasUnescapedSingleQuote(messagePattern)) {
                log.warn("Billing save message pattern left appointment placeholder unsubstituted: "
                        + "pattern={}", LogSafe.sanitize(messagePattern));
                return formatted;
            }
            log.warn("Billing save message pattern left appointment placeholder unsubstituted; "
                    + "retrying with escaped single quotes");
            result = formatMessagePatternOnce(
                    escapeUnescapedSingleQuotes(messagePattern),
                    sanitizedAppointmentNo,
                    MALFORMED_APPOINTMENT_NO_FALLBACK);
            formatted = result.message();
            if (containsUnsubstitutedAppointmentPlaceholder(formatted, sanitizedAppointmentNo)) {
                log.warn("Billing save message pattern still left appointment placeholder "
                        + "unsubstituted after quote recovery: pattern={}",
                        LogSafe.sanitize(messagePattern));
            }
        }
        return formatted;
    }

    private static MessagePatternResult formatMessagePatternOnce(
            String messagePattern,
            String sanitizedAppointmentNo,
            String fallbackPattern) {

        try {
            return new MessagePatternResult(
                    MessageFormat.format(messagePattern, sanitizedAppointmentNo), false);
        } catch (IllegalArgumentException e) {
            log.warn("Billing save message pattern is invalid; using hardcoded fallback: pattern={}",
                    LogSafe.sanitize(messagePattern), e);
            return new MessagePatternResult(
                    fallbackPattern.replace("{0}", sanitizedAppointmentNo), true);
        }
    }

    /**
     * Detects whether a rendered message still contains the appointment placeholder outside the
     * sanitized appointment value itself. A literal appointment number such as {@code bad-{0}} must
     * not look like a translation failure.
     */
    private static boolean containsUnsubstitutedAppointmentPlaceholder(
            String formatted,
            String sanitizedAppointmentNo) {

        if (!formatted.contains("{0}")) {
            return false;
        }
        if (sanitizedAppointmentNo == null || sanitizedAppointmentNo.isEmpty()) {
            return true;
        }
        return formatted.replace(sanitizedAppointmentNo, "").contains("{0}");
    }

    /**
     * Returns true when the pattern has at least one single quote that is not already doubled for
     * {@link MessageFormat}.
     */
    private static boolean hasUnescapedSingleQuote(String messagePattern) {
        for (int i = 0; i < messagePattern.length(); i++) {
            if (messagePattern.charAt(i) == '\'') {
                if (i + 1 < messagePattern.length() && messagePattern.charAt(i + 1) == '\'') {
                    i++;
                    continue;
                }
                return true;
            }
        }
        return false;
    }

    /**
     * Escapes only single quotes that are not already escaped for {@link MessageFormat}.
     */
    private static String escapeUnescapedSingleQuotes(String messagePattern) {
        StringBuilder escaped = new StringBuilder(messagePattern.length());
        for (int i = 0; i < messagePattern.length(); i++) {
            char current = messagePattern.charAt(i);
            if (current != '\'') {
                escaped.append(current);
                continue;
            }
            escaped.append("''");
            if (i + 1 < messagePattern.length() && messagePattern.charAt(i + 1) == '\'') {
                i++;
            }
        }
        return escaped.toString();
    }

    /**
     * Writes a direct billing-rejection body after the caller has selected status and content type.
     *
     * <p>The request is used only for sanitized diagnostics if an upstream wrapper has already
     * obtained the servlet output stream and the writer path is unavailable.</p>
     */
    private static void writeBody(HttpServletRequest request, HttpServletResponse response, String body) throws IOException {
        try {
            response.getWriter().write(body); // nosemgrep: java.servlets.security.servletresponse-writer-xss.servletresponse-writer-xss, java.servlets.security.servletresponse-writer-xss-deepsemgrep.servletresponse-writer-xss-deepsemgrep, java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- every caller has set text/plain with nosniff (preparePlainTextRejection), so a browser never reads the body as HTML
        } catch (IllegalStateException writerUnavailable) {
            log.warn("Response writer unavailable while writing BC billing rejection body; "
                            + "falling back to output stream: method={}, uri={}, remote={}",
                    LogSafe.sanitize(request.getMethod()),
                    LogSafe.sanitizeUri(request.getRequestURI()),
                    LogSafe.sanitize(request.getRemoteAddr()),
                    writerUnavailable);
            response.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8)); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- plain text with nosniff, as above
        }
    }

    private static void preparePlainTextRejection(HttpServletResponse response) {
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("text/plain;charset=UTF-8");
        response.setHeader(X_CONTENT_TYPE_OPTIONS, NOSNIFF);
    }

    private record MessagePatternResult(String message, boolean usedFallback) {
    }

    /**
     * Delegates unauthenticated billing-save rejection to the shared login policy.
     */
    private void rejectUnauthenticatedBillingSave(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        try {
            UnauthenticatedRejectionResolver.rejectUnauthenticatedRequest(request, response);
        } catch (IOException e) {
            log.warn("Unable to reject unauthenticated BC billing save request: method={}, uri={}, remote={}",
                    LogSafe.sanitize(request.getMethod()),
                    LogSafe.sanitizeUri(request.getRequestURI()),
                    LogSafe.sanitize(request.getRemoteAddr()),
                    e);
            if (!response.isCommitted()) {
                response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            } else {
                log.error("BC billing save rejection failed after response commit", e);
            }
        }
    }

    // Package-private so the legacy receipt redirect shape can be tested without saving bills.
    static String receiptRedirectUrl(String contextPath, Iterable<String> billingIds) {
        StringBuilder redirectUrl = new StringBuilder(contextPath == null ? "" : contextPath);
        redirectUrl.append("/billing/CA/BC/billingView?");
        for (String billingId : billingIds) {
            redirectUrl.append("billing_no=")
                    .append(URLEncoder.encode(String.valueOf(billingId), StandardCharsets.UTF_8))
                    .append("&");
        }
        redirectUrl.append("receipt=yes");
        return redirectUrl.toString();
    }

    // nosemgrep: java.lang.security.audit.unvalidated-redirect.unvalidated-redirect -- redirectUrl is generated server-side by receiptRedirectUrl(...), URL-encodes billing_no values, and is accepted only after RedirectValidationUtils.isValidRelativeRedirect(...)
    private void sendReceiptRedirect(HttpServletResponse response, String redirectUrl) throws IOException {
        if (!RedirectValidationUtils.isValidRelativeRedirect(redirectUrl)) {
            log.error("Refused unsafe BC billing receipt redirect: redirectUrl={}",
                    LogSafe.sanitize(redirectUrl));
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return;
        }
        response.sendRedirect(redirectUrl);
    }

    /**
     * Updates the linked appointment after the request-level appointment number has been parsed.
     *
     * <p>The caller parses once before any persistence so malformed non-empty appointment numbers
     * reject the request instead of silently saving a bill detached from its appointment.</p>
     *
     * <p>The appointment is locked here, before any claim is inserted, as the appointment unbill
     * ({@code BcClaimUnbillService}) locks it before it reads the appointment's claims and as the
     * Ontario save does. The two then run one after the other: an unbill sees the claims a save
     * committed, and the two never wait on each other's rows in opposite order.</p>
     */
    private void updateAppointmentStatus(BillingSessionBean bean, int apptNo) {
        if (apptNo == 0) {
            return;
        }

        Appointment appt = appointmentDao.findForUpdate(apptNo);
        if (appt == null) {
            log.warn("BC billing save could not update linked appointment because it was not found");
            return;
        }

        String billStatus = new ApptStatusData().billStatus(appt.getStatus());
        log.debug("BC billing save updating linked appointment status");

        appointmentArchiveDao.archiveAppointment(appt);
        appt.setStatus(billStatus);
        appt.setLastUpdateUser(bean.getCreator());
        appointmentDao.merge(appt);
    }

    private Billing getBillingObj(final BillingSessionBean bean, final Date curDate,
                                  final char billingAccountStatus, final int appointmentNo) {

        Billing bill = new Billing();
        bill.setDemographicNo(Integer.parseInt(bean.getPatientNo()));
        bill.setProviderNo(bean.getBillingProvider());
        bill.setAppointmentNo(appointmentNo);
        bill.setDemographicName(bean.getPatientName());
        bill.setHin(bean.getPatientPHN());
        bill.setUpdateDate(curDate);
        bill.setBillingDate(MyDateFormat.getSysDate(bean.getServiceDate()));
        bill.setTotal(bean.getGrandtotal());
        bill.setStatus("" + billingAccountStatus);
        bill.setDob(bean.getPatientDoB());
        bill.setVisitDate(MyDateFormat.getSysDate(bean.getAdmissionDate()));
        bill.setVisitType(bean.getVisitType());
        bill.setProviderOhipNo(bean.getBillingPracNo());
        bill.setApptProviderNo(bean.getApptProviderNo());
        bill.setCreator(bean.getCreator());
        bill.setBillingtype(bean.getBillingType());
        return bill;
    }

    private char getBillingAccountStatus(BillingSessionBean bean) {
        char billingAccountStatus = 'O';
        if ("DONOTBILL".equals(bean.getBillingType())) {
            //bean.setBillingType("MSP"); //RESET this to MSP to get processed
            billingAccountStatus = 'N';
        } else if ("WCB".equals(bean.getBillingType())) {
            billingAccountStatus = 'O';
        } else if (MSPReconcile.BILLTYPE_PRI.equals(bean.getBillingType())) {
            billingAccountStatus = 'P';
        }
        return billingAccountStatus;
    }

    public String convertDate8Char(String s) {
        String sdate = "00000000", syear = "", smonth = "", sday = "";
        if (s != null) {

            if (s.indexOf("-") != -1) {

                syear = s.substring(0, s.indexOf("-"));
                s = s.substring(s.indexOf("-") + 1);
                smonth = s.substring(0, s.indexOf("-"));
                if (smonth.length() == 1) {
                    smonth = "0" + smonth;
                }
                s = s.substring(s.indexOf("-") + 1);
                sday = s;
                if (sday.length() == 1) {
                    sday = "0" + sday;
                }

                sdate = syear + smonth + sday;

            } else {
                sdate = s;
            }
        } else {
            sdate = "00000000";

        }
        return sdate;
    }


    /**
     * Parses the optional BC appointment number.
     *
     * <p>Blank and legacy literal {@code "null"} mean no linked appointment. Any other malformed
     * value is rejected by the caller before billing rows are saved, so data entry mistakes are not
     * hidden as appointment {@code 0}.</p>
     *
     * @param raw raw appointment number from the billing session bean
     * @return parsed appointment number, or {@code 0} when the request has no appointment link
     * @throws IllegalArgumentException when a non-empty appointment value is not numeric
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private static int parseOptionalAppointmentNo(String raw) {
        if (raw == null || raw.trim().isEmpty() || raw.trim().equalsIgnoreCase("null")) {
            return 0;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("malformed BC billing appointment number", e);
        }
    }

    /**
     * Parses required numeric billing fields before the save loop starts.
     *
     * @param raw raw numeric value from the billing session bean
     * @param fieldName PHI-safe field label used only in logs and exception messages
     * @return parsed integer value
     * @throws IllegalArgumentException when the value is null, blank, or not numeric
     */
    private static int parseRequiredInteger(String raw, String fieldName) {
        if (raw == null || raw.trim().isEmpty()) {
            throw new IllegalArgumentException("missing BC billing " + fieldName);
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("malformed BC billing " + fieldName, e);
        }
    }

    private static Map<String, Double> parsePriceOverrides(
            HttpServletRequest request,
            Iterable<BillingBillingManager.BillingItem> billItems) {

        Map<String, Double> priceOverrides = new HashMap<>();
        if (billItems == null) {
            return priceOverrides;
        }
        for (BillingBillingManager.BillingItem billItem : billItems) {
            String serviceCode = billItem.getServiceCode();
            String updatedPrice = request.getParameter("dispPrice+" + serviceCode);
            if (updatedPrice == null || updatedPrice.trim().isEmpty()) {
                continue;
            }
            try {
                double parsedPrice = Double.parseDouble(updatedPrice.trim());
                if (!Double.isFinite(parsedPrice)) {
                    throw new NumberFormatException("non-finite price");
                }
                priceOverrides.put(serviceCode, parsedPrice);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException(
                        "malformed BC billing display price for service code "
                                + LogSafe.sanitizeForDisplay(serviceCode),
                        e);
            }
        }
        return priceOverrides;
    }

    /**
     * Adds a new entry into the billing_history table
     */
    private void createBillArchive(String billingMasterNo) {
        BillingHistoryDAO dao = new BillingHistoryDAO();
        dao.createBillingHistoryArchive(billingMasterNo);
    }

    private Billingmaster saveBill(String billingid, String billingAccountStatus, String dataCenterId,
                                   String billedAmount, String paymentMode, BillingSessionBean bean,
                                   BillingBillingManager.BillingItem billItem, int appointmentNo,
                                   int paymentMethod) {
        return saveBill(billingid, billingAccountStatus, dataCenterId, billedAmount, paymentMode,
                bean, "" + billItem.getUnit(), "" + billItem.getServiceCode(), appointmentNo,
                paymentMethod);
    }

    private Billingmaster saveBill(String billingid, String billingAccountStatus, String dataCenterId,
                                   String billedAmount, String paymentMode, BillingSessionBean bean,
                                   String billingUnit, String serviceCode, int appointmentNo,
                                   int paymentMethod) {
        Billingmaster bill = new Billingmaster();

        String timeCall = bean.getTimeCall();
        String startTime = bean.getStartTime();
        String endTime = bean.getEndTime();

        if (timeCall != null && timeCall.contains(":")) {
            timeCall = timeCall.replace(":", "");
        }

        if (startTime != null && startTime.contains(":")) {
            startTime = startTime.replace(":", "");
        }

        if (endTime != null && endTime.contains(":")) {
            endTime = endTime.replace(":", "");
        }

        bill.setBillingNo(Integer.parseInt(billingid));
        bill.setCreatedate(new Date());
        bill.setBillingstatus(billingAccountStatus);
        bill.setDemographicNo(Integer.parseInt(bean.getPatientNo()));
        bill.setAppointmentNo(appointmentNo);
        bill.setClaimcode("C02");
        bill.setDatacenter(dataCenterId);
        bill.setPayeeNo(bean.getBillingGroupNo());
        bill.setPractitionerNo(bean.getBillingPracNo());
        bill.setPhn(bean.getPatientPHN());


        bill.setNameVerify(bean.getPatientFirstName(), bean.getPatientLastName());
        bill.setDependentNum(bean.getDependent());
        bill.setBillingUnit(billingUnit); //"" + billItem.getUnit());
        bill.setClarificationCode(bean.getVisitLocation().substring(0, 2));

        String anatomicalArea = "00";
        bill.setAnatomicalArea(anatomicalArea);
        bill.setAfterHour(bean.getAfterHours());
        String newProgram = "00";
        bill.setNewProgram(newProgram);
        bill.setBillingCode(serviceCode); //billItem.getServiceCode());
        bill.setBillAmount(billedAmount);
        bill.setPaymentMode(paymentMode);
        bill.setServiceDate(convertDate8Char(bean.getServiceDate())); //aka: xml_appointment_date
        bill.setServiceToDay(bean.getService_to_date());
        bill.setSubmissionCode(bean.getSubmissionCode());
        bill.setExtendedSubmissionCode(" ");
        bill.setDxCode1(bean.getDx1());
        bill.setDxCode2(bean.getDx2());
        bill.setDxCode3(bean.getDx3());
        bill.setDxExpansion(" ");

        bill.setServiceLocation(bean.getVisitType().substring(0, 1));
        bill.setReferralFlag1(TeleplanClaimFields.referralType(bean.getReferType1(), bean.getReferral1()));
        bill.setReferralNo1(bean.getReferral1());
        bill.setReferralFlag2(TeleplanClaimFields.referralType(bean.getReferType2(), bean.getReferral2()));
        bill.setReferralNo2(bean.getReferral2());

        bill.setTimeCall(timeCall);
        bill.setServiceStartTime(startTime);
        bill.setServiceEndTime(endTime);

        bill.setBirthDate(convertDate8Char(bean.getPatientDoB()));
        bill.setOfficeNumber("");
        bill.setCorrespondenceCode(bean.getCorrespondenceCode());
        bill.setClaimComment(bean.getShortClaimNote());
        bill.setMvaClaimCode(bean.getMva_claim_code());
        bill.setIcbcClaimNo(bean.getIcbc_claim_no());
        bill.setFacilityNo(bean.getFacilityNum());
        bill.setFacilitySubNo(bean.getFacilitySubNum());
        bill.setPaymentMethod(paymentMethod);

        if (TeleplanClaimFields.namesOtherInsurer(bean.getPatientHCType(), bean.getBillRegion())) {

            bill.setOinInsurerCode(bean.getPatientHCType());
            bill.setOinRegistrationNo(bean.getPatientPHN());
            bill.setOinBirthdate(convertDate8Char(bean.getPatientDoB()));
            bill.setOinFirstName(bean.getPatientFirstName());
            bill.setOinSecondName(" ");
            bill.setOinSurname(bean.getPatientLastName());
            bill.setOinSexCode(bean.getPatientSex());
            bill.setOinAddress(bean.getPatientAddress1());
            bill.setOinAddress2(bean.getPatientAddress2());
            bill.setOinAddress3("");
            bill.setOinAddress4("");
            bill.setOinPostalcode(bean.getPatientPostal());

            bill.setPhn("0000000000");
            bill.setNameVerify("0000");
            bill.setDependentNum("00");
            bill.setBirthDate("00000000");

        }
        log.debug("Prepared BC billing row for serviceCode={}", LogSafe.sanitize(bill.getBillingCode()));
        return bill;
    }

    @FormField
    private String submit;
    @FormField
    private String[] billingIds;

    public String getSubmit() {
        return submit;
    }

    public void setSubmit(String submit) {
        this.submit = submit;
    }

    public String[] getBillingIds() {
        return billingIds;
    }

    public void setBillingIds(String[] billingIds) {
        this.billingIds = billingIds;
    }
}
