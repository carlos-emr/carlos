/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2027 CARLOS Contributors. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2027: extracted from VaccineLotController.java.
 */
package io.github.carlos_emr.carlos.admin.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.PreventionsLotNrsDao;
import io.github.carlos_emr.carlos.commn.model.PreventionsLotNrs;

/**
 * Stores, restores, and soft-deletes vaccine lot numbers in a single transaction per operation.
 *
 * @since 2027-01-01
 */
@Service
@Transactional
public class VaccineLotService {

    /** Outcome of attempting to add or restore a vaccine lot number record. */
    public enum AddResult {
        ADDED,
        RESTORED,
        DUPLICATE
    }

    /** Outcome of attempting to soft-delete a vaccine lot number record. */
    public enum DeleteResult {
        DELETED,
        NOT_FOUND
    }

    private final PreventionsLotNrsDao lots;

    /**
     * Creates a vaccine lot service backed by the given DAO.
     *
     * @param lots PreventionsLotNrsDao repository for vaccine lot numbers
     */
    public VaccineLotService(PreventionsLotNrsDao lots) {
        this.lots = lots;
    }

    /**
     * Persists a new vaccine lot number, restores a previously soft-deleted match, or reports a duplicate.
     *
     * @param prevention String the prevention type name
     * @param lotNumber String the lot number identifier
     * @param providerNo String the provider number recording the lot
     * @return AddResult whether the lot was added, restored, or already present
     */
    public AddResult addLot(String prevention, String lotNumber, String providerNo) {
        PreventionsLotNrs deleted = lots.findByName(prevention, lotNumber, true);
        if (deleted != null) {
            deleted.setDeleted(false);
            lots.merge(deleted);
            return AddResult.RESTORED;
        }
        if (lots.findByName(prevention, lotNumber, false) != null) {
            return AddResult.DUPLICATE;
        }
        PreventionsLotNrs lot = new PreventionsLotNrs();
        lot.setPreventionType(prevention);
        lot.setLotNr(lotNumber);
        lot.setProviderNo(providerNo);
        lots.persist(lot);
        return AddResult.ADDED;
    }

    /**
     * Marks an active vaccine lot number as deleted so that it can be restored later.
     *
     * @param prevention String the prevention type name
     * @param lotNumber String the lot number identifier
     * @return DeleteResult whether the lot was marked deleted or was not found
     */
    public DeleteResult deleteLot(String prevention, String lotNumber) {
        PreventionsLotNrs lot = lots.findByName(prevention, lotNumber, false);
        if (lot == null) {
            return DeleteResult.NOT_FOUND;
        }
        lot.setDeleted(true);
        lots.merge(lot);
        return DeleteResult.DELETED;
    }

    /**
     * Returns one page of active vaccine lot records matching the given lower-case prevention prefix.
     *
     * @param preventionPrefix String lower-case prevention prefix ending with {@code %}
     * @param offset int zero-based start index
     * @param limit int maximum number of rows to return
     * @return List&lt;PreventionsLotNrs&gt; matching active vaccine lot records
     */
    @Transactional(readOnly = true)
    public List<PreventionsLotNrs> searchPaged(String preventionPrefix, int offset, int limit) {
        return lots.findPagedData(preventionPrefix, false, offset, limit);
    }
}
