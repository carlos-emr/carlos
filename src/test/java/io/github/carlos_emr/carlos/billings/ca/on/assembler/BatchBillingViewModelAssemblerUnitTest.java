/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.assembler;

import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionAccessService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.util.List;
import java.util.Set;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BatchBillingViewModel;
import io.github.carlos_emr.carlos.commn.dao.BatchBillingDAO;
import io.github.carlos_emr.carlos.commn.dao.ClinicLocationDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.BatchBilling;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The batch billing form as {@link BatchBillingViewModelAssembler} builds it, first shown and shown again after a
 * refused submit.
 *
 * @since 2026-12-09
 */
@DisplayName("BatchBillingViewModelAssembler")
@Tag("unit")
@Tag("billing")
class BatchBillingViewModelAssemblerUnitTest extends CarlosUnitTestBase {

    private static final String FIRST = "A007A;250;41;999998";
    private static final String SECOND = "A007A;250;42;999998";
    private static final String THIRD = "A007A;250;43;999998";

    private final BatchBillingDAO batchBillingDao = mock(BatchBillingDAO.class);
    private final BatchBillingViewModelAssembler assembler = new BatchBillingViewModelAssembler(batchBillingDao,
            mock(ProviderDao.class), mock(ClinicLocationDao.class), mock(DemographicDao.class));
    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        var access = createAndRegisterMock(BillingCorrectionAccessService.class);
        var scope = org.mockito.Mockito.mock(BillingCorrectionAccessService.Scope.class);
        when(access.resolve(org.mockito.ArgumentMatchers.any())).thenReturn(scope);
        when(scope.permitsProvider(org.mockito.ArgumentMatchers.any())).thenReturn(true);
        when(scope.permits(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any())).thenReturn(true);
        request = new MockHttpServletRequest("POST", "/billing/CA/ON/BatchBill");
        request.getSession(true).setAttribute("user", "999998");
        var login = mock(LoggedInInfo.class);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(login, "_billing", "w", null)).thenReturn(true);
        when(batchBillingDao.findByProvider("999998", "A007A"))
                .thenReturn(List.of(row(41), row(42), row(43)));
    }

    @Test
    @DisplayName("a refused submit comes back filtered, dated and located as it was sent, its ticks kept")
    void shouldKeepTheTicksAndMarkTheRefusedRows_whenShownAfterARefusal() {
        // The form posts its provider filter as "providers"; a GET names it "provider_no".
        request.setParameter("providers", "999998");
        request.setParameter("service_code", "A007A");
        request.setParameter("BillDate", "2026-04-27");
        request.setParameter("clinic_view", "clinic-a");

        BatchBillingViewModel model = assembler.assembleAfterRefusal(request,
                new BatchBillingViewModelAssembler.Refusal("Nothing in this batch was billed.",
                        List.of(FIRST, SECOND), Set.of(SECOND), "billing.batchbilling.rowAlreadyBilled"));

        assertThat(model.getProviderView()).isEqualTo("999998");
        assertThat(model.getServiceCode()).isEqualTo("A007A");
        assertThat(model.getDefaultBillDate()).isEqualTo("2026-04-27");
        assertThat(model.getClinicView()).isEqualTo("clinic-a");
        assertThat(model.getRefusalMessage()).isEqualTo("Nothing in this batch was billed.");
        assertThat(model.getRefusedRowLabelKey()).isEqualTo("billing.batchbilling.rowAlreadyBilled");
        assertThat(model.getRows()).extracting(BatchBillingViewModel.Row::getCheckboxValue,
                        BatchBillingViewModel.Row::isChecked, BatchBillingViewModel.Row::isRefused)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(FIRST, true, false),
                        org.assertj.core.groups.Tuple.tuple(SECOND, false, true),
                        org.assertj.core.groups.Tuple.tuple(THIRD, false, false));
    }

    @Test
    @DisplayName("the form first shown has nothing ticked, nothing marked and no refusal")
    void shouldTickNothing_whenFirstShown() {
        request.setMethod("GET");
        request.setParameter("provider_no", "999998");
        request.setParameter("service_code", "A007A");

        BatchBillingViewModel model = assembler.assemble(request);

        assertThat(model.getProviderView()).isEqualTo("999998");
        assertThat(model.getRefusalMessage()).isEmpty();
        assertThat(model.getRefusedRowLabelKey()).isEmpty();
        assertThat(model.getDefaultBillDate()).matches("\\d{4}-\\d{1,2}-\\d{1,2}");
        assertThat(model.getRows()).hasSize(3)
                .noneMatch(BatchBillingViewModel.Row::isChecked)
                .noneMatch(BatchBillingViewModel.Row::isRefused);
    }

    @Test
    void shouldIdentifyTheRemovedSelection_whenItsBatchRowNoLongerExists() {
        request.setParameter("providers", "999998");
        request.setParameter("service_code", "A007A");
        when(batchBillingDao.findByProvider("999998", "A007A")).thenReturn(List.of(row(41), row(43)));

        var refusal = new BatchBillingViewModelAssembler.Refusal("Nothing was billed.",
                List.of(FIRST, SECOND, THIRD), Set.of(SECOND),
                "billing.batchbilling.rowRemoved");
        BatchBillingViewModel model = assembler.assembleAfterRefusal(request, refusal);

        assertThat(model.getRows()).extracting(BatchBillingViewModel.Row::getCheckboxValue,
                        BatchBillingViewModel.Row::isChecked, BatchBillingViewModel.Row::isRefused)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(FIRST, true, false),
                        org.assertj.core.groups.Tuple.tuple(THIRD, true, false),
                        org.assertj.core.groups.Tuple.tuple(SECOND, false, true));
        assertThat(model.getRows()).extracting(BatchBillingViewModel.Row::getRemovedSelectionNumber)
                .containsExactly(0, 0, 2);
        assertThat(model.getRows().getLast().getDemoName()).isEmpty();
    }

    @Test
    void shouldMarkTheExistingRowOnlyOnce_whenARemovedSelectionReappearsBeforeRedisplay() {
        request.setParameter("providers", "999998");
        request.setParameter("service_code", "A007A");
        // The failure snapshot names SECOND, but the same checkbox value is back in the current list.
        var refusal = new BatchBillingViewModelAssembler.Refusal("Nothing was billed.",
                List.of(FIRST, SECOND), Set.of(SECOND), BatchBillingViewModelAssembler.REMOVED_ROW_LABEL_KEY);

        var model = assembler.assembleAfterRefusal(request, refusal);

        assertThat(model.getRows()).extracting(BatchBillingViewModel.Row::getCheckboxValue,
                        BatchBillingViewModel.Row::isChecked, BatchBillingViewModel.Row::isRefused,
                        BatchBillingViewModel.Row::getRemovedSelectionNumber)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(FIRST, true, false, 0),
                        org.assertj.core.groups.Tuple.tuple(SECOND, false, true, 0),
                        org.assertj.core.groups.Tuple.tuple(THIRD, false, false, 0));
    }

    @Test
    void shouldKeepBothSubmittedPositions_whenARemovedSelectionWasRepeated() {
        request.setParameter("providers", "999998");
        request.setParameter("service_code", "A007A");
        when(batchBillingDao.findByProvider("999998", "A007A")).thenReturn(List.of(row(41), row(43)));

        var refusal = new BatchBillingViewModelAssembler.Refusal("Nothing was billed.",
                List.of(FIRST, FIRST, SECOND, SECOND, THIRD), Set.of(SECOND),
                BatchBillingViewModelAssembler.REMOVED_ROW_LABEL_KEY);

        var model = assembler.assembleAfterRefusal(request, refusal);

        assertThat(model.getRows()).extracting(BatchBillingViewModel.Row::getRemovedSelectionNumber)
                .containsExactly(0, 0, 3, 4);
        assertThat(model.isSelectableRowsAvailable()).isTrue();
    }

    @Test
    void shouldShowTheRefusalWithoutSelectionControls_whenEverySelectedRowWasRemoved() {
        request.setParameter("providers", "999998");
        request.setParameter("service_code", "A007A");
        when(batchBillingDao.findByProvider("999998", "A007A")).thenReturn(List.of());

        var refusal = new BatchBillingViewModelAssembler.Refusal("Nothing was billed.", List.of(SECOND),
                Set.of(SECOND), BatchBillingViewModelAssembler.REMOVED_ROW_LABEL_KEY);

        var model = assembler.assembleAfterRefusal(request, refusal);

        assertThat(model.isRowsAvailable()).isTrue();
        assertThat(model.isSelectableRowsAvailable()).isFalse();
        assertThat(model.getRows()).singleElement().satisfies(row -> {
            assertThat(row.getRemovedSelectionNumber()).isEqualTo(1);
            assertThat(row.isChecked()).isFalse();
            assertThat(row.isRefused()).isTrue();
        });
    }

    @Test
    @DisplayName("a batch refused as a whole comes back with every tick kept and no row marked")
    void shouldKeepEveryTick_whenTheWholeBatchWasRefused() {
        request.setParameter("providers", "999998");
        request.setParameter("service_code", "A007A");

        BatchBillingViewModel model = assembler.assembleAfterRefusal(request,
                new BatchBillingViewModelAssembler.Refusal("The batch could not be billed.",
                        List.of(FIRST, THIRD), Set.of(), null));

        assertThat(model.getRefusedRowLabelKey()).isEmpty();
        assertThat(model.getDefaultBillDate()).matches("\\d{4}-\\d{1,2}-\\d{1,2}");
        assertThat(model.getRows()).extracting(BatchBillingViewModel.Row::isChecked)
                .containsExactly(true, false, true);
        assertThat(model.getRows()).noneMatch(BatchBillingViewModel.Row::isRefused);
    }

    @Test
    @DisplayName("a refused submit with a blank service date comes back dated today, as the form first shown is")
    void shouldDateTheFormToday_whenTheRefusedSubmitHadABlankDate() {
        request.setParameter("providers", "999998");
        request.setParameter("service_code", "A007A");
        request.setParameter("BillDate", " ");

        BatchBillingViewModel model = assembler.assembleAfterRefusal(request,
                new BatchBillingViewModelAssembler.Refusal("The batch could not be billed.",
                        List.of(FIRST), Set.of(), null));

        assertThat(model.getDefaultBillDate()).matches("\\d{4}-\\d{1,2}-\\d{1,2}");
    }

    /**
     * The service code list changes no rows until the page reloads: rows ticked under one code, then the list set to
     * another and the batch submitted, came back filtered by the other code, the ticked rows gone and unbilled on the
     * next submit although the page said they were kept (CodeRabbit on #7019). The list shows all codes instead.
     */
    @Test
    @DisplayName("a refused submit whose service code list no longer shows its ticked rows comes back showing all codes")
    void shouldShowEveryServiceCode_whenTheSubmittedCodeLeavesOutATickedRow() {
        request.setParameter("providers", "999998");
        request.setParameter("service_code", "K005A");
        when(batchBillingDao.findByProvider("999998")).thenReturn(List.of(row(41), row(42), row(43)));

        BatchBillingViewModel model = assembler.assembleAfterRefusal(request,
                new BatchBillingViewModelAssembler.Refusal("Nothing in this batch was billed.",
                        List.of(FIRST, SECOND), Set.of(SECOND), "billing.batchbilling.rowAlreadyBilled"));

        assertThat(model.getServiceCode()).isEqualTo("all");
        assertThat(model.getProviderView()).isEqualTo("999998");
        assertThat(model.getRows()).extracting(BatchBillingViewModel.Row::getCheckboxValue,
                        BatchBillingViewModel.Row::isChecked, BatchBillingViewModel.Row::isRefused)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(FIRST, true, false),
                        org.assertj.core.groups.Tuple.tuple(SECOND, false, true),
                        org.assertj.core.groups.Tuple.tuple(THIRD, false, false));
    }

    /** The provider list's "Provider" heading reloads nothing either: chosen after rows were ticked, all show. */
    @ParameterizedTest(name = "provider filter \"{0}\"")
    @ValueSource(strings = {"#", "999997"})
    @DisplayName("a refused submit whose provider filter no longer shows its ticked rows comes back showing all")
    void shouldShowEveryProvider_whenTheSubmittedProviderLeavesOutATickedRow(String provider) {
        request.setParameter("providers", provider);
        request.setParameter("service_code", "A007A");
        when(batchBillingDao.findByServiceCode("A007A")).thenReturn(List.of(row(41), row(42), row(43)));

        BatchBillingViewModel model = assembler.assembleAfterRefusal(request,
                new BatchBillingViewModelAssembler.Refusal("The batch could not be billed.",
                        List.of(FIRST), Set.of(), null));

        assertThat(model.getProviderView()).isEqualTo("all");
        assertThat(model.getServiceCode()).isEqualTo("A007A");
        assertThat(model.getRows()).extracting(BatchBillingViewModel.Row::isChecked)
                .containsExactly(true, false, false);
    }

    /** Lists already showing all, which show every ticked row, come back as they were sent. */
    @Test
    @DisplayName("a refused submit showing all codes and providers comes back showing all, its ticks kept")
    void shouldKeepShowingAll_whenTheSubmittedFiltersShowAll() {
        request.setParameter("providers", "all");
        request.setParameter("service_code", "all");
        when(batchBillingDao.findAll()).thenReturn(List.of(row(41), row(42), row(43)));

        BatchBillingViewModel model = assembler.assembleAfterRefusal(request,
                new BatchBillingViewModelAssembler.Refusal("Nothing in this batch was billed.",
                        List.of(FIRST, THIRD), Set.of(THIRD), "billing.batchbilling.rowAlreadyBilled"));

        assertThat(model.getServiceCode()).isEqualTo("all");
        assertThat(model.getProviderView()).isEqualTo("all");
        assertThat(model.getRows()).extracting(BatchBillingViewModel.Row::getCheckboxValue,
                        BatchBillingViewModel.Row::isChecked, BatchBillingViewModel.Row::isRefused)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(FIRST, true, false),
                        org.assertj.core.groups.Tuple.tuple(SECOND, false, false),
                        org.assertj.core.groups.Tuple.tuple(THIRD, false, true));
    }

    /** A posted value that is not a row's checkbox value matches no row whatever the filter, so it widens nothing. */
    @Test
    @DisplayName("a refused submit keeps its filters when a posted value is not a row's")
    void shouldKeepTheFilters_whenAPostedValueIsNotARows() {
        request.setParameter("providers", "999998");
        request.setParameter("service_code", "A007A");

        BatchBillingViewModel model = assembler.assembleAfterRefusal(request,
                new BatchBillingViewModelAssembler.Refusal("Nothing in this batch was billed.",
                        List.of(FIRST, "not-a-row"), Set.of("not-a-row"), "billing.batchbilling.rowNotFound"));

        assertThat(model.getServiceCode()).isEqualTo("A007A");
        assertThat(model.getProviderView()).isEqualTo("999998");
    }

    private static BatchBilling row(int demographicNo) {
        BatchBilling row = new BatchBilling();
        row.setServiceCode("A007A");
        row.setDxcode("250");
        row.setDemographicNo(demographicNo);
        row.setBillingProviderNo("999998");
        return row;
    }
}
