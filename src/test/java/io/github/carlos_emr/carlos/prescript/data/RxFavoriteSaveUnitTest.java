/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.prescript.data;

import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter.ConflictingInstructionsException;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportedDispenseUnitResolver;
import io.github.carlos_emr.carlos.commn.dao.FavoriteDao;
import io.github.carlos_emr.carlos.commn.model.Favorite;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Existing favorite edits retain their selected identity, including stale-selection failures. */
@Tag("unit")
@Tag("prescription")
class RxFavoriteSaveUnitTest extends CarlosUnitTestBase {
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @org.junit.jupiter.params.provider.ValueSource(strings = {"Take one tablet twice daily"})
    void shouldStoreOptionalInstructions_whenAddingStagedDrug(String instructions) {
        FavoriteDao dao = mock(FavoriteDao.class);
        registerMock(FavoriteDao.class, dao);
        doAnswer(invocation -> {
            Favorite saved = invocation.getArgument(0);
            saved.setId(42);
            return saved;
        }).when(dao).createOrFind(any(Favorite.class));
        var prescription = new RxPrescriptionData().newPrescription("999998", 1);
        prescription.setCustomName("Synthetic custom drug");
        prescription.setSpecial(instructions);

        assertThat(prescription.AddToFavorites("999998", "Synthetic favorite")).isTrue();

        String expected = instructions == null ? "" : instructions;
        verify(dao).createOrFind(argThat((Favorite favorite) -> expected.equals(favorite.getSpecial())
                && "Synthetic custom drug".equals(favorite.getCustomName())));
    }

