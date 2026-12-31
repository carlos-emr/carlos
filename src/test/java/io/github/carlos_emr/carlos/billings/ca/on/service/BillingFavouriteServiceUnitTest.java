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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingONFavouriteDao;
import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingONFavourite;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingFavouriteService.FavouriteResult;
import io.github.carlos_emr.carlos.billings.ca.on.web.BillingFavouriteForm;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The list of favourites of a clinic, which every biller may change. */
@Tag("unit")
@Tag("billing")
class BillingFavouriteServiceUnitTest {

    private static final String EDITOR = "999998";

    private final BillingONFavouriteDao dao = mock(BillingONFavouriteDao.class);
    private final BillingFavouriteService favourites = new BillingFavouriteService(dao);

    private static BillingONFavourite row(String name, String providerNo, int deleted) {
        BillingONFavourite row = new BillingONFavourite();
        row.setName(name);
        row.setServiceDx("B002B|1|1|");
        row.setProviderNo(providerNo);
        row.setDeleted(deleted);
        return row;
    }

    private static BillingFavouriteForm form(String searchedName, String name) {
        return new BillingFavouriteForm(searchedName, name, List.of("A001A"), List.of("2"), List.of("1"), "250", "", "");
    }

    @Test
    void shouldListTheFavourites_byName() {
        when(dao.findCurrent()).thenReturn(List.of(row("Morning", EDITOR, 0), row("Evening", EDITOR, 0)));

        assertThat(favourites.findCurrent()).extracting(BillingONFavourite::getName).containsExactly("Evening", "Morning");
    }

    @Test
    void shouldFindTheFavouriteInUse_besideADeletedOne() {
        BillingONFavourite inUse = row("Morning", EDITOR, 0);
        when(dao.findByName("Morning")).thenReturn(List.of(row("Morning", EDITOR, 1), inUse));

        assertThat(favourites.find("Morning")).containsSame(inUse);
        assertThat(favourites.find("Evening")).isEmpty();
    }

    @Test
    void shouldAddTheFavourite_whenItsNameWasSearched() {
        when(dao.findByName("Morning")).thenReturn(List.of(row("Morning", "100", 1)));

        assertThat(favourites.add(form("Morning", "Morning"), EDITOR))
                .isEqualTo(new FavouriteResult("billing.billingOnFavourite.msgAdded", "success", "Morning"));

        ArgumentCaptor<BillingONFavourite> added = ArgumentCaptor.forClass(BillingONFavourite.class);
        verify(dao).persist(added.capture());
        assertThat(added.getValue().getName()).isEqualTo("Morning");
        assertThat(added.getValue().getServiceDx()).isEqualTo("A001A|2|1|250|");
        assertThat(added.getValue().getProviderNo()).isEqualTo(EDITOR);
        assertThat(added.getValue().getTimestamp()).isNotNull();
        assertThat(added.getValue().getDeleted()).isZero();
    }

    @Test
    void shouldAddNothing_whenTheNameWasTakenSinceTheSearch() {
        when(dao.findByName("Morning")).thenReturn(List.of(row("Morning", "100", 0)));

        assertThat(favourites.add(form("Morning", "Morning"), EDITOR))
                .isEqualTo(new FavouriteResult("billing.billingOnFavourite.msgNotSaveNameChanged", "warning", "Morning"));
        verify(dao, never()).persist(any());
    }

    /** Rows that came with an import from OSCAR 19 can have no provider number. */
    @Test
    void shouldChangeEveryRowInUse_whoeverHasSavedIt() {
        BillingONFavourite other = row("Morning", "100", 0);
        BillingONFavourite imported = row("Morning", null, 0);
        BillingONFavourite deleted = row("Morning", "300", 1);
        when(dao.findByName("Morning")).thenReturn(List.of(other, imported, deleted));

        assertThat(favourites.save(form("Morning", "Morning"), EDITOR))
                .isEqualTo(new FavouriteResult("billing.billingOnFavourite.msgUpdated", "success", "Morning"));

        assertThat(List.of(other, imported)).allSatisfy(row -> {
            assertThat(row.getServiceDx()).isEqualTo("A001A|2|1|250|");
            assertThat(row.getProviderNo()).isEqualTo(EDITOR);
            verify(dao).merge(row);
        });
        assertThat(deleted.getProviderNo()).isEqualTo("300");
        verify(dao, never()).merge(deleted);
    }

