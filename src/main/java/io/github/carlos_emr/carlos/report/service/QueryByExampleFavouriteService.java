/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.report.service;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.ReportByExamplesFavoriteDao;
import io.github.carlos_emr.carlos.commn.model.ReportByExamplesFavorite;

/** The queries that a user of Query by Example keeps under a name. Everybody has their own. */
@Service
public class QueryByExampleFavouriteService {

    public record Favourite(Integer id, String name, String query) {

        private static Favourite of(ReportByExamplesFavorite stored) {
            return new Favourite(stored.getId(), stored.getName(), stored.getQuery());
        }
    }

    private final ReportByExamplesFavoriteDao favourites;

    public QueryByExampleFavouriteService(ReportByExamplesFavoriteDao favourites) {
        this.favourites = favourites;
    }

    @Transactional(readOnly = true)
    public List<Favourite> all(String providerNo) {
        return favourites.findByProvider(providerNo).stream().map(Favourite::of).toList();
    }

    /** @throws SecurityException if this favourite is not one of the user's own */
    @Transactional(readOnly = true)
    public Favourite own(String providerNo, int id) {
        return Favourite.of(stored(providerNo, id));
    }

    /** The name under which the user keeps this query already. */
    @Transactional(readOnly = true)
    public Optional<String> nameOf(String providerNo, String query) {
        return favourites.findByProviderAndQuery(providerNo, query).stream().findFirst().map(ReportByExamplesFavorite::getName);
    }

    /**
     * Keeps a query under a name, once. Without a query there is nothing to keep.
     * <p>The database finds a favourite without regard to upper and lower case: that one takes over how both are
     * written now.
     */
    @Transactional
    public void add(String providerNo, String name, String query) {
        if (StringUtils.isEmpty(query)) {
            return;
        }
        ReportByExamplesFavorite favourite = favourites.findByEverything(providerNo, name, query).stream().findFirst()
                .orElseGet(ReportByExamplesFavorite::new);
        favourite.setProviderNo(providerNo);
        favourite.setName(name);
        favourite.setQuery(query);
        if (favourite.getId() == null) {
            favourites.persist(favourite);
        } else {
            favourites.merge(favourite);
        }
    }

    /**
     * Changes the name and the query of a favourite. Without a query the stored one stays.
     *
     * @throws SecurityException if this favourite is not one of the user's own
     */
    @Transactional
    public void change(String providerNo, int id, String name, String query) {
        ReportByExamplesFavorite favourite = stored(providerNo, id);
        favourite.setName(name);
        favourite.setQuery(StringUtils.defaultIfEmpty(query, favourite.getQuery()));
        favourites.merge(favourite);
    }

    /** @throws SecurityException if this favourite is not one of the user's own */
    @Transactional
    public void delete(String providerNo, int id) {
        // The DAO loads the record by its number again, so that it removes one of its own session.
        favourites.remove(stored(providerNo, id).getId());
    }

    private ReportByExamplesFavorite stored(String providerNo, int id) {
        ReportByExamplesFavorite favourite = favourites.find(id);
        if (favourite == null || !Objects.equals(providerNo, favourite.getProviderNo())) {
            throw new SecurityException("Favorite does not belong to the current provider");
        }
        return favourite;
    }
}
