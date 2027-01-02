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

import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingPercLimitDao;
import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingPercLimit;
import io.github.carlos_emr.carlos.billings.ca.on.web.PrivateServiceCodeForm;
import io.github.carlos_emr.carlos.billings.ca.on.web.ServiceCodeForm;
import io.github.carlos_emr.carlos.commn.model.BillingService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Changes of the service codes of the province and of the private codes of the clinic. */
@DisplayName("ServiceCodePersister")
@Tag("unit")
@Tag("billing")
class ServiceCodePersisterUnitTest {

    private BillingServiceDao dao;
    private BillingPercLimitDao percLimitDao;
    private ServiceCodePersister persister;

    @BeforeEach
    void setUp() {
        dao = mock(BillingServiceDao.class);
        percLimitDao = mock(BillingPercLimitDao.class);
        persister = new ServiceCodePersister(dao, percLimitDao);
    }

    // --- private codes -------------------------------------------------------

    private static PrivateServiceCodeForm privateCode(String description, String fee, String gstFlag) {
        return new PrivateServiceCodeForm("X1", "X1", description, fee, "2026-01-15", gstFlag);
    }

    @Test
    void shouldChangeEveryRowOfAPrivateCode_whenItIsSaved() {
        BillingService first = new BillingService();
        BillingService second = new BillingService();
        when(dao.findByServiceCode("_X1")).thenReturn(List.of(first, second));

        ServiceCodePersister.PrivateCodeResult result = persister.savePrivateCode(privateCode("FAKE note", "45.00", "1"));

        assertThat(result.alert()).isEqualTo("info");
        assertThat(result.message()).startsWith("_X1 is updated.");
        assertThat(result.code()).isEqualTo("X1");
        assertThat(List.of(first, second)).allSatisfy(row -> {
            assertThat(row.getDescription()).isEqualTo("FAKE note");
            assertThat(row.getValue()).isEqualTo("45.00");
            assertThat(row.getPercentage()).isEqualTo("0.00");
            assertThat(row.getGstFlag()).isTrue();
            assertThat(MyDateFormat.getMyStandardDate(row.getBillingserviceDate())).isEqualTo("2026-01-15");
            verify(dao).merge(same(row));
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "true", " 1 ", " true "})
    void shouldStoreTrue_whenTheFormSendsGst(String gstFlag) {
        BillingService row = new BillingService();
        row.setGstFlag(false);
        when(dao.findByServiceCode("_X1")).thenReturn(List.of(row));

        persister.savePrivateCode(privateCode("Desc", "10.00", gstFlag));

        assertThat(row.getGstFlag()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "false", " 0 ", " false "})
    void shouldStoreFalse_whenTheFormSendsNoGst(String gstFlag) {
        BillingService row = new BillingService();
        row.setGstFlag(true);
        when(dao.findByServiceCode("_X1")).thenReturn(List.of(row));

        persister.savePrivateCode(privateCode("Desc", "10.00", gstFlag));

        assertThat(row.getGstFlag()).isFalse();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"on", "TRUE", "FALSE", "  "})
    void shouldKeepStoredFlag_whenTheFormSendsNoUsableGstFlag(String gstFlag) {
        BillingService taxable = new BillingService();
        taxable.setGstFlag(true);
        BillingService exempt = new BillingService();
        exempt.setGstFlag(false);
        when(dao.findByServiceCode("_X1")).thenReturn(List.of(taxable, exempt));

        persister.savePrivateCode(privateCode("Desc", "10.00", gstFlag));

        assertThat(taxable.getGstFlag()).isTrue();
        assertThat(exempt.getGstFlag()).isFalse();
        assertThat(List.of(taxable, exempt)).extracting(BillingService::getDescription).containsOnly("Desc");
    }

    @Test
    void shouldStoreANewPrivateCode_withTheValuesOfTheForm() {
        when(dao.persistPrivateCodeIfAbsent(any(BillingService.class))).thenReturn(true);

        ServiceCodePersister.PrivateCodeResult result = persister.addPrivateCode(privateCode("FAKE note", "12.50", "1"));

        assertThat(result.message()).startsWith("_X1 is added.");
        ArgumentCaptor<BillingService> added = ArgumentCaptor.forClass(BillingService.class);
        verify(dao).persistPrivateCodeIfAbsent(added.capture());
        assertThat(added.getValue().getServiceCode()).isEqualTo("_X1");
        assertThat(added.getValue().getDescription()).isEqualTo("FAKE note");
        assertThat(added.getValue().getValue()).isEqualTo("12.50");
        assertThat(added.getValue().getGstFlag()).isTrue();
        assertThat(added.getValue().getSliFlag()).isFalse();
    }

