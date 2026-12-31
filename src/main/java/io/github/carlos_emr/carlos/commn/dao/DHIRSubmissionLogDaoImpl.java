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

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;

import io.github.carlos_emr.carlos.commn.model.DHIRSubmissionLog;
import org.springframework.stereotype.Repository;

@Repository
public class DHIRSubmissionLogDaoImpl extends AbstractDaoImpl<DHIRSubmissionLog> implements DHIRSubmissionLogDao {

    public DHIRSubmissionLogDaoImpl() {
        super(DHIRSubmissionLog.class);
    }

    @Override
    public io.github.carlos_emr.carlos.commn.model.Prevention lockPrevention(int preventionId) {
        return entityManager.find(io.github.carlos_emr.carlos.commn.model.Prevention.class,
                preventionId, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
    }

    @Override
    public List<DHIRSubmissionLog> findAll() {
        TypedQuery<DHIRSubmissionLog> query = createQuery("x", null);
        return query.getResultList();
    }

    @Override
    public DHIRSubmissionLog findLatestPendingByPreventionId(Integer preventionId) {
        String sqlCommand = "select x from DHIRSubmissionLog x where x.preventionId=?1 and x.status = ?2 order by x.dateCreated DESC";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, preventionId);
        query.setParameter(2, "pending");

        List<DHIRSubmissionLog> results = query.getResultList();

        if (!results.isEmpty()) {
            return results.get(0);
        }

        return null;
    }

    @Override
    public List<DHIRSubmissionLog> findByPreventionId(Integer preventionId) {
        String sqlCommand = "select x from DHIRSubmissionLog x where x.preventionId=?1 order by x.dateCreated DESC";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, preventionId);

        List<DHIRSubmissionLog> results = query.getResultList();

        return results;
    }

    @Override
    public Map<Integer, String> findLatestStatuses(List<Integer> preventionIds) {
        Map<Integer, String> statuses = new HashMap<>();
        // The page needs only the first badge per id. Never fetch the submission response bodies.
        for (var ids : com.google.common.collect.Lists.partition(preventionIds, 500)) {
            List<Object[]> rows = entityManager.createQuery("""
                    select x.preventionId, x.status from DHIRSubmissionLog x
                    where x.preventionId in :ids order by x.dateCreated desc, x.id desc
                    """, Object[].class).setParameter("ids", ids).getResultList();
            for (Object[] row : rows) {
                Integer id = (Integer) row[0];
                if (!statuses.containsKey(id)) {
                    statuses.put(id, (String) row[1]);
                }
            }
        }
        return statuses;
    }
}
