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
package io.github.carlos_emr.carlos.documentManager.annotation;

import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Transactional database boundary for filing an annotated copy whose PDF bytes are already written.
 *
 * <p>PDF composition and file I/O run outside this bean so no database transaction stays open during
 * PDFBox work. The document row, its {@code ctl_document} link, and the audit entry commit together
 * in one {@code REQUIRES_NEW} transaction. A rollback before commit begins removes {@code target};
 * once commit has started, {@code target} is kept because a lost commit acknowledgement may still
 * mean the database row references those bytes.</p>
 *
 * @since 2026-12-31
 */
@Service
public class AnnotatedDocumentPersister {

    private static final Logger logger = MiscUtils.getLogger();

    private final OscarLogDao oscarLogDao;

    /**
     * Creates the persister with the Spring-managed audit DAO.
     *
     * @param oscarLogDao OscarLogDao DAO used to record the document addition audit row
     */
    public AnnotatedDocumentPersister(OscarLogDao oscarLogDao) {
        this.oscarLogDao = oscarLogDao;
    }

    /**
     * Persists the annotated document row, its module link, and its audit entry in one new transaction.
     *
     * @param copy EDoc metadata for the newly composed annotated copy
     * @param target Path to the already-written composed PDF file on disk
     * @param patientNo int linked demographic number, or {@code <= 0} when unlinked
     * @param info LoggedInInfo authenticated provider and request metadata for the audit row
     * @return int the newly created document number
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int fileCopy(EDoc copy, Path target, int patientNo, LoggedInInfo info) {
        AtomicBoolean commitStarted = new AtomicBoolean();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void beforeCommit(boolean readOnly) {
                commitStarted.set(true);
            }

            @Override
            public void afterCompletion(int completion) {
                if (completion == STATUS_ROLLED_BACK && !commitStarted.get()) {
                    try {
                        Files.deleteIfExists(target);
                    } catch (IOException failure) {
                        logger.error("Could not remove rolled-back annotated document ({})",
                                LogSafe.sanitize(failure.getClass().getSimpleName()));
                    }
                }
            }
        });
        int id = Integer.parseInt(EDocUtil.addDocumentSQL(copy));
        OscarLog audit = new OscarLog();
        audit.setProviderNo(info.getLoggedInProviderNo());
        audit.setAction(LogConst.ADD);
        audit.setContent(LogConst.CON_DOCUMENT);
        audit.setContentId(String.valueOf(id));
        audit.setIp(info.getIp());
        if (patientNo > 0) {
            audit.setDemographicId(patientNo);
        }
        oscarLogDao.persist(audit);
        return id;
    }
}
