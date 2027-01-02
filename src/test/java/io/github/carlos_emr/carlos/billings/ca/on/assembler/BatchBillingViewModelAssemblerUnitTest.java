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

import java.time.LocalDate;
import java.util.List;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BatchBillingViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.web.BatchBillingForm;
import io.github.carlos_emr.carlos.commn.dao.BatchBillingDAO;
import io.github.carlos_emr.carlos.commn.dao.ClinicLocationDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.BatchBilling;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The batch billing page as {@link BatchBillingViewModelAssembler} builds it, first shown and shown again after a
 * refused batch.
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
    private static final String ALREADY_BILLED = "billing.batchbilling.rowAlreadyBilled";
    private static final String REMOVED = "billing.batchbilling.rowRemoved";

    private final BatchBillingDAO batchBillingDao = mock(BatchBillingDAO.class);
    private final ProviderDao providerDao = mock(ProviderDao.class);
    private final DemographicDao demographicDao = mock(DemographicDao.class);
    private final BatchBillingViewModelAssembler assembler = new BatchBillingViewModelAssembler(batchBillingDao,
            providerDao, mock(ClinicLocationDao.class), demographicDao);

    @BeforeEach
    void setUp() {
        when(batchBillingDao.findByProvider("999998", "A007A"))
                .thenReturn(List.of(entry(41), entry(42), entry(43)));
    }

    @Test
    void shouldTickNothing_whenFirstShown() {
        BatchBillingViewModel model = assembler.list("999998", "A007A");

        assertThat(model.getProviderView()).isEqualTo("999998");
        assertThat(model.getServiceCode()).isEqualTo("A007A");
        assertThat(model.getRefusedRowLabelKey()).isEmpty();
        assertThat(model.getDefaultBillDate()).isEqualTo(LocalDate.now().toString());
        assertThat(model.getRows()).hasSize(3)
                .noneMatch(BatchBillingViewModel.Row::isChecked)
                .noneMatch(BatchBillingViewModel.Row::isRefused);
    }

    /** The value of the box is what the page sends back, so it names the entry whatever is missing in it. */
    @Test
    void shouldShowWhatIsKnown_ofAnEntry() {
        BatchBilling billed = entry(41);
        billed.setBillingAmount("12.34");
        billed.setLastBilledDate(java.sql.Date.valueOf("2026-04-07"));
        BatchBilling bare = new BatchBilling();
        bare.setDemographicNo(42);
        when(batchBillingDao.findAll()).thenReturn(List.of(billed, bare));
        Demographic patient = mock(Demographic.class);
        when(patient.getFormattedName()).thenReturn("FAKE-Patient, Ann");
        when(demographicDao.getDemographic("41")).thenReturn(patient);
        Provider provider = mock(Provider.class);
        when(provider.getFullName()).thenReturn("FAKE-Doctor, Bob");
        when(providerDao.getProvider("999998")).thenReturn(provider);

        assertThat(assembler.list("all", "all").getRows()).extracting(BatchBillingViewModel.Row::getCheckboxValue,
                        BatchBillingViewModel.Row::getDemoName, BatchBillingViewModel.Row::getProviderName,
                        BatchBillingViewModel.Row::getBillingAmount, BatchBillingViewModel.Row::getLastBilledDate)
                .containsExactly(
                        tuple(FIRST, "FAKE-Patient, Ann", "FAKE-Doctor, Bob", "12.34", "2026-04-07"),
                        tuple(";;42;", "", "", "N/A", "N/A"));
    }

    @ParameterizedTest
    @CsvSource({"all, all, 1", "all, A007A, 2", "999998, all, 3", "999998, A007A, 4"})
    void shouldListTheEntries_thatTheFiltersName(String provider, String serviceCode, int patientOfTheAnswer) {
        when(batchBillingDao.findAll()).thenReturn(List.of(entry(1)));
        when(batchBillingDao.findByServiceCode("A007A")).thenReturn(List.of(entry(2)));
        when(batchBillingDao.findByProvider("999998")).thenReturn(List.of(entry(3)));
        when(batchBillingDao.findByProvider("999998", "A007A")).thenReturn(List.of(entry(4)));

        BatchBillingViewModel model = assembler.list(provider, serviceCode);

        assertThat(model.isFilterApplied()).isTrue();
        assertThat(model.getRows()).extracting(BatchBillingViewModel.Row::getCheckboxValue)
                .containsExactly("A007A;250;" + patientOfTheAnswer + ";999998");
    }

    /** The menu opens the page with {@code service_code=all} and no provider; {@code #} is the heading of the list. */
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "#")
    void shouldAskForAChoice_beforeAProviderIsChosen(String provider) {
        BatchBillingViewModel model = assembler.list(provider, "all");

        assertThat(model.isFilterApplied()).isFalse();
        assertThat(model.isRowsAvailable()).isFalse();
    }

    @Test
    void shouldKeepTheTicksAndMarkTheRefusedRows_whenShownAfterARefusal() {
        BatchBillingViewModel model = assembler.afterRefusal(new BatchBillingForm("999998", "A007A", "clinic-a",
                "2026-04-27", List.of(FIRST, SECOND)), List.of(2), ALREADY_BILLED);

        assertThat(model.getProviderView()).isEqualTo("999998");
        assertThat(model.getServiceCode()).isEqualTo("A007A");
        assertThat(model.getDefaultBillDate()).isEqualTo("2026-04-27");
        assertThat(model.getClinicView()).isEqualTo("clinic-a");
        assertThat(model.getRefusedRowLabelKey()).isEqualTo(ALREADY_BILLED);
        assertThat(model.getRows()).extracting(BatchBillingViewModel.Row::getCheckboxValue,
                        BatchBillingViewModel.Row::isChecked, BatchBillingViewModel.Row::isRefused)
                .containsExactly(tuple(FIRST, true, false), tuple(SECOND, false, true), tuple(THIRD, false, false));
    }

    @Test
    void shouldIdentifyTheRemovedSelection_whenItsEntryNoLongerExists() {
        when(batchBillingDao.findByProvider("999998", "A007A")).thenReturn(List.of(entry(41), entry(43)));

        BatchBillingViewModel model =
                assembler.afterRefusal(form("999998", "A007A", FIRST, SECOND, THIRD), List.of(2), REMOVED);

        assertThat(model.getRows()).extracting(BatchBillingViewModel.Row::getCheckboxValue,
                        BatchBillingViewModel.Row::isChecked, BatchBillingViewModel.Row::isRefused,
                        BatchBillingViewModel.Row::getRemovedSelectionNumber)
                .containsExactly(tuple(FIRST, true, false, 0), tuple(THIRD, true, false, 0),
                        tuple(SECOND, false, true, 2));
        assertThat(model.getRows().getLast().getDemoName()).isEmpty();
    }

    /** The diagnosis of the entry was changed in another window, so no box of the list has the value that was sent. */
    @Test
    void shouldIdentifyTheRefusedSelection_whenItsEntryWasChanged() {
        BatchBilling changed = entry(42);
        changed.setDxcode("401");
        when(batchBillingDao.findByProvider("999998", "A007A")).thenReturn(List.of(entry(41), changed));

        BatchBillingViewModel model =
                assembler.afterRefusal(form("999998", "A007A", FIRST, SECOND), List.of(2), ALREADY_BILLED);

        assertThat(model.getRows()).extracting(BatchBillingViewModel.Row::getCheckboxValue,
                        BatchBillingViewModel.Row::isChecked, BatchBillingViewModel.Row::isRefused,
                        BatchBillingViewModel.Row::getRemovedSelectionNumber)
                .containsExactly(tuple(FIRST, true, false, 0), tuple("A007A;401;42;999998", false, false, 0),
                        tuple(SECOND, false, true, 2));
    }

    @Test
    void shouldMarkTheExistingRowOnlyOnce_whenARemovedSelectionReappearsBeforeRedisplay() {
        // The refusal names SECOND, but the same entry is back in the list by now.
        var model = assembler.afterRefusal(form("999998", "A007A", FIRST, SECOND), List.of(2), REMOVED);

        assertThat(model.getRows()).extracting(BatchBillingViewModel.Row::getCheckboxValue,
                        BatchBillingViewModel.Row::isChecked, BatchBillingViewModel.Row::isRefused,
                        BatchBillingViewModel.Row::getRemovedSelectionNumber)
                .containsExactly(tuple(FIRST, true, false, 0), tuple(SECOND, false, true, 0),
                        tuple(THIRD, false, false, 0));
    }

    @Test
    void shouldKeepBothSubmittedPositions_whenARemovedSelectionWasRepeated() {
        when(batchBillingDao.findByProvider("999998", "A007A")).thenReturn(List.of(entry(41), entry(43)));

        var model = assembler.afterRefusal(form("999998", "A007A", FIRST, FIRST, SECOND, SECOND, THIRD),
                List.of(3, 4), REMOVED);

        assertThat(model.getRows()).extracting(BatchBillingViewModel.Row::getRemovedSelectionNumber)
                .containsExactly(0, 0, 3, 4);
        assertThat(model.isSelectableRowsAvailable()).isTrue();
    }

    @Test
    void shouldShowTheRefusalWithoutSelectionControls_whenEverySelectedRowWasRemoved() {
        when(batchBillingDao.findByProvider("999998", "A007A")).thenReturn(List.of());

        var model = assembler.afterRefusal(form("999998", "A007A", SECOND), List.of(1), REMOVED);

        assertThat(model.isRowsAvailable()).isTrue();
        assertThat(model.isSelectableRowsAvailable()).isFalse();
        assertThat(model.getRows()).singleElement().satisfies(row -> {
            assertThat(row.getRemovedSelectionNumber()).isEqualTo(1);
            assertThat(row.isChecked()).isFalse();
            assertThat(row.isRefused()).isTrue();
        });
    }

    @Test
    void shouldKeepEveryTick_whenTheWholeBatchWasRefused() {
        BatchBillingViewModel model = assembler.afterRefusal(form("999998", "A007A", FIRST, THIRD), List.of(), "");

        assertThat(model.getRefusedRowLabelKey()).isEmpty();
        assertThat(model.getRows()).extracting(BatchBillingViewModel.Row::isChecked)
                .containsExactly(true, false, true);
        assertThat(model.getRows()).noneMatch(BatchBillingViewModel.Row::isRefused);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = " ")
    void shouldDateTheFormToday_whenTheRefusedBatchHadNoDate(String serviceDate) {
        BatchBillingViewModel model = assembler.afterRefusal(new BatchBillingForm("999998", "A007A", "clinic-a",
                serviceDate, List.of(FIRST)), List.of(), "");

        assertThat(model.getDefaultBillDate()).isEqualTo(LocalDate.now().toString());
    }

    /**
     * The service code list changes no rows until the page is loaded again: with rows ticked under one code, the list
     * then set to another and the batch sent, a page filtered by the other code would lose the ticked rows without a
     * word, and the next batch would not bill them (#7019).
     */
    @Test
    void shouldShowEveryServiceCode_whenTheSubmittedCodeLeavesOutATickedRow() {
        when(batchBillingDao.findByProvider("999998")).thenReturn(List.of(entry(41), entry(42), entry(43)));

        BatchBillingViewModel model =
                assembler.afterRefusal(form("999998", "K005A", FIRST, SECOND), List.of(2), ALREADY_BILLED);

        assertThat(model.getServiceCode()).isEqualTo("all");
        assertThat(model.getProviderView()).isEqualTo("999998");
        assertThat(model.getRows()).extracting(BatchBillingViewModel.Row::getCheckboxValue,
                        BatchBillingViewModel.Row::isChecked, BatchBillingViewModel.Row::isRefused)
                .containsExactly(tuple(FIRST, true, false), tuple(SECOND, false, true), tuple(THIRD, false, false));
    }

    /** The heading of the provider list loads nothing either: chosen after rows were ticked, all entries show. */
    @ParameterizedTest(name = "provider filter \"{0}\"")
    @ValueSource(strings = {"#", "999997"})
    void shouldShowEveryProvider_whenTheSubmittedProviderLeavesOutATickedRow(String provider) {
        when(batchBillingDao.findByServiceCode("A007A")).thenReturn(List.of(entry(41), entry(42), entry(43)));

        BatchBillingViewModel model = assembler.afterRefusal(form(provider, "A007A", FIRST), List.of(), "");

        assertThat(model.getProviderView()).isEqualTo("all");
        assertThat(model.getServiceCode()).isEqualTo("A007A");
        assertThat(model.getRows()).extracting(BatchBillingViewModel.Row::isChecked)
                .containsExactly(true, false, false);
    }

    @Test
    void shouldKeepShowingAll_whenTheSubmittedFiltersShowAll() {
        when(batchBillingDao.findAll()).thenReturn(List.of(entry(41), entry(42), entry(43)));

        BatchBillingViewModel model =
                assembler.afterRefusal(form("all", "all", FIRST, THIRD), List.of(2), ALREADY_BILLED);

        assertThat(model.getServiceCode()).isEqualTo("all");
        assertThat(model.getProviderView()).isEqualTo("all");
        assertThat(model.getRows()).extracting(BatchBillingViewModel.Row::getCheckboxValue,
                        BatchBillingViewModel.Row::isChecked, BatchBillingViewModel.Row::isRefused)
                .containsExactly(tuple(FIRST, true, false), tuple(SECOND, false, false), tuple(THIRD, false, true));
    }

    private static BatchBillingForm form(String provider, String serviceCode, String... ticked) {
        return new BatchBillingForm(provider, serviceCode, "clinic-a", "2026-04-27", List.of(ticked));
    }

    private static BatchBilling entry(int demographicNo) {
        BatchBilling entry = new BatchBilling();
        entry.setServiceCode("A007A");
        entry.setDxcode("250");
        entry.setDemographicNo(demographicNo);
        entry.setBillingProviderNo("999998");
        return entry;
    }
}
