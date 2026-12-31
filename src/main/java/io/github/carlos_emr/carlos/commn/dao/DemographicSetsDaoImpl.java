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

import java.util.Collection;
import java.util.List;
import java.util.TreeSet;

import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.commn.model.DemographicSets;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class DemographicSetsDaoImpl extends AbstractDaoImpl<DemographicSets> implements DemographicSetsDao {

    public DemographicSetsDaoImpl() {
        super(DemographicSets.class);
    }

    private static final int LOCK_BATCH_SIZE = 500;

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void addActiveMembers(String setName, Collection<Integer> demographicNos) {
        var missing = new TreeSet<>(demographicNos);
        if (missing.isEmpty()) {
            return;
        }

        // A first membership has no row to lock. Serialize overlapping saves on the
        // patients in a consistent order, then read memberships after any wait.
        var ordered = List.copyOf(missing);
        for (int start = 0; start < ordered.size(); start += LOCK_BATCH_SIZE) {
            var batch = ordered.subList(start, Math.min(start + LOCK_BATCH_SIZE, ordered.size()));
            var locked = entityManager.createNativeQuery(
                    "SELECT demographic_no FROM demographic WHERE demographic_no IN (:ids) "
                            + "ORDER BY demographic_no FOR UPDATE", Integer.class)
                    .setParameter("ids", batch).getResultList();
            if (locked.size() != batch.size()) {
                throw new IllegalArgumentException("A selected patient no longer exists");
            }
            missing.removeAll(entityManager.createQuery(
                    "select x.demographicNo from DemographicSets x where x.archive != '1' "
                            + "and x.name = :name and x.demographicNo in :ids", Integer.class)
                    .setParameter("name", setName).setParameter("ids", batch).getResultList());
        }
        for (int demographicNo : missing) {
            DemographicSets member = new DemographicSets();
            member.setName(setName);
            member.setDemographicNo(demographicNo);
            member.setArchive("0");
            persist(member);
        }
    }

    @Override
    public List<DemographicSets> findBySetNamePage(String name, int offset, int limit) {
        var query = entityManager.createQuery(
                "select x from DemographicSets x where x.archive != ?1 and x.name = ?2 order by x.id", DemographicSets.class);
        query.setParameter(1, "1").setParameter(2, name).setFirstResult(offset);
        setLimit(query, limit);
        return query.getResultList();
    }

    @Override
    public List<DemographicSets> findBySetName(String setName) {
        String sql = "select x from DemographicSets x where x.archive != ?1 and x.name=?2";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, "1");
        query.setParameter(2, setName);
        @SuppressWarnings("unchecked")
        List<DemographicSets> results = query.getResultList();
        return results;
    }

    @Override
    public List<DemographicSets> findBySetNames(Collection<String> setNameList) {
        String sql = "select x from DemographicSets x where x.archive != ?1 and x.name in (?2)";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, "1");
        query.setParameter(2, setNameList);
        @SuppressWarnings("unchecked")
        List<DemographicSets> results = query.getResultList();
        return results;
    }

    @Override
    public List<DemographicSets> findBySetNameAndEligibility(String setName, String eligibility) {
        String sql = "select x from DemographicSets x where x.name = ?1 and x.eligibility=?2";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, setName);
        query.setParameter(2, eligibility);
        @SuppressWarnings("unchecked")
        List<DemographicSets> results = query.getResultList();
        return results;
    }

    @Override
    public List<String> findSetNamesByDemographicNo(Integer demographicNo) {
        String sql = "select distinct(x.name) from DemographicSets x where x.archive != ?1 and x.demographicNo=?2";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, "1");
        query.setParameter(2, demographicNo);
        @SuppressWarnings("unchecked")
        List<String> results = query.getResultList();
        return results;
    }

    @Override
    public List<String> findSetNames() {
        // DISTINCT follows the site's collation. Keep names differing by case or accent selectable.
        return entityManager.createQuery("select x.name from DemographicSets x", String.class)
                .getResultList().stream().distinct().toList();
    }

    @Override
    public List<DemographicSets> findBySetNameAndDemographicNo(String setName, int demographicNo) {
        String sql = "select x from DemographicSets x where x.name = ?1 and x.demographicNo=?2";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, setName);
        query.setParameter(2, demographicNo);
        @SuppressWarnings("unchecked")
        List<DemographicSets> results = query.getResultList();
        return results;
    }

    @Override
    public void markNotEligible(String setName, Collection<Integer> demographicNos) {
        updateMembers("update DemographicSets x set x.eligibility = '1' where x.name = :name and x.demographicNo in :ids",
                setName, demographicNos);
    }

    @Override
    public void archiveMembers(String setName, Collection<Integer> demographicNos) {
        updateMembers("update DemographicSets x set x.archive = '1' where x.name = :name and x.demographicNo in :ids",
                setName, demographicNos);
    }

    /** One column by a statement: storing the whole rows would undo what somebody else has changed in the others. */
    private void updateMembers(String statement, String setName, Collection<Integer> demographicNos) {
        var ordered = List.copyOf(new TreeSet<>(demographicNos));
        for (int start = 0; start < ordered.size(); start += LOCK_BATCH_SIZE) {
            entityManager.createQuery(statement).setParameter("name", setName)
                    .setParameter("ids", ordered.subList(start, Math.min(start + LOCK_BATCH_SIZE, ordered.size())))
                    .executeUpdate();
        }
    }
}
