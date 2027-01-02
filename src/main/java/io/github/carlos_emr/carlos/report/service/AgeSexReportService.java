/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.report.service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.concurrent.locks.ReentrantLock;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.ReportAgeSexDao;

/**
 * Keeps the copy of the charts that the report on ages and sexes reads.
 *
 * <p>Rebuilds are serialized within this JVM with a {@link ReentrantLock} held across the entire
 * transaction boundary (acquired before the transaction starts and released after commit or rollback)
 * so concurrent rebuilds cannot interleave delete/insert statements or hold JDBC connections while
 * waiting. Multi-JVM deployments would require a database-level lock.</p>
 */
@Service
public class AgeSexReportService {

    private final ReentrantLock rebuildLock = new ReentrantLock();
    private final ReportAgeSexDao copies;
    private final TransactionTemplate transactions;

    /**
     * Creates the service with Spring's transaction manager so locking spans the full transaction.
     *
     * @param copies             ReportAgeSexDao the report working-table DAO
     * @param transactionManager PlatformTransactionManager the application transaction manager
     */
    public AgeSexReportService(ReportAgeSexDao copies, PlatformTransactionManager transactionManager) {
        this.copies = copies;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    /** Replaces the copy, with the ages of today. If this fails, the old copy stays. */
    public void rebuild() {
        rebuildLock.lock();
        boolean releaseOnCompletion = false;
        try {
            LocalDate today = LocalDate.now(ZoneId.systemDefault());
            if (TransactionSynchronizationManager.isActualTransactionActive()) {
                if (!TransactionSynchronizationManager.isSynchronizationActive()) {
                    throw new IllegalStateException("Age-sex report rebuild requires active transaction synchronization");
                }
                // An outer transaction already owns the commit boundary; hold the lock until it finishes.
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int status) {
                        rebuildLock.unlock();
                    }
                });
                releaseOnCompletion = true;
                transactions.executeWithoutResult(_ -> copies.rebuild(today));
            } else {
                transactions.executeWithoutResult(_ -> copies.rebuild(today));
            }
        } finally {
            if (!releaseOnCompletion) {
                rebuildLock.unlock();
            }
        }
    }
}