    @Test
    void shouldRemoveEveryRowOfAPrivateCode_whenItIsDeleted() {
        when(dao.findByServiceCode("_X1")).thenReturn(List.of(row(1, "_X1", "2026-01-01"), row(2, "_X1", "2025-01-01")));

        ServiceCodePersister.PrivateCodeResult result = persister.deletePrivateCode("X1");

        assertThat(result.alert()).isEqualTo("info");
        assertThat(result.message()).startsWith("_X1 is deleted.");
        assertThat(result.code()).isEmpty();
        verify(dao).remove(1);
        verify(dao).remove(2);
    }

    @Test
    void shouldSayThatThePrivateCodeIsGone_whenAnotherUserHasDeletedIt() {
        when(dao.findByServiceCode("_X1")).thenReturn(List.of());

        assertThat(persister.savePrivateCode(privateCode("Desc", "10.00", "0")))
                .isEqualTo(new ServiceCodePersister.PrivateCodeResult("danger", "_X1 was not found. Nothing was saved.", "X1"));
        assertThat(persister.deletePrivateCode("X1"))
                .isEqualTo(new ServiceCodePersister.PrivateCodeResult("danger", "_X1 was not found. Nothing was deleted.", "X1"));
        verify(dao, never()).merge(any(BillingService.class));
        verify(dao, never()).remove(anyInt());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "X2")
    void shouldRefuseAPrivateCode_whenAnotherOneWasSearched(String searchedCode) {
        var form = new PrivateServiceCodeForm(searchedCode, "X1", "Desc", "10.00", "2026-01-15", "0");
        var refusal = new ServiceCodePersister.PrivateCodeResult("danger",
                "You can not save the service code - _X1. Please search the service code first.", "X1");

        assertThat(persister.savePrivateCode(form)).isEqualTo(refusal);
        assertThat(persister.addPrivateCode(form)).isEqualTo(refusal);
        verifyNoInteractions(dao);
    }

    @Test
    void shouldRefuseARepeatedAddition_withoutChangingTheFirstOne() {
        var stored = new java.util.concurrent.atomic.AtomicReference<BillingService>();
        when(dao.persistPrivateCodeIfAbsent(any(BillingService.class)))
                .thenAnswer(invocation -> stored.compareAndSet(null, invocation.getArgument(0)));

        assertThat(persister.addPrivateCode(privateCode("First description", "31.50", "0")).message()).contains("is added.");
        var repeated = persister.addPrivateCode(privateCode("Retry description", "99.00", "0"));

        assertThat(repeated.alert()).isEqualTo("danger");
        assertThat(repeated.message()).contains("search the service code first");
        assertThat(stored.get().getDescription()).isEqualTo("First description");
        assertThat(stored.get().getValue()).isEqualTo("31.50");
        verify(dao, never()).merge(any(BillingService.class));
    }

    // --- updateDescriptionByServiceCode --------------------------------------

    @Test
    void shouldUpdateDescriptionAndMergeEachMatchingRow_whenUpdateDescriptionByServiceCode() {
        BillingService a = new BillingService();
        a.setDescription("Old desc");
        BillingService b = new BillingService();
        b.setDescription("Old desc");
        when(dao.findByServiceCode("A001A")).thenReturn(List.of(a, b));

        int updated = persister.updateDescriptionByServiceCode("A001A", "New desc");

        assertThat(updated).isEqualTo(2);
        InOrder order = inOrder(dao);
        order.verify(dao).lockForDatedFeeWrite();
        order.verify(dao).findByServiceCode("A001A");
        order.verify(dao, times(2)).merge(any(BillingService.class));
        assertThat(a.getDescription()).isEqualTo("New desc");
        assertThat(b.getDescription()).isEqualTo("New desc");
    }

    @Test
    void shouldReturnZeroAndNotMerge_whenUpdateDescriptionByServiceCodeMatchesNoRows() {
        when(dao.findByServiceCode("Z999Z")).thenReturn(Collections.emptyList());

        int updated = persister.updateDescriptionByServiceCode("Z999Z", "irrelevant");

        assertThat(updated).isZero();
        verify(dao, never()).merge(any(BillingService.class));
    }

    @Test
    void shouldUpdateServiceCodeAndPercLimit_whenAddEditSaveEditsExistingCode() {
        BillingService existing = row(17, "A001A", "2026-05-01");
        when(dao.find(Integer.valueOf(17))).thenReturn(existing);
        BillingPercLimit limit = new BillingPercLimit();
        when(percLimitDao.findByServiceCodeAndEffectiveDate("A001A", existing.getBillingserviceDate())).thenReturn(limit);

        ServiceCodeForm form = new ServiceCodeForm("A001A", "A001A", 17, "New description", "12.34", "10",
                "2026-05-01", "9999-12-31", true, "-1", "01", "09");

        ServiceCodePersister.AddEditServiceCodeResult result = persister.saveEntry(form);

        assertThat(result.alert()).isEqualTo("success");
        assertThat(result.searchedCode()).isNull();
        assertThat(result.prop().getProperty("service_code")).isEqualTo("A001A");
        assertThat(existing.getDescription()).isEqualTo("New description");
        assertThat(existing.getValue()).isEqualTo("12.34");
        assertThat(existing.getPercentage()).isEqualTo("10");
        assertThat(existing.getSliFlag()).isTrue();
        assertThat(limit.getMin()).isEqualTo("01");
        assertThat(limit.getMax()).isEqualTo("09");
        verify(dao).merge(same(existing));
        verify(percLimitDao).merge(same(limit));
    }

