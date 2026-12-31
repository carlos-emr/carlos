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
 */
package io.github.carlos_emr.carlos.lab.service;

import java.sql.SQLException;

import jakarta.persistence.LockTimeoutException;

import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS;
import io.github.carlos_emr.carlos.utility.DatabaseWriteConflict;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Reads and saves {@link LabPdfPreviewSettings} in {@code SystemPreferences}.
 *
 * <p>No schema change or seed rows are needed: a missing row means the default (preview on,
 * 10 MiB), so an upgraded install behaves the same as a new one until an administrator changes
 * a value on <em>Administration &gt; Labs/Inbox &gt; Lab Display Settings</em>.</p>
 *
 * @since 2026-09-30
 */
@Service
public class LabPdfPreviewSettingsService {

    private static final Logger logger = MiscUtils.getLogger();

    private static final int SAVE_ATTEMPTS = 3;

    private static final int LOCK_WAIT_TIMEOUT = 1205;

    private final SystemPreferencesDao systemPreferencesDao;
    private final TransactionTemplate transaction;

    public LabPdfPreviewSettingsService(SystemPreferencesDao systemPreferencesDao,
            PlatformTransactionManager transactions) {
        this.systemPreferencesDao = systemPreferencesDao;
        this.transaction = new TransactionTemplate(transactions);
        // The upsert without duplicates relies on the next-key locks of InnoDB, which READ COMMITTED does not take
        // (see SystemPreferencesDao.upsertPreference).
        this.transaction.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
    }

    /**
     * Loads the current settings.
     *
     * @return the settings, with defaults for missing or invalid values; never {@code null}
     */
    @Transactional(readOnly = true)
    public LabPdfPreviewSettings load() {
        return LabPdfPreviewSettings.fromPreferences(
                valueOf(LAB_DISPLAY_PREFERENCE_KEYS.lab_pdf_inline_preview),
                valueOf(LAB_DISPLAY_PREFERENCE_KEYS.lab_pdf_max_size));
    }

    /**
     * Saves both settings, creating the preference rows when they do not exist yet. Two first saves at the same moment
     * can deadlock; the next attempt then finds the rows of the other one. Call it outside any transaction: one that is
     * running keeps its own isolation, and a deadlock ends it.
     *
     * @param settings the settings to store; {@code maxBytes} is stored as a plain byte count
     * @return {@code false} when somebody else held the rows and nothing was saved
     */
    public boolean save(LabPdfPreviewSettings settings) {
        for (int attempt = 1; attempt <= SAVE_ATTEMPTS; attempt++) {
            try {
                transaction.executeWithoutResult(status -> store(settings));
                return true;
            } catch (RuntimeException failure) {
                if (!DatabaseWriteConflict.isConflict(failure)) {
                    throw failure;
                }
                logger.warn("Lab display settings not saved at attempt {}: lock conflict {}", attempt,
                        LogSafe.exceptionTrace(failure));
                if (hasWaitedForLock(failure)) {
                    return false;
                }
            }
        }
        return false;
    }

    private void store(LabPdfPreviewSettings settings) {
        systemPreferencesDao.upsertPreference(LAB_DISPLAY_PREFERENCE_KEYS.lab_pdf_inline_preview,
                Boolean.toString(settings.inlinePreviewEnabled()));
        systemPreferencesDao.upsertPreference(LAB_DISPLAY_PREFERENCE_KEYS.lab_pdf_max_size,
                Long.toString(settings.maxBytes()));
    }

    /** Whether the time to wait for a lock ran out (innodb_lock_wait_timeout). Another attempt would take as long again. */
    private static boolean hasWaitedForLock(RuntimeException failure) {
        return DatabaseWriteConflict.hasCause(failure, cause -> cause instanceof LockTimeoutException
                || cause instanceof SQLException sql && sql.getErrorCode() == LOCK_WAIT_TIMEOUT);
    }

    private String valueOf(LAB_DISPLAY_PREFERENCE_KEYS key) {
        SystemPreferences preference = systemPreferencesDao.findPreferenceByName(key);
        // getValue() maps a NULL column to "", which is treated like a missing row.
        return preference == null || preference.getValue().isBlank() ? null : preference.getValue();
    }
}
