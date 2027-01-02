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
package io.github.carlos_emr.carlos.billings.ca.on.assembler;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.demographic.PatientReadAccess;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionAccessService;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BatchBillingViewModel;
import io.github.carlos_emr.carlos.commn.dao.BatchBillingDAO;
import io.github.carlos_emr.carlos.commn.dao.ClinicLocationDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.BatchBilling;
import io.github.carlos_emr.carlos.commn.model.ClinicLocation;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.util.DateUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Assembles {@link BatchBillingViewModel} for {@code batchBilling.jsp}, the
 * provider/service-code-filtered batch-billing review page. Owns the four
 * inline {@code SpringUtils.getBean} lookups the JSP body used to perform
 * (BatchBillingDAO, ProviderDao, ClinicLocationDao, DemographicDao) plus
 * the legacy {@link CarlosProperties} reads, the {@link GregorianCalendar}
 * "now" formatting, and the per-row provider/demographic resolution loop.
 *
 * @since 2026-04-25
 */
@org.springframework.stereotype.Service
public final class BatchBillingViewModelAssembler {

    public static final String REMOVED_ROW_LABEL_KEY = "billing.batchbilling.rowRemoved";

    private final BatchBillingDAO batchBillingDao;
    private final ProviderDao providerDao;
    private final ClinicLocationDao clinicLocationDao;
    private final DemographicDao demographicDao;

    public BatchBillingViewModelAssembler(BatchBillingDAO batchBillingDao,
                                          ProviderDao providerDao,
                                          ClinicLocationDao clinicLocationDao,
                                          DemographicDao demographicDao) {
        this.batchBillingDao = batchBillingDao;
        this.providerDao = providerDao;
        this.clinicLocationDao = clinicLocationDao;
        this.demographicDao = demographicDao;
    }

    /**
     * Build the view model from {@code request}.
     *
     * @param request the current {@link HttpServletRequest}; reads the
     *                {@code provider_no} and {@code service_code}
     *                parameters and the {@code user} session attribute
     * @return populated view model
     */
    public BatchBillingViewModel assemble(HttpServletRequest request) {
        return assemble(request, request.getParameter("provider_no"), null, null, null);
    }

    /**
     * A submitted batch refused, nothing in it billed: the rows the refusal is about, by the value of their
     * checkbox, and what the page says about them.
     *
     * @param message            why the batch was refused; names rows by count only, never by patient or fee code
     * @param selected           submitted checkbox values in order, including any repeated value
     * @param refused            the rows it was refused for, marked and left unticked; empty when it was refused
     *                           as a whole
     * @param refusedRowLabelKey the message key of the label beside each refused row; {@code null} when none are
     */
    public record Refusal(String message, List<String> selected, Set<String> refused, String refusedRowLabelKey) {
        public Refusal {
            selected = List.copyOf(selected);
            refused = Set.copyOf(refused);
        }
    }

