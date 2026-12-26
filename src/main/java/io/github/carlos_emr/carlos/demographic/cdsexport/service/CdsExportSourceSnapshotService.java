/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.cdsexport.service;

import io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsExportSourceReadLock;
import io.github.carlos_emr.carlos.utility.CarlosDataSource;
import java.sql.SQLException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Opens the guard of one capture's legacy source ({@link CdsExportSourceReadLock}). The guard
 * takes no lock here and has no deadline: the non-transactional table is locked only while a
 * reader reads it, so neither the table nor the capture is held to a time limit.
 */
@Service
public class CdsExportSourceSnapshotService {
    private final CarlosDataSource source;

    @org.springframework.beans.factory.annotation.Autowired
    public CdsExportSourceSnapshotService(CarlosDataSource source) {
        this.source = source;
    }

    public CdsExportSourceReadLock acquire(Runnable checkpoint) throws SQLException {
        if (TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalStateException("CDS_EXPORT_AMBIENT_TRANSACTION_REFUSED");
        checkpoint.run();
        var guard = CdsExportSourceReadLock.guard(source::openUnpooledCdsMaintenanceConnection);
        try {
            checkpoint.run();
            return guard;
        } catch (RuntimeException | Error failed) {
            try {
                guard.close();
            } catch (SQLException cleanup) {
                failed.addSuppressed(cleanup);
            }
            throw failed;
        }
    }
}
