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
package io.github.carlos_emr.carlos.prescript.data;

import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * What a renewal (ReRx) and the Long Term toggle keep from a saved prescription (#5056).
 *
 * <p>A renewal is a new original prescription: it starts with the Non-Authoritative tick clear
 * and no Comment, whatever the old card had (clinical guidance on #5169). Every ReRx route stages
 * it with the re-prescribe {@code newPrescription} overload from a prescription loaded by
 * {@code getPrescription} or {@code getPrescriptionIfPresent}.
 *
 * <p>The Long Term toggle loads the drug the same way and saves that same prescription again as a
 * new drugs row. The loader did not read the Non-Authoritative flag, so the toggle cleared it.
 *
 * @since 2026-10-22
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("Renewal defaults and the Long Term toggle")
class RxPrescriptionDataRenewalDefaultsUnitTest extends CarlosUnitTestBase {

    private static final int DRUG_ID = 50561;
    private static final int DEMOGRAPHIC_NO = 50562;
    private static final String PROVIDER_NO = "999998";

    private DrugDao drugDao;

    @BeforeEach
    void setUp() {
        drugDao = mock(DrugDao.class);
        registerMock(DrugDao.class, drugDao);
    }

    private RxPrescriptionData.Prescription stageFavorite(String duration, String durationUnit, int repeats) {
        var favorite = mock(RxPrescriptionData.Favorite.class);
        when(favorite.getDuration()).thenReturn(duration);
        when(favorite.getDurationUnit()).thenReturn(durationUnit);
        when(favorite.getRepeat()).thenReturn(repeats);
        when(favorite.getRecordedRepeat()).thenReturn(repeats);
        when(favorite.getQuantity()).thenReturn("10");
        when(favorite.getUnitName()).thenReturn("tablets");
        when(favorite.getSpecial()).thenReturn("Take as directed");
        return new RxPrescriptionData().newPrescription(PROVIDER_NO, DEMOGRAPHIC_NO, favorite);
    }

    @Test
    void shouldIssueFractionalFavoriteUntilTheLastCoveredCalendarDay() {
        var rx = stageFavorite("1.5", "W", 0);
        var start = LocalDate.now();
        rx.setRxDate(Date.from(start.atStartOfDay(ZoneId.systemDefault()).toInstant()));
        doAnswer(invocation -> {
            invocation.<Drug>getArgument(0).setId(DRUG_ID);
            return null;
        }).when(drugDao).persist(any(Drug.class));

        assertThat(rx.Save()).isTrue();
        var persisted = ArgumentCaptor.forClass(Drug.class);
        verify(drugDao).persist(persisted.capture());
        assertThat(persisted.getValue().getDuration()).isEqualTo("1.5");
        assertThat(persisted.getValue().getEndDate()).isEqualTo(Date.from(start.plusDays(11).atStartOfDay(ZoneId.systemDefault()).toInstant()));
        assertThat(persisted.getValue().isCurrent()).isTrue();

        rx.setRepeat(1);
        rx.calcEndDate();
        assertThat(rx.getEndDate()).isEqualTo(Date.from(start.plusDays(21).atStartOfDay(ZoneId.systemDefault()).toInstant()));
    }

    @Test
    void shouldUseTheMitteSupplyAfterClearingAFavoriteCourseToZero() {
        var rx = stageFavorite("1.5", "W", 1);
        rx.setUnitName("days");
        rx.setDuration("00");
        rx.calcEndDate();

        assertThat(rx.getDuration()).isEqualTo("10");
        assertThat(rx.getDurationUnit()).isEqualTo("D");
        assertThat(rx.isDurationSpecifiedByUser()).isFalse();
        assertThat(rx.getEndDate()).isEqualTo(org.apache.commons.lang3.time.DateUtils.addDays(rx.getRxDate(), 20));
    }

    @Test
    void shouldRequireAnAuthoredEndBeforeIssuingATextualFavorite() {
        var rx = stageFavorite("until reviewed", null, 0);
        org.assertj.core.api.Assertions.assertThatThrownBy(rx::Save).isInstanceOf(IllegalArgumentException.class);
        org.mockito.Mockito.verifyNoInteractions(drugDao);
        Date end = Date.from(LocalDate.now().plusDays(8).atStartOfDay(ZoneId.systemDefault()).toInstant());
        rx.setEndDate(end);
        doAnswer(invocation -> {
            invocation.<Drug>getArgument(0).setId(DRUG_ID);
            return null;
        }).when(drugDao).persist(any(Drug.class));
        assertThat(rx.copyForCalculation().Save()).isTrue();
        var persisted = ArgumentCaptor.forClass(Drug.class);
        verify(drugDao).persist(persisted.capture());
        assertThat(persisted.getValue().getEndDate()).isEqualTo(end);
        assertThat(persisted.getValue().getDuration()).isEqualTo("until reviewed");
    }

    @Test
    void shouldDisplayTheRecordedCourseAndIssueBothDatesFromOneClockRead() {
        var first = new Date(1000L);
        var later = new Date(2000L);
        try (var util = org.mockito.Mockito.mockStatic(io.github.carlos_emr.carlos.prescript.util.RxUtil.class,
                org.mockito.Mockito.CALLS_REAL_METHODS)) {
            util.when(io.github.carlos_emr.carlos.prescript.util.RxUtil::Today).thenReturn(first, later);
            var rx = stageFavorite("1.5", "W", 0);
            assertThat(rx.getRxDate()).isEqualTo(first);
            assertThat(rx.getWrittenDate()).isEqualTo(first);
            assertThat(rx.getFullDuration()).isEqualTo("1.5 Weeks");
        }
        assertThat(stageFavorite("until reviewed", null, 0).getFullDuration()).isEqualTo("until reviewed");
    }

    private Drug savedDrug(String comment, Boolean nonAuthoritative) {
        Drug drug = new Drug();
        drug.setId(DRUG_ID);
        drug.setDemographicId(DEMOGRAPHIC_NO);
        drug.setProviderNo(PROVIDER_NO);
        drug.setCustomName("FAKE Synthetic ReRx drug");
        drug.setSpecial("FAKE Synthetic ReRx drug 1 tab PO OD x 30 days");
        drug.setDuration("30");
        drug.setDurUnit("D");
        drug.setQuantity("30");
        drug.setScriptNo(77);
        Date lastYear = Date.from(LocalDate.now().minusYears(1).atStartOfDay(ZoneId.systemDefault()).toInstant());
        drug.setRxDate(lastYear);
        drug.setWrittenDate(lastYear);
        drug.setEndDate(lastYear);
        drug.setComment(comment);
        drug.setNonAuthoritative(nonAuthoritative);
        when(drugDao.find(DRUG_ID)).thenReturn(drug);
        return drug;
    }

    private static boolean isToday(Date date) {
        return date != null && date.toInstant().atZone(ZoneId.systemDefault()).toLocalDate().equals(LocalDate.now());
    }

    @ParameterizedTest(name = "[{index}] comment={0}, nonAuthoritative={1}, loaded by id={2}")
    @CsvSource(nullValues = "NULL", value = {
            "'FAKE keep with food',true,true,'FAKE keep with food',true",
            "'FAKE keep with food',true,false,'FAKE keep with food',true",
            "'FAKE keep with food',false,true,'FAKE keep with food',false",
            "NULL,true,false,NULL,true",
            // Drug.setComment stores a blank comment as null.
            "'  ',NULL,true,NULL,false",
            "NULL,NULL,false,NULL,false",
    })
    @DisplayName("should stage a renewal with the Non-Authoritative tick clear and no Comment")
    void shouldStartAuthoritativeWithoutComment_whenRePrescribing(String comment, Boolean nonAuthoritative,
            boolean loadedById, String storedComment, boolean storedNonAuthoritative) {
        Drug drug = savedDrug(comment, nonAuthoritative);
        RxPrescriptionData data = new RxPrescriptionData();
        RxPrescriptionData.Prescription oldRx = loadedById
                ? data.getPrescription(DRUG_ID) : data.getPrescriptionIfPresent(DRUG_ID);

        RxPrescriptionData.Prescription staged = data.newPrescription(PROVIDER_NO, DEMOGRAPHIC_NO, oldRx);

        // The loader reads both; the renewal leaves both behind.
        assertThat(oldRx.isNonAuthoritative()).isEqualTo(storedNonAuthoritative);
        assertThat(oldRx.getComment()).isEqualTo(storedComment);
        assertThat(staged.isNonAuthoritative()).isFalse();
        assertThat(staged.getComment()).isNull();
        // The saved row is only read: the ReRx copy never edits the prescription it came from.
        assertThat(drug.getComment()).isEqualTo(storedComment);
        assertThat(drug.isNonAuthoritative()).isEqualTo(storedNonAuthoritative);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"Completed", "Suspended", "Aborted", "New"})
    void shouldLeavePriorCourseStatusOnTheSourceWhenRenewing(String status) {
        Drug source = savedDrug(null, false);
        source.setRxStatus(status);
        source.setPastMed(true);
        RxPrescriptionData data = new RxPrescriptionData();
        var renewal = data.newPrescription(PROVIDER_NO, DEMOGRAPHIC_NO, data.getPrescription(DRUG_ID));

        assertThat(renewal.getRxStatus()).isNull();
        assertThat(renewal.isPastMed()).isFalse();
        assertThat(renewal.isCurrent()).isTrue();
        assertThat(source.getRxStatus()).isEqualTo(status);
        assertThat(source.isPastMed()).isTrue();
    }

    @Test
    @DisplayName("should still restage the copy as a new script written today that points at its source")
    void shouldResetDatesAndLinkSource_whenRePrescribingNonAuthoritativeDrug() {
        savedDrug("FAKE keep with food", true);
        RxPrescriptionData data = new RxPrescriptionData();

        RxPrescriptionData.Prescription staged =
                data.newPrescription(PROVIDER_NO, DEMOGRAPHIC_NO, data.getPrescription(DRUG_ID));

        assertThat(staged.getDrugId()).isZero();
        assertThat(staged.getDrugReferenceId()).isEqualTo(DRUG_ID);
        assertThat(staged.getDemographicNo()).isEqualTo(DEMOGRAPHIC_NO);
        assertThat(staged.getProviderNo()).isEqualTo(PROVIDER_NO);
        assertThat(isToday(staged.getRxDate())).as("start date is today").isTrue();
        assertThat(isToday(staged.getWrittenDate())).as("written date is today").isTrue();
        assertThat(staged.getEndDate()).isNull();
        assertThat(staged.getComment()).isNull();
        assertThat(staged.isNonAuthoritative()).isFalse();
    }

    @ParameterizedTest(name = "[{index}] nonAuthoritative={0}, expected={1}")
    @CsvSource(nullValues = "NULL", value = {"true,true", "false,false", "NULL,false"})
    @DisplayName("should read the Non-Authoritative flag like the history list does")
    void shouldLoadNonAuthoritative_whenReadingSavedDrugById(Boolean nonAuthoritative, boolean expected) {
        Drug drug = savedDrug("FAKE keep with food", nonAuthoritative);
        RxPrescriptionData data = new RxPrescriptionData();

        assertThat(data.getPrescription(DRUG_ID).isNonAuthoritative()).isEqualTo(expected);
        assertThat(data.getPrescriptionIfPresent(DRUG_ID).isNonAuthoritative()).isEqualTo(expected);
        assertThat(data.toPrescription(drug, DEMOGRAPHIC_NO).isNonAuthoritative()).isEqualTo(expected);
    }

    @Test
    // Not a renewal: the Long Term toggle saves the same prescription again, so it keeps both.
    @DisplayName("should keep the Non-Authoritative tick and comment when the Long Term toggle saves a new row")
    void shouldKeepNonAuthoritative_whenSavingLoadedPrescriptionAsNewRow() {
        savedDrug("FAKE keep with food", true);
        when(drugDao.getMaxPosition(DEMOGRAPHIC_NO)).thenReturn(4);
        // Save reads the generated id back, as the database would assign it.
        doAnswer(invocation -> {
            invocation.<Drug>getArgument(0).setId(DRUG_ID + 1);
            return null;
        }).when(drugDao).persist(any(Drug.class));
        RxPrescriptionData.Prescription loaded = new RxPrescriptionData().getPrescriptionIfPresent(DRUG_ID);
        loaded.setLongTerm(true);
        loaded.setShortTerm(false);

        assertThat(loaded.Save(loaded.getScript_no())).isTrue();
        assertThat(loaded.getDrugId()).isEqualTo(DRUG_ID + 1);

        ArgumentCaptor<Drug> persisted = ArgumentCaptor.forClass(Drug.class);
        verify(drugDao).persist(persisted.capture());
        assertThat(persisted.getValue().isNonAuthoritative()).isTrue();
        assertThat(persisted.getValue().getComment()).isEqualTo("FAKE keep with food");
        assertThat(persisted.getValue().getLongTerm()).isTrue();
    }
}