    @Test
    void shouldPersistServiceCodeAndPercLimit_whenAddEditSaveAddsNewCode() {
        when(dao.findByServiceCodeAndDate(any(), any())).thenReturn(Collections.emptyList());

        ServiceCodeForm form = new ServiceCodeForm("A002A", "A002A", null, "New code", "22.50", "12",
                "2026-05-01", "9999-12-31", false, "-1", "02", "08");

        ServiceCodePersister.AddEditServiceCodeResult result = persister.addEntry(form);

        assertThat(result.alert()).isEqualTo("success");
        assertThat(result.message()).contains("A002A").contains("added");
        ArgumentCaptor<BillingService> serviceCaptor = ArgumentCaptor.forClass(BillingService.class);
        ArgumentCaptor<BillingPercLimit> limitCaptor = ArgumentCaptor.forClass(BillingPercLimit.class);
        verify(dao).persist(serviceCaptor.capture());
        verify(percLimitDao).persist(limitCaptor.capture());
        assertThat(serviceCaptor.getValue().getServiceCode()).isEqualTo("A002A");
        assertThat(serviceCaptor.getValue().getDescription()).isEqualTo("New code");
        assertThat(serviceCaptor.getValue().getValue()).isEqualTo("22.50");
        assertThat(limitCaptor.getValue().getService_code()).isEqualTo("A002A");
        assertThat(limitCaptor.getValue().getMin()).isEqualTo("02");
        assertThat(limitCaptor.getValue().getMax()).isEqualTo("08");
    }

    @Test
    void shouldReturnDuplicateDateResultAndNotPersistService_whenAddEditAddFindsSameDate() {
        BillingService duplicate = new BillingService();
        duplicate.setRegion("ON");
        duplicate.setBillingserviceNo(7);
        duplicate.setBillingserviceDate(MyDateFormat.getSysDate("2026-05-01"));
        when(dao.findByServiceCodeAndDate(any(), any())).thenReturn(List.of(duplicate));

        ServiceCodeForm form = new ServiceCodeForm("A003A", "A003A", null, "Duplicate", "33.00", "",
                "2026-05-01", "9999-12-31", false, "-1", "", "");

        ServiceCodePersister.AddEditServiceCodeResult result = persister.addEntry(form);

        assertThat(result.alert()).isEqualTo("danger");
        assertThat(result.searchedCode()).isEqualTo("A003A");
        assertThat(result.message()).contains("entry for this Issue Date");
        assertThat(result.codes()).isEqualTo(Map.of("7", "2026-05-01"));
        verify(dao, never()).persist(any(BillingService.class));
    }

    // --- D6: an edit saves only the chosen row of the submitted code ---------

    private static ServiceCodeForm changedEntry(Integer entryNo, String servicecodeStyle) {
        return new ServiceCodeForm("A001A", "A001A", entryNo, "New description", "12.34", "10",
                "2026-05-01", "9999-12-31", true, servicecodeStyle, "01", "09");
    }

    private static BillingService row(int id, String serviceCode, String issueDate) {
        BillingService bs = new BillingService();
        bs.setRegion("ON");
        bs.setBillingserviceNo(id);
        bs.setServiceCode(serviceCode);
        bs.setDescription("Old " + id);
        bs.setBillingserviceDate(MyDateFormat.getSysDate(issueDate));
        return bs;
    }

    @Test
    void shouldRefuseEdit_whenRowIdBelongsToAnotherCode() {
        when(dao.find(Integer.valueOf(17))).thenReturn(row(17, "B002B", "2026-01-01"));

        ServiceCodePersister.AddEditServiceCodeResult result =
                persister.saveEntry(changedEntry(17, "3,color:red;"));

        assertThat(result.alert()).isEqualTo("danger");
        assertThat(result.message()).isEqualTo("A001A is not updated. Action failed! Try edit it again.");
        assertThat(result.searchedCode()).isNull();
        assertThat(result.prop().getProperty("displaystyle")).isEqualTo("3");
        verify(dao, never()).merge(any(BillingService.class));
        verifyNoInteractions(percLimitDao);
    }

