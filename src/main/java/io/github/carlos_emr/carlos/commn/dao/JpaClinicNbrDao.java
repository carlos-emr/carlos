/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.commn.dao;

import jakarta.persistence.TypedQuery;
import java.util.ArrayList;
import java.util.List;

import io.github.carlos_emr.carlos.commn.model.ClinicNbr;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Repository;

/**
 * Clean-room JPA repository implementation of {@link ClinicNbrDao}.
 *
 * @since 2026-12-18
 */
@Repository
public class JpaClinicNbrDao extends AbstractDaoImpl<ClinicNbr> implements ClinicNbrDao {

    private static final Logger logger = MiscUtils.getLogger();
    private static final String DELETED_STATUS = "D";

    public JpaClinicNbrDao() {
        super(ClinicNbr.class);
    }

    @Override
    public ArrayList<ClinicNbr> findAll() {
        TypedQuery<ClinicNbr> query = entityManager.createQuery(
                "SELECT c FROM ClinicNbr c "
                        + "WHERE c.nbrStatus IS NULL OR c.nbrStatus <> :deleted "
                        + "ORDER BY c.nbrValue ASC, c.id ASC",
                ClinicNbr.class);
        query.setParameter("deleted", DELETED_STATUS);
        List<ClinicNbr> results = query.getResultList();
        return new ArrayList<>(results);
    }

    @Override
    public Integer removeEntry(Integer id) {
        if (id == null) {
            return 0;
        }
        try {
            ClinicNbr existing = find(id);
            if (existing == null) {
                return 0;
            }
            existing.setNbrStatus(DELETED_STATUS);
            merge(existing);
            return id;
        } catch (RuntimeException e) {
            logger.error("Failed to remove clinic NBR entry: {}", LogSafe.exceptionTrace(e));
            return 0;
        }
    }

    @Override
    public int addEntry(String nbrValue, String nbrString) {
        try {
            ClinicNbr entry = new ClinicNbr();
            entry.setNbrValue(nbrValue);
            entry.setNbrString(nbrString);
            persist(entry);
            Integer generatedId = entry.getId();
            return generatedId != null ? generatedId : 0;
        } catch (RuntimeException e) {
            logger.error("Failed to add clinic NBR entry: {}", LogSafe.exceptionTrace(e));
            return 0;
        }
    }
}