    @Test
    void shouldDeleteEveryRowInUse_whoeverHasSavedIt() {
        BillingONFavourite other = row("Morning", "100", 0);
        BillingONFavourite imported = row("Morning", null, 0);
        BillingONFavourite deleted = row("Morning", "300", 1);
        when(dao.findByName("Morning")).thenReturn(List.of(other, imported, deleted));

        assertThat(favourites.delete("Morning", EDITOR))
                .isEqualTo(new FavouriteResult("billing.billingOnFavourite.msgDeleted", "success", "Morning"));

        assertThat(List.of(other, imported)).allSatisfy(row -> {
            assertThat(row.getDeleted()).isEqualTo(1);
            assertThat(row.getProviderNo()).isEqualTo(EDITOR);
            verify(dao).merge(row);
        });
        verify(dao, never()).merge(deleted);
    }

    @Test
    void shouldSayThatTheFavouriteIsGone_whenAnotherUserHasDeletedIt() {
        when(dao.findByName("Morning")).thenReturn(List.of(row("Morning", "300", 1)));
        FavouriteResult gone = new FavouriteResult("billing.billingOnFavourite.msgNotFound", "warning", "Morning");

        assertThat(favourites.save(form("Morning", "Morning"), EDITOR)).isEqualTo(gone);
        assertThat(favourites.delete("Morning", EDITOR)).isEqualTo(gone);
        verify(dao, never()).merge(any());
    }

    @ParameterizedTest
    @CsvSource(value = {"NULL,Morning,msgNotSaveNameChanged", "'',Morning,msgNotSaveNameChanged",
            "Evening,Morning,msgNotSaveNameChanged", "Morning,'',msgNotSaveSearchFirst", "'','',msgNotSaveSearchFirst"},
            nullValues = "NULL")
    void shouldSaveNothing_whenThisNameWasNotSearched(String searchedName, String name, String message) {
        FavouriteResult refused = new FavouriteResult("billing.billingOnFavourite." + message, "warning", name);

        assertThat(favourites.save(form(searchedName, name), EDITOR)).isEqualTo(refused);
        assertThat(favourites.add(form(searchedName, name), EDITOR)).isEqualTo(refused);
        verifyNoInteractions(dao);
    }

    @Test
    void shouldAskForAName_whenNoneIsChosenToDelete() {
        assertThat(favourites.delete("", EDITOR))
                .isEqualTo(new FavouriteResult("billing.billingOnFavourite.msgNothingToDelete", "warning", ""));
        verifyNoInteractions(dao);
    }

    @ParameterizedTest
    @CsvSource({"'','',A001A|1|1|", "2,.85,A001A|2|0.85|", "2,100,A001A|2|100|", "2,0.5,A001A|2|0.5|"})
    void shouldStoreUnitsAndShare_asTheBillingFormReadsThem(String units, String share, String stored) {
        BillingONFavourite row = row("Morning", EDITOR, 0);
        when(dao.findByName("Morning")).thenReturn(List.of(row));

        favourites.save(new BillingFavouriteForm("Morning", "Morning", List.of("A001A"), List.of(units), List.of(share),
                "", "", ""), EDITOR);

        assertThat(row.getServiceDx()).isEqualTo(stored);
    }

    @Test
    void shouldKeepEachRowTogether_whenOthersAreEmptyOrTooShort() {
        BillingONFavourite row = row("Morning", EDITOR, 0);
        when(dao.findByName("Morning")).thenReturn(List.of(row));

        favourites.save(new BillingFavouriteForm("Morning", "Morning", List.of("", "A001A", "A00", "B002B"),
                List.of("7", "2", "8", "3"), List.of("", "", "", ".5"), "", "250", "hypertension"), EDITOR);

        assertThat(row.getServiceDx()).isEqualTo("A001A|2|1|B002B|3|0.5|250|");
    }
}
