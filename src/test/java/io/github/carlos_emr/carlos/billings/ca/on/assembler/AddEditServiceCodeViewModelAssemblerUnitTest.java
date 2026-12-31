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

import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingPercLimitDao;
import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingPercLimit;
import io.github.carlos_emr.carlos.billings.ca.on.service.ServiceCodePersister;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.AddEditServiceCodeViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.AddEditServiceCodeViewModel.CssStyleEntry;
import io.github.carlos_emr.carlos.billings.ca.on.web.ServiceCodeForm;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.CSSStylesDAO;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.commn.model.CssStyle;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Map;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.same;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** What the page of the service codes shows before a search, after it, and after a save. */
@DisplayName("AddEditServiceCodeViewModelAssembler")
@Tag("unit")
@Tag("billing")
class AddEditServiceCodeViewModelAssemblerUnitTest {

    private static final String ENTRY_MISMATCH_A001A =
            "The chosen entry no longer matches service code A001A. Please search the service code again.";

    private BillingServiceDao billingServiceDao;
    private BillingPercLimitDao billingPercLimitDao;
    private CSSStylesDAO cssStylesDao;
    private AddEditServiceCodeViewModelAssembler assembler;

    @BeforeEach
    void setUp() {
        billingServiceDao = mock(BillingServiceDao.class);
        billingPercLimitDao = mock(BillingPercLimitDao.class);
        cssStylesDao = mock(CSSStylesDAO.class);
        when(cssStylesDao.findAll()).thenReturn(List.of());
        assembler = new AddEditServiceCodeViewModelAssembler(
                billingServiceDao, billingPercLimitDao, cssStylesDao);
    }

    private static BillingService row(int id, String serviceCode, String issueDate) {
        BillingService bs = new BillingService();
        bs.setRegion("ON");
        bs.setBillingserviceNo(id);
        bs.setServiceCode(serviceCode);
        bs.setDescription("Row " + id);
        bs.setValue("10.00");
        bs.setBillingserviceDate(MyDateFormat.getSysDate(issueDate));
        bs.setTerminationDate(MyDateFormat.getSysDate("9999-12-31"));
        return bs;
    }

