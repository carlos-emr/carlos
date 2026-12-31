/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.commn.dao.FavoritesDao;
import io.github.carlos_emr.carlos.commn.dao.FavoritesPrivilegeDao;
import io.github.carlos_emr.carlos.commn.model.Favorites;
import io.github.carlos_emr.carlos.commn.model.FavoritesPrivilege;
import java.util.Collection;
import java.util.List;
import org.springframework.beans.BeanUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Favourites that prescribers share with each other. A copy begins outside the groups of its new owner. */
@Service
public class RxFavoriteCopyService {

    private final FavoritesDao favorites;
    private final FavoritesPrivilegeDao privileges;

    public RxFavoriteCopyService(FavoritesDao favorites, FavoritesPrivilegeDao privileges) {
        this.favorites = favorites;
        this.privileges = privileges;
    }

    /**
     * What the page for copying shows.
     *
     * @param favorites those of the chosen prescriber, none if nobody is chosen
     * @param providers everybody who shares their favourites
     * @param shared    whether the user shares theirs
     */
    public record Offer(List<Favorites> favorites, List<String> providers, boolean shared) { }

    /**
     * @param source whose favourites to list; empty for nobody
     * @throws SecurityException if they are not shared with the user
     */
    @Transactional(readOnly = true)
    public Offer offer(String user, String source) {
        if (!source.isEmpty()) {
            requireShared(source, user);
        }
        return new Offer(source.isEmpty() ? List.of() : favorites.findByProviderNo(source), privileges.getProviders(),
                isShared(user));
    }

    private boolean isShared(String provider) {
        FavoritesPrivilege share = privileges.findByProviderNo(provider);
        return share != null && share.isOpenToPublic();
    }

    private void requireShared(String source, String user) {
        if (!source.equals(user) && !isShared(source)) {
            throw new SecurityException("missing required sec object (_rx)");
        }
    }

    /** Stores whether other prescribers may copy the favourites of this one. */
    @Transactional
    public void share(String provider, boolean open) {
        privileges.setFavoritesPrivilege(provider, open, false);
    }

    /**
     * Copies favourites to another prescriber: all of them, or none if one is not there or not the source's.
     *
     * @return how many were copied; one that is named twice is copied once
     * @throws ResponseStatusException 404 if there is no such favourite
     * @throws SecurityException       if the source does not share them, or one belongs to somebody else
     */
    @Transactional
    public int copy(String source, String destination, Collection<Integer> favoriteIds) {
        requireShared(source, destination);
        List<Favorites> selected = favoriteIds.stream().distinct().map(id -> ofSource(source, id)).toList();
        for (Favorites favorite : selected) {
            Favorites copy = new Favorites();
            BeanUtils.copyProperties(favorite, copy);
            copy.setProviderNo(destination);
            copy.setId(null);
            favorites.persist(copy);
        }
        return selected.size();
    }

    private Favorites ofSource(String source, Integer favoriteId) {
        Favorites favorite = favorites.find(favoriteId);
        if (favorite == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (!source.equals(favorite.getProviderNo())) {
            throw new SecurityException("missing required sec object (_rx)");
        }
        return favorite;
    }
}
