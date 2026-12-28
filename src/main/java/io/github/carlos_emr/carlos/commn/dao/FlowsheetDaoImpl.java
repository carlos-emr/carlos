/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.commn.dao;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import jakarta.persistence.Query;
import jakarta.persistence.criteria.CriteriaSelect;

import io.github.carlos_emr.carlos.commn.model.Flowsheet;
import org.springframework.stereotype.Repository;

@Repository
public class FlowsheetDaoImpl extends AbstractDaoImpl<Flowsheet> implements FlowsheetDao {

    private static final int SETTINGS_BATCH_SIZE = 32;

    public FlowsheetDaoImpl() {
        super(Flowsheet.class);
    }

    @Override
    public List<Flowsheet> findAll() {
        Query query = entityManager.createQuery("select f from Flowsheet f");

        @SuppressWarnings("unchecked")
        List<Flowsheet> results = query.getResultList();

        return results;
    }

    /**
     * Project only the positions of disabled settings. The database compares each requested
     * name under its column collation. Even two distinct input spellings that match the
     * same row keep their own keys. No flowsheet XML is read by this query.
     */
    @Override
    public Set<String> findDisabledNames(List<String> names) {
        List<String> keys = names.stream().distinct().toList();
        Set<String> disabled = new HashSet<>();
        var cb = entityManager.getCriteriaBuilder();
        for (int start = 0; start < keys.size(); start += SETTINGS_BATCH_SIZE) {
            int end = Math.min(start + SETTINGS_BATCH_SIZE, keys.size());
            CriteriaSelect<Integer> batch = null;
            for (int i = start; i < end; i++) {
                var lookup = cb.createQuery(Integer.class);
                var row = lookup.from(Flowsheet.class);
                var first = lookup.subquery(Integer.class);
                var candidate = first.from(Flowsheet.class);
                first.select(cb.min(candidate.<Integer>get("id")))
                        .where(cb.equal(candidate.get("name"), keys.get(i)));
                lookup.select(cb.literal(i)).where(cb.equal(row.get("id"), first), cb.isFalse(row.get("enabled")));
                batch = batch == null ? lookup : cb.unionAll(batch, lookup);
            }
            for (Integer index : entityManager.createQuery(java.util.Objects.requireNonNull(batch)).getResultList()) {
                disabled.add(keys.get(index));
            }
        }
        return disabled;
    }

    @Override
    public Flowsheet findByName(String name) {
        // Match findDisabledNames when multiple rows compare equal under the database collation.
        Query query = entityManager.createQuery("select f from Flowsheet f where f.name=?1 order by f.id");
        query.setParameter(1, name);

        return getSingleResultOrNull(query);
    }
}
