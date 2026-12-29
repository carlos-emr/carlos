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

import java.text.MessageFormat;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.ResourceBundle;
import java.util.TreeSet;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.billing.CA.dao.BillingInrDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillingInr;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingInrReportViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.validator.InrBillingServiceDateValidator;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Runs one INR Batch Billing generate request around the bill-writing step its action supplies
 * (#7154 A8). Shared by the legacy {@code ViewInrBillingGenerationController} and the Ontario claim
 * {@code ViewOnInrBillingGenerationController}, which differ only in what they write for each row.
 *
 * <p>The request must already have passed its action's session, privilege and POST checks. Then:</p>
 * <ol>
 *   <li>the posted {@code inrbilling<id>} ids are read, each once, in ascending order;</li>
 *   <li>the {@link FormSubmissionGuard.Scope#INR_BATCH} token is claimed. A post without one is
 *       refused as stale, because every rendering of the page carries one; a repeat of a billed
 *       rendering writes nothing and ends as the first post did;</li>
 *   <li>one transaction locks the rows in ascending id order ({@link BillingInrDao#findForUpdate}),
 *       refuses the whole batch for an invalid date, an unavailable row or chart, or a source
 *       already billed on the requested date. Otherwise it stores source/date receipts and runs
 *       the action's {@link BatchWriter}. A refusal or failure rolls the transaction back;</li>
 *   <li>a refusal answers HTTP 409 on the INR page with a banner
 *       ({@link #REFUSED_RESULT}).</li>
 * </ol>
 *
 * <p>Not a Spring bean: each action builds one from the collaborators it is given.</p>
 *
 * @since 2026-12-10
 */
public final class InrBatchBillingService {

    /** The Struts result both generate actions map to {@code reportINR.jsp} for a refused batch. */
    public static final String REFUSED_RESULT = "refused";

    private static final Pattern INR_BILLING_PARAM = Pattern.compile("^inrbilling(\\d+)$");

    /** A locked billing row and the chart that still exists for it. */
    public record SelectedRow(BillingInr billing, Demographic demographic) {}

    /** What an action writes for the checked rows, inside the batch's transaction. */
    @FunctionalInterface
    public interface BatchWriter {
        /**
         * Bills the selected rows. Runs only after every row is locked and none was already billed
         * on the service date. Anything it throws rolls back the whole batch.
         *
         * @param serviceDate the validated, normalized service date
         * @param rows the selected rows, distinct and ordered by their {@code billinginr_no} values
         */
        void bill(List<SelectedRow> rows, LocalDate serviceDate);
    }

    private final BillingInrDao billingInrDao;
    private final BillingInrReportViewModelAssembler assembler;
    private final PlatformTransactionManager transactionManager;

    public InrBatchBillingService(BillingInrDao billingInrDao, BillingInrReportViewModelAssembler assembler,
                                  PlatformTransactionManager transactionManager) {
        this.billingInrDao = billingInrDao;
        this.assembler = assembler;
        this.transactionManager = transactionManager;
    }

    /**
     * Generates the posted batch once per rendering of the INR Batch Billing page.
     *
     * @param request the generate POST
     * @param response its response
     * @param loggedInInfo the signed-in user, for the page shown after a refusal
     * @param writer what the action writes for the checked rows
     * @param finish how the action ends once the batch is billed, also for a repeat of a billed rendering
     * @return {@code finish}'s result, {@link FormSubmissionGuard#REFUSED_RESULT} for a refused token,
     *         or {@link #REFUSED_RESULT} for a refused batch
     */
    public String generate(HttpServletRequest request, HttpServletResponse response, LoggedInInfo loggedInInfo,
                           BatchWriter writer, Supplier<String> finish) {
        // Read before the claim, so nothing can fail between taking the token and closing it.
        List<Integer> ids = selectedInrBillingNos(request);

        FormSubmissionGuard.Attempt attempt = FormSubmissionGuard.attempt(request.getSession(),
                request.getParameter(FormSubmissionGuard.PARAMETER), FormSubmissionGuard.Scope.INR_BATCH, null,
                FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        switch (attempt.verdict()) {
            case PROCEED -> { }
            case ALREADY_SAVED -> {
                // This rendering's batch is billed: end as the first post did, writing nothing.
                return finish.get();
            }
            case ABSENT -> {
                // Every rendering of the page carries a token; a post without one cannot be told
                // apart from a repeat, so it bills nothing.
                return FormSubmissionGuard.refuse(request, response, FormSubmissionGuard.Verdict.STALE);
            }
            default -> {
                return FormSubmissionGuard.refuse(request, response, attempt.verdict());
            }
        }

        String appointmentDate = request.getParameter("xml_appointment_date");
        // One transaction for the whole batch: a refused or failed batch writes nothing, and the
        // rollback frees the token for the corrected retry.
        try (FormSubmissionGuard.Claim claim = attempt.claim()) {
            TransactionTemplate batch = new TransactionTemplate(transactionManager);
            // A waiting generator must see receipts committed by the preceding owner of the INR lock.
            batch.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
            String refusal = batch.execute(status -> {
                claim.storageStarted();
                if (ids.isEmpty()) {
                    return null;
                }
                ResourceBundle bundle = ResourceBundle.getBundle("oscarResources", request.getLocale());
                LocalDate serviceDay = InrBillingServiceDateValidator.parse(appointmentDate);
                if (serviceDay == null) {
                    status.setRollbackOnly();
                    return bundle.getString("billing.inr.serviceDateMissing");
                }
                List<BillingInr> locked = new ArrayList<>(ids.size());
                List<Integer> unavailable = new ArrayList<>();
                for (Integer id : ids) {
                    BillingInr row = billingInrDao.findForUpdate(id);
                    if (row == null || "D".equals(row.getStatus())) {
                        unavailable.add(id);
                    } else {
                        locked.add(row);
                    }
                }
                if (!unavailable.isEmpty()) {
                    status.setRollbackOnly();
                    return unavailableMessage(bundle, unavailable);
                }
                List<Integer> billed = new ArrayList<>();
                for (BillingInr row : locked) {
                    if (serviceDay.equals(InrBillingServiceDateValidator.lastBilledDay(row))
                            || billingInrDao.hasBilledDate(row.getId(), serviceDay)) {
                        billed.add(row.getId());
                    }
                }
                if (!billed.isEmpty()) {
                    status.setRollbackOnly();
                    return MessageFormat.format(bundle.getString("billing.inr.alreadyBilledRows"),
                            String.valueOf(billed.size()), String.valueOf(ids.size()));
                }
                List<SelectedRow> rows = new ArrayList<>(locked.size());
                for (BillingInr row : locked) {
                    List<Object[]> matches = billingInrDao.search_inrbilling_dt_billno(row.getId());
                    if (matches.size() == 1 && matches.getFirst()[1] instanceof Demographic demographic) {
                        rows.add(new SelectedRow(row, demographic));
                    } else {
                        unavailable.add(row.getId());
                    }
                }
                if (!unavailable.isEmpty()) {
                    status.setRollbackOnly();
                    return unavailableMessage(bundle, unavailable);
                }
                // Older installations can prove only the date still stamped on the source. Save it
                // before either writer overwrites the stamp. A failed invoice rolls both receipts back.
                for (BillingInr row : locked) {
                    LocalDate previous = InrBillingServiceDateValidator.lastBilledDay(row);
                    if (previous != null && !billingInrDao.hasBilledDate(row.getId(), previous)) {
                        billingInrDao.recordBilledDate(row.getId(), previous);
                    }
                    billingInrDao.recordBilledDate(row.getId(), serviceDay);
                }
                writer.bill(rows, serviceDay);
                return null;
            });
            if (refusal != null) {
                response.setStatus(HttpServletResponse.SC_CONFLICT);
                response.setHeader("Cache-Control", "no-store");
                request.setAttribute("reportInrModel", assembler.assembleAfterRefusal(request, loggedInInfo, refusal));
                return REFUSED_RESULT;
            }
            claim.saved("billed");
        }
        return finish.get();
    }

    private static String unavailableMessage(ResourceBundle bundle, List<Integer> ids) {
        return MessageFormat.format(bundle.getString("billing.inr.rowsUnavailable"),
                String.join(", ", ids.stream().map(String::valueOf).toList()));
    }

    /** The posted {@code inrbilling<id>} row ids, each once, in ascending order (the lock order). */
    private static List<Integer> selectedInrBillingNos(HttpServletRequest request) {
        TreeSet<Integer> ids = new TreeSet<>();
        Enumeration<String> paramNames = request.getParameterNames();
        while (paramNames.hasMoreElements()) {
            Matcher matcher = INR_BILLING_PARAM.matcher(paramNames.nextElement());
            if (matcher.matches()) {
                ids.add(Integer.parseInt(matcher.group(1)));
            }
        }
        return new ArrayList<>(ids);
    }
}
