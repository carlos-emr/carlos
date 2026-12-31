/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.on.assembler;

import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingONFavourite;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingFavourite.ServiceLine;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingFavouriteService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingFavouriteService.FavouriteResult;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnFavouriteViewModel;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** What the window of the favourites shows before a search, after it, and after a change. */
@Tag("unit")
@Tag("billing")
class BillingOnFavouriteViewModelAssemblerUnitTest {

    private static final ServiceLine EMPTY = new ServiceLine("", "", "");

    private final BillingFavouriteService favourites = mock(BillingFavouriteService.class);
    private final BillingOnFavouriteViewModelAssembler editor = new BillingOnFavouriteViewModelAssembler(favourites);

    @BeforeEach
    void twoFavourites() {
        List<BillingONFavourite> stored = List.of(favourite("Evening", null), favourite("Morning", "A001A|2|1|250|"));
        when(favourites.findCurrent()).thenReturn(stored);
        when(favourites.find(any())).thenReturn(Optional.empty());
    }

    private static BillingONFavourite favourite(String name, String content) {
        BillingONFavourite favourite = new BillingONFavourite();
        favourite.setName(name);
        favourite.setServiceDx(content);
        return favourite;
    }

    @Test
    void shouldAskForASearch_whenTheWindowIsOpened() {
        BillingOnFavouriteViewModel window = editor.beforeSearch();

        assertThat(window.messageKey()).isEqualTo("billing.billingOnFavourite.msgTypeToSearch");
        assertThat(window.searchedName()).isNull();
        assertThat(window.names()).containsExactly("Evening", "Morning");
        assertThat(window.services()).hasSize(12).containsOnly(EMPTY);
    }

    @Test
    void shouldOfferTheFavourite_underItsStoredName() {
        when(favourites.find("morning")).thenReturn(Optional.of(favourite("Morning", "A001A|2|1|E400B|1|0.85|250|401|")));

        BillingOnFavouriteViewModel window = editor.search("morning");

        assertThat(window.messageKey()).isEqualTo("billing.billingOnFavourite.msgCanEdit");
        assertThat(window.newName()).isFalse();
        assertThat(window.name()).isEqualTo("Morning");
        assertThat(window.searchedName()).as("the name in the box can be saved").isEqualTo("Morning");
        assertThat(window.services()).hasSize(12)
                .startsWith(new ServiceLine("A001A", "2", "1"), new ServiceLine("E400B", "1", "0.85"), EMPTY);
        assertThat(window.diagnoses()).containsExactly("250", "401");
    }

    @Test
    void shouldOfferEmptyFields_forANewNameOrAFavouriteWithoutContent() {
        when(favourites.find("Evening")).thenReturn(Optional.of(favourite("Evening", null)));

        BillingOnFavouriteViewModel stored = editor.search("Evening");
        BillingOnFavouriteViewModel added = editor.search("Night");

        assertThat(stored.newName()).isFalse();
        assertThat(added.newName()).isTrue();
        assertThat(added.messageKey()).isEqualTo("billing.billingOnFavourite.msgIsNewName");
        assertThat(added.searchedName()).isEqualTo("Night");
        assertThat(List.of(stored, added)).allSatisfy(window -> {
            assertThat(window.services()).containsOnly(EMPTY);
            assertThat(window.diagnoses()).isEmpty();
        });
    }

    @Test
    void shouldAskForAName_whenTheSearchHasNone() {
        BillingOnFavouriteViewModel window = editor.search("");

        assertThat(window.messageKey()).isEqualTo("billing.billingOnFavourite.msgPleaseTypeName");
        assertThat(window.messageLevel()).isEqualTo("warning");
        assertThat(window.searchedName()).isNull();
        verify(favourites, never()).find(any());
    }

    @Test
    void shouldAskForASearch_afterAChange() {
        BillingOnFavouriteViewModel window = editor.afterChange(new FavouriteResult("FAKE.key", "success", "Morning"));

        assertThat(window.messageKey()).isEqualTo("FAKE.key");
        assertThat(window.messageLevel()).isEqualTo("success");
        assertThat(window.messageName()).isEqualTo("Morning");
        assertThat(window.name()).isEqualTo("Morning");
        assertThat(window.searchedName()).isNull();
        assertThat(window.services()).containsOnly(EMPTY);
    }
}