    @Test
    void shouldRefuseEdit_whenTheSelectedFeeBelongsToAnotherProvince() {
        BillingService bc = row(17, "A001A", "2026-05-01");
        bc.setRegion("BC");
        when(dao.find(Integer.valueOf(17))).thenReturn(bc);

        var result = persister.saveEntry(changedEntry(17, "-1,None"));

        assertThat(result.alert()).isEqualTo("danger");
        assertThat(result.searchedCode()).isNull();
        assertThat(bc.getDescription()).isEqualTo("Old 17");
        verify(dao, never()).merge(any(BillingService.class));
        verifyNoInteractions(percLimitDao);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "A002A")
    void shouldRefuseTheWrite_whenAnotherCodeWasSearched(String searchedCode) {
        var form = new ServiceCodeForm(searchedCode, "A001A", 17,
                "Typed fee", "25.00", "", "2026-05-01", "9999-12-31", false, "-1", "", "");

        assertThat(List.of(persister.saveEntry(form), persister.addEntry(form))).allSatisfy(result -> {
            assertThat(result.alert()).isEqualTo("danger");
            assertThat(result.message())
                    .isEqualTo("You can not save the service code - A001A. Please search the service code first.");
            assertThat(result.searchedCode()).isNull();
            assertThat(result.prop()).containsOnly(Map.entry("service_code", "A001A"));
        });
        verifyNoInteractions(dao, percLimitDao);
    }

    @Test
    void shouldRefuseEdit_whenRowIdDoesNotExist() {
        when(dao.find(Integer.valueOf(18))).thenReturn(null);

        ServiceCodePersister.AddEditServiceCodeResult result =
                persister.saveEntry(changedEntry(18, "-1,None"));

        assertThat(result.alert()).isEqualTo("danger");
        assertThat(result.message()).isEqualTo("A001A is not updated. Action failed! Try edit it again.");
        assertThat(result.prop()).doesNotContainKey("displaystyle");
        verify(dao, never()).merge(any(BillingService.class));
        verifyNoInteractions(percLimitDao);
    }

    @Test
    void shouldRefuseEdit_whenNoRowIdAndCodeHasSeveralRows() {
        when(dao.findByServiceCode("A001A"))
                .thenReturn(List.of(row(2, "A001A", "2026-01-01"), row(1, "A001A", "2025-01-01")));

        ServiceCodePersister.AddEditServiceCodeResult result = persister.saveEntry(changedEntry(null, null));

        assertThat(result.alert()).isEqualTo("danger");
        assertThat(result.message()).isEqualTo("A001A is not updated. Action failed! Try edit it again.");
        assertThat(result.prop()).doesNotContainKey("displaystyle");
        verify(dao, never()).merge(any(BillingService.class));
        verifyNoInteractions(percLimitDao);
    }

    @Test
    void shouldEditOnlyRow_whenNoRowIdAndCodeHasOneRow() {
        BillingService only = row(5, "A001A", "2026-01-01");
        when(dao.findByServiceCode("A001A")).thenReturn(List.of(only));

        ServiceCodePersister.AddEditServiceCodeResult result = persister.saveEntry(changedEntry(null, "-1,None"));

        assertThat(result.alert()).isEqualTo("success");
        assertThat(only.getDescription()).isEqualTo("New description");
        verify(dao, times(1)).merge(any(BillingService.class));
        verify(dao).merge(same(only));
    }

    @Test
    void shouldPersistPercLimitForRowDate_whenCodeHasLimitsForOtherDatesOnly() {
        BillingService existing = row(17, "A001A", "2026-05-01");
        when(dao.find(Integer.valueOf(17))).thenReturn(existing);
        BillingPercLimit otherDate = new BillingPercLimit();
        otherDate.setService_code("A001A");
        otherDate.setEffective_date(MyDateFormat.getSysDate("2025-01-01"));
        when(percLimitDao.findByServiceCode("A001A")).thenReturn(List.of(otherDate));
        when(percLimitDao.findByServiceCodeAndEffectiveDate(any(), any())).thenReturn(null);

        ServiceCodePersister.AddEditServiceCodeResult result = persister.saveEntry(changedEntry(17, "-1,None"));

        assertThat(result.alert()).isEqualTo("success");
        ArgumentCaptor<BillingPercLimit> stored = ArgumentCaptor.forClass(BillingPercLimit.class);
        verify(percLimitDao).persist(stored.capture());
        assertThat(stored.getValue().getService_code()).isEqualTo("A001A");
        assertThat(stored.getValue().getMin()).isEqualTo("01");
        assertThat(stored.getValue().getMax()).isEqualTo("09");
        assertThat(MyDateFormat.getMyStandardDate(stored.getValue().getEffective_date())).isEqualTo("2026-05-01");
        assertThat(otherDate.getMin()).isNull();
        verify(percLimitDao, never()).merge(any(BillingPercLimit.class));
        verify(dao).merge(same(existing));
    }

    @Test
    void shouldKeepTypedLimits_whenSameDateEntryExists() {
        when(dao.findByServiceCodeAndDate(any(), any())).thenReturn(List.of(row(42, "A003A", "2026-01-01")));

        ServiceCodePersister.AddEditServiceCodeResult result = persister.addEntry(
                new ServiceCodeForm("A003A", "A003A", null, "Dup", "", "0.50",
                        "2026-01-01", "9999-12-31", false, "-1", "10.00", "90.00"));

        assertThat(result.alert()).isEqualTo("danger");
        assertThat(result.prop().getProperty("percentage")).isEqualTo("0.50");
        assertThat(result.prop().getProperty("min")).isEqualTo("10.00");
        assertThat(result.prop().getProperty("max")).isEqualTo("90.00");
        verifyNoInteractions(percLimitDao);
    }

