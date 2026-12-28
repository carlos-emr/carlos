/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.smart.service;

import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportMaintenanceService;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartAuthorizationDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartJtiReplayDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartLaunchContextDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartSigningKeyDao;
import io.github.carlos_emr.carlos.utility.ClinicalStartupCoordinator;
import jakarta.servlet.ServletContext;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.function.IntSupplier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.ServletContextAware;

/**
 * Scheduled province-independent cleanup worker for expired SMART-on-FHIR replay entries, launch
 * contexts, authorization records, and grace-expired retired OIDC signing keys.
 *
 * <p>Deliberately non-{@code @Transactional} at the entry point so startup readiness
 * ({@link ClinicalStartupCoordinator#isReady()}) and CDS maintenance
 * ({@link CdsImportMaintenanceService#isClinicalAccessBlocked()}) are evaluated before opening any
 * JDBC connection or transaction. Deletions run in bounded short transactions to prevent InnoDB
 * next-key lock contention against live token issuance and revocations.</p>
 *
 * @since 2026-12-21
 */
public class SmartExpiryService implements ServletContextAware {

    private static final Logger LOG = LogManager.getLogger(SmartExpiryService.class);

    /** Maximum rows deleted per short transaction batch. */
    static final int BATCH_SIZE = 500;

    /** Maximum batches per table per hourly tick to bound lock and I/O time. */
    static final int MAX_BATCHES_PER_RUN = 20;

    /** Transaction timeout in seconds for each bounded cleanup batch. */
    static final int BATCH_TX_TIMEOUT_SECONDS = 5;

    /** Grace period after routine key rotation before retired keys leave JWKS (exceeds max 1h token TTL). */
    static final Duration RETIRED_KEY_GRACE_WINDOW = Duration.ofHours(2);

    private final SmartJtiReplayDao jtiReplayDao;
    private final SmartLaunchContextDao launchContextDao;
    private final SmartAuthorizationDao authorizationDao;
    private final CdsImportMaintenanceService maintenance;
    private final Clock clock;
    private SmartSigningKeyDao signingKeyDao;
    private PlatformTransactionManager transactionManager;
    private ServletContext servletContext;

    /**
     * Constructs the SMART expiry service with core DAOs and maintenance guard.
     *
     * @param jtiReplayDao     SmartJtiReplayDao replay cache DAO
     * @param launchContextDao SmartLaunchContextDao launch context DAO
     * @param authorizationDao SmartAuthorizationDao SMART grants DAO
     * @param maintenance      CdsImportMaintenanceService CDS maintenance gate
     * @param clock            Clock UTC clock
     */
    public SmartExpiryService(
            SmartJtiReplayDao jtiReplayDao,
            SmartLaunchContextDao launchContextDao,
            SmartAuthorizationDao authorizationDao,
            CdsImportMaintenanceService maintenance,
            Clock clock) {
        this.jtiReplayDao = Objects.requireNonNull(jtiReplayDao, "jtiReplayDao");
        this.launchContextDao = Objects.requireNonNull(launchContextDao, "launchContextDao");
        this.authorizationDao = Objects.requireNonNull(authorizationDao, "authorizationDao");
        this.maintenance = Objects.requireNonNull(maintenance, "maintenance");
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    /** Injects optional {@link SmartSigningKeyDao} for deactivating retired OIDC signing keys. */
    @Autowired(required = false)
    public void setSigningKeyDao(SmartSigningKeyDao signingKeyDao) {
        this.signingKeyDao = signingKeyDao;
    }

    /** Injects {@link PlatformTransactionManager} for bounded per-batch transactions. */
    @Autowired(required = false)
    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        this.transactionManager = transactionManager;
    }

    @Override
    public void setServletContext(ServletContext servletContext) {
        this.servletContext = servletContext;
    }

    /**
     * Purges expired SMART operational records and deactivates grace-expired retired signing keys
     * when clinical startup is ready and CDS maintenance is inactive.
     */
    public void removeExpired() {
        if (!isStartupReady() || maintenance.isClinicalAccessBlocked()) {
            return;
        }
        Instant now = clock.instant();
        runIsolatedCleanup(() -> drainBoundedBatches(
                () -> jtiReplayDao.deleteExpiredBeforeBatch(now, BATCH_SIZE)));
        Instant launchCutoff = now.minus(Duration.ofHours(1));
        runIsolatedCleanup(() -> drainBoundedBatches(
                () -> launchContextDao.deleteExpiredBeforeBatch(launchCutoff, BATCH_SIZE)));
        Instant authCutoff = now.minus(Duration.ofDays(7));
        runIsolatedCleanup(() -> drainBoundedBatches(
                () -> authorizationDao.deleteExpiredBeforeBatch(authCutoff, BATCH_SIZE)));
        if (signingKeyDao != null && !maintenance.isClinicalAccessBlocked()) {
            Instant keyCutoff = now.minus(RETIRED_KEY_GRACE_WINDOW);
            runIsolatedCleanup(() -> runInShortTx(() -> signingKeyDao.deactivateRetiredBefore(keyCutoff, now)));
        }
    }

    private void runIsolatedCleanup(Runnable step) {
        if (maintenance.isClinicalAccessBlocked()) {
            return;
        }
        try {
            step.run();
        } catch (RuntimeException failure) {
            // Scheduled cleanup must not propagate uncaught exceptions or log sensitive SQL/PHI details.
            LOG.warn("SMART scheduled expiry sweep deferred ({})", failure.getClass().getName());
        }
    }

    private boolean isStartupReady() {
        ServletContext ctx = this.servletContext;
        if (ctx == null) {
            return true;
        }
        Object attr = ctx.getAttribute(ClinicalStartupCoordinator.ATTRIBUTE);
        return !(attr instanceof ClinicalStartupCoordinator coordinator) || coordinator.isReady();
    }

    private void drainBoundedBatches(IntSupplier batchDelete) {
        for (int batch = 0; batch < MAX_BATCHES_PER_RUN; batch++) {
            if (maintenance.isClinicalAccessBlocked()) {
                return;
            }
            int deleted = runInShortTx(batchDelete);
            if (deleted < BATCH_SIZE) {
                return;
            }
        }
    }

    private int runInShortTx(IntSupplier work) {
        if (transactionManager == null) {
            return work.getAsInt();
        }
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setTimeout(BATCH_TX_TIMEOUT_SECONDS);
        int[] deleted = new int[1];
        template.executeWithoutResult(status -> deleted[0] = work.getAsInt());
        return deleted[0];
    }
}
