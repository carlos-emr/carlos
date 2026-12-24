/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.ClinicNbr;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.TypedQuery;
import java.util.ArrayList;
import org.apache.logging.log4j.Logger;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Repository;

/**
 * Clean-room JPA repository implementation of {@link ClinicNbrDao}.
 *
 * @since 2026-12-19
 */
@Repository("clinicNbrDao")
public class ClinicNbrJpaDao extends AbstractDaoImpl<ClinicNbr> implements ClinicNbrDao {

    private static final Logger logger = MiscUtils.getLogger();

    /**
     * Creates a new repository bound to {@link ClinicNbr}.
     */
    public ClinicNbrJpaDao() {
        super(ClinicNbr.class);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public ArrayList<ClinicNbr> findAll() {
        TypedQuery<ClinicNbr> query = entityManager.createQuery(
                "SELECT c FROM ClinicNbr c "
                        + "WHERE c.nbrStatus IS NULL OR c.nbrStatus <> :deletedStatus "
                        + "ORDER BY c.nbrValue ASC, c.id ASC",
                ClinicNbr.class);
        query.setParameter("deletedStatus", ClinicNbr.STATUS_DELETED);
        return new ArrayList<>(query.getResultList());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public int addEntry(String nbrValue, String nbrString) {
        ClinicNbr entry = new ClinicNbr(nbrValue, nbrString);
        if (entry.getNbrValue() == null) {
            return 0;
        }
        try {
            entityManager.persist(entry);
            entityManager.flush();
            return entry.getId() != null ? entry.getId() : 0;
        } catch (PersistenceException | DataAccessException e) {
            logger.error("Failed to persist clinic NBR entry: {}", LogSafe.exceptionTrace(e));
            return 0;
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Integer removeEntry(Integer id) {
        if (id == null) {
            return 0;
        }
        try {
            ClinicNbr entry = entityManager.find(ClinicNbr.class, id);
            if (entry == null) {
                return 0;
            }
            entry.setNbrStatus(ClinicNbr.STATUS_DELETED);
            entityManager.merge(entry);
            entityManager.flush();
            return id;
        } catch (PersistenceException | DataAccessException e) {
            logger.error("Failed to soft-delete clinic NBR entry: {}", LogSafe.exceptionTrace(e));
            return 0;
        }
    }
}
