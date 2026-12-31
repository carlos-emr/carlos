/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.mds.web;

import java.util.Objects;

import org.springframework.beans.factory.annotation.Qualifier;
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

    public ForwardRecipientsViewModelAssembler(@Qualifier("providerLabRoutingFavoritesDaoImpl") ProviderLabRoutingFavoritesDao favourites,
            ProviderDao providers) {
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
