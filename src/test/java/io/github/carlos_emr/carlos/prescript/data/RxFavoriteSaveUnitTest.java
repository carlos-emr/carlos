/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.prescript.data;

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
        stored.setTakeMin(2);
        stored.setTakeMax(0);
        stored.setSpecial("Synthetic directions");
        when(dao.find(42)).thenReturn(stored);
        var data = new RxPrescriptionData();
        var favorite = data.getFavorite(42);
        favorite.setFavoriteName("Edited favorite name");
        assertThat(favorite.Save()).isTrue();
        var staged = data.newPrescription("999998", 1001, data.getFavorite(42));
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
        stored.setName("Synthetic favorite");
        stored.setSpecial("Synthetic instructions");
        stored.setDispenseInternal(dispenseInternal);
        when(dao.find(42)).thenReturn(stored);
        var data = new RxPrescriptionData();
        var favorite = data.getFavorite(42);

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
        stored.setName("Original");
        when(dao.find(42)).thenReturn(stored);
        var favorite = new RxPrescriptionData().getFavorite(42);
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
        stored.setSpecial("Synthetic instructions");
        when(dao.find(42)).thenReturn(stored, null);
        var favorite = new RxPrescriptionData().getFavorite(42);
        clearInvocations(dao);

        assertThatThrownBy(favorite::Save).isInstanceOf(IllegalStateException.class)
                .hasMessage("Prescription favorite is unavailable");
        verify(dao).find(42);
        verifyNoMoreInteractions(dao);
    }

    @Test
    void shouldPreserveNullCustomInstructions_whenEditingExistingFavoriteUnchanged() throws Exception {
        FavoriteDao dao = mock(FavoriteDao.class);
        registerMock(FavoriteDao.class, dao);
        Favorite stored = new Favorite();
        stored.setId(42);
        stored.setName("Original");
        stored.setSpecial("Synthetic instructions");
        var field = Favorite.class.getDeclaredField("customInstructions");
        field.setAccessible(true);
        field.set(stored, null);
        when(dao.find(42)).thenReturn(stored);

        var favorite = new RxPrescriptionData().getFavorite(42);
        favorite.setFavoriteName("Renamed");
        assertThat(favorite.Save()).isTrue();
        assertThat(field.get(stored)).isNull();

        favorite.setCustomInstr(true);
        assertThat(favorite.Save()).isTrue();
        assertThat(field.get(stored)).isEqualTo(Boolean.TRUE);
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
        var drug = new io.github.carlos_emr.carlos.commn.model.Drug();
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
