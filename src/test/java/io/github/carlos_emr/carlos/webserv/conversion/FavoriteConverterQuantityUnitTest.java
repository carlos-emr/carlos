/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.webserv.conversion;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.commn.dao.FavoriteDao;
import io.github.carlos_emr.carlos.commn.model.Favorite;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.conversion.FavoriteConverterImpl;

/**
 * A favourite saved from a prescription keeps that prescription's quantity as text. A quantity of
 * 2.5 (mL) is "2.5", which the transfer object's {@code Integer} cannot carry;
 * {@code Integer.parseInt} threw on it and failed the read of every favourite (#6185).
 *
 * @since 2026-11-26
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("FavoriteConverter stored quantity")
class FavoriteConverterQuantityUnitTest {
    private final FavoriteDao favoriteDao = mock(FavoriteDao.class);
    private final FavoriteConverterImpl converter = new FavoriteConverterImpl(favoriteDao);

    @org.junit.jupiter.api.Test
    void shouldRefuseAHistoricalCopy_whenTheSessionHasNoProviderIdentity() {
        var source = favoriteWithQuantity("1");
        source.setProviderNo("999998");
        org.mockito.Mockito.when(favoriteDao.find(Integer.valueOf(77))).thenReturn(source);
        var dto = new io.github.carlos_emr.carlos.webserv.rest.to.model.FavoriteTo1();
        dto.setId(77);
        dto.setTakeMin(2f);
        dto.setTakeMax(0f);
        try (var context = new AnnotationConfigApplicationContext()) {
            context.registerBean(FavoriteDao.class, () -> favoriteDao);
            context.register(FavoriteConverterImpl.class);
            context.refresh();
            var wired = context.getBean(FavoriteConverterImpl.class);
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> wired.getAsDomainObject(new LoggedInInfo(), dto))
                    .isInstanceOf(io.github.carlos_emr.carlos.commn.model.Drug.InvalidDoseRangeException.class);
            verify(favoriteDao).find(dto.getId());
        }
    }

    @ParameterizedTest
    @CsvSource({"NaN,2", "1,Infinity", "-1,2", "3,2"})
    void shouldRefuseUnrepresentableDoseBounds_beforeConvertingAFavorite(float minimum, float maximum) {
        var transfer = new io.github.carlos_emr.carlos.webserv.rest.to.model.FavoriteTo1();
        transfer.setTakeMin(minimum);
        transfer.setTakeMax(maximum);

        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                converter.getAsDomainObject(new LoggedInInfo(), transfer))
                .isInstanceOf(io.github.carlos_emr.carlos.commn.model.Drug.InvalidDoseRangeException.class);
    }

    @org.junit.jupiter.api.Test
    void shouldCopyAnOwnedHistoricalMaximumOnlyFavorite() throws Exception {
        var source = favoriteWithQuantity("30");
        source.setId(77);
        source.setProviderNo("999998");
        source.setTakeMin(-1f);
        source.setTakeMax(3f);
        var actor = new LoggedInInfo();
        var provider = new io.github.carlos_emr.carlos.commn.model.Provider();
        provider.setProviderNo("999998");
        actor.setLoggedInProvider(provider);
        var dao = org.mockito.Mockito.mock(FavoriteDao.class);
        org.mockito.Mockito.when(dao.find(source.getId())).thenReturn(source);
        var converter = new FavoriteConverterImpl(dao);
        var transfer = converter.getAsTransferObject(actor, source);
        transfer.setProviderIdentifier(null);
        transfer.setFavoriteName("Copied range");

        var copy = converter.getAsDomainObject(actor, transfer);

        assertThat(copy.getName()).isEqualTo("Copied range");
        assertThat(copy.recordedTakeMin()).isEqualTo(-1f);
        assertThat(copy.recordedTakeMax()).isEqualTo(3f);
        transfer.setTakeMax(2f);
        var adjustedCopy = converter.getAsDomainObject(actor, transfer);
        assertThat(adjustedCopy.recordedTakeMin()).isEqualTo(-1f);
        assertThat(adjustedCopy.recordedTakeMax()).isEqualTo(2f);
        assertThat(adjustedCopy.getQuantity()).isEqualTo(source.getQuantity());
        assertThat(source.recordedTakeMax()).isEqualTo(3f);

        transfer.setInstructions("Other instructions");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> converter.getAsDomainObject(actor, transfer))
                .isInstanceOf(io.github.carlos_emr.carlos.commn.model.Drug.InvalidDoseRangeException.class);
    }

    @org.junit.jupiter.api.Test
    void shouldKeepTheRecordedStrengthUnit_whenALegacyFavouriteOmitsTheAmount() {
        var transfer = new io.github.carlos_emr.carlos.webserv.rest.to.model.FavoriteTo1();
        transfer.setFavoriteName("Synthetic favourite");
        transfer.setStrengthUnit("mg");

        var favorite = converter.getAsDomainObject(new LoggedInInfo(), transfer);

        assertThat(favorite.getDosage()).isEqualTo("mg");
        assertThat(favorite.getUnit()).isEqualTo("mg");
    }

    @org.junit.jupiter.api.Test
    void shouldValidateNameDoseAndStrength_whenWritingAFavorite() {
        var transfer = new io.github.carlos_emr.carlos.webserv.rest.to.model.FavoriteTo1();
        var actor = new LoggedInInfo();
        transfer.setFavoriteName("💊".repeat(50));
        assertThat(converter.getAsDomainObject(actor, transfer).getName()).isEqualTo(transfer.getFavoriteName());
        transfer.setFavoriteName("💊".repeat(51));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> converter.getAsDomainObject(actor, transfer))
                .isInstanceOf(io.github.carlos_emr.carlos.webserv.rest.to.model.MedicationDetails.FieldCapacityException.class);
        transfer.setFavoriteName("Synthetic");
        transfer.setTakeMin(2);
        transfer.setTakeMax(0);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> converter.getAsDomainObject(actor, transfer))
                .isInstanceOf(io.github.carlos_emr.carlos.commn.model.Drug.InvalidDoseRangeException.class);
        transfer.setTakeMax(2);
        for (float invalid : new float[]{-1, Float.NaN, Float.POSITIVE_INFINITY}) {
            transfer.setStrength(invalid);
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> converter.getAsDomainObject(actor, transfer))
                    .isInstanceOf(jakarta.ws.rs.BadRequestException.class);
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource(delimiter = '|', value = {
            "5 million units/mL | 5 | million units/mL | 5 million units/mL",
            "9500 anti-Xa IU/mL | 9500 | anti-Xa IU/mL | 9500 anti-Xa IU/mL",
            "0.5% w/v | 0.5 | % w/v | 0.5 % w/v"})
    void shouldPreserveCompleteStrength_whenCopyingDefaultFavorite(String dosage, float amount, String unit, String expected) throws Exception {
        Favorite source = favoriteWithQuantity("1");
        source.setDosage(dosage);
        var info = new LoggedInInfo();
        var provider = new io.github.carlos_emr.carlos.commn.model.Provider();
        provider.setProviderNo("999998");
        info.setLoggedInProvider(provider);
        var dto = converter.getAsTransferObject(info, source);
        assertThat(dto.getStrength()).isEqualTo(amount);
        assertThat(dto.getStrengthUnit()).isEqualTo(unit);
        var copy = converter.getAsDomainObject(info, dto);
        assertThat(copy.getDosage()).isEqualTo(expected);
        assertThat(converter.getAsTransferObject(info, copy).getStrengthUnit()).isEqualTo(unit);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullSource
    @ValueSource(ints = {0, 2})
    void shouldKeepTheRecordedRefills_whenCopyingAFavouriteThroughRest(Integer repeats) throws Exception {
        Favorite source = favoriteWithQuantity("30");
        source.setRecordedRepeat(repeats);
        var info = new LoggedInInfo();
        var provider = new io.github.carlos_emr.carlos.commn.model.Provider();
        provider.setProviderNo("999998");
        info.setLoggedInProvider(provider);
        var dto = converter.getAsTransferObject(info, source);
        assertThat(dto.getRepeats()).isEqualTo(repeats);
        assertThat(converter.getAsDomainObject(info, dto).getRecordedRepeat()).isEqualTo(repeats);
    }

    private static Favorite favoriteWithQuantity(String quantity) {
        Favorite favorite = new Favorite();
        favorite.setProviderNo("999998");
        favorite.setName("Synthetic favourite");
        favorite.setDuration("7");
        favorite.setQuantity(quantity);
        return favorite;
    }

    @ParameterizedTest(name = "stored quantity \"{0}\" -> {1}")
    @CsvSource({"30, 30", "0, 0", "30.0, 30"})
    @DisplayName("should report a whole stored quantity")
    void shouldReportQuantity_whenStoredQuantityIsWhole(String stored, int expected) {
        Favorite favorite = favoriteWithQuantity(stored);

        assertThat(converter.getAsTransferObject(new LoggedInInfo(), favorite).getQuantity())
                .isEqualTo(expected);
    }

    @ParameterizedTest(name = "stored quantity \"{0}\"")
    @ValueSource(strings = {"2.5", "0.5", "100 mL"})
    @DisplayName("should omit a quantity the whole-number field cannot carry rather than fail the read")
    void shouldOmitQuantity_whenStoredQuantityIsNotWhole(String stored) {
        Favorite favorite = favoriteWithQuantity(stored);

        assertThat(converter.getAsTransferObject(new LoggedInInfo(), favorite).getQuantity())
                .isNull();
    }

    @ParameterizedTest(name = "stored duration \"{0}\" -> {1}")
    @CsvSource(nullValues = "NULL", value = {"NULL, NULL", "'', NULL", "abc, NULL", "7, 7", "7.0, 7"})
    @DisplayName("should omit a missing or non-whole duration rather than failing the favourite read")
    void shouldHandleNullableOrNonWholeDuration_whenConvertingFavorite(String duration, Integer expected) {
        Favorite favorite = favoriteWithQuantity("2.5");
        favorite.setDuration(duration);

        var dto = converter.getAsTransferObject(new LoggedInInfo(), favorite);

        assertThat(dto.getDuration()).isEqualTo(expected);
        assertThat(dto.getQuantity()).isNull();

        LoggedInInfo info = new LoggedInInfo();
        var provider = new io.github.carlos_emr.carlos.commn.model.Provider();
        provider.setProviderNo("999998");
        info.setLoggedInProvider(provider);
        Favorite roundTripped = converter.getAsDomainObject(info, dto);
        assertThat(roundTripped.getDuration()).isEqualTo(expected == null ? null : expected.toString());
        assertThat(roundTripped.getQuantity()).isNull();
    }
}
