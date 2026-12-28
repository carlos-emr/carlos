/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.w3c.dom.Document;

import java.sql.Timestamp;
import java.util.Date;
import java.util.List;

/** A committed XML copy for native rows historically saved through {@link FrmRecordHelp}. */
public final class NativeFormArchive {
    private final String table;
    private final int patient;
    private final Date edited;

    private NativeFormArchive(String table, int patient, Date edited) {
        this.table = table;
        this.patient = patient;
        this.edited = edited;
    }

    /** @return whether an archive is requested for the next ordinary row save */
    public static boolean enabled() {
        return FormXmlArchive.isEnabled();
    }

    /** @return the start of this second for the locked edit-time query */
    public static Timestamp currentSecond() {
        return new Timestamp(FormXmlArchive.currentSecond().getTime());
    }

    /** Allocate the same unoccupied edit second used by other native XML archives under the chart lock. */
    public static NativeFormArchive reserve(String table, int patient, Timestamp now, List<Date> occupied) {
        if (patient <= 0 || !table.matches("form\\w+")
                || !TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.isSynchronizationActive()) {
            throw new IllegalStateException("Archive reservation requires a native transaction");
        }
        return new NativeFormArchive(table, patient, FormXmlArchive.nextEditTime(table, patient, now, occupied));
    }

    /** @return the exact SQL edit timestamp reserved for this revision */
    public Timestamp timestamp() {
        return new Timestamp(edited.getTime());
    }

    /** Publish only after the version, receipt and provenance have all committed. */
    public void afterCommit(Document snapshot) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() {
                try {
                    FormXmlArchive.write(table, patient, edited, snapshot);
                } catch (Exception failure) {
                    // Match the native service's optional-copy policy. Driver and path details may identify a chart.
                    MiscUtils.getLogger().error("Unable to archive committed native form XML ({})",
                            failure.getClass().getSimpleName());
                }
            }
        });
    }
}
