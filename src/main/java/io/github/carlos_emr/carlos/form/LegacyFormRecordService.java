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
 * Modifications by CARLOS Contributors, 2026: extracted transactional persistence from FrmController.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.form;

import java.sql.SQLException;
import java.util.Properties;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Executes legacy {@link FrmRecord} saves inside a single Spring-managed transaction.
 *
 * <p>All checked and unchecked failures roll back the transaction and propagate unchanged so
 * callers preserve exact refusal semantics (for example {@link StaleFormRevisionException},
 * {@link FormStorageUnavailableException}, {@link IllegalArgumentException}, and
 * {@link java.util.ConcurrentModificationException}).</p>
 *
 * @since 2026-12-31
 */
@Service
public class LegacyFormRecordService {

    /**
     * Saves a legacy form record within a single transaction and rejects non-positive record IDs.
     *
     * @param record FrmRecord the instantiated legacy form record writer
     * @param actor LoggedInInfo the authenticated provider saving the record
     * @param properties Properties the merged form field values to persist
     * @return int the positive identifier of the saved form record
     * @throws SQLException if the underlying writer fails or returns a non-positive record ID
     */
    @Transactional(rollbackFor = Exception.class)
    public int saveRecord(FrmRecord record, LoggedInInfo actor, Properties properties) throws SQLException {
        int saved = record.saveFormRecord(actor, properties);
        if (saved <= 0) {
            throw new SQLException("Form writer returned no saved record ID");
        }
        return saved;
    }
}
