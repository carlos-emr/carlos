/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.mds.web;

import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingFavoritesDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingFavorite;
import io.github.carlos_emr.carlos.mds.web.ForwardRecipientsViewModel.Favourite;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("lab")
@DisplayName("Favourites for forwarding a lab")
class ForwardRecipientsViewModelAssemblerUnitTest {

    @Test
    void shouldLeaveOutAFavourite_whoseProviderIsGone() {
        List<ProviderLabRoutingFavorite> stored = Stream.of("100001", "100009", "100002").map(providerNo -> {
            ProviderLabRoutingFavorite favourite = new ProviderLabRoutingFavorite();
            favourite.setRoute_to_provider_no(providerNo);
            return favourite;
        }).toList();
        ProviderLabRoutingFavoritesDao favourites = mock(ProviderLabRoutingFavoritesDao.class);
        when(favourites.findFavorites("999998")).thenReturn(stored);
        ProviderDao providers = mock(ProviderDao.class);
        for (String providerNo : List.of("100001", "100002")) {
            Provider provider = new Provider(providerNo);
            provider.setLastName("FAKE-" + providerNo);
            provider.setFirstName("Anna");
            when(providers.getProvider(providerNo)).thenReturn(provider);
        }

        ForwardRecipientsViewModel page = new ForwardRecipientsViewModelAssembler(favourites, providers).assemble("999998", true);

        assertThat(page.favourites()).containsExactly(new Favourite("100001", "FAKE-100001, Anna"), new Favourite("100002", "FAKE-100002, Anna"));
        assertThat(page.window()).isTrue();
    }
}