    @Test
    void shouldNotPersistPercLimit_whenSameDateEntryExists() {
        BillingService existing = row(42, "A003A", "2026-01-01");
        when(dao.findByServiceCodeAndDate(any(), any())).thenReturn(List.of(existing));

        ServiceCodePersister.AddEditServiceCodeResult result = persister.addEntry(
                new ServiceCodeForm("A003A", "A003A", null, "Dup", "33.00", "50",
                        "2026-01-01", "9999-12-31", false, "-1", "10.00", "90.00"));

        verify(percLimitDao, never()).persist(any(BillingPercLimit.class));
        verify(dao, never()).persist(any(BillingService.class));
        assertThat(result.message()).contains("entry for this Issue Date");
        assertThat(result.codes()).isEqualTo(Map.of("42", "2026-01-01"));
    }

    @ParameterizedTest
    @CsvSource({"1,5,9", "0,0,0", ".5,5.,9.00", "00000001,.0000001,0000001."})
    void shouldPersistTypedPercentageLimits_whenAddingAValidFeeRow(String percentage, String min, String max) {
        when(dao.findByServiceCodeAndDate("A001A", MyDateFormat.getSysDate("2026-05-01"))).thenReturn(List.of());

        ServiceCodePersister.AddEditServiceCodeResult result =
                persister.addEntry(percentageFee(null, percentage, min, max));

        assertThat(result.alert()).isEqualTo("success");
        ArgumentCaptor<BillingService> fee = ArgumentCaptor.forClass(BillingService.class);
        verify(dao).persist(fee.capture());
        assertThat(fee.getValue().getPercentage()).isEqualTo(percentage);
        ArgumentCaptor<BillingPercLimit> limit = ArgumentCaptor.forClass(BillingPercLimit.class);
        verify(percLimitDao).persist(limit.capture());
        assertThat(limit.getValue().getEffective_date()).isEqualTo(MyDateFormat.getSysDate("2026-05-01"));
        assertThat(limit.getValue().getMin()).isEqualTo(min);
        assertThat(limit.getValue().getMax()).isEqualTo(max);
    }

    @Test
    void shouldKeepSingleCharacterLimits_whenRetryingAnExistingIssueDate() {
        BillingService older = row(17, "A001A", "2026-05-01");
        BillingService newer = row(18, "A001A", "2026-07-01");
        BillingPercLimit olderLimit = new BillingPercLimit();
        olderLimit.setMin("02");
        olderLimit.setMax("08");
        when(dao.findByServiceCodeAndDate("A001A", older.getBillingserviceDate())).thenReturn(List.of(older));
        when(dao.find(Integer.valueOf(17))).thenReturn(older);
        when(percLimitDao.findByServiceCodeAndEffectiveDate("A001A", older.getBillingserviceDate())).thenReturn(olderLimit);

        ServiceCodePersister.AddEditServiceCodeResult rejected =
                persister.addEntry(percentageFee(null, "1", "5", "9"));

        assertThat(rejected.alert()).isEqualTo("danger");
        assertThat(rejected.codes()).isEqualTo(Map.of("17", "2026-05-01"));
        assertThat(rejected.prop()).containsEntry("percentage", "1")
                .containsEntry("min", "5").containsEntry("max", "9");
        assertThat(olderLimit.getMin()).isEqualTo("02");
        assertThat(olderLimit.getMax()).isEqualTo("08");
        verifyNoInteractions(percLimitDao);
        verify(dao, never()).persist(any(BillingService.class));

        assertThat(rejected.searchedCode()).isEqualTo("A001A");
        assertThat(rejected.prop()).containsEntry("billingservice_no", "17");
        ServiceCodePersister.AddEditServiceCodeResult saved = persister.saveEntry(percentageFee(17, "1", "5", "9"));

        assertThat(saved.alert()).isEqualTo("success");
        assertThat(older.getPercentage()).isEqualTo("1");
        assertThat(olderLimit.getMin()).isEqualTo("5");
        assertThat(olderLimit.getMax()).isEqualTo("9");
        verify(dao).merge(same(older));
        verify(dao, never()).find(Integer.valueOf(18));
        verify(dao, never()).merge(same(newer));
        verify(percLimitDao).merge(same(olderLimit));
        verify(percLimitDao, never()).findByServiceCodeAndEffectiveDate("A001A", newer.getBillingserviceDate());
    }

