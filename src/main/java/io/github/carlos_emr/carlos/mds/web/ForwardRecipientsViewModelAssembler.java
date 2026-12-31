/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.mds.web;

import java.util.Objects;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingFavoritesDao;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingFavorite;

/**
 * Reads the providers whom a user has kept for forwarding.
 *
 * @since 2026-12-31
 */
@Service
public class ForwardRecipientsViewModelAssembler {

    private final ProviderLabRoutingFavoritesDao favourites;
    private final ProviderDao providers;

    public ForwardRecipientsViewModelAssembler(ProviderLabRoutingFavoritesDao favourites, ProviderDao providers) {
        this.favourites = favourites;
        this.providers = providers;
    }

    /** A favourite whose provider record is gone is left out: nothing can be forwarded to it. */
    public ForwardRecipientsViewModel assemble(String userProviderNo, boolean window) {
        return new ForwardRecipientsViewModel(favourites.findFavorites(userProviderNo).stream()
                .map(ProviderLabRoutingFavorite::getRoute_to_provider_no)
                .map(providers::getProvider)
                .filter(Objects::nonNull)
                .map(provider -> new ForwardRecipientsViewModel.Favourite(provider.getProviderNo(), provider.getFormattedName()))
                .toList(), window);
    }
}
