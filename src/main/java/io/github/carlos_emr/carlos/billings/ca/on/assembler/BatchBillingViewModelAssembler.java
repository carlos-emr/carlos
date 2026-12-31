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

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BatchBillingRow;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BatchBillingViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.web.BatchBillingForm;
import io.github.carlos_emr.carlos.commn.dao.BatchBillingDAO;
import io.github.carlos_emr.carlos.commn.dao.ClinicLocationDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.BatchBilling;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.util.DateUtils;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

/**
 * Builds the batch billing page: its filters, and the entries of the batch billing list that they show.
 *
 * @since 2026-04-25
 */
@Service
public final class BatchBillingViewModelAssembler {

    private static final String ALL = "all";
    private static final String NO_PROVIDER = "#";
    private static final String NOT_BILLED_YET = "N/A";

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
     * The page as the user opens it.
     *
     * @param provider    the billing provider whose entries to show, {@code all}, or null before the user chose one
     * @param serviceCode the fee code whose entries to show, {@code all}, or null before the user chose one
     */
    public BatchBillingViewModel list(String provider, String serviceCode) {
        return page(provider, serviceCode, null, null)
                .rows(rows(entries(provider, serviceCode), Set.of(), Set.of()))
                .build();
    }

    /**
     * The page as the user sent it, when nothing in the batch was billed or removed, so nothing has to be chosen again. The
     * refused rows are marked and not ticked: the next batch is the rest.
     *
     * @param refusedRows     the places of the refused rows among the ticked ones, counted from 1
     * @param refusedRowLabel the key of the text beside each refused row
     */
    public BatchBillingViewModel afterRefusal(BatchBillingForm form, List<Integer> refusedRows, String refusedRowLabel) {
        String provider = filterShowing(form.rows(), BatchBillingRow::providerNo, StringUtils.trim(form.providers()));
        String serviceCode = filterShowing(form.rows(), BatchBillingRow::serviceCode, form.service_code());
        Set<String> refused = refusedRows.stream().map(place -> form.bill().get(place - 1)).collect(Collectors.toSet());

        List<BatchBillingViewModel.Row> rows = rows(entries(provider, serviceCode), Set.copyOf(form.bill()), refused);
        Set<String> shown = rows.stream().map(BatchBillingViewModel.Row::getCheckboxValue).collect(Collectors.toSet());
        for (int place : refusedRows) {
            String value = form.bill().get(place - 1);
            if (!shown.contains(value)) {
                rows.add(BatchBillingViewModel.Row.removedSelection(value, place));
            }
        }
        return page(provider, serviceCode, form.BillDate(), form.clinic_view())
                .rows(rows)
                .refusedRowLabelKey(refusedRowLabel)
                .build();
    }

    /**
     * The filter, or {@code all} when it leaves out a ticked row. A new choice in a filter does not change the rows until
     * the page is loaded again, so the user can tick rows, choose another filter and send both.
     */
    private static String filterShowing(List<BatchBillingRow> ticked, Function<BatchBillingRow, String> column,
                                        String filter) {
        return ticked.stream().map(column).allMatch(value -> value.equals(filter)) ? filter : ALL;
    }

    private BatchBillingViewModel.Builder page(String provider, String serviceCode, String serviceDate, String location) {
        return BatchBillingViewModel.builder()
                .providerView(provider)
                .serviceCode(serviceCode)
                .filterApplied(isChosen(provider, serviceCode))
                .defaultBillDate(StringUtils.isBlank(serviceDate) ? LocalDate.now(ZoneId.systemDefault()).toString() : serviceDate)
                .clinicView(Objects.requireNonNullElseGet(location,
                        () -> CarlosProperties.getInstance().getProperty("clinic_view", "")))
                .providers(providerDao.getBillableProviders().stream()
                        .map(billable -> new BatchBillingViewModel.ProviderOption(
                                billable.getProviderNo(), billable.getFirstName(), billable.getLastName()))
                        .toList())
                .serviceCodes(batchBillingDao.findDistinctServiceCodes())
                .clinicLocations(clinicLocationDao.findByClinicNo(1).stream()
                        .map(clinic -> new BatchBillingViewModel.ClinicOption(
                                clinic.getClinicLocationNo(), clinic.getClinicLocationName()))
                        .toList());
    }

    private static boolean isChosen(String provider, String serviceCode) {
        return StringUtils.isNotEmpty(provider) && !NO_PROVIDER.equals(provider) && serviceCode != null;
    }

    private List<BatchBilling> entries(String provider, String serviceCode) {
        if (!isChosen(provider, serviceCode)) {
            return List.of();
        }
        if (ALL.equals(provider)) {
            return ALL.equals(serviceCode) ? batchBillingDao.findAll() : batchBillingDao.findByServiceCode(serviceCode);
        }
        return ALL.equals(serviceCode) ? batchBillingDao.findByProvider(provider.trim())
                : batchBillingDao.findByProvider(provider.trim(), serviceCode);
    }

    private List<BatchBillingViewModel.Row> rows(List<BatchBilling> entries, Set<String> ticked, Set<String> refused) {
        List<BatchBillingViewModel.Row> rows = new ArrayList<>();
        for (BatchBilling entry : entries) {
            Demographic patient = demographicDao.getDemographic(String.valueOf(entry.getDemographicNo()));
            Provider provider = providerDao.getProvider(entry.getBillingProviderNo());
            String value = new BatchBillingRow(entry.getServiceCode(), entry.getDxcode(), entry.getDemographicNo(),
                    entry.getBillingProviderNo()).value();
            rows.add(new BatchBillingViewModel.Row(value,
                    patient == null ? "" : patient.getFormattedName(),
                    provider == null ? "" : provider.getFullName(),
                    entry.getServiceCode(),
                    Objects.requireNonNullElse(entry.getBillingAmount(), NOT_BILLED_YET),
                    entry.getDxcode(),
                    entry.getLastBilledDate() == null ? NOT_BILLED_YET
                            : DateUtils.format("yyyy-MM-dd", entry.getLastBilledDate()),
                    ticked.contains(value), refused.contains(value)));
        }
        return rows;
    }
}