    @Test
    void shouldRetainTheSelectedFeeAndTypedValues_whenAnEditCollidesWithAnotherIssueDate() {
        BillingService older = row(17, "A001A", "2026-01-15");
        BillingService newer = row(18, "A001A", "2026-07-15");
        when(dao.find(Integer.valueOf(17))).thenReturn(older);
        when(dao.findByServiceCodeAndDate("A001A", newer.getBillingserviceDate())).thenReturn(List.of(newer));

        var form = new ServiceCodeForm("A001A", "A001A", 17,
                "Typed description", "", "3", "2026-07-15", "9999-12-31", true, "7,color:red;", "6", "8");
        ServiceCodePersister.AddEditServiceCodeResult result = persister.saveEntry(form);

        assertThat(result.alert()).isEqualTo("danger");
        assertThat(result.message()).contains("Choose a different date", "Nothing was saved.");
        assertThat(result.searchedCode()).isEqualTo("A001A");
        assertThat(result.codes()).containsExactlyEntriesOf(Map.of("17", "2026-01-15"));
        assertThat(result.prop()).containsEntry("billingservice_date", "2026-07-15")
                .containsEntry("description", "Typed description").containsEntry("percentage", "3")
                .containsEntry("min", "6").containsEntry("max", "8").containsEntry("displaystyle", "7");
        assertThat(older.getBillingserviceDate()).isEqualTo(MyDateFormat.getSysDate("2026-01-15"));
        assertThat(older.getDescription()).isEqualTo("Old 17");
        assertThat(newer.getDescription()).isEqualTo("Old 18");
        verify(dao, never()).merge(any(BillingService.class));
        verifyNoInteractions(percLimitDao);
    }

    @Test
    void shouldKeepTheFeeIdAndSaveLimits_whenAnEditChangesToAnUnoccupiedIssueDate() {
        BillingService older = row(17, "A001A", "2026-01-15");
        var requestedDate = MyDateFormat.getSysDate("2026-05-01");
        when(dao.find(Integer.valueOf(17))).thenReturn(older);
        when(dao.findByServiceCodeAndDate("A001A", requestedDate)).thenReturn(List.of());

        var result = persister.saveEntry(percentageFee(17, "3", "6", "8"));

        assertThat(result.alert()).isEqualTo("success");
        assertThat(older.getId()).isEqualTo(17);
        assertThat(older.getBillingserviceDate()).isEqualTo(requestedDate);
        verify(dao).merge(same(older));
        ArgumentCaptor<BillingPercLimit> limits = ArgumentCaptor.forClass(BillingPercLimit.class);
        verify(percLimitDao).persist(limits.capture());
        assertThat(limits.getValue().getEffective_date()).isEqualTo(requestedDate);
        assertThat(limits.getValue().getMin()).isEqualTo("6");
        assertThat(limits.getValue().getMax()).isEqualTo("8");
    }

