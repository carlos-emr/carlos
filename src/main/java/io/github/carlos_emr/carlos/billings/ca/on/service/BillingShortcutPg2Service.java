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

import io.github.carlos_emr.carlos.billings.ca.on.support.BillingOnRequestParameters;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Calendar;
import java.util.Enumeration;
import java.util.GregorianCalendar;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Set;
import java.util.regex.Pattern;
import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.SxmlMisc;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.billing.CA.dao.BillingDetailDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillingDetail;
import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingPercLimitDao;
import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingPercLimit;
import io.github.carlos_emr.carlos.billings.ca.on.BillingMoney;
import io.github.carlos_emr.carlos.billings.ca.on.support.BillingReviewServiceParam;
import io.github.carlos_emr.carlos.billings.ca.on.support.BillingServiceLine;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingShortcutPg2ViewModel;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Multi-step service for {@code billingShortcutPg2.jsp}, the fast-track
 * confirmation page that:
 *
 * <ol>
 *   <li>Reads provider + demographic context to render the patient header.</li>
 *   <li>On page 1's Next: prices each selected service date at the fees in force that day
 *       and renders the Confirmation, which shows every date's charge and names any date a
 *       requested code has no fee on (#7283, #7300).</li>
 *   <li>On submit ({@code addition=Confirm}): prices the dates again, refuses the save
 *       before anything is written when any date cannot be priced, persists one claim per
 *       date, each with its own date's per-line and percent-code totals, as
 *       {@code Billing} + {@code BillingDetail} rows (or through
 *       {@code BillingClaimSubmissionService} for the new-billing pipeline), and
 *       hands the JSP a navigation directive (close window / redirect to pg1).</li>
 * </ol>
 *
 * <p>Owns the 6 inline {@code SpringUtils.getBean} lookups the JSP body used to
 * perform: BillingDao, BillingDetailDao, ProviderDao, DemographicDao,
 * BillingServiceDao, BillingPercLimitDao.</p>
 *
 * <p>Class is named {@code *Service} (not {@code *ViewModelAssembler}) because
 * it both reads view-state AND persists Billing/BillingDetail rows on the
 * confirm path — see {@code docs/architecture/layer-names.md} decision rule 4
 * (anything that writes / mutates state / calls across DAOs as the main verb
 * of a single business op is a {@code *Service}). A future split into
 * read-only assembler + write-only persister is tracked separately.</p>
 *
 * <p>All write paths run under a single {@code @Transactional} boundary
 * declared on the class — persistence + validation rollback together if
 * any step throws after the {@code Confirm} branch is entered.</p>
 *
 * @since 2026-04-26
 */
@org.springframework.stereotype.Service
@org.springframework.transaction.annotation.Transactional
public class BillingShortcutPg2Service {
    private static final String BILL_TYPE_PARAMETER = "xml_billtype";
    /** A service date as page 1's calendar writes it. */
    private static final Pattern SERVICE_DAY = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");
    private static final String UNIT_ERROR =
            errorLine("service units for OHIP, WCB and bonus claims must be a whole number from 1 to 99.");
    /** Every other bill's unit count must be a number, as the main billing review requires. */
    private static final String UNIT_NUMBER_ERROR =
            errorLine("service units must be decimal numbers of at most four characters, such as 1 or 0.5.");
    /** Refuses a stale or replayed Save of a bill that is not a Ministry claim and has such a count. */
    static final String UNIT_NUMBER_SAVE_REJECTED =
            "Save rejected: service units must be decimal numbers of at most four characters. Return to edit the bill.";
    private static final String PICK_FROM_CALENDAR = " Use Back to Edit and pick the service dates from the calendar.";
    /** Page 1's grid checkbox for a service code: this prefix, then the code. */
    private static final String FORM_CODE_PARAMETER = "code_xml_";
    /** The unit count beside a grid code: this prefix, then the code as the checkbox names it. */
    private static final String FORM_UNIT_PARAMETER = "unit_xml_";

    // The whole class runs read-write because the persist branch needs it.
    // The read-only no-save / calculate-only exits in {@link #assemble} get
    // the tx wrapper too, which is harmless but misses Hibernate's
    // read-only optimisations. A future refactor should extract
    // {@code persistBills(...)} into a sibling {@code *Persister} bean and
    // mark this class {@code @Transactional(readOnly = true)}.

    private final BillingDao billingDao;
    private final BillingDetailDao billingDetailDao;
    private final ProviderDao providerDao;
    private final DemographicDao demographicDao;
    private final BillingServiceDao billingServiceDao;
    private final BillingPercLimitDao billingPercLimitDao;
    private final BillingClaimSubmissionService saveObj;

    public BillingShortcutPg2Service(BillingDao billingDao,
                                    BillingDetailDao billingDetailDao,
                                    ProviderDao providerDao,
                                    DemographicDao demographicDao,
                                    BillingServiceDao billingServiceDao,
                                    BillingPercLimitDao billingPercLimitDao,
                                    BillingClaimSubmissionService saveObj) {
        this.billingDao = billingDao;
        this.billingDetailDao = billingDetailDao;
        this.providerDao = providerDao;
        this.demographicDao = demographicDao;
        this.billingServiceDao = billingServiceDao;
        this.billingPercLimitDao = billingPercLimitDao;
        this.saveObj = saveObj;
    }

    /**
     * Build the confirmation-page view model.
     *
     * @param request in-flight request — provides patient/provider IDs,
     *                bill-line params, submit-button decision
     * @param loggedInInfo logged-in user — provider-no derived locally as
     *                     {@code userNo} for the {@code creator} field on
     *                     persisted {@code Billing} rows
     * @return populated view model. The {@code postSaveAction} field tells the
     *         JSP what to render after the form body (close popup, redirect).
     */
    public BillingShortcutPg2ViewModel assemble(HttpServletRequest request, LoggedInInfo loggedInInfo) {
        String userNo = loggedInInfo == null || loggedInInfo.getLoggedInProviderNo() == null
                ? "" : loggedInInfo.getLoggedInProviderNo();
        BillingShortcutPg2ViewModel.Builder b = BillingShortcutPg2ViewModel.builder();

        Provider provider = providerDao.getProvider(request.getParameter("xml_provider"));
        if (provider != null) {
            b.providerOhipNo(provider.getOhipNo()).providerRmaNo(provider.getRmaNo());
        }

        DemoContext demo = loadDemographic(request.getParameter("demographic_no"));
        applyDemoToBuilder(b, demo);
        applyJspViewFieldsToBuilder(b, request);

        if (!shouldSave(request)) {
            return b.postSaveAction(BillingShortcutPg2ViewModel.PostSaveAction.NONE).build();
        }

        // Page 1's Next posts here without addition=Confirm, and this renders the Confirmation page;
        // its Save and Save and Back post back with addition=Confirm. Each selected service date is
        // saved as its own claim at the fees in force that day, so each is priced on its own: the
        // Confirmation shows every date's charge (#7283), and names a date that cannot be priced,
        // which stops the save before any claim is written (#7300).
        Review review = review(request);
        b.calculationHtml(review.html).totalAmount(review.total);
        b.warningMsg(demo.warningMsg + String.join("", review.warnings));
        b.errorMsg(demo.errorMsg + String.join("", review.errors));
        b.saveRefused(!review.errors.isEmpty());

        if (!"Confirm".equals(trim(request.getParameter("addition")))) {
            return b.postSaveAction(BillingShortcutPg2ViewModel.PostSaveAction.NONE).build();
        }

        // The Confirmation offers no Save while it names an error, so these refuse a stale or
        // replayed save, before anything is written.
        if (review.unitRefused) {
            throw new BillingValidationException(
                    BillingReviewServiceParam.isMinistryBillType(request.getParameter(BILL_TYPE_PARAMETER))
                            ? BillingClaimSubmissionService.MINISTRY_UNIT_SAVE_REJECTED : UNIT_NUMBER_SAVE_REJECTED);
        }
        if (!review.errors.isEmpty()) {
            throw new BillingValidationException(BillingValidationException.PublicReason.HOSPITAL_DATE_NOT_PRICED);
        }

        persistBills(request, review.claims, demo, provider, userNo);

        BillingShortcutPg2ViewModel.PostSaveAction action = postSaveAction(request);
        String redirectUrl = action == BillingShortcutPg2ViewModel.PostSaveAction.REDIRECT_TO_PG1
                ? buildPg1RedirectUrl(request, demo, userNo) : "";
        return b.calculationHtml(review.html + "<br>Billing records were added.<br>")
                .postSaveAction(action)
                .redirectUrl(redirectUrl)
                .build();
    }

    /**
     * Where the Confirmation window goes once its bills are saved: Save closes it, Save and
     * Back reopens page 1 for the next bill.
     *
     * <p>The Confirmation page names its buttons {@code button}. {@code submit} is page 1's
     * Next, which the page echoes back as a hidden field, so it reads "Next" whichever button
     * was pressed; deciding from it sent Save back to page 1 too, which looks like an unsaved
     * bill and invites a second save (#5055). A post without {@code button} still decides from
     * {@code submit}, as before.</p>
     *
     * @param request the Confirmation page's save post
     * @return {@code CLOSE_WINDOW} for Save, otherwise {@code REDIRECT_TO_PG1}
     */
    static BillingShortcutPg2ViewModel.PostSaveAction postSaveAction(HttpServletRequest request) {
        String button = request.getParameter("button");
        String choice = button == null || button.isEmpty() ? request.getParameter("submit") : button;
        return "Save".equals(choice)
                ? BillingShortcutPg2ViewModel.PostSaveAction.CLOSE_WINDOW
                : BillingShortcutPg2ViewModel.PostSaveAction.REDIRECT_TO_PG1;
    }

    /**
     * Prices each service date page 1's calendar wrote into {@code billDate}, one per line, at the
     * fees in force that day, as {@link #persistBills} saves them, and composes the Confirmation's
     * calculation: one block per date and the bill's total when there are several dates, or the
     * single date's calculation as it has always read. A list with no date, or text that is not a
     * calendar date, is an error rather than skipped, so no date the clinician chose is quietly
     * left off the bill.
     */
    // FindSecBugs POTENTIAL_XML_INJECTION: service dates are parsed LocalDate ISO strings, rowsHtml is pre-encoded by calculate(), and totals are BigDecimal values.
    @SuppressFBWarnings(
            value = "POTENTIAL_XML_INJECTION",
            justification = "serviceDate is LocalDate.toString(), rowsHtml is built by calculate() with SafeEncode.forHtml, and totals are BigDecimal amounts")
    private Review review(HttpServletRequest request) {
        Review review = new Review();
        List<String> serviceDates = Arrays.stream(nullToEmpty(request.getParameter("billDate")).split("\\s+"))
                .filter(text -> !text.isEmpty()).toList();
        if (serviceDates.isEmpty()) {
            review.errors.add(errorLine("no service date was chosen." + PICK_FROM_CALENDAR));
        }
        Set<LocalDate> chosen = new HashSet<>();
        for (String text : serviceDates) {
            LocalDate day = serviceDay(text);
            if (day == null) {
                review.errors.add(errorLine("\"" + SafeEncode.forHtml(text) + "\" is not a service date."
                        + PICK_FROM_CALENDAR));
                continue;
            }
            if (!chosen.add(day)) {
                // The calendar takes a day off the list when it is picked again, so only an edited
                // or replayed request names a day twice; it would bill that day twice.
                review.errors.add(errorLine("service date " + day + " is listed more than once."
                        + PICK_FROM_CALENDAR));
                continue;
            }
            CalcResult calc = calculate(request, day.toString());
            review.claims.add(new DatedClaim(day.toString(), calc));
            review.unitRefused |= calc.unitRefused;
            review.errors.addAll(calc.errors);
            review.warnings.addAll(calc.warnings);
        }
        if (review.unitRefused || review.claims.isEmpty()) {
            // No calculation, as a refused single date has always shown: a unit that is not a
            // whole number cannot be priced.
            return review;
        }
        if (review.claims.size() == 1) {
            CalcResult only = review.claims.getFirst().calc();
            review.html = "<tr><td colspan='2'>Calculation</td></tr>" + only.rowsHtml + totalRow("Total: ", only.total);
            review.total = only.total;
            return review;
        }
        StringBuilder html = new StringBuilder();
        BigDecimal total = new BigDecimal("0.00");
        for (DatedClaim claim : review.claims) {
            html.append("<tr><td colspan='2'>Calculation for ").append(claim.serviceDate()).append("</td></tr>")
                    .append(claim.calc().rowsHtml)
                    .append(totalRow("Total for " + claim.serviceDate() + ": ", claim.calc().total));
            total = total.add(claim.calc().amount);
        }
        html.append("<tr><td align='right' colspan='2'><b>Total for ").append(review.claims.size())
                .append(" claims: ").append(total).append("</b></td></tr>");
        review.html = html.toString();
        review.total = total.toPlainString();
        return review;
    }

    /** {@code text} as the calendar day it names in YYYY-MM-DD form, or null when it names none. */
    private static LocalDate serviceDay(String text) {
        if (!SERVICE_DAY.matcher(text).matches()) {
            return null;
        }
        try {
            return LocalDate.parse(text);
        } catch (DateTimeParseException notACalendarDay) {
            return null;
        }
    }

    /** One line of the Confirmation's red error text; {@code html} must already be encoded. */
    private static String errorLine(String html) {
        return "<br><font color='red'>Error: " + html + "</font><br>";
    }

    private static String totalRow(String label, String total) {
        return "<tr><td align='right' colspan='2'>" + label + total + "</td></tr>";
    }

    private static boolean shouldSave(HttpServletRequest request) {
        String submit = request.getParameter("submit");
        return "Next".equals(submit) || "Save".equals(submit) || "Save and Back".equals(submit);
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private DemoContext loadDemographic(String demoNo) {
        DemoContext ctx = new DemoContext();
        if (demoNo == null || demoNo.isEmpty()) {
            return ctx;
        }
        Demographic demo = demographicDao.getDemographic(demoNo);
        if (demo == null) {
            return ctx;
        }
        ctx.demo = demo;
        ctx.first = nullToEmpty(demo.getFirstName());
        ctx.last = nullToEmpty(demo.getLastName());

        String sex = demo.getSex();
        if ("M".equals(sex)) {
            sex = "1";
        } else if ("F".equals(sex)) {
            sex = "2";
        }
        ctx.sex = nullToEmpty(sex);

        if (demo.getHin() != null && demo.getVer() != null) {
            ctx.hin = demo.getHin() + demo.getVer();
        }

        String hcType = demo.getHcType();
        if (hcType == null || hcType.isEmpty() || hcType.length() < 2) {
            ctx.hcType = "ON";
        } else {
            ctx.hcType = hcType.substring(0, 2).toUpperCase();
        }

        ctx.dobYy = nullToEmpty(demo.getYearOfBirth());
        ctx.dobMm = nullToEmpty(demo.getMonthOfBirth());
        ctx.dobDd = nullToEmpty(demo.getDateOfBirth());
        if (ctx.dobMm.length() == 1) ctx.dobMm = "0" + ctx.dobMm;
        if (ctx.dobDd.length() == 1) ctx.dobDd = "0" + ctx.dobDd;
        ctx.dob = ctx.dobYy + ctx.dobMm + ctx.dobDd;

        if (demo.getFamilyDoctor() == null) {
            ctx.refDoctor = "N/A";
            ctx.refDoctorOhip = "000000";
        } else {
            String rd = SxmlMisc.getXmlContent(demo.getFamilyDoctor(), "rd");
            String rdohip = SxmlMisc.getXmlContent(demo.getFamilyDoctor(), "rdohip");
            ctx.refDoctor = rd == null ? "" : rd;
            ctx.refDoctorOhip = rdohip == null ? "" : rdohip;
        }

        StringBuilder warn = new StringBuilder();
        StringBuilder err = new StringBuilder();
        if (demo.getHin() == null || demo.getHin().isEmpty()) {
            warn.append("<br><font color='orange'>Warning: The patient does not have a valid HIN. </font><br>");
        }
        if (ctx.refDoctorOhip != null && !ctx.refDoctorOhip.isEmpty() && ctx.refDoctorOhip.length() != 6) {
            warn.append("<br><font color='orange'>Warning: the referral doctor's no is wrong. </font><br>");
        }
        if (ctx.dob.length() != 8) {
            ctx.errorFlagged = true;
            err.append("<br><font color='red'>Error: The patient does not have a valid DOB. </font><br>");
        }
        ctx.warningMsg = warn.toString();
        ctx.errorMsg = err.toString();
        return ctx;
    }

    private void applyDemoToBuilder(BillingShortcutPg2ViewModel.Builder b, DemoContext c) {
        b.demoFirst(c.first).demoLast(c.last)
                .demoSex(c.sex).displaySex("1".equals(c.sex) ? "Male" : "Female")
                .demoDobYy(c.dobYy).demoDobMm(c.dobMm).demoDobDd(c.dobDd)
                .demoHin(c.hin).demoHcType(c.hcType)
                .referralDoctor(c.refDoctor).referralDoctorOhip(c.refDoctorOhip)
                .errorMsg(c.errorMsg).warningMsg(c.warningMsg).errorFlagged(c.errorFlagged);
    }

    /**
     * Populate the JSP-presentation fields the legacy scriptlet body computed
     * inline: provider-name labels (resolved via the session-scoped
     * {@code providerBean} populated at login), visit-type / bill-type /
     * location split-on-pipe labels, SLI-applicable flag, request-param
     * echoes for the hidden-input loop, and the pre-rendered billDate column
     * HTML. Centralizing these in the service keeps the JSP body 100% EL.
     */
    private void applyJspViewFieldsToBuilder(BillingShortcutPg2ViewModel.Builder b,
                                             HttpServletRequest request) {
        java.util.Properties providerBean;
        // nosemgrep: tainted-session-from-http-request -- providerBean is built post-auth from DAO-sourced active providers
        Object beanObj = request.getSession().getAttribute("providerBean"); // NOSONAR javabugs:S2259 - getSession() never returns null
        providerBean = (beanObj instanceof java.util.Properties) ? (java.util.Properties) beanObj : new java.util.Properties();

        String xmlProvider = nullToEmpty(request.getParameter("xml_provider"));
        String assgProviderNo = nullToEmpty(request.getParameter("assgProvider_no"));

        b.billingProviderLabel(providerBean.getProperty(xmlProvider, ""));
        b.assignedProviderLabel(providerBean.getProperty(assgProviderNo, ""));

        b.visitTypeLabel(splitOnPipeAfter(request.getParameter("xml_visittype")));
        b.billTypeLabel(splitOnPipeAfter(request.getParameter(BILL_TYPE_PARAMETER)));
        b.visitLocationLabel(splitOnPipeAfter(request.getParameter("xml_location")));

        // SLI code: take everything after the | (the "label" half), then
        // compare against configured clinic_no. If it begins with that
        // value, the field is "Not Applicable" — the legacy treated SLI
        // codes that match the clinic prefix as N/A.
        String sliCode = BillingOnRequestParameters.sliLabel(request.getParameter("xml_slicode"));
        String clinicNoTrim = io.github.carlos_emr.CarlosProperties.getInstance()
                .getProperty("clinic_no", "").trim();
        boolean sliNotApplicable = isSliNotApplicable(sliCode, clinicNoTrim);
        b.sliCode(sliCode).sliNotApplicable(sliNotApplicable);

        b.admissionDate(nullToEmpty(request.getParameter("xml_vdate")));
        b.demographicName(nullToEmpty(io.github.carlos_emr.carlos.billing.CA.BillingPatientContext.name(request)));
        b.dxCode(nullToEmpty(request.getParameter("dxCode")));
        b.rulePerc(nullToEmpty(request.getParameter("rulePerc")));
        b.referralDocName(nullToEmpty(request.getParameter("referralDocName")));
        b.referralCodeParam(nullToEmpty(request.getParameter("referralCode")));

        // billDate may contain a newline-separated list of dates (multi-row
        // billing). Each line is HTML-encoded and joined with <br> so the JSP
        // can output the result without further escaping.
        String billDateRaw = request.getParameter("billDate");
        if (billDateRaw == null) {
            b.billDateHtml("");
        } else {
            StringBuilder sb = new StringBuilder();
            String[] parts = billDateRaw.split("\\n");
            for (int i = 0; i < parts.length; i++) {
                if (i > 0) sb.append("<br>");
                sb.append(SafeEncode.forHtml(parts[i]));
            }
            b.billDateHtml(sb.toString());
        }

        // Hidden-input loop echo map — capture every request param verbatim
        // so the JSP renders one <c:forEach> rather than iterating
        // request.getParameterNames() inline. The original loop emitted
        // <input type="hidden" name="<param>" value="<param value>"> for
        // every parameter; the map preserves that exact behaviour.
        java.util.Map<String, String> echoes = new java.util.LinkedHashMap<>();
        Enumeration<String> en = request.getParameterNames();
        while (en.hasMoreElements()) {
            String name = en.nextElement();
            String v = request.getParameter(name);
            echoes.put(name, v == null ? "" : v);
        }
        b.requestParamEchoes(echoes);
    }

    /** Returns the substring after the first {@code |} delimiter, the whole
     *  value when it has no pipe, or empty string when the input is null. The
     *  legacy XML-attribute pattern stored "key|label" pairs in many param
     *  values; OSCAR 19's {@code substring(indexOf("|")+1)} kept a pipe-less
     *  value whole, and the SLI code option posts exactly that. */
    static String splitOnPipeAfter(String s) {
        if (s == null) return "";
        int pipe = s.indexOf('|');
        return pipe < 0 ? s : s.substring(pipe + 1);
    }

    /** True when the SLI code reads "Not Applicable": it is blank (the page-1
     *  "N/A" option posts an empty value when clinic_no is unset), or it begins
     *  with the configured clinic number. */
    static boolean isSliNotApplicable(String sliCode, String clinicNo) {
        if (sliCode == null || sliCode.isBlank()) return true;
        return clinicNo != null && !clinicNo.isEmpty() && sliCode.startsWith(clinicNo);
    }

    // FindSecBugs IMPROPER_UNICODE, POTENTIAL_XML_INJECTION: case-insensitive comparison of an internal billing code; HTML review rows encode all text values with SafeEncode.forHtml and append numeric BigDecimal/int amounts and pre-encoded unpricedRows.
    @SuppressFBWarnings(
            value = {"IMPROPER_UNICODE", "POTENTIAL_XML_INJECTION"},
            justification = "IMPROPER_UNICODE: case-insensitive comparison of a billing service code; POTENTIAL_XML_INJECTION: HTML calculation rows encode all dynamic strings with SafeEncode.forHtml and append numeric BigDecimal/int values and pre-encoded unpricedRows")
    private CalcResult calculate(HttpServletRequest request, String serviceDate) {
        // Prices the bill on one service date: first the typed rows (`serviceDate{i}` with
        // `serviceUnit{i}`), then the codes ticked in page 1's grid (`code_xml_<code>`), each at the
        // fee in force on that date.
        int NUMTYPEINFIELD = 5;
        CalcResult result = new CalcResult();
        List<BillingServiceLine> lines = new ArrayList<>();
        List<PercentageCodeRow> percentageRows = new ArrayList<>();
        StringBuilder unpricedRows = new StringBuilder();

        String rulePerc = request.getParameter("rulePerc");
        if (rulePerc == null) rulePerc = "allAboveCode";
        int rulePercLabelNum = -1;

        String[] billrec = new String[]{"", "", "", "", ""};
        String[] billrecunit = new String[]{"", "", "", "", ""};
        int recordCount = 0;
        for (int i = 0; i < NUMTYPEINFIELD; i++) {
            String code = request.getParameter("serviceDate" + i);
            // A blank row is skipped, not the end of the list: a code typed below a blank row
            // used to be left off the bill without a word.
            if (code == null || code.isBlank()) continue;
            billrec[recordCount] = code.trim();
            String unit = request.getParameter("serviceUnit" + i);
            billrecunit[recordCount] = (unit == null || unit.isEmpty()) ? "1" : unit;
            recordCount++;
        }

        java.util.Date billDate = ConversionUtils.fromDateString(serviceDate);
        for (int i = 0; i < recordCount; i++) {
            BillingService fee = feeInForce(billrec[i], billDate, serviceDate, result, unpricedRows);
            if (fee == null) {
                continue;
            }
            if (isFeeLine(fee)) {
                lines.add(new BillingServiceLine(billrec[i], fee.getDescription(), billrecunit[i], fee.getValue()));
            } else {
                if (!"allAboveCode".equals(rulePerc) && rulePercLabelNum == -1) {
                    rulePercLabelNum = (i - 1 == -1) ? 0 : i - 1;
                }
                percentageRows.add(new PercentageCodeRow(billrec[i], fee.getPercentage(), billrecunit[i],
                        fee.getDescription()));
            }
        }

        // Codes ticked in page 1's grid post as code_xml_<code>, with their count in
        // unit_xml_<code>. Each is priced as a typed code is, at the fee in force on this date. The
        // grid's hidden price, percentage and description are page 1's display of today's fee, so
        // they are not read: a ticked code was billed at today's rate on an earlier date, and with
        // no fee at all on a date before its first fee.
        Enumeration<String> names = request.getParameterNames();
        while (names.hasMoreElements()) {
            String name = names.nextElement();
            if (!name.startsWith(FORM_CODE_PARAMETER) || name.length() == FORM_CODE_PARAMETER.length()) {
                continue;
            }
            String formCode = name.substring(FORM_CODE_PARAMETER.length());
            String code = formCode.toUpperCase(Locale.ROOT);
            String unit = request.getParameter(FORM_UNIT_PARAMETER + formCode);
            if (unit == null || unit.isEmpty()) {
                unit = "1";
            }
            BillingService fee = feeInForce(code, billDate, serviceDate, result, unpricedRows);
            if (fee == null) {
                continue;
            }
            if (isFeeLine(fee)) {
                lines.add(new BillingServiceLine(code, fee.getDescription(), unit, fee.getValue()));
            } else {
                percentageRows.add(new PercentageCodeRow(code, fee.getPercentage(), unit, fee.getDescription()));
            }
        }

        // "Only Above" takes a percentage of the codes typed above the first percentage code typed. A
        // code ticked in the list has no row among them, so when every percentage code is ticked there
        // is nothing to take it of. Refuse it rather than guess: a premium may be paid only on some of
        // the bill's codes, so the biller says which ones it covers.
        if (!"allAboveCode".equals(rulePerc) && rulePercLabelNum == -1 && !percentageRows.isEmpty()) {
            for (PercentageCodeRow row : percentageRows) {
                String shown = SafeEncode.forHtml(row.code());
                result.errors.add(errorLine("percentage code " + shown + " is ticked in the code list, so Cal.% mode"
                        + " Only Above, which takes a percentage of the codes typed above a percentage code, has"
                        + " nothing to take it of. Use Back to Edit and choose Cal.% mode All, or untick " + shown
                        + " and type it below the codes it applies to."));
                unpricedRows.append(unpricedRow(shown, "Not priced in Cal.% mode Only Above"));
            }
            percentageRows.clear();
        }

        // A percentage line is priced once, whatever unit count was entered; say so rather than
        // letting the unit look honoured.
        for (PercentageCodeRow row : percentageRows) {
            String unit = nullToEmpty(row.unit()).trim();
            if (!"1".equals(unit) && !"01".equals(unit)) {
                result.warnings.add("<br><font color='orange'>Warning: percentage code "
                        + SafeEncode.forHtml(row.code())
                        + " is billed once; its unit count was ignored.</font><br>");
            }
        }

        // A bad count is an error, not a warning: the save is refused. A Ministry claim's count must be
        // a whole number from 1 to 99; any other bill's must be a number, as the main billing review
        // requires, where one that was not failed the page.
        boolean ministryBill = BillingReviewServiceParam.isMinistryBillType(request.getParameter(BILL_TYPE_PARAMETER));
        for (BillingServiceLine line : lines) {
            String refusal = unitRefusal(ministryBill, line.unit());
            if (refusal != null) {
                result.unitRefused = true;
                result.errors.add(refusal);
                return result;
            }
        }

        int size = percentageRows.size();
        String[] aMinFee = new String[size];
        String[] aMaxFee = new String[size];
        boolean[] aLimits = new boolean[size];
        for (int idx2 = 0; idx2 < size; idx2++) {
            PercentageCodeRow row = percentageRows.get(idx2);
            for (BillingPercLimit bpl : billingPercLimitDao.findByServiceCodeAndLatestDate(row.code(), billDate)) {
                aLimits[idx2] = true;
                aMinFee[idx2] = bpl.getMin();
                aMaxFee[idx2] = bpl.getMax();
            }
        }

        StringBuilder msg = new StringBuilder();
        BigDecimal bdTotal = new BigDecimal("0").setScale(2, RoundingMode.HALF_UP);
        BigDecimal bdPercBase = new BigDecimal("0").setScale(2, RoundingMode.HALF_UP);
        for (int i = 0; i < lines.size(); i++) {
            BillingServiceLine line = lines.get(i);
            BigDecimal price = BillingMoney.amount(line.price());
            BigDecimal unit = BillingMoney.amount(line.unit());
            bdTotal = bdTotal.add(price.multiply(unit).setScale(2, RoundingMode.HALF_UP));
            if (i == rulePercLabelNum) {
                bdPercBase = bdTotal;
            }
            msg.append("<tr bgcolor='#EEEEFF'><td align='right' width='20%'>")
                    .append(SafeEncode.forHtml(line.code()))
                    .append(" (").append(Math.round(unit.floatValue())).append(")</td>")
                    .append("<td align='right'>").append(i == 0 ? "" : " + ")
                    .append(price).append(" x ").append(unit).append(" = ")
                    .append(bdTotal).append("</td></tr>");
        }

        if ("allAboveCode".equals(rulePerc)) {
            bdPercBase = bdTotal;
        }
        BigDecimal[] bdPercs = new BigDecimal[size];
        for (int idx3 = 0; idx3 < size; idx3++) {
            PercentageCodeRow row = percentageRows.get(idx3);
            BigDecimal perc = BillingMoney.amount(row.percentage());
            BigDecimal bdPerc = bdPercBase.multiply(perc).setScale(2, RoundingMode.HALF_UP);
            msg.append("<tr bgcolor='#EEEEFF'><td align='right'>")
                    .append(SafeEncode.forHtml(row.code()))
                    .append(" (1)</td><td align='right'>Percentage : ")
                    .append(bdPercBase).append(" x ").append(perc).append(" = ")
                    .append(bdPerc).append("</td></tr>");
            if (aLimits[idx3]) {
                bdPerc = bdPerc.min(BillingMoney.amount(aMaxFee[idx3]));
                bdPerc = bdPerc.max(BillingMoney.amount(aMinFee[idx3]));
                msg.append("<tr bgcolor='ivory'><td align='right' colspan='2'>Adjust to (")
                        .append(SafeEncode.forHtml(aMinFee[idx3])).append(", ")
                        .append(SafeEncode.forHtml(aMaxFee[idx3])).append("): </td>")
                        .append("<td align='right'>").append(bdPerc).append("</td></tr>");
            }
            bdTotal = bdTotal.add(bdPerc);
            bdPercs[idx3] = bdPerc;
        }

        msg.append(unpricedRows);

        result.rowsHtml = msg.toString();
        result.total = "" + bdTotal;
        result.amount = bdTotal;
        result.lines = lines;
        result.percentageRows = percentageRows;
        result.bdPercs = bdPercs;
        result.size = size;
        return result;
    }

    /**
     * The fee row {@code code} is billed at on {@code day}, judged as the main billing review judges
     * a code: the newest row on the latest effective date on or before the day, which must not have
     * terminated ({@link BillingServiceDao#findBillingCodesByCodeAndTerminationDate}). The row's
     * amount, its fee or for a percentage code its percentage, is a number. When the code cannot be
     * billed that day, adds the error that refuses the save and the review row that names the date,
     * and returns {@code null}.
     */
    private BillingService feeInForce(String code, java.util.Date day, String serviceDate,
                                      CalcResult result, StringBuilder unpricedRows) {
        BillingService fee = null;
        for (BillingService row : billingServiceDao.findByServiceCodeAndLatestDate(code, day)) {
            // Two rows can share an effective date, such as an administrator's edit beside an
            // imported fee. The code is billed once, at the newest, as page 1's grid shows it; it
            // used to be billed once per row.
            if (fee == null || isNewer(row, fee)) {
                fee = row;
            }
        }
        String shown = SafeEncode.forHtml(code);
        if (fee == null) {
            // No fee in force on this date, as before a code's first fee: the claim cannot be
            // priced, so refuse it rather than save it without the code (#7300). A stored fee of
            // 0.00 is a fee, and is billed as one.
            result.errors.add(errorLine("service code " + shown + " has no fee on " + serviceDate
                    + ". Use Back to Edit to change the date or the code; an administrator can add the fee."));
            unpricedRows.append(unpricedRow(shown, "No fee on " + serviceDate));
            return null;
        }
        if (billingServiceDao.findBillingCodesByCodeAndTerminationDate(code, day).isEmpty()) {
            // The fee has ended, as the main billing review refuses it: the Ministry would reject
            // the claim. The review counts a fee without a termination date as ended too.
            String ended = fee.getTerminationDate() == null
                    ? "its fee has no termination date, which an administrator can set"
                    : "its fee's termination date is " + ConversionUtils.toDateString(fee.getTerminationDate());
            result.errors.add(errorLine("service code " + shown + " is not billable on " + serviceDate + ": "
                    + ended + ". Use Back to Edit to change the date or the code."));
            unpricedRows.append(unpricedRow(shown, "Not billable on " + serviceDate));
            return null;
        }
        boolean feeLine = isFeeLine(fee);
        if (number(feeLine ? fee.getValue() : fee.getPercentage()) == null) {
            // The fee form lets an administrator leave a code's fee blank, or type one that is not a
            // number; such a code failed the page, without naming it.
            String stored = feeLine ? "fee" : "percentage";
            result.errors.add(errorLine("service code " + shown + " has no fee on " + serviceDate + ": its stored "
                    + stored + " is not a number. Use Back to Edit to change the date or the code; an administrator"
                    + " can correct the " + stored + "."));
            unpricedRows.append(unpricedRow(shown, "No fee on " + serviceDate));
            return null;
        }
        return fee;
    }

    /** True when {@code row} was stored after {@code than}; a row not yet stored has no id and is oldest. */
    private static boolean isNewer(BillingService row, BillingService than) {
        Integer id = row.getId();
        Integer otherId = than.getId();
        return id != null && (otherId == null || id > otherId);
    }

    /**
     * True when {@code fee} bills as an amount: it has a positive value, or no percentage. Otherwise
     * it is a percentage of the bill's other codes.
     */
    private static boolean isFeeLine(BillingService fee) {
        BigDecimal price = number(fee.getValue());
        String percentage = fee.getPercentage();
        return (price != null && price.signum() > 0) || percentage == null || percentage.isEmpty();
    }

    /** {@code text} as a number, or {@code null} when it is blank or is not one. */
    private static BigDecimal number(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(text.trim());
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }

    /** The error that refuses {@code unit} on a bill of this kind, or {@code null} when it can be priced. */
    private static String unitRefusal(boolean ministryBill, String unit) {
        if (ministryBill) {
            return BillingReviewServiceParam.isMinistryServiceCount(unit) ? null : UNIT_ERROR;
        }
        return BillingReviewServiceParam.isValidMultiplier(unit) ? null : UNIT_NUMBER_ERROR;
    }

    /** A red review row for a code that cannot be billed; {@code code} must already be encoded. */
    private static String unpricedRow(String code, String reason) {
        return "<tr bgcolor='#FFDDDD'><td align='right' width='20%'>" + code + "</td><td align='right'>"
                + reason + "</td></tr>";
    }

    /**
     * Saves one claim per service date, each at its own date's fees. {@link #review} has priced and
     * checked every date first, so a date that cannot be priced never leaves the earlier dates'
     * claims behind.
     */
    private void persistBills(HttpServletRequest request, List<DatedClaim> claims,
                              DemoContext demo, Provider provider, String userNo) {
        boolean isNewBilling = CarlosProperties.getInstance().getProperty("isNewONbilling", "")
                .equals("true");

        for (DatedClaim claim : claims) {
            String dateStr = claim.serviceDate();
            CalcResult calc = claim.calc();
            if (isNewBilling) {
                List<BillingServiceLine> claimLines = new ArrayList<>(calc.lines);
                for (int index = 0; index < calc.size; index++) {
                    PercentageCodeRow row = calc.percentageRows.get(index);
                    claimLines.add(new BillingServiceLine(
                            row.code(), row.description(), "1", calc.bdPercs[index].toPlainString()));
                }
                BillingClaimSubmissionService.BillingClaimSubmission submission =
                        saveObj.getHospitalSubmission(request, dateStr, calc.total, claimLines);
                if (!saveObj.addBillingRecord(submission).saved()) {
                    // Throw under the class @Transactional, so the earlier dates' claims roll back
                    // too, rather than the page reporting a bill that was not saved.
                    throw new BillingValidationException(
                            "Bill save rolled back: a hospital claim header was not written");
                }
            } else {
                persistLegacyBillingRecord(request, dateStr, calc, demo, provider, userNo);
            }
        }
    }

    private void persistLegacyBillingRecord(HttpServletRequest request, String dateStr,
                                             CalcResult calc, DemoContext demo,
                                             Provider provider, String userNo) {
        Billing b = new Billing();
        // FK fields: must be valid integers. The legacy parseInt helper
        // returned 0 on failure, which silently persisted bills keyed to
        // demographic_no=0 / clinic_no=0 / appointment_no=0 — orphan rows
        // that contaminate downstream reports. Throw cleanly so the action's
        // BillingValidationException mapping renders the validation page.
        b.setClinicNo(parseRequiredInt("clinic_no", request.getParameter("clinic_no")));
        b.setDemographicNo(parseRequiredInt("demographic_no", request.getParameter("demographic_no")));
        b.setProviderNo(request.getParameter("xml_provider"));
        b.setAppointmentNo(parseRequiredInt("appointment_no", request.getParameter("appointment_no")));
        b.setOrganizationSpecCode(request.getParameter("ohip_version"));
        b.setDemographicName(io.github.carlos_emr.carlos.billing.CA.BillingPatientContext.requiredName(request));
        b.setHin(request.getParameter("hin"));
        b.setUpdateDate(new java.util.Date());
        b.setUpdateTime(new java.util.Date());
        b.setBillingDate(MyDateFormat.getSysDate(dateStr));
        b.setBillingTime(MyDateFormat.getSysTime(request.getParameter("start_time")));
        b.setClinicRefCode(splitOnPipeFirst(request.getParameter("xml_location")));
        b.setContent(buildContent(request, demo));
        b.setTotal(calc.total);
        String billtype = request.getParameter(BILL_TYPE_PARAMETER);
        b.setStatus(billtype != null && billtype.length() >= 1 ? billtype.substring(0, 1) : "");
        b.setDob(request.getParameter("demographic_dob"));
        b.setVisitDate(MyDateFormat.getSysDate(request.getParameter("xml_vdate")));
        String visitType = request.getParameter("xml_visittype");
        b.setVisitType(visitType != null && visitType.length() >= 2 ? visitType.substring(0, 2) : "");
        b.setProviderOhipNo(provider == null ? "" : nullToEmpty(provider.getOhipNo()));
        b.setProviderRmaNo(provider == null ? "" : nullToEmpty(provider.getRmaNo()));
        b.setApptProviderNo(request.getParameter("apptProvider_no"));
        b.setAsstProviderNo("");
        b.setCreator(userNo);
        billingDao.persist(b);

        int nBillNo = b.getId();

        List<BillingServiceLine> detailLines = new ArrayList<>(calc.lines);
        for (int i = 0; i < calc.percentageRows.size(); i++) {
            PercentageCodeRow premium = calc.percentageRows.get(i);
            detailLines.add(new BillingServiceLine(premium.code(), premium.description(), "1", calc.bdPercs[i].toPlainString()));
        }
        for (int i = 0; i < detailLines.size(); i++) {
            BillingServiceLine line = detailLines.get(i);
            BigDecimal bdEachPrice = BillingMoney.amount(line.price());
            BigDecimal bdEachUnit = BillingMoney.amount(line.unit());
            BigDecimal bdEachTotal = bdEachPrice.multiply(bdEachUnit).setScale(2, RoundingMode.HALF_UP);

            BillingDetail bd = new BillingDetail();
            bd.setBillingNo(nBillNo);
            bd.setServiceCode(line.code());
            bd.setServiceDesc(line.description());
            bd.setBillingAmount(("" + bdEachTotal).replaceAll("\\.", ""));
            bd.setDiagnosticCode(request.getParameter("dxCode"));
            bd.setAppointmentDate(MyDateFormat.getSysDate(dateStr));
            bd.setStatus(billtype != null && billtype.length() >= 1 ? billtype.substring(0, 1) : "");
            bd.setBillingUnit(line.unit());
            billingDetailDao.persist(bd);

            if (bd.getId() == 0) {
                // Throw under the class @Transactional so rollback covers
                // BOTH the parent Billing AND every successfully-persisted
                // detail in this loop. Marking the parent "D" + break would
                // leave earlier detail rows pointing at a now-deleted bill.
                throw new BillingValidationException(
                        "Bill save rolled back: detail persist failed at row " + i
                                + " for bill " + nBillNo);
            }
        }
    }

    private String buildContent(HttpServletRequest request, DemoContext demo) {
        String content = "";
        String referralCode = (request.getParameter("referralCode") != null
                && request.getParameter("referralCode").length() == 6)
                ? request.getParameter("referralCode") : null;
        if (referralCode != null) {
            content += "<xml_referral>checked</xml_referral>";
            content += "<rdohip>" + referralCode + "</rdohip>";
        }
        content += "<hctype>" + demo.hcType + "</hctype>";
        content += "<demosex>" + demo.sex + "</demosex>";
        return content;
    }

    private String buildPg1RedirectUrl(HttpServletRequest request, DemoContext demo, String userNo) {
        GregorianCalendar now = new GregorianCalendar();
        int curYear = now.get(Calendar.YEAR);
        int curMonth = now.get(Calendar.MONTH) + 1;
        int curDay = now.get(Calendar.DAY_OF_MONTH);

        CarlosProperties props = CarlosProperties.getInstance();
        String hospitalView = props.getProperty("hospital_view", props.getProperty("default_view"));

        StringBuilder url = new StringBuilder();
        url.append(request.getContextPath())
                .append("/billing/CA/ON/billingShortcutPg1View?billRegion=&billForm=")
                .append(URLEncoder.encode(hospitalView == null ? "" : hospitalView, StandardCharsets.UTF_8))
                .append("&hotclick=&appointment_no=0&demographic_no=")
                .append(URLEncoder.encode(nullToEmpty(request.getParameter("demographic_no")), StandardCharsets.UTF_8))
                .append("&providerview=1&user_no=")
                .append(URLEncoder.encode(nullToEmpty(userNo), StandardCharsets.UTF_8))
                .append("&apptProvider_no=none&appointment_date=")
                // Zero-pad month/day so the value matches the canonical
                // yyyy-MM-dd shape consumed by Pg1's calendar widget and any
                // downstream DateUtils.parseDate caller. Single-digit M / d
                // are visually wrong even when SimpleDateFormat is lenient,
                // and round-trip into form input echoes as e.g. "2026-4-7".
                .append(String.format("%d-%02d-%02d", curYear, curMonth, curDay))
                .append("&start_time=0:00:00&bNewForm=1&status=t");
        return url.toString();
    }

    private static String splitOnPipeFirst(String s) {
        if (s == null || !s.contains("|")) return "";
        return s.substring(0, s.indexOf("|")).trim();
    }

    /**
     * Strict parse for FK fields (demographic_no, clinic_no, appointment_no).
     * Throws {@link BillingValidationException} so the missing or malformed
     * value rolls back the persist path rather than silently writing a row
     * keyed to 0.
     */
    private static int parseRequiredInt(String paramName, String value) {
        if (value == null || value.isEmpty()) {
            throw new BillingValidationException(
                    "Bill save rejected: required parameter [" + paramName + "] is missing");
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ex) {
            throw new BillingValidationException(
                    "Bill save rejected: parameter [" + paramName
                            + "] is not a valid integer", ex);
        }
    }

    private static String trim(String s) { return s == null ? "" : s.trim(); }
    private static String nullToEmpty(String s) { return s == null ? "" : s; }

    /**
     * Mutable scratch context populated by the demographic-resolution
     * stage and read by every subsequent stage of {@link #assemble}. Kept
     * as a class with package-private fields rather than a record because
     * the staged pipeline mutates fields incrementally — the alternative
     * (a builder per stage) would require seven copies of nearly the same
     * shape. The class is private static so the mutable contract can't
     * leak past this file.
     */
    private static class DemoContext {
        @SuppressWarnings("unused")
        Demographic demo;
        String first = "";
        String last = "";
        String sex = "";
        String hin = "";
        String hcType = "";
        String dobYy = "";
        String dobMm = "";
        String dobDd = "";
        String dob = "";
        String refDoctor = "";
        String refDoctorOhip = "";
        String warningMsg = "";
        String errorMsg = "";
        boolean errorFlagged;
    }

    /**
     * Mutable scratch result for the per-bill calculation stage. The list
     * fields are written by the calc stage and read by every subsequent
     * stage; they are reassigned (not appended to) when the calc stage
     * builds and hands off its locally-owned lists, so they can't be
     * final. Same encapsulation rationale as {@link DemoContext}.
     */
    private static class CalcResult {
        /** The date's calculation rows, without the heading and total the review adds. */
        String rowsHtml = "";
        String total = "0.00";
        BigDecimal amount = new BigDecimal("0.00");
        List<String> warnings = new ArrayList<>();
        /** Encoded error lines; any one of them refuses the save. */
        List<String> errors = new ArrayList<>();
        /**
         * A unit count cannot be priced, so nothing was: a Ministry claim's is not a whole number from 1
         * to 99, or another bill's is not a number.
         */
        boolean unitRefused;
        List<BillingServiceLine> lines = new ArrayList<>();
        List<PercentageCodeRow> percentageRows = new ArrayList<>();
        BigDecimal[] bdPercs = new BigDecimal[0];
        int size;
    }

    /**
     * One percentage-code row: the OHIP code with its percentage rate plus
     * the unit count and description carried alongside for the post-calc
     * backfill into {@link BillingServiceLine}.
     */
    private record PercentageCodeRow(String code, String percentage, String unit, String description) { }

    /** One service date and its claim, priced at the fees in force that day. */
    private record DatedClaim(String serviceDate, CalcResult calc) { }

    /**
     * What the Confirmation shows and Save writes: the priced claim of each service date, the
     * calculation and total shown for them, and the warnings and errors, each said once however
     * many dates it applies to. Any error refuses the save.
     */
    private static class Review {
        final List<DatedClaim> claims = new ArrayList<>();
        final Set<String> errors = new LinkedHashSet<>();
        final Set<String> warnings = new LinkedHashSet<>();
        boolean unitRefused;
        String html = "";
        String total = "0.00";
    }

}
