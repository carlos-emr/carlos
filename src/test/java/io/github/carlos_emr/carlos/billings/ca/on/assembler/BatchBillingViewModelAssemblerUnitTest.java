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
package io.github.carlos_emr.carlos.billings.ca.on.assembler;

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
class BatchBillingViewModelAssemblerUnitTest {

    private static final String FIRST = "A007A;250;41;999998";
    private static final String SECOND = "A007A;250;42;999998";
    private static final String THIRD = "A007A;250;43;999998";

    private final BatchBillingDAO batchBillingDao = mock(BatchBillingDAO.class);
    private final BatchBillingViewModelAssembler assembler = new BatchBillingViewModelAssembler(batchBillingDao,
            mock(ProviderDao.class), mock(ClinicLocationDao.class), mock(DemographicDao.class));
    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest("POST", "/billing/CA/ON/BatchBill");
        request.getSession(true).setAttribute("user", "999998");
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
                        Set.of(FIRST, SECOND), Set.of(SECOND), "billing.batchbilling.rowAlreadyBilled"));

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
    @DisplayName("a batch refused as a whole comes back with every tick kept and no row marked")
    void shouldKeepEveryTick_whenTheWholeBatchWasRefused() {
        request.setParameter("providers", "999998");
        request.setParameter("service_code", "A007A");

        BatchBillingViewModel model = assembler.assembleAfterRefusal(request,
                new BatchBillingViewModelAssembler.Refusal("The batch could not be billed.",
                        Set.of(FIRST, THIRD), Set.of(), null));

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
                        Set.of(FIRST), Set.of(), null));

        assertThat(model.getDefaultBillDate()).matches("\\d{4}-\\d{1,2}-\\d{1,2}");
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