    /**
     * The form again after a submitted batch was refused and nothing in it billed, so the user can bill the rest
     * without choosing them all again: filtered, dated and located as it was submitted (the form posts its
     * provider filter as {@code providers}), with the refusal's message, its rows ticked again, and the rows it was
     * refused for marked and left unticked.
     *
     * @param request the refused submit
     * @param refusal what was refused and why
     * @return populated view model
     */
    public BatchBillingViewModel assembleAfterRefusal(HttpServletRequest request, Refusal refusal) {
        return assemble(request, request.getParameter("providers"), request.getParameter("BillDate"),
                request.getParameter("clinic_view"), refusal);
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private BatchBillingViewModel assemble(HttpServletRequest request, String providerParam, String submittedBillDate,
                                           String submittedClinicView, Refusal refusal) {
        BatchBillingViewModel.Builder b = BatchBillingViewModel.builder();

        String userNo = (String) request.getSession().getAttribute("user");
        b.userNo(nullToEmpty(userNo));

        GregorianCalendar now = new GregorianCalendar();
        int curYear = now.get(Calendar.YEAR);
        int curMonth = now.get(Calendar.MONTH) + 1;
        int curDay = now.get(Calendar.DAY_OF_MONTH);
        // Mirrors the legacy date format: "Y/M/D" with no zero-padding (e.g.
        // "2026/4/9"). Used to populate the hidden curDate form field.
        String nowDate = curYear + "/" + curMonth + "/" + curDay;
        String nowTime = now.get(Calendar.HOUR_OF_DAY) + ":" + now.get(Calendar.MINUTE) + ":" + now.get(Calendar.SECOND);
        b.nowDate(nowDate).nowTime(nowTime);
        // The visible BillDate input pre-fills with today in "YYYY-MM-DD"
        // (no zero-padding either, matching legacy).
        // After a refusal, the service date the batch was submitted with, so a second submit bills the same day.
        b.defaultBillDate(submittedBillDate == null || submittedBillDate.isBlank()
                ? curYear + "-" + curMonth + "-" + curDay : submittedBillDate);

        String clinicView = submittedClinicView != null ? submittedClinicView
                : CarlosProperties.getInstance().getProperty("clinic_view");
        if (clinicView == null) clinicView = "";
        b.clinicView(clinicView);

        String serviceCodeParam = request.getParameter("service_code");
        String providerView = providerParam;
        if (providerView == null) providerView = "";
        if (refusal != null) {
            // The service code list, and the provider list's "Provider" heading, change no rows until the page
            // reloads, so a refused batch can hold ticked rows its submitted filters leave out. Each such filter shows
            // all, so every ticked row is ticked again and the lists say which rows are shown.
            if (!filterShowsEveryRow(serviceCodeParam, refusal.selected(), SERVICE_CODE_FIELD)) serviceCodeParam = "all";
            if (!filterShowsEveryRow(providerView.trim(), refusal.selected(), PROVIDER_FIELD)) providerView = "all";
        }
        b.providerView(providerView);
        b.serviceCode(nullToEmpty(serviceCodeParam));

        // Provider dropdown
        List<BatchBillingViewModel.ProviderOption> providers = new ArrayList<>();
        for (Provider p : providerDao.getBillableProviders()) {
            providers.add(new BatchBillingViewModel.ProviderOption(
                    p.getProviderNo(), p.getFirstName(), p.getLastName()));
        }
        b.providers(providers);

        // Service-code dropdown
        b.serviceCodes(batchBillingDao.findDistinctServiceCodes());

        // Clinic-location dropdown
        List<BatchBillingViewModel.ClinicOption> clinics = new ArrayList<>();
        for (ClinicLocation cl : clinicLocationDao.findByClinicNo(1)) {
            clinics.add(new BatchBillingViewModel.ClinicOption(
                    cl.getClinicLocationNo(), cl.getClinicLocationName()));
        }
        b.clinicLocations(clinics);

        // Filter the batch-billing rows by the same combinations the legacy
        // scriptlet supported. The "filterApplied" flag distinguishes "user
        // hasn't selected yet" (renders "Nothing to report") from "user
        // selected but no rows match" (renders "Make selection above to
        // generate batch billing"), which the JSP differentiates inline.
        List<BatchBilling> batchBillings = null;
        boolean filterApplied = false;
        if (!"#".equalsIgnoreCase(providerView) && !providerView.isEmpty() && serviceCodeParam != null) {
            filterApplied = true;
            if ("all".equals(providerView)) {
                if ("all".equals(serviceCodeParam)) {
                    batchBillings = batchBillingDao.findAll();
                } else {
                    batchBillings = batchBillingDao.findByServiceCode(serviceCodeParam);
                }
            } else {
                if ("all".equals(serviceCodeParam)) {
                    batchBillings = batchBillingDao.findByProvider(providerView.trim());
                } else {
                    batchBillings = batchBillingDao.findByProvider(providerView.trim(), serviceCodeParam);
                }
            }
        }
        b.filterApplied(filterApplied);

        Set<String> selected = refusal == null ? Set.of() : Set.copyOf(refusal.selected());
        List<BatchBillingViewModel.Row> rows = new ArrayList<>();
        if (batchBillings != null) {
            var login = LoggedInInfo.getLoggedInInfoFromSession(request);
            var scope = SpringUtils.getBean(BillingCorrectionAccessService.class).resolve(login);
            var denied = PatientReadAccess.deniedPatients(SpringUtils.getBean(SecurityInfoManager.class), login, "_billing", "w");
            for (BatchBilling bb : batchBillings) {
                if (!scope.permitsProvider(bb.getBillingProviderNo()) || bb.getDemographicNo() <= 0
                        || denied.contains(bb.getDemographicNo())) continue;
                Provider provider = providerDao.getProvider(bb.getBillingProviderNo());
                String providerName = provider == null ? "" : provider.getFullName();
                Demographic demographic = demographicDao.getDemographic(String.valueOf(bb.getDemographicNo()));
                String demoName = demographic == null ? "" : demographic.getFormattedName();
                String billingAmount = bb.getBillingAmount() == null ? "N/A" : bb.getBillingAmount();
                String billDate;
                if (bb.getLastBilledDate() == null) {
                    billDate = "N/A";
                } else {
                    billDate = DateUtils.format("yyyy-MM-dd", bb.getLastBilledDate(), request.getLocale());
                }
                String checkboxValue = nullToEmpty(bb.getServiceCode()) + ";"
                        + nullToEmpty(bb.getDxcode()) + ";"
                        + bb.getDemographicNo() + ";"
                        + nullToEmpty(bb.getBillingProviderNo());
                rows.add(new BatchBillingViewModel.Row(
                        checkboxValue,
                        demoName,
                        providerName,
                        bb.getServiceCode(),
                        billingAmount,
                        bb.getDxcode(),
                        billDate,
                        selected.contains(checkboxValue),
                        refusal != null && refusal.refused().contains(checkboxValue)));
            }
        }
        if (refusal != null) {
            addRemovedSelections(rows, refusal);
            b.refusalMessage(refusal.message()).refusedRowLabelKey(refusal.refusedRowLabelKey());
        }
        b.rows(rows).rowsAvailable(!rows.isEmpty());
        return b.build();
    }

    private static void addRemovedSelections(List<BatchBillingViewModel.Row> rows, Refusal refusal) {
        if (!REMOVED_ROW_LABEL_KEY.equals(refusal.refusedRowLabelKey())) {
            return;
        }
        Set<String> visible = new HashSet<>();
        for (BatchBillingViewModel.Row row : rows) {
            visible.add(row.getCheckboxValue());
        }
        int selectionNumber = 0;
        for (String selected : refusal.selected()) {
            selectionNumber++;
            if (refusal.refused().contains(selected) && !visible.contains(selected)) {
                rows.add(BatchBillingViewModel.Row.removedSelection(selected, selectionNumber));
            }
        }
    }

    /** A row checkbox's fields: service code, diagnosis code, patient and billing provider, separated by ';'. */
    private static final int SERVICE_CODE_FIELD = 0;
    private static final int PROVIDER_FIELD = 3;

    /**
     * Whether a row filter set to {@code filter} ({@code all}, or one value) shows each of the ticked rows
     * {@code selected}, by field {@code field} of their checkbox value. A value that is not a row's checkbox value
     * matches no row whatever the filter, so it is passed over.
     */
    private static boolean filterShowsEveryRow(String filter, List<String> selected, int field) {
        if ("all".equals(filter)) return true;
        for (String row : selected) {
            String[] fields = row.split(";", -1);
            if (fields.length == 4 && !fields[field].equals(filter)) return false;
        }
        return true;
    }

    private static String nullToEmpty(String s) { return s == null ? "" : s; }
}