    @Test
    void shouldAskForASearch_whenThePageIsOpened() {
        AddEditServiceCodeViewModel page = assembler.beforeSearch();

        assertThat(page.alert()).isEqualTo("info");
        assertThat(page.message()).contains("search first");
        assertThat(page.searchedCode()).isNull();
        assertThat(page.prop()).containsOnly(Map.entry("termination_date", "9999-12-31"));
        verifyNoInteractions(billingServiceDao);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "A001", "A001AA"})
    void shouldAskForARealCode_whenTheTextIsNotFiveCharactersLong(String text) {
        AddEditServiceCodeViewModel page = assembler.search(text);

        assertThat(page.alert()).isEqualTo("warning");
        assertThat(page.message()).isEqualTo("Please type in a right service code.");
        assertThat(page.searchedCode()).isNull();
        verifyNoInteractions(billingServiceDao);
    }

    @Test
    void shouldOfferANewCode_whenTheSearchFindsNone() {
        when(billingServiceDao.findByServiceCode("A007A")).thenReturn(List.of());

        AddEditServiceCodeViewModel page = assembler.search("A007A");

        assertThat(page.searchedCode()).isEqualTo("A007A");
        assertThat(page.alert()).isEqualTo("success");
        assertThat(page.message()).contains("NEW");
        assertThat(page.codes()).isEmpty();
    }

    @Test
    void shouldEditTheExistingRow_whenAnImportedPublicOntarioPremiumHasNoRegion() {
        BillingService legacy = row(42, "E400B", "2005-08-28");
        legacy.setRegion(null);
        legacy.setValue(".00");
        legacy.setPercentage("0.50");
        when(billingServiceDao.findByServiceCode("E400B")).thenReturn(List.of(legacy));
        when(billingServiceDao.find(Integer.valueOf(42))).thenReturn(legacy);

        var page = assembler.search("E400B");
        assertThat(page.searchedCode()).isEqualTo("E400B");
        assertThat(page.prop()).containsEntry("billingservice_no", "42")
                .containsEntry("value", "").containsEntry("percentage", "0.50");

        var persister = new ServiceCodePersister(billingServiceDao, billingPercLimitDao);
        var result = persister.saveEntry(new ServiceCodeForm(page.searchedCode(), "E400B", 42, legacy.getDescription(),
                page.prop().getProperty("value"), "0.60", "2005-08-28", "9999-12-31", false, "-1", "", ""));

        assertThat(result.alert()).isEqualTo("success");
        assertThat(legacy.getPercentage()).isEqualTo("0.60");
        assertThat(legacy.getValue()).isEqualTo(".00");
        assertThat(legacy.getRegion()).isNull();
        verify(billingServiceDao).merge(same(legacy));
        verify(billingServiceDao, never()).persist(any(BillingService.class));
    }

    @Test
    void shouldOfferToAddAnOntarioFee_whenTheSearchOnlyFindsAnotherProvince() {
        BillingService bc = row(17, "A001A", "2026-05-01");
        bc.setRegion("BC");
        when(billingServiceDao.findByServiceCode("A001A")).thenReturn(List.of(bc));

        AddEditServiceCodeViewModel page = assembler.search("A001A");

        assertThat(page.searchedCode()).isEqualTo("A001A");
        assertThat(page.codes()).isEmpty();
        assertThat(page.prop()).containsEntry("service_code", "A001A").doesNotContainKey("billingservice_no");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "2026-12-31")
    void shouldProposeNoEndOfTheFee_unlessTheEntryHasOne(String end) {
        BillingService entry = row(17, "A001A", "2026-05-01");
        entry.setTerminationDate(end == null ? null : MyDateFormat.getSysDate(end));
        when(billingServiceDao.findByServiceCode("A001A")).thenReturn(List.of(entry));

        assertThat(assembler.search("A001A").prop()).containsEntry("termination_date", end == null ? "9999-12-31" : end);
    }

    @Test
    void shouldListAllRowsAndSelectChosen_whenEditingSingleOlderRow() {
        BillingService older = row(1, "A001A", "2025-01-01");
        when(billingServiceDao.find(1)).thenReturn(older);
        when(billingServiceDao.findByServiceCode("A001A"))
                .thenReturn(List.of(row(2, "A001A", "2026-01-01"), older));

        AddEditServiceCodeViewModel page = assembler.chooseEntry("A001A", 1);

        assertThat(page.codes()).containsExactly(
                Map.entry("2", "2026-01-01"), Map.entry("1", "2025-01-01"));
        assertThat(page.prop()).containsEntry("billingservice_no", "1").containsEntry("billingservice_date", "2025-01-01");
        assertThat(page.searchedCode()).isEqualTo("A001A");
    }

    @Test
    void shouldKeepBothOntarioRowsAndSelectById_whenSeveralFeesShareADate() {
        BillingService chosen = row(17, "A001A", "2026-06-01");
        BillingService other = row(23, "A001A", "2026-06-01");
        BillingService bc = row(27, "A001A", "2026-06-01");
        bc.setRegion("BC");
        when(billingServiceDao.findByServiceCode("A001A")).thenReturn(List.of(other, bc, chosen));
        when(billingServiceDao.find(17)).thenReturn(chosen);

        AddEditServiceCodeViewModel page = assembler.chooseEntry("A001A", 17);

        assertThat(page.codes()).containsExactly(Map.entry("23", "2026-06-01"), Map.entry("17", "2026-06-01"));
        assertThat(page.prop()).containsEntry("billingservice_no", "17");
    }

    @Test
    void shouldKeepTheFeeVisible_whenItIsNotAPercentagePlaceholder() {
        BillingService fee = row(1, "A001A", "2025-01-01");
        when(billingServiceDao.findByServiceCode("A001A")).thenReturn(List.of(fee));

        fee.setValue(".00");
        assertThat(assembler.search("A001A").prop()).containsEntry("value", ".00");

        // Genuine conflicts must still reach the browser's fee-versus-percentage check.
        fee.setValue("10.00");
        fee.setPercentage("0.25");
        assertThat(assembler.search("A001A").prop())
                .containsEntry("value", "10.00").containsEntry("percentage", "0.25");
    }

    @Test
    void shouldRenderUsableBounds_whenReadingDatedPercentageLimits() {
        BillingService older = row(1, "A001A", "2025-01-01");
        older.setValue(".00");
        older.setPercentage("0.25");
        BillingService newer = row(2, "A001A", "2026-01-01");
        when(billingServiceDao.findByServiceCode("A001A")).thenReturn(List.of(newer, older));
        when(billingServiceDao.find(1)).thenReturn(older);
        BillingPercLimit oldLimit = new BillingPercLimit();
        oldLimit.setMin("5");
        oldLimit.setMax("9");
        BillingPercLimit legacyLimit = new BillingPercLimit();
        legacyLimit.setMin(null);
        legacyLimit.setMax(null);
        when(billingPercLimitDao.findByServiceCodeAndEffectiveDate("A001A", older.getBillingserviceDate()))
                .thenReturn(oldLimit);
        when(billingPercLimitDao.findByServiceCodeAndEffectiveDate("A001A", newer.getBillingserviceDate()))
                .thenReturn(legacyLimit);

        AddEditServiceCodeViewModel mostRecent = assembler.search("A001A");

        assertThat(mostRecent.prop()).containsEntry("billingservice_date", "2026-01-01")
                .containsEntry("min", "").containsEntry("max", "");

        AddEditServiceCodeViewModel prior = assembler.chooseEntry("A001A", 1);

        assertThat(prior.prop()).containsEntry("billingservice_date", "2025-01-01")
                .containsEntry("value", "").containsEntry("percentage", "0.25")
                .containsEntry("min", "5").containsEntry("max", "9");
        assertThat(prior.codes()).containsEntry("1", "2025-01-01").containsEntry("2", "2026-01-01");
        verify(billingPercLimitDao, never()).merge(any(BillingPercLimit.class));
    }

    @Test
    void shouldRefuseTheChosenEntry_whenItIsGoneOrBelongsElsewhere() {
        BillingService bc = row(3, "A001A", "2026-05-01");
        bc.setRegion("BC");
        when(billingServiceDao.find(1)).thenReturn(null);
        when(billingServiceDao.find(2)).thenReturn(row(2, "B002B", "2025-01-01"));
        when(billingServiceDao.find(3)).thenReturn(bc);

        for (int entryNo = 1; entryNo <= 3; entryNo++) {
            AddEditServiceCodeViewModel page = assembler.chooseEntry("A001A", entryNo);

            assertThat(page.alert()).isEqualTo("danger");
            assertThat(page.message()).isEqualTo(ENTRY_MISMATCH_A001A);
            assertThat(page.searchedCode()).as("the next save needs a search").isNull();
            assertThat(page.codes()).isEmpty();
            assertThat(page.prop()).containsEntry("service_code", "A001A").doesNotContainKey("billingservice_no");
        }
        verify(billingServiceDao, never()).findByServiceCode(anyString());
    }

    @Test
    void shouldEncodeTypedCode_whenChosenRowBelongsToAnotherCode() {
        when(billingServiceDao.find(1)).thenReturn(row(1, "B002B", "2025-01-01"));

        assertThat(assembler.chooseEntry("<b>X", 1).message()).contains("&lt;b&gt;X").doesNotContain("<b>");
    }

    /** Without the list only the style "None" could be chosen, and the next save would clear the style of the code. */
    @Test
    void shouldOfferTheStyles_onEveryPage() {
        CssStyle s = new CssStyle();
        s.setId(3);
        s.setName("warning");
        s.setStyle("color:red;");
        when(cssStylesDao.findAll()).thenReturn(List.of(s));
        var saved = new ServiceCodePersister.AddEditServiceCodeResult("danger", "msg", "A001A", new Properties(), Map.of());

        assertThat(List.of(assembler.beforeSearch(), assembler.search("A001A"), assembler.afterSave(saved)))
                .extracting(AddEditServiceCodeViewModel::cssStyles)
                .containsOnly(List.of(new CssStyleEntry("3", "warning", "color:red;")));
    }

    /**
     * Round trip after a refused add: the refusal names the same-date row, the
     * rendered page posts that row's id (one option, selected by its issue date)
     * and the percentage, min and max the user typed, and the next Save updates
     * exactly that row, not the code's newest row, and stores those limits for
     * the row's date even though the code only has limits for another date.
     */
    @Test
    void shouldSaveSameDateRow_whenSavingAfterSameDateAddRefusal() {
        BillingService sameDateRow = row(42, "A003A", "2026-01-01");
        BillingService newest = row(43, "A003A", "2026-06-01");
        when(billingServiceDao.findByServiceCodeAndDate(any(), any())).thenReturn(List.of(sameDateRow));
        when(billingServiceDao.findByServiceCode("A003A")).thenReturn(List.of(newest, sameDateRow));
        when(billingServiceDao.find(Integer.valueOf(42))).thenReturn(sameDateRow);
        BillingPercLimit otherDateLimit = new BillingPercLimit();
        otherDateLimit.setService_code("A003A");
        otherDateLimit.setEffective_date(MyDateFormat.getSysDate("2026-06-01"));
        when(billingPercLimitDao.findByServiceCode("A003A")).thenReturn(List.of(otherDateLimit));
        ServiceCodePersister persister = new ServiceCodePersister(billingServiceDao, billingPercLimitDao);

        AddEditServiceCodeViewModel page = assembler.afterSave(persister.addEntry(
                new ServiceCodeForm("A003A", "A003A", null, "Dup", "", "0.50",
                        "2026-01-01", "9999-12-31", false, "3,color:red;", "10.00", "90.00")));

        assertThat(page.alert()).isEqualTo("danger");
        assertThat(page.message()).contains("The selected Service Code has an entry for this Issue Date.");
        assertThat(page.searchedCode()).isEqualTo("A003A");
        assertThat(page.codes()).containsExactly(Map.entry("42", "2026-01-01"));
        assertThat(page.prop()).containsEntry("billingservice_no", "42").containsEntry("billingservice_date", "2026-01-01")
                .containsEntry("displaystyle", "3").containsEntry("value", "").containsEntry("percentage", "0.50")
                .containsEntry("min", "10.00").containsEntry("max", "90.00");
        verify(billingPercLimitDao, never()).persist(any(BillingPercLimit.class));

        // The next Save sends what the page shows.
        Properties shown = page.prop();
        ServiceCodePersister.AddEditServiceCodeResult save = persister.saveEntry(
                new ServiceCodeForm(page.searchedCode(), shown.getProperty("service_code"),
                        Integer.valueOf(shown.getProperty("billingservice_no")), shown.getProperty("description"),
                        shown.getProperty("value"), shown.getProperty("percentage"),
                        shown.getProperty("billingservice_date"), shown.getProperty("termination_date"),
                        false, "3,color:red;", shown.getProperty("min"), shown.getProperty("max")));

        assertThat(save.alert()).isEqualTo("success");
        assertThat(sameDateRow.getDescription()).isEqualTo("Dup");
        assertThat(sameDateRow.getPercentage()).isEqualTo("0.50");
        assertThat(sameDateRow.getValue()).isEqualTo(".00");
        assertThat(sameDateRow.getDisplayStyle()).isEqualTo(3);
        assertThat(newest.getDescription()).isEqualTo("Row 43");
        verify(billingServiceDao, times(1)).merge(any(BillingService.class));
        verify(billingServiceDao).merge(same(sameDateRow));
        verify(billingServiceDao, never()).persist(any(BillingService.class));
        ArgumentCaptor<BillingPercLimit> stored = ArgumentCaptor.forClass(BillingPercLimit.class);
        verify(billingPercLimitDao, times(1)).persist(stored.capture());
        assertThat(stored.getValue().getService_code()).isEqualTo("A003A");
        assertThat(stored.getValue().getMin()).isEqualTo("10.00");
        assertThat(stored.getValue().getMax()).isEqualTo("90.00");
        assertThat(MyDateFormat.getMyStandardDate(stored.getValue().getEffective_date())).isEqualTo("2026-01-01");
        verify(billingPercLimitDao, never()).merge(any(BillingPercLimit.class));
    }
}
