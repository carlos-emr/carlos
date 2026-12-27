/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.data;

import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription;
import io.github.carlos_emr.carlos.prescript.data.StagedSig.DispenseStorage;
import io.github.carlos_emr.carlos.prescript.data.StagedSig.QuantityOrigin;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean;
import io.github.carlos_emr.carlos.prescript.sig.ExactAmount;
import io.github.carlos_emr.carlos.prescript.sig.NoQuantityReason;
import io.github.carlos_emr.carlos.prescript.sig.SigClarification;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.time.Instant;
import java.util.Date;
import java.util.Hashtable;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * White-box unit tests for {@link StagedSig}, {@link RxDraftVersion}, {@link DispenseStorage},
 * {@link Prescription#copyDraftFieldsTo(Prescription)}, and {@link RxSessionBean}/{@link Prescription}
 * serialization (#7327).
 *
 * @since 2026-12-25
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("StagedSig, RxDraftVersion, and Prescription draft-state invariants")
class StagedSigUnitTest extends CarlosUnitTestBase {

    @Test
    void shouldKeepQuantityOriginExclusive_andCopyStagedSigAtomically() {
        StagedSig initial = StagedSig.EMPTY;
        assertThat(initial.quantityOrigin()).isEqualTo(QuantityOrigin.CARRIED);
        assertThat(initial.isQuantitySuggested()).isFalse();
        assertThat(initial.isQuantityTyped()).isFalse();

        StagedSig defaulted = initial.withDefaultQuantity(" 30 ");
        assertThat(defaulted.quantityOrigin()).isEqualTo(QuantityOrigin.DEFAULT);
        assertThat(defaulted.defaultQuantity()).isEqualTo("30");
        assertThat(defaulted.isQuantitySuggested()).isTrue();
        assertThat(defaulted.isQuantityTyped()).isFalse();

        StagedSig claimed = defaulted.withPreviousCarriedQuantity("14").withClaimedQuantity();
        assertThat(claimed.quantityOrigin()).isEqualTo(QuantityOrigin.TYPED);
        assertThat(claimed.isQuantitySuggested()).isFalse();
        assertThat(claimed.isQuantityTyped()).isTrue();
        assertThat(claimed.quantityFeedback().previousCarriedQuantity()).isEmpty();

        StagedSig withClarification = claimed.withClarifications(List.of(SigClarification.OD));
        assertThat(withClarification.clarifications()).containsExactly(SigClarification.OD);
        assertThat(claimed.clarifications()).isEmpty();

        Prescription card = new Prescription(0, "999998", 1001);
        card.setBrandName("METFORMIN");
        card.setDrugForm("TABLET");
        card.setDosage("500 mg");
        card.suggestDefaultQuantity("30");
        card.recordProductChange(true);
        Prescription clone = card.copyForCalculation();
        assertThat(clone.getStagedSig()).isEqualTo(card.getStagedSig());
        assertThat(clone.isKnownStrengthRequired()).isTrue();
    }

    @Test
    void shouldPreserveAllStateTransitions_throughStagedSigBuilder() {
        StagedSig base = StagedSig.EMPTY
                .withDefaultQuantity(" 30 ")
                .withSuggestedQuantity()
                .withNoQuantityReason(NoQuantityReason.UNREAD_TEXT, "xyzzy")
                .withCalculationDetails("mL", true, "extra")
                .withClarifications(List.of(SigClarification.OD))
                .withDirectionsCountedQuantity("14")
                .withPreviousCarriedQuantity("28")
                .withProductChange(true)
                .withStructuredDirectionsEdited()
                .withDosingFieldEdited();

        assertThat(base.quantityOrigin()).isEqualTo(QuantityOrigin.SUGGESTED);
        assertThat(base.defaultQuantity()).isEqualTo("30");
        assertThat(base.quantityFeedback().noQuantityReason()).isEqualTo(NoQuantityReason.UNREAD_TEXT);
        assertThat(base.quantityFeedback().unreadDirections()).isEqualTo("xyzzy");
        assertThat(base.quantityFeedback().calculatedQuantityUnit()).isEqualTo("mL");
        assertThat(base.quantityFeedback().quantityAtMost()).isTrue();
        assertThat(base.quantityFeedback().skippedDirections()).isEqualTo("extra");
        assertThat(base.clarifications()).containsExactly(SigClarification.OD);
        assertThat(base.quantityFeedback().directionsCountedQuantity()).isEqualTo("14");
        assertThat(base.quantityFeedback().previousCarriedQuantity()).isEqualTo("28");
        assertThat(base.knownStrengthRequired()).isTrue();
        assertThat(base.productChanged()).isTrue();
        assertThat(base.structuredDirectionsEdited()).isTrue();
        assertThat(base.dosingFieldEdited()).isTrue();

        StagedSig normalized = new StagedSig(
                null, null, null, null, false, false, false, false,
                null, false, null, null, null, null, null, false, false);
        assertThat(normalized.clarifications()).isEmpty();
        assertThat(normalized.quantityOrigin()).isEqualTo(QuantityOrigin.CARRIED);
        assertThat(normalized.quantityFeedback()).isEqualTo(StagedSig.QuantityFeedback.EMPTY);
        assertThat(normalized.storedProvenance().dispenseStorage()).isEqualTo(DispenseStorage.CURRENT);
    }

    @Test
    void shouldUpdateOwnershipAndAcceptedFlags_throughStagedSigWithers() {
        StagedSig base = StagedSig.EMPTY
                .withDefaultQuantity(" 30 ")
                .withSuggestedQuantity()
                .withNoQuantityReason(NoQuantityReason.UNREAD_TEXT, "xyzzy")
                .withDirectionsCountedQuantity("14")
                .withPreviousCarriedQuantity("28")
                .withProductChange(true)
                .withStructuredDirectionsEdited()
                .withDosingFieldEdited();

        StagedSig cleared = base.withClearedQuantity();
        assertThat(cleared.quantityOrigin()).isEqualTo(QuantityOrigin.CLEARED);
        assertThat(cleared.withQuantitySetDirectly().quantityOrigin()).isEqualTo(QuantityOrigin.CARRIED);
        assertThat(cleared.withClaimedQuantity().withQuantitySetDirectly().quantityOrigin())
                .isEqualTo(QuantityOrigin.TYPED);

        StagedSig copiedOwnership = StagedSig.EMPTY.withDispenseOwnershipFrom(base);
        assertThat(copiedOwnership.quantityOrigin()).isEqualTo(QuantityOrigin.SUGGESTED);
        assertThat(copiedOwnership.defaultQuantity()).isEqualTo("30");
        assertThat(copiedOwnership.quantityFeedback().unreadDirections()).isEmpty();
        assertThat(base.withDispenseOwnershipFrom(null).quantityOrigin()).isEqualTo(QuantityOrigin.CARRIED);

        StagedSig accepted = base.withAcceptedParsedDirections();
        assertThat(accepted.quantityFeedback().directionsCountedQuantity()).isEmpty();
        assertThat(accepted.quantityFeedback().previousCarriedQuantity()).isEmpty();
        assertThat(accepted.productChanged()).isFalse();
        assertThat(accepted.structuredDirectionsEdited()).isFalse();
        assertThat(accepted.dosingFieldEdited()).isFalse();
        assertThat(accepted.knownStrengthRequired()).isTrue();
        assertThat(accepted.withProductChanged(true).productChanged()).isTrue();

        StagedSig parsed = accepted.withParseFeedback(
                NoQuantityReason.UNCLEAR, "", "mL", true, "skipped",
                List.of(SigClarification.OD), List.of("v1"), true);
        assertThat(parsed.directionsParsed()).isTrue();
        assertThat(parsed.parseUnreadable()).isTrue();

        StagedSig clearedLegacy = parsed.withClearedLegacyFeedback();
        assertThat(clearedLegacy.directionsParsed()).isFalse();
        assertThat(clearedLegacy.parseUnreadable()).isFalse();
        assertThat(clearedLegacy.clarifications()).isEmpty();
        assertThat(clearedLegacy.policyViolations()).isEmpty();
        assertThat(clearedLegacy.quantityFeedback()).isEqualTo(StagedSig.QuantityFeedback.EMPTY);
        assertThat(clearedLegacy.knownStrengthRequired()).isTrue();
    }

    @Test
    void shouldRoundTripJavaSerialization_forPopulatedStagedSigRxDraftVersionPrescriptionAndSessionBean()
            throws Exception {
        StagedSig populated = StagedSig.EMPTY
                .withDefaultQuantity("30")
                .withNoQuantityReason(NoQuantityReason.UNREAD_TEXT, "foo")
                .withCalculationDetails("mL", true, "skipped")
                .withClarifications(List.of(SigClarification.OD))
                .withDirectionsCountedQuantity("14")
                .withPreviousCarriedQuantity("28")
                .withProductChange(true)
                .withStructuredDirectionsEdited()
                .withDosingFieldEdited()
                .withCardOrigin(StagedSig.CardOrigin.RENEWAL_FROM_ISSUED)
                .withCarriedDirections(true)
                .withDurationProvenance(StagedSig.DurationProvenance.USER_SPECIFIED)
                .withExactDoseBounds(new StagedSig.ExactDoseBounds(
                        ExactAmount.fraction(1, 3), ExactAmount.fraction(2, 3)))
                .withStoredProvenance(StagedSig.StoredProvenance.EMPTY
                        .withStoredMedicationText("30", "tabs", "500 mg")
                        .withCarriedPackageUnit("bottles")
                        .withUnconfirmedDispenseUnit("packs")
                        .withFavoriteCourse(true)
                        .withAuthoredFavoriteEndDate(Instant.ofEpochMilli(1_700_000_000_000L)))
                .withPolicyViolations(List.of("Policy violation"))
                .withCatalogRoute("ophthalmic");
        RxDraftVersion version = RxDraftVersion.fresh().withWindowCalculation(3, 1, "win-1");

        Prescription rx = new Prescription(12, "999998", 1001);
        rx.setBrandName("TIMOPTIC");
        rx.setDrugForm("OPHTHALMIC SOLUTION");
        rx.setDosage("0.5%");
        rx.setSpecial("1 drop left eye BID x 30 days");
        rx.setQuantity("1");
        rx.setUnitName("bottle");
        rx.recordCatalogRouteIfOrgan("OPHTHALMIC");

        RxSessionBean bean = new RxSessionBean();
        bean.setProviderNo("999998");
        bean.setDemographicNo(1001);
        // Simulate an active non-serializable background worker thread inside transient workingAllergyWarnings.
        Field workersField = RxSessionBean.class.getDeclaredField("workingAllergyWarnings");
        workersField.setAccessible(true);
        @SuppressWarnings("unchecked")
        Hashtable<Object, Object> workers = (Hashtable<Object, Object>) workersField.get(bean);
        workers.put("S01ED01", new Thread("fake-allergy-worker"));
        Field stashField = RxSessionBean.class.getDeclaredField("stash");
        stashField.setAccessible(true);
        @SuppressWarnings("unchecked")
        List<Prescription> stash = (List<Prescription>) stashField.get(bean);
        stash.add(rx);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ObjectOutputStream oos = new ObjectOutputStream(out)) {
            oos.writeObject(populated);
            oos.writeObject(version);
            oos.writeObject(rx);
            oos.writeObject(bean);
        }
        StagedSig restoredSig;
        RxDraftVersion restoredVersion;
        Prescription restoredRx;
        RxSessionBean restoredBean;
        try (ObjectInputStream ois = new ObjectInputStream(new ByteArrayInputStream(out.toByteArray()))) {
            restoredSig = (StagedSig) ois.readObject();
            restoredVersion = (RxDraftVersion) ois.readObject();
            restoredRx = (Prescription) ois.readObject();
            restoredBean = (RxSessionBean) ois.readObject();
        }

        assertThat(restoredSig).isEqualTo(populated);
        assertThat(restoredSig.quantityFeedback()).isEqualTo(populated.quantityFeedback());
        assertThat(restoredSig.exactDoseBounds().min()).isEqualTo(ExactAmount.fraction(1, 3));
        assertThat(restoredSig.exactDoseBounds().max()).isEqualTo(ExactAmount.fraction(2, 3));
        assertThat(restoredVersion).isEqualTo(version);
        assertThat(restoredRx.getBrandName()).isEqualTo("TIMOPTIC");
        assertThat(restoredRx.getCatalogRoute()).isEqualTo("ophthalmic");
        assertThat(restoredBean.getStashSize()).isEqualTo(1);
        assertThat(restoredBean.getStashItem(0).getBrandName()).isEqualTo("TIMOPTIC");
        // Transient workingAllergyWarnings must be re-initialized non-null and empty after deserialization.
        Object restoredWorkers = workersField.get(restoredBean);
        assertThat(restoredWorkers).isInstanceOf(Hashtable.class);
        assertThat(((Hashtable<?, ?>) restoredWorkers)).isEmpty();
    }

    @Test
    void shouldCopyEveryMutableDraftField_whenRunningCopyDraftFieldsTo() throws Exception {
        Set<String> identityFields = Set.of("drugId", "providerNo", "demographicNo");
        Prescription source = new Prescription(99, "999998", 1001);
        Prescription target = new Prescription(99, "999998", 1001);

        int counter = 1;
        for (Field field : Prescription.class.getDeclaredFields()) {
            int mods = field.getModifiers();
            if (field.isSynthetic() || Modifier.isStatic(mods) || Modifier.isFinal(mods)
                    || identityFields.contains(field.getName())) {
                continue;
            }
            field.setAccessible(true);
            Class<?> type = field.getType();
            Object sentinel;
            if (type == String.class) {
                sentinel = "sentinel_" + counter;
            } else if (type == int.class || type == Integer.class) {
                sentinel = 100 + counter;
            } else if (type == long.class || type == Long.class) {
                sentinel = 1000L + counter;
            } else if (type == float.class) {
                sentinel = 1.5f + counter;
            } else if (type == boolean.class || type == Boolean.class) {
                sentinel = Boolean.TRUE;
            } else if (type == Date.class) {
                sentinel = new Date(1_700_000_000_000L + counter * 1000L);
            } else if (type == RxDraftVersion.class) {
                sentinel = new RxDraftVersion("rev-" + counter, counter, "win-" + counter, counter - 1);
            } else if (type == StagedSig.class) {
                sentinel = StagedSig.EMPTY.withCatalogRoute("ophthalmic").withProductChange(true);
            } else {
                throw new AssertionError("Unhandled Prescription field type: " + field);
            }
            field.set(source, sentinel);
            counter++;
        }

        source.copyDraftFieldsTo(target);

        for (Field field : Prescription.class.getDeclaredFields()) {
            int mods = field.getModifiers();
            if (field.isSynthetic() || Modifier.isStatic(mods) || Modifier.isFinal(mods)
                    || identityFields.contains(field.getName())) {
                continue;
            }
            field.setAccessible(true);
            if ("chartDescription".equals(field.getName())) {
                // The chart fallback must never replace the prescriber's text in a draft.
                assertThat(field.get(source)).isNotNull();
                assertThat(field.get(target)).isNull();
                continue;
            }
            assertThat(field.get(target))
                    .as("field '%s' must be copied by copyDraftFieldsTo()", field.getName())
                    .isEqualTo(field.get(source));
        }
        assertThat(target.getSavedCreateDate()).isEqualTo(source.getSavedCreateDate());
    }

    @Test
    void shouldDistinguishBlankFromPreservedStoredAndPersistSqlNulls_whenSavingBlankQuantity() {
        DrugDao drugDao = mock(DrugDao.class);
        registerMock(DrugDao.class, drugDao);
        doAnswer(invocation -> {
            Drug persisted = invocation.getArgument(0);
            persisted.setId(777);
            persisted.setCreateDate(new Date(1_700_000_000_000L));
            return null;
        }).when(drugDao).persist(any(Drug.class));

        Prescription blankCard = new Prescription(0, "999998", 1001);
        blankCard.setBrandName("METFORMIN");
        blankCard.setDrugForm("TABLET");
        blankCard.setSpecial("Use as discussed");
        blankCard.leaveQuantityBlank();

        assertThat(blankCard.isQuantityBlank()).isTrue();
        assertThat(blankCard.hasRecordedDispenseFields()).isFalse();
        assertThat(blankCard.getDispenseQuantityText()).isEmpty();
        assertThat(blankCard.getRecordedQuantity()).isNull();
        assertThat(blankCard.getRecordedUnitName()).isNull();

        boolean saved = blankCard.Save("123");
        assertThat(saved).isTrue();
        ArgumentCaptor<Drug> drugCaptor = ArgumentCaptor.forClass(Drug.class);
        verify(drugDao).persist(drugCaptor.capture());
        assertThat(drugCaptor.getValue().getQuantity()).isNull();
        assertThat(drugCaptor.getValue().getUnitName()).isNull();

        // Explicit setQuantity("0") transitions BLANK -> CURRENT so intentional zero displays and records "0".
        blankCard.setQuantity("0");
        assertThat(blankCard.isQuantityBlank()).isFalse();
        assertThat(blankCard.getRecordedQuantity()).isEqualTo("0");
    }

    @Test
    void shouldClearEstimatedDurationProvenance_whenDurationUnitChanges() {
        Prescription rx = new Prescription(0, "999998", 1001);
        rx.applyEstimatedDuration("14", "D");
        assertThat(rx.getDuration()).isEqualTo("14");
        assertThat(rx.getDurationUnit()).isEqualTo("D");
        assertThat(rx.isDurationEstimatedFromQuantity()).isTrue();

        // Setting the same unit leaves ESTIMATED_FROM_QUANTITY intact; changing the unit clears it to NONE.
        rx.setDurationUnit("D");
        assertThat(rx.isDurationEstimatedFromQuantity()).isTrue();
        rx.setDurationUnit("W");
        assertThat(rx.getDurationUnit()).isEqualTo("W");
        assertThat(rx.isDurationEstimatedFromQuantity()).isFalse();
    }

    @Test
    void shouldExtractOrganCatalogRouteWithoutInvokingStaticRxPrescriptionData_whenRxPrescriptionDataIsStaticallyMocked() {
        assertThat(StagedSig.extractOrganCatalogRoute(null)).isEmpty();
        assertThat(StagedSig.extractOrganCatalogRoute("   ")).isEmpty();
        assertThat(StagedSig.extractOrganCatalogRoute("OPHTHALMIC")).isEqualTo("ophthalmic");
        assertThat(StagedSig.extractOrganCatalogRoute("Ophth. Drops")).isEqualTo("ophthalmic");
        assertThat(StagedSig.extractOrganCatalogRoute("RIGHT EYE")).isEqualTo("ophthalmic");
        assertThat(StagedSig.extractOrganCatalogRoute("BOTH EYES")).isEqualTo("ophthalmic");
        assertThat(StagedSig.extractOrganCatalogRoute("OTIC")).isEqualTo("otic");
        assertThat(StagedSig.extractOrganCatalogRoute("EAR")).isEqualTo("otic");
        assertThat(StagedSig.extractOrganCatalogRoute("EARS")).isEqualTo("otic");
        assertThat(StagedSig.extractOrganCatalogRoute("OPHTHALMIC/OTIC")).isEqualTo("ophthalmic otic");
        assertThat(StagedSig.extractOrganCatalogRoute("ANTIBIOTIC NARCOTIC CLEAR YEAR NEAR")).isEmpty();
        assertThat(StagedSig.extractOrganCatalogRoute("oral...")).isEmpty();
        assertThat(StagedSig.extractOrganCatalogRoute("1ye e1r")).isEmpty();

        Drug persisted = new Drug();
        persisted.setId(42);
        persisted.setProviderNo("999998");
        persisted.setBrandName("TIMOLOL 0.5%");
        persisted.setRoute("OPHTHALMIC");
        persisted.setDrugForm("OTIC SOLUTION");
        persisted.setSpecial("Instill 1 drop OD daily");
        var evidence = mock(io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportedDispenseUnitResolver.class);
        org.mockito.Mockito.when(evidence.state(persisted)).thenReturn(
                io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportedDispenseUnitResolver.State.CONFIRMED);

        try (var rxDataStatic = org.mockito.Mockito.mockStatic(RxPrescriptionData.class)) {
            Prescription converted = new RxPrescriptionData().toPrescription(persisted, 1001, evidence);
            assertThat(converted.getCatalogRoute()).isEqualTo("ophthalmic otic");
            converted.recordCatalogRouteIfOrgan("RIGHT EYE");
            assertThat(converted.getCatalogRoute()).isEqualTo("ophthalmic");
            assertThat(io.github.carlos_emr.carlos.prescript.util.RxUtil.readStoredDirections(converted)).isNotNull();
            rxDataStatic.verifyNoInteractions();
        }
    }
}