    @Test
    void shouldRefuseTheMove_whenTheDestinationDateHasOnlyLegacyLimits() {
        BillingService older = row(17, "A001A", "2026-01-15");
        var requestedDate = MyDateFormat.getSysDate("2026-05-01");
        var legacyLimit = new BillingPercLimit();
        legacyLimit.setMin("5");
        legacyLimit.setMax("9");
        when(dao.find(Integer.valueOf(17))).thenReturn(older);
        when(dao.findByServiceCodeAndDate("A001A", requestedDate)).thenReturn(List.of());
        when(percLimitDao.findByServiceCodeAndEffectiveDate("A001A", requestedDate)).thenReturn(legacyLimit);

        var result = persister.saveEntry(percentageFee(17, "3", "", ""));

        assertThat(result.alert()).isEqualTo("danger");
        assertThat(result.message()).contains("already has percentage limits", "Nothing was saved.");
        assertThat(result.codes()).containsExactlyEntriesOf(Map.of("17", "2026-01-15"));
        assertThat(legacyLimit.getMin()).isEqualTo("5");
        assertThat(legacyLimit.getMax()).isEqualTo("9");
        verify(dao, never()).merge(any(BillingService.class));
        verify(percLimitDao, never()).merge(any(BillingPercLimit.class));
        verify(percLimitDao, never()).persist(any(BillingPercLimit.class));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  "})
    void shouldLeaveLimitsAlone_whenBothLimitsAreOmitted(String omitted) {
        BillingService existing = row(17, "A001A", "2026-05-01");
        when(dao.find(Integer.valueOf(17))).thenReturn(existing);

        ServiceCodePersister.AddEditServiceCodeResult result =
                persister.saveEntry(percentageFee(17, "1", omitted, omitted));

        assertThat(result.alert()).isEqualTo("success");
        assertThat(existing.getPercentage()).isEqualTo("1");
        verify(dao).merge(existing);
        verifyNoInteractions(percLimitDao);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "bad,5,9,nonnegative decimal",
            "0..1,5,9,nonnegative decimal",
            "0.1234567,5,9,eight characters",
            "+1,5,9,nonnegative decimal",
            "1e0,5,9,nonnegative decimal",
            "1 0,5,9,nonnegative decimal",
            "１,5,9,nonnegative decimal",
            "1,,9,both the minimum and maximum",
            "1,5,' ',both the minimum and maximum",
            ",5,9,Enter a percentage",
            "1,-5,9,nonnegative decimal",
            "1,.,9,nonnegative decimal",
            "1,9,5,cannot exceed"
    }, nullValues = "NULL")
    void shouldRefusePercentageChange_whenAnySubmittedValueIsInvalid(String percentage, String min,
            String max, String expectedReason) {
        BillingService existing = row(17, "A001A", "2026-05-01");
        existing.setDescription("Original");
        existing.setPercentage("0.25");
        when(dao.find(Integer.valueOf(17))).thenReturn(existing);

        ServiceCodePersister.AddEditServiceCodeResult result =
                persister.saveEntry(percentageFee(17, percentage, min, max));

        assertThat(result.alert()).isEqualTo("danger");
        assertThat(result.searchedCode()).isEqualTo("A001A");
        assertThat(result.message()).contains(expectedReason).contains("Nothing was saved.");
        assertThat(result.codes()).isEqualTo(Map.of("17", "2026-05-01"));
        assertThat(result.prop()).containsEntry("billingservice_date", "2026-05-01")
                .containsEntry("termination_date", "9999-12-31");
        assertThat(result.prop().getProperty("percentage")).isEqualTo(percentage);
        assertThat(result.prop().getProperty("min")).isEqualTo(min);
        assertThat(result.prop().getProperty("max")).isEqualTo(max);
        assertThat(existing.getDescription()).isEqualTo("Original");
        assertThat(existing.getPercentage()).isEqualTo("0.25");
        verify(dao, never()).merge(any(BillingService.class));
        verifyNoInteractions(percLimitDao);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldKeepTheAddForm_whenTheDateHasHistoricalLimits(boolean typedLimits) {
        var issueDate = MyDateFormat.getSysDate("2026-05-01");
        var historical = new BillingPercLimit();
        historical.setMin("5");
        historical.setMax("9");
        when(dao.findByServiceCodeAndDate("A001A", issueDate)).thenReturn(List.of());
        when(percLimitDao.findByServiceCodeAndEffectiveDate("A001A", issueDate)).thenReturn(historical);
        String min = typedLimits ? "1" : "";
        String max = typedLimits ? "3" : "";
        var form = new ServiceCodeForm("A001A", "A001A", null,
                "Typed description", "", "1", "2026-05-01", "9999-12-31", true, "7,color:red;", min, max);

        var result = persister.addEntry(form);

        assertThat(result.alert()).isEqualTo("danger");
        assertThat(result.message()).contains("already has percentage limits", "Nothing was saved.");
        assertThat(result.searchedCode()).isEqualTo("A001A");
        assertThat(result.codes()).isEmpty();
        assertThat(result.prop()).containsEntry("service_code", "A001A").containsEntry("description", "Typed description")
                .containsEntry("billingservice_date", "2026-05-01").containsEntry("percentage", "1")
                .containsEntry("min", min).containsEntry("max", max).containsEntry("displaystyle", "7");
        assertThat(historical.getMin()).isEqualTo("5");
        assertThat(historical.getMax()).isEqualTo("9");
        verify(dao, never()).persist(any(BillingService.class));
        verify(percLimitDao, never()).persist(any(BillingPercLimit.class));
        verify(percLimitDao, never()).merge(any(BillingPercLimit.class));
    }

    @Test
    void shouldKeepTheAddForm_whenAPartialLimitIsRefused() {
        ServiceCodePersister.AddEditServiceCodeResult result =
                persister.addEntry(percentageFee(null, "1", "5", null));

        assertThat(result.alert()).isEqualTo("danger");
        assertThat(result.message()).contains("both the minimum and maximum").contains("Nothing was saved.");
        assertThat(result.searchedCode()).isEqualTo("A001A");
        assertThat(result.codes()).isEmpty();
        assertThat(result.prop()).containsEntry("min", "5");
        verifyNoInteractions(dao, percLimitDao);
    }

    private static ServiceCodeForm percentageFee(Integer entryNo, String percentage, String min, String max) {
        return new ServiceCodeForm("A001A", "A001A", entryNo,
                "Updated percentage fee", "", percentage, "2026-05-01", "9999-12-31", false, "-1", min, max);
    }

    @Test
    void shouldRefuseTheMovedStart_whenItFallsAfterTheSubmittedTermination() {
        BillingService march = row(17, "A001A", "2026-03-01");
        when(dao.find(Integer.valueOf(17))).thenReturn(march);
        var form = new ServiceCodeForm("A001A", "A001A", 17,
                "Fee", "25.00", "", "2026-04-01", "2026-03-31", false, "-1", "", "");
        var result = persister.saveEntry(form);
        assertThat(result.message()).contains("Termination");
        assertThat(march.getBillingserviceDate()).isEqualTo(MyDateFormat.getSysDate("2026-03-01"));
        verify(dao, never()).merge(any(BillingService.class));
    }

    @ParameterizedTest
    @CsvSource(value = {"missing, missing", "'', ''", "' ', 9999-12-31"}, nullValues = "missing")
    void shouldKeepTheDateUnset_whenEditingAnUndatedLegacyFee(String issueDate, String terminationDate) {
        BillingService legacy = row(17, "A001A", "2026-05-01");
        legacy.setBillingserviceDate(null);
        when(dao.find(Integer.valueOf(17))).thenReturn(legacy);
        var form = new ServiceCodeForm("A001A", "A001A", 17,
                "Updated legacy fee", "12.34", "", issueDate, terminationDate, false, "-1", "", "");

        var result = persister.saveEntry(form);

        assertThat(result.alert()).isEqualTo("success");
        assertThat(legacy.getBillingserviceDate()).isNull();
        assertThat(MyDateFormat.getMyStandardDate(legacy.getTerminationDate()))
                .isEqualTo(terminationDate == null ? "" : terminationDate);
        assertThat(legacy.getDescription()).isEqualTo("Updated legacy fee");
        verify(dao).merge(same(legacy));
        verifyNoInteractions(percLimitDao);
    }

    @Test
    void shouldRefuseDatedBounds_whenALegacyFeeHasNoIssueDate() {
        BillingService legacy = row(17, "A001A", "2026-05-01");
        legacy.setBillingserviceDate(null);
        when(dao.find(Integer.valueOf(17))).thenReturn(legacy);
        var form = new ServiceCodeForm("A001A", "A001A", 17,
                "Updated legacy fee", "", "0.25", "", "9999-12-31", false, "-1", "1.00", "10.00");

        var result = persister.saveEntry(form);

        assertThat(result.alert()).isEqualTo("danger");
        assertThat(result.message()).contains("Enter a valid issued date", "Nothing was saved");
        assertThat(result.prop()).containsEntry("billingservice_no", "17").containsEntry("min", "1.00")
                .containsEntry("max", "10.00");
        assertThat(legacy.getDescription()).isEqualTo("Old 17");
        verify(dao, never()).merge(any(BillingService.class));
        verifyNoInteractions(percLimitDao);
    }

    @ParameterizedTest
    @CsvSource({
            "2026-02-31, Enter a valid termination date.",
            "2026-04-30, Termination must be on or after the issue date."
    })
    void shouldRefuseAnAddAndKeepTheEnteredDate_whenTheTerminationIsInvalid(String termination, String message) {
        var form = new ServiceCodeForm("A001A", "A001A", null, "Typed fee", "25.00", "", "2026-05-01", termination, false, "-1", "", "");

        var result = persister.addEntry(form);

        assertThat(result.alert()).isEqualTo("danger");
        assertThat(result.message()).contains(message);
        assertThat(result.searchedCode()).isEqualTo("A001A");
        assertThat(result.prop()).containsEntry("termination_date", termination);
        verifyNoInteractions(dao, percLimitDao);
    }

    @Test
    void shouldStoreThePercentageFeeMarker_whenTheFlatAmountWasOmitted() {
        var form = new ServiceCodeForm("A001A", "A001A", null, "Percentage premium", null, "0.25", "2026-05-01", "2026-05-01", false, "-1", "", "");

        var result = persister.addEntry(form);

        assertThat(result.alert()).isEqualTo("success");
        var inserted = ArgumentCaptor.forClass(BillingService.class);
        verify(dao).persist(inserted.capture());
        assertThat(inserted.getValue().getValue()).isEqualTo(".00");
        assertThat(inserted.getValue().getPercentage()).isEqualTo("0.25");
        assertThat(inserted.getValue().getTerminationDate()).isEqualTo(inserted.getValue().getBillingserviceDate());
    }

    @Test
    void shouldRequireAnExplicitChoice_whenSeveralOntarioFeesAlreadyUseTheDate() {
        when(dao.findByServiceCodeAndDate("A001A", MyDateFormat.getSysDate("2026-05-01"))).thenReturn(List.of(
                row(17, "A001A", "2026-05-01"), row(18, "A001A", "2026-05-01")));

        var result = persister.addEntry(percentageFee(null, "0.25", "1.00", "10.00"));

        assertThat(result.alert()).isEqualTo("danger");
        assertThat(result.message()).contains("Several fees have this issue date");
        assertThat(result.searchedCode()).isNull();
        assertThat(result.codes()).isEmpty();
        assertThat(result.prop()).containsEntry("service_code", "A001A").doesNotContainKey("billingservice_no");
        verify(dao, never()).persist(any(BillingService.class));
        verifyNoInteractions(percLimitDao);
    }

    @Test
    void shouldAddAnOntarioFee_whenOnlyAnotherProvinceHasTheSameCodeAndDate() {
        BillingService bc = row(17, "A001A", "2026-05-01");
        bc.setRegion("BC");
        when(dao.findByServiceCodeAndDate(any(), any())).thenReturn(List.of(bc));
        var result = persister.addEntry(percentageFee(null, "1", "5", "9"));
        assertThat(result.alert()).isEqualTo("success");
        verify(dao).persist(any(BillingService.class));
        assertThat(bc.getDescription()).isEqualTo("Old 17");
    }
}