    @Test
    void shouldRetainAnUnconfirmedUpperDose_whenSavingAndStagingAFavorite() {
        FavoriteDao dao = mock(FavoriteDao.class);
        registerMock(FavoriteDao.class, dao);
        Favorite stored = new Favorite();
        stored.setId(42);
        stored.setProviderNo("999998");
        stored.setTakeMin(2);
        stored.setTakeMax(0);
        stored.setSpecial("Synthetic directions");
        when(dao.find(42)).thenReturn(stored);
        var data = new RxPrescriptionData();
        var favorite = data.getFavorite(42, "999998");
        favorite.setFavoriteName("Edited favorite name");
        assertThat(favorite.Save()).isTrue();
        var staged = data.newPrescription("999998", 1001, data.getFavorite(42, "999998"));
        assertThat(stored.getTakeMin()).isEqualTo(2);
        assertThat(org.springframework.test.util.ReflectionTestUtils.getField(stored, "takeMax")).isEqualTo(0f);
        assertThat(staged.getTakeMin()).isEqualTo(2);
        assertThat(staged.getTakeMax()).isZero();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void shouldPreserveDispensingFlag_whenLoadingSavingAndUsingFavorite(boolean dispenseInternal) {
        FavoriteDao dao = mock(FavoriteDao.class);
        registerMock(FavoriteDao.class, dao);
        Favorite stored = new Favorite();
        stored.setId(42);
        stored.setProviderNo("999998");
        stored.setName("Synthetic favorite");
        stored.setSpecial("Synthetic instructions");
        stored.setDispenseInternal(dispenseInternal);
        when(dao.find(42)).thenReturn(stored);
        var data = new RxPrescriptionData();
        var favorite = data.getFavorite(42, "999998");

        favorite.setFavoriteName(null);
        assertThat(favorite.getDispenseInternal()).isEqualTo(dispenseInternal);
        assertThat(data.newPrescription("999998", 1, favorite).isDispenseInternal()).isEqualTo(dispenseInternal);
        assertThat(favorite.Save()).isTrue();
        assertThat(stored.isDispenseInternal()).isEqualTo(dispenseInternal);
        assertThat(stored.getName()).isEqualTo("Synthetic favorite");
        assertThat(stored.getGcnSeqno()).isEqualTo("0");
        favorite.setDispenseInternal(!dispenseInternal);
        assertThat(favorite.Save()).isTrue();
        assertThat(stored.isDispenseInternal()).isEqualTo(!dispenseInternal);
    }

    @Test
    void shouldUpdateSelectedIdentity_whenSavingExistingFavorite() {
        FavoriteDao dao = mock(FavoriteDao.class);
        registerMock(FavoriteDao.class, dao);
        Favorite stored = new Favorite();
        stored.setId(42);
        stored.setProviderNo("999998");
        stored.setName("Original");
        when(dao.find(42)).thenReturn(stored);
        var favorite = new RxPrescriptionData().getFavorite(42, "999998");
        favorite.setFavoriteName("Replacement");
        favorite.setSpecial("Synthetic instructions");
        clearInvocations(dao);

        assertThat(favorite.Save()).isTrue();

        assertThat(stored.getName()).isEqualTo("Replacement");
        verify(dao).find(42);
        verify(dao).merge(stored);
        verifyNoMoreInteractions(dao);
    }

    @Test
    void shouldRejectStaleSelection_withoutUpdatingAnotherFavorite() {
        FavoriteDao dao = mock(FavoriteDao.class);
        registerMock(FavoriteDao.class, dao);
        Favorite stored = new Favorite();
        stored.setId(42);
        stored.setProviderNo("999998");
        stored.setSpecial("Synthetic instructions");
        when(dao.find(42)).thenReturn(stored, null);
        var favorite = new RxPrescriptionData().getFavorite(42, "999998");
        clearInvocations(dao);

        assertThatThrownBy(favorite::Save).isInstanceOf(IllegalStateException.class)
                .hasMessage("Prescription favorite is unavailable");
        verify(dao).find(42);
        verifyNoMoreInteractions(dao);
    }

    @Test
    void shouldRejectABlankNameBeforeWritingANewOrEditedFavorite() {
        FavoriteDao dao = mock(FavoriteDao.class);
        registerMock(FavoriteDao.class, dao);
        var data = new RxPrescriptionData();
        var card = data.newPrescription("999998", 1);
        card.setSpecial("Use as directed");
        assertThatThrownBy(() -> card.AddToFavorites("999998", " "))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Favorite name is required");
        verifyNoInteractions(dao);

        var stored = new Favorite();
        stored.setId(42);
        stored.setProviderNo("999998");
        stored.setName("Original name");
        stored.setSpecial("Prior instructions");
        when(dao.find(42)).thenReturn(stored);
        var edited = data.getFavorite(42, "999998");
        edited.setFavoriteName(" ");
        edited.setSpecial("Revised instructions");
        clearInvocations(dao);
        assertThatThrownBy(edited::Save)
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Favorite name is required");
        verify(dao).find(42);
        verifyNoMoreInteractions(dao);
        assertThat(stored.getName()).isEqualTo("Original name");
        assertThat(stored.getSpecial()).isEqualTo("Prior instructions");
    }

    @Test
    void shouldPreserveNullCustomInstructions_whenEditingExistingFavoriteUnchanged() throws Exception {
        FavoriteDao dao = mock(FavoriteDao.class);
        registerMock(FavoriteDao.class, dao);
        Favorite stored = new Favorite();
        stored.setId(42);
        stored.setProviderNo("999998");
        stored.setName("Original");
        stored.setSpecial("Synthetic instructions");
        var field = Favorite.class.getDeclaredField("customInstructions");
        field.setAccessible(true);
        field.set(stored, null);
        when(dao.find(42)).thenReturn(stored);

        var favorite = new RxPrescriptionData().getFavorite(42, "999998");
        favorite.setFavoriteName("Renamed");
        assertThat(favorite.Save()).isTrue();
        assertThat(field.get(stored)).isNull();

        favorite.setCustomInstr(true);
        assertThat(favorite.Save()).isTrue();
        assertThat(field.get(stored)).isEqualTo(Boolean.TRUE);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(CdsImportedDispenseUnitResolver.State.class)
    void shouldStageOnlyAVerifiedDispenseUnitThroughASavedDrugFavorite(
            CdsImportedDispenseUnitResolver.State state) {
        FavoriteDao dao = mock(FavoriteDao.class);
        registerMock(FavoriteDao.class, dao);
        var captured = new java.util.concurrent.atomic.AtomicReference<Favorite>();
        when(dao.createOrFind(any())).thenAnswer(invocation -> {
            Favorite saved = invocation.getArgument(0);
            saved.setId(42);
            captured.set(saved);
            return saved;
        });
        when(dao.find(42)).thenAnswer(call -> captured.get());
        var source = new Drug();
        source.setId(12);
        source.setDemographicId(1001);
        source.setCdsCurrentness("CURRENT");
        source.setCdsDoseText("1");
        source.setCdsProjectionIncomplete(false);
        source.setNoSubs(false);
        source.setNonAuthoritative(false);
        source.setTakeMin(1f);
        source.setTakeMax(1f);
        source.setBrandName("Synthetic inhaler");
        source.setUnit("puff");
        source.setQuantity("1");
        source.setUnitName("puff");
        var resolved = mock(CdsImportedDispenseUnitResolver.class);
        when(resolved.state(source)).thenReturn(state);
        try (var resolver = mockStatic(CdsImportedDispenseUnitResolver.class)) {
            resolver.when(() -> CdsImportedDispenseUnitResolver.resolveWithHistory(
                    eq(java.util.List.of(source)), any())).thenReturn(resolved);
            if (state == CdsImportedDispenseUnitResolver.State.UNCONFIRMED) {
                assertThatThrownBy(() -> RxPrescriptionData.addToFavorites("999998", "Reviewed", source))
                        .isInstanceOf(ConflictingInstructionsException.class);
                verify(dao, never()).createOrFind(any());
            } else {
                assertThat(RxPrescriptionData.addToFavorites("999998", "Reviewed", source)).isTrue();
                var data = new RxPrescriptionData();
                var renewed = data.newPrescription("999998", 1001, data.getFavorite(42, "999998"));
                assertThat(renewed.getRecordedUnitName()).isEqualTo(state.effectiveUnit(source));
                assertThat(renewed.getUnit()).isEqualTo("puff");
            }
            assertThat(source.getUnitName()).isEqualTo("puff");
        }
    }

    @Test
    void shouldRefuseASavedImportThatNeedsAuthorityReview_beforeItCanBeUsedAsAFavorite() {
        FavoriteDao dao = mock(FavoriteDao.class);
        registerMock(FavoriteDao.class, dao);
        var source = new Drug();
        source.setId(12);
        source.setDemographicId(1001);
        source.setCdsCurrentness("CURRENT");
        source.setCdsDoseText("1");
        source.setCdsProjectionIncomplete(false);
        source.setNoSubs(false);
        source.setNonAuthoritative(true);
        source.setTakeMin(1f);
        source.setTakeMax(1f);

        assertThatThrownBy(() -> RxPrescriptionData.addToFavorites("999998", "Requires review", source))
                .isInstanceOf(io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsMedicationCompatibilityException.class);
        verify(dao, never()).createOrFind(any());
        assertThat(new RxPrescriptionData().getFavorite(42, "999998")).isNull();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void shouldKeepTheWrittenPackageSizeAcrossFavoriteSaveAndReuse(boolean fromStagedCard) {
        var dao = mock(FavoriteDao.class);
        registerMock(FavoriteDao.class, dao);
        Favorite[] saved = new Favorite[1];
        when(dao.createOrFind(any())).thenAnswer(call -> {
            saved[0] = call.getArgument(0);
            saved[0].setId(42);
            return saved[0];
        });
        when(dao.find(42)).thenAnswer(call -> saved[0]);
        var drug = new Drug();
        drug.setBrandName("Synthetic product");
        drug.setQuantity("1");
        drug.setUnitName("bottle");
        drug.setRepeat(2);
        drug.setSpecial("Use as directed\nQty:1 bottle (120 mL) Repeats:2");
        var data = new RxPrescriptionData();
        if (fromStagedCard) {
            var card = data.newPrescription("999998", 1001);
            card.setBrandName(drug.getBrandName());
            card.setRepeat(2);
            card.setSpecial(drug.getSpecial());
            io.github.carlos_emr.carlos.prescript.util.RxUtil.normalizeCarriedQuantity(card, "1", "bottle");
            card.setSpecial(io.github.carlos_emr.carlos.prescript.util.RxUtil.trimSpecial(card));
            card.setRepeat(0);
            assertThat(card.AddToFavorites("999998", "Measured")).isTrue();
        } else {
            assertThat(RxPrescriptionData.addToFavorites("999998", "Measured", drug)).isTrue();
        }
        var reused = data.newPrescription("999998", 1001, data.getFavorite(42, "999998"));
        assertThat(reused.getRecordedRepeat()).isEqualTo(fromStagedCard ? 0 : 2);
        assertThat(reused.getCarriedPackageUnit()).isEqualTo("bottle (120 mL)");
        assertThat(io.github.carlos_emr.carlos.prescript.util.RxUtil.trimSpecial(reused)).isEqualTo("Use as directed");
    }

    @Test
    void shouldRequireReconciliationBeforeSavingTheOnlyWrittenRefillCountAsAFavorite() {
        var dao = mock(FavoriteDao.class);
        registerMock(FavoriteDao.class, dao);
        when(dao.createOrFind(any())).thenAnswer(call -> {
            Favorite saved = call.getArgument(0);
            saved.setId(42);
            return saved;
        });
        var drug = new Drug();
        drug.setBrandName("Synthetic product");
        drug.setQuantity("30");
        drug.setUnitName("tablets");
        for (int count : new int[] {0, 3}) {
            String written = "Take daily\nQty:30 tablets Repeats:" + count;
            drug.setSpecial(written);
            drug.setRepeat(null);
            assertThatThrownBy(() -> RxPrescriptionData.addToFavorites("999998", "Reviewed", drug))
                    .isInstanceOf(ConflictingInstructionsException.class);
            verify(dao, never()).createOrFind(any());
            assertThat(drug.getSpecial()).isEqualTo(written);
            assertThat(drug.getRepeat()).isNull();
            drug.setRepeat(count);
            assertThat(RxPrescriptionData.addToFavorites("999998", "Reviewed", drug)).isTrue();
            verify(dao).createOrFind(argThat((Favorite favorite) -> favorite.getRecordedRepeat().equals(count)
                    && "Take daily".equals(favorite.getSpecial())));
            clearInvocations(dao);
        }
        drug.setSpecial("Take daily");
        drug.setRepeat(null);
        assertThat(RxPrescriptionData.addToFavorites("999998", "No refill recorded", drug)).isTrue();
        verify(dao).createOrFind(argThat((Favorite favorite) -> favorite.getRecordedRepeat() == null));
    }

    @Test
    void shouldCopyMedicationComponents_whenAddingDrugViaStaticAddToFavorites() {
        FavoriteDao dao = mock(FavoriteDao.class);
        registerMock(FavoriteDao.class, dao);
        doAnswer(invocation -> {
            Favorite saved = invocation.getArgument(0);
            saved.setId(99);
            return saved;
        }).when(dao).createOrFind(any(Favorite.class));

        String components = "[{\"name\":\"Amoxicillin\",\"strength\":\"500\",\"unit\":\"mg\"}]";
        var drug = new Drug();
        drug.setBrandName("SyntheticCombo");
        drug.setGenericName("Amoxicillin 500mg");
        drug.setSpecial("Take 1 tab BID");
        drug.setMedicationComponents(components);

        assertThat(RxPrescriptionData.addToFavorites("999998", "Combo fav", drug)).isTrue();
        verify(dao).createOrFind(argThat((Favorite favorite) -> components.equals(favorite.getMedicationComponents())));

        clearInvocations(dao);
        drug.setMedicationComponents(null);
        assertThat(RxPrescriptionData.addToFavorites("999998", "Legacy fav", drug)).isTrue();
        verify(dao).createOrFind(argThat((Favorite favorite) -> favorite.getMedicationComponents() == null));
    }
}
