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

import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What a renewal (ReRx) and the Long Term toggle keep from a persisted drug, after a database
 * round trip (#5056).
 *
 * <p>The unit test covers the in-memory copy; this one reads the source from a real drugs row
 * (where a legacy row may hold NULL in {@code non_authoritative}) and saves the copy as a new
 * row the way the prescription save does, then reads that row back. A renewal is a new original
 * prescription, so it starts with the Non-Authoritative tick clear and no Comment (clinical
 * guidance on #5169). The Long Term toggle saves the same prescription again, so it keeps both.
 *
 * @since 2026-10-22
 */
@DisplayName("Renewal defaults and the Long Term toggle on persisted drugs")
@Tag("integration")
@Tag("prescription")
@Tag("create")
@Transactional
class RxPrescriptionDataRenewalDefaultsIntegrationTest extends CarlosTestBase {

    private static final int DEMO_NO = 5056;
    private static final String PROVIDER_NO = "999001";
    private static final String COMMENT = "FAKE take with food, pharmacy to blister pack";

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private Drug persistSource(Boolean nonAuthoritative) {
        Date monthAgo = Date.from(LocalDate.now().minusDays(30).atStartOfDay(ZoneId.systemDefault()).toInstant());
        Drug drug = new Drug();
        drug.setDemographicId(DEMO_NO);
        drug.setProviderNo(PROVIDER_NO);
        drug.setBrandName("FAKE Synthetic ReRx");
        drug.setCustomName("FAKE Synthetic ReRx");
        drug.setGenericName("");
        drug.setRegionalIdentifier("");
        drug.setGcnSeqNo("0");
        drug.setDosage("10");
        drug.setUnit("mg");
        drug.setTakeMin(1);
        drug.setTakeMax(1);
        drug.setFreqCode("OD");
        drug.setDuration("30");
        drug.setDurUnit("D");
        drug.setQuantity("30");
        drug.setSpecial("FAKE Synthetic ReRx 10 mg once daily\nQty:30 Repeats:0");
        drug.setRxDate(monthAgo);
        drug.setWrittenDate(monthAgo);
        drug.setEndDate(new Date());
        drug.setScriptNo(5056);
        drug.setPosition(0); // NOT NULL in the MariaDB schema; H2 has no default
        drug.setComment(COMMENT);
        drug.setNonAuthoritative(nonAuthoritative);
        entityManager.persist(drug);
        entityManager.flush();
        entityManager.clear();
        return drug;
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"CURRENT, puff", "CURRENT,", "CURRENT, inhaler", ", puff"})
    void shouldKeepOnlyRecordedDispenseUnits_whenRenewingANativeOrder(String status, String dispenseUnit) {
        Drug original = persistSource(false);
        var source = entityManager.find(Drug.class, original.getId());
        source.setCdsCurrentness(status);
        source.setCdsProjectionIncomplete(false);
        source.setCdsDoseText("1");
        source.setNoSubs(false);
        source.setUnit("puff");
        source.setUnitName(dispenseUnit);
        source.setQuantity("1");
        entityManager.flush();
        entityManager.clear();
        var data = new RxPrescriptionData();
        // The OSCAR fixture still says Qty:30. Require reconciliation before copying a recorded quantity of 1.
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                data.newPrescription(PROVIDER_NO, DEMO_NO, data.getPrescription(original.getId())))
                .isInstanceOf(io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter.ConflictingInstructionsException.class);
        source = entityManager.find(Drug.class, original.getId());
        source.setSpecial("FAKE Synthetic ReRx 10 mg once daily\nQty:1 Repeats:0");
        entityManager.flush();
        entityManager.clear();
        if ("CURRENT".equals(status) && dispenseUnit != null) {
            // This fixture has no import receipt. Correcting the written quantity cannot establish the unit's origin.
            var unconfirmed = data.getPrescription(original.getId());
            assertThat(unconfirmed.getRecordedUnitName()).isNull();
            assertThat(unconfirmed.getUnconfirmedDispenseUnit()).isEqualTo(dispenseUnit);
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> data.newPrescription(PROVIDER_NO, DEMO_NO, unconfirmed))
                    .isInstanceOf(io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter.ConflictingInstructionsException.class);
            assertThat(reload(original.getId()).getUnitName()).isEqualTo(dispenseUnit);
            return;
        }
        if ("CURRENT".equals(status) && dispenseUnit == null) {
            source = entityManager.find(Drug.class, original.getId());
            source.setCdsProjectionIncomplete(true);
            entityManager.flush();
            entityManager.clear();
            org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                    data.newPrescription(PROVIDER_NO, DEMO_NO, data.getPrescription(original.getId())))
                    .isInstanceOf(io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsMedicationCompatibilityException.class);
            source = entityManager.find(Drug.class, original.getId());
            source.setCdsProjectionIncomplete(false);
            entityManager.flush();
            entityManager.clear();
        }
        var renewal = data.newPrescription(PROVIDER_NO, DEMO_NO, data.getPrescription(original.getId()));
        assertThat(renewal.hasCarriedDirections()).isTrue();
        assertThat(renewal.copyForCalculation().hasCarriedDirections()).isTrue();
        assertThat(renewal.getRecordedUnitName()).isEqualTo(dispenseUnit);
        assertThat(renewal.getCdsCurrentness()).isNull();
        assertThat(renewal.Save("5057")).isTrue();
        var saved = reload(renewal.getDrugId());
        assertThat(saved.getUnitName()).isEqualTo(dispenseUnit);
        assertThat(saved.getUnit()).isEqualTo("puff");
        assertThat(saved.getQuantity()).isEqualTo("1");
        assertThat(reload(original.getId()).getUnitName()).isEqualTo(dispenseUnit);
    }

    @Test
    void shouldPreserveUnconfirmedUpperDose_whenSavingAnOscarRenewal() {
        Drug original = persistSource(false);
        var row = entityManager.find(Drug.class, original.getId());
        row.setTakeMin(2);
        row.setTakeMax(0);
        entityManager.flush();
        entityManager.clear();
        var data = new RxPrescriptionData();
        var renewed = data.newPrescription(PROVIDER_NO, DEMO_NO, data.getPrescription(original.getId()));
        assertThat(renewed.Save("5057")).isTrue();
        var saved = reload(renewed.getDrugId());
        assertThat(saved.getTakeMin()).isEqualTo(2);
        assertThat(saved.getTakeMax()).isZero();
        assertThat(reload(original.getId()).getTakeMax()).isZero();
    }

    @Test
    void shouldRequireReview_whenBothRecordedDoseBoundsAreInverted() {
        Drug original = persistSource(false);
        var row = entityManager.find(Drug.class, original.getId());
        row.setTakeMin(3);
        row.setTakeMax(2);
        entityManager.flush();
        entityManager.clear();
        var data = new RxPrescriptionData();
        var source = data.getPrescription(original.getId());
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> data.newPrescription(PROVIDER_NO, DEMO_NO, source))
                .isInstanceOf(Drug.InvalidDoseRangeException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> source.Save("5057"))
                .isInstanceOf(Drug.InvalidDoseRangeException.class);
        assertThat(reload(original.getId()).getTakeMax()).isEqualTo(2);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"1.5,W,11", "until reviewed,,8"})
    void shouldIssueFromAStoredFavoriteWithoutLosingItsCourse(String course, String unit, int days) {
        var favorite = new io.github.carlos_emr.carlos.commn.model.Favorite();
        favorite.setName("FAKE course");
        favorite.setCustomName("FAKE product");
        favorite.setProviderNo(PROVIDER_NO);
        favorite.setDuration(course);
        favorite.setDurationUnit(unit);
        favorite.setQuantity("30");
        favorite.setUnitName("days");
        favorite.setRepeat(0);
        favorite.setSpecial("Take as directed");
        entityManager.persist(favorite);
        entityManager.flush();
        entityManager.clear();

        var data = new RxPrescriptionData();
        var draft = data.newPrescription(PROVIDER_NO, DEMO_NO, data.getFavorite(favorite.getId()));
        Date end = Date.from(LocalDate.now().plusDays(days).atStartOfDay(ZoneId.systemDefault()).toInstant());
        if (unit == null) {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> draft.Save("5057"))
                    .isInstanceOf(IllegalArgumentException.class);
            draft.setEndDate(end);
        }
        assertThat(draft.Save("5057")).isTrue();
        var persisted = reload(draft.getDrugId());
        assertThat(persisted.getEndDate()).isInSameDayAs(end);
        assertThat(persisted.getDuration()).isEqualTo(course);
        assertThat(persisted.getDurUnit()).isEqualTo(unit);
        assertThat(persisted.getQuantity()).isEqualTo("30");
        assertThat(persisted.isCurrent()).isTrue();
    }

    private Drug reload(int drugId) {
        entityManager.flush();
        entityManager.clear();
        return entityManager.find(Drug.class, drugId);
    }

    @Test
    @DisplayName("should save the renewal authoritative and without a comment, leaving the source as it was")
    void shouldSaveAuthoritativeRenewalWithoutComment_whenRePrescribingPersistedDrug() {
        Drug source = persistSource(true);
        RxPrescriptionData data = new RxPrescriptionData();

        RxPrescriptionData.Prescription staged =
                data.newPrescription(PROVIDER_NO, DEMO_NO, data.getPrescription(source.getId()));
        assertThat(staged.Save("5057")).isTrue();

        Drug saved = reload(staged.getDrugId());
        assertThat(saved.getId()).isNotEqualTo(source.getId());
        assertThat(saved.getComment()).isNull();
        assertThat(saved.isNonAuthoritative()).isFalse();
        Drug unchanged = entityManager.find(Drug.class, source.getId());
        assertThat(unchanged.getComment()).isEqualTo(COMMENT);
        assertThat(unchanged.isNonAuthoritative()).isTrue();
    }

    @Test
    @DisplayName("should read a NULL legacy non_authoritative as unticked")
    void shouldLoadUnticked_whenSourceNonAuthoritativeIsNull() {
        Drug source = persistSource(false);
        entityManager.createNativeQuery("UPDATE drugs SET non_authoritative = NULL WHERE drugid = ?1")
                .setParameter(1, source.getId())
                .executeUpdate();
        entityManager.clear();
        RxPrescriptionData data = new RxPrescriptionData();

        RxPrescriptionData.Prescription loaded = data.getPrescriptionIfPresent(source.getId());

        assertThat(loaded.isNonAuthoritative()).isFalse();
        assertThat(loaded.getComment()).isEqualTo(COMMENT);
    }

    @Test
    @DisplayName("should keep the Non-Authoritative tick and comment when the Long Term toggle saves a new row")
    void shouldKeepNonAuthoritative_whenLongTermToggleSavesNewRow() {
        Drug source = persistSource(true);

        RxPrescriptionData.Prescription loaded = new RxPrescriptionData().getPrescriptionIfPresent(source.getId());
        loaded.setLongTerm(true);
        loaded.setShortTerm(false);
        assertThat(loaded.Save(loaded.getScript_no())).isTrue();

        Drug saved = reload(loaded.getDrugId());
        assertThat(saved.getId()).isNotEqualTo(source.getId());
        assertThat(saved.getLongTerm()).isTrue();
        assertThat(saved.isNonAuthoritative()).isTrue();
        assertThat(saved.getComment()).isEqualTo(COMMENT);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"5,mL,5,mL","2.5,bottles,2.5,bottles","2.5,mL,2.5 mL,"})
    void shouldRetainTheSourceAndItsEmbeddedUnits_whenSavingARenewal(
            String amount, String unit, String savedAmount, String savedUnit) {
        Drug previous = persistSource(false);
        var original = entityManager.find(Drug.class, previous.getId());
        original.setCustomName(null);
        original.setQuantity("2.5 mL");
        original.setUnitName(null);
        original.setSpecial("Take as directed");
        entityManager.flush();
        entityManager.clear();
        var data = new RxPrescriptionData();
        var renewal = data.newPrescription(PROVIDER_NO, DEMO_NO, data.getPrescription(previous.getId()));
        assertThat(renewal.isCustom()).isFalse();
        assertThat(renewal.getBrandName()).isEqualTo("FAKE Synthetic ReRx");
        io.github.carlos_emr.carlos.prescript.util.RxUtil.normalizeCarriedQuantity(
                renewal, renewal.getQuantity(), renewal.getUnitName());
        assertThat(renewal.getRecordedQuantity()).isEqualTo("2.5 mL");
        renewal.setQuantity(amount);
        renewal.setUnitName(unit);
        assertThat(renewal.Save("5057")).isTrue();
        var saved = reload(renewal.getDrugId());
        assertThat(saved.getQuantity()).isEqualTo(savedAmount);
        assertThat(saved.getUnitName()).isEqualTo(savedUnit);
        assertThat(reload(previous.getId()).getQuantity()).isEqualTo("2.5 mL");
    }

    @Test
    void shouldKeepTheRecordedQuantityAndUnit_whenAnOlderClientSeparatesThemForDisplay() {
        var previous = persistSource(false);
        var original = entityManager.find(Drug.class, previous.getId());
        original.setQuantity("2.5 mL");
        original.setUnitName(null);
        original.setSpecial("Use as directed");
        entityManager.flush();
        entityManager.clear();
        var data = new RxPrescriptionData();
        var renewal = data.newPrescription(PROVIDER_NO, DEMO_NO, data.getPrescription(previous.getId()));

        renewal.setCarriedDispenseDisplay("2.5", "mL");

        assertThat(renewal.getDispenseQuantityText()).isEqualTo("2.5 mL");
        assertThat(renewal.getCarriedPackageUnit()).isNull();
        assertThat(renewal.getRecordedQuantity()).isEqualTo("2.5 mL");
        assertThat(renewal.getRecordedUnitName()).isNull();
        assertThat(renewal.Save("5057")).isTrue();
        for (int id : new int[]{previous.getId(), renewal.getDrugId()}) {
            var saved = reload(id);
            assertThat(saved.getQuantity()).isEqualTo("2.5 mL");
            assertThat(saved.getUnitName()).isNull();
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void shouldDistinguishAnUnknownQuantityFromAnExplicitZero_whenSavingARenewal(boolean enteredZero) {
        var previous = persistSource(false);
        var original = entityManager.find(Drug.class, previous.getId());
        original.setQuantity(null);
        original.setSpecial("Use as directed");
        entityManager.flush();
        entityManager.clear();
        var data = new RxPrescriptionData();
        var renewal = data.newPrescription(PROVIDER_NO, DEMO_NO, data.getPrescription(previous.getId()));
        assertThat(renewal.getRecordedQuantity()).isNull();
        assertThat(renewal.getDispenseQuantityText()).isEmpty();

        if (enteredZero) renewal.setQuantity("0");

        assertThat(renewal.Save("5057")).isTrue();
        var saved = reload(renewal.getDrugId());
        assertThat(saved.getQuantity()).isEqualTo(enteredZero ? "0" : null);
        assertThat(saved.getUnitName()).isNull();
        assertThat(reload(previous.getId()).getQuantity()).isNull();
    }

    @Test
    void shouldSaveTheEditedStrengthAndKeepTheWrittenQuantity_whenRenewingAnOscarPrescription() {
        var previous = persistSource(false);
        var original = entityManager.find(Drug.class, previous.getId());
        original.setQuantity("2.5 mL");
        original.setSpecial("Use as directed");
        entityManager.flush();
        entityManager.clear();
        var data = new RxPrescriptionData();
        var renewal = data.newPrescription(PROVIDER_NO, DEMO_NO, data.getPrescription(previous.getId()));

        renewal.setDosage("20");

        assertThat(renewal.Save("5057")).isTrue();
        var saved = reload(renewal.getDrugId());
        assertThat(saved.getDosage()).isEqualTo("20");
        assertThat(saved.getQuantity()).isEqualTo("2.5 mL");
        assertThat(saved.getUnitName()).isNull();
        var unchanged = reload(previous.getId());
        assertThat(unchanged.getDosage()).isEqualTo("10");
        assertThat(unchanged.getQuantity()).isEqualTo("2.5 mL");
    }
}
