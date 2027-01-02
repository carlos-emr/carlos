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
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.billings.ca.on.dto.BatchBillingRow;
import io.github.carlos_emr.carlos.commn.dao.BatchBillingDAO;
import io.github.carlos_emr.carlos.commn.model.BatchBilling;

/**
 * Takes entries out of the batch billing list, all or none.
 *
 * @since 2026-04-30
 */
@Service
@Transactional
public class BatchBillingRemovalService {

    private final BatchBillingDAO batchBillingDAO;

    public BatchBillingRemovalService(BatchBillingDAO batchBillingDAO) {
        this.batchBillingDAO = batchBillingDAO;
    }

    /**
     * A selected entry is no longer in the list, removed in another window for example. The message goes into the log and
     * names the row by its place only.
     */
    public static class RemovalRowMissingException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        private final int rowNumber;
        private final int rowCount;

        /** @param rowNumber the place of the row among the selected ones, counted from 1 */
        public RemovalRowMissingException(int rowNumber, int rowCount) {
            super("Nothing removed: row " + rowNumber + " of " + rowCount + " is no longer in the batch billing list");
            this.rowNumber = rowNumber;
            this.rowCount = rowCount;
        }

        public int rowNumber() {
            return rowNumber;
        }

        public int rowCount() {
            return rowCount;
        }
    }

    /** @throws RemovalRowMissingException when an entry is no longer in the list; nothing is removed then */
    public void removeAll(List<BatchBillingRow> rows) {
        for (int index = 0; index < rows.size(); index++) {
            BatchBillingRow row = rows.get(index);
            List<BatchBilling> matches = batchBillingDAO.find(row.demographicNo(), row.serviceCode());
            if (matches == null || matches.isEmpty()) {
                throw new RemovalRowMissingException(index + 1, rows.size());
            }
            batchBillingDAO.remove(matches.get(0).getId());
        }
    }
}
