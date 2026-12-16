/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.integration.patientportal;

import io.github.carlos_emr.carlos.utility.DeamonThreadFactory;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PDFSigningConfig;
import io.github.carlos_emr.carlos.utility.PDFSigningUtil;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Keeps the portal holding a fresh signed statement for the clinic's inbox key
 * ({@code mycarlos-send/1}), so patients' apps have a key to seal to.
 *
 * <p>A statement is valid for 30 days and an app refuses an expired one, so it is written again
 * and published every {@value #INTERVAL_HOURS} hours: a clinic whose server was down for a few
 * days still has weeks in hand. The portal keeps one statement, the latest, and refuses a serial
 * lower than the one it holds; a rotated key therefore needs a higher serial in the keyring file.
 *
 * <p>Off unless the send feature is on and the portal and the key-publish job key are configured.
 * A failure is logged by its class only and tried again at the next interval; no log line carries
 * a key, a statement or a file path.
 *
 * @since 2026-12-15
 */
@Service
public class PortalMyCarlosInboxKeyPublicationService {
    static final int INTERVAL_HOURS = 6;
    static final int FIRST_RUN_SECONDS = 90;
    private static final Logger LOGGER = MiscUtils.getLogger();

    private final BooleanSupplier enabled;
    private final BooleanSupplier portalConfigured;
    private final Supplier<PatientPortalService> portal;
    private final Function<PortalJob, Optional<PortalJobKey>> jobKeys;
    private final Supplier<PortalMyCarlosInboxKeyring> keyring;
    private final Supplier<PortalMyCarlosSendCompactComposer> signer;
    private final Supplier<String> clinicId;
    private final Clock clock;
    private ScheduledExecutorService executor;

    @Autowired
    public PortalMyCarlosInboxKeyPublicationService() {
        this(PortalMyCarlosSendSettings::isEnabled, PatientPortalSettings::isConfigured,
                () -> SpringUtils.getBean(PatientPortalService.class), PortalJobKey::fromCarlosProperties,
                () -> PortalMyCarlosInboxKeyring.load(
                        PatientPortalSettings.rawProperty(PortalMyCarlosInboxKeyring.PROPERTY)),
                PortalMyCarlosInboxKeyPublicationService::clinicSigner,
                () -> PatientPortalSettings.fromCarlosProperties().clinicId(), Clock.systemUTC());
    }

    PortalMyCarlosInboxKeyPublicationService(BooleanSupplier enabled, BooleanSupplier portalConfigured,
            Supplier<PatientPortalService> portal, Function<PortalJob, Optional<PortalJobKey>> jobKeys,
            Supplier<PortalMyCarlosInboxKeyring> keyring, Supplier<PortalMyCarlosSendCompactComposer> signer,
            Supplier<String> clinicId, Clock clock) {
        this.enabled = Objects.requireNonNull(enabled);
        this.portalConfigured = Objects.requireNonNull(portalConfigured);
        this.portal = Objects.requireNonNull(portal);
        this.jobKeys = Objects.requireNonNull(jobKeys);
        this.keyring = Objects.requireNonNull(keyring);
        this.signer = Objects.requireNonNull(signer);
        this.clinicId = Objects.requireNonNull(clinicId);
        this.clock = Objects.requireNonNull(clock);
    }

    @PostConstruct
    public synchronized void start() {
        if (executor != null) {
            return;
        }
        try {
            // Short-circuit before reading any key, keyring or client.
            if (!enabled.getAsBoolean() || !portalConfigured.getAsBoolean()) {
                return;
            }
            PortalJobAssertionSigner job = jobKeys.apply(PortalJob.KEY_PUBLISH)
                    .map(PortalJobAssertionSigner::from).orElse(null);
            if (job == null) {
                LOGGER.warn("myCarlos inbox key publication is off: the key-publish job key is not configured");
                return;
            }
            executor = Executors.newSingleThreadScheduledExecutor(
                    new DeamonThreadFactory(getClass().getSimpleName(), Thread.NORM_PRIORITY));
            executor.scheduleWithFixedDelay(() -> runSafely(job), FIRST_RUN_SECONDS,
                    TimeUnit.HOURS.toSeconds(INTERVAL_HOURS), TimeUnit.SECONDS);
        } catch (RuntimeException failure) {
            LOGGER.warn("myCarlos inbox key publication is off; check its flag and job configuration;"
                    + " exceptionClass={}", failure.getClass().getSimpleName());
        }
    }

    /**
     * Signs a statement for the active inbox key and hands it to the portal, once.
     *
     * @return true when the portal confirmed the statement; false when the feature is off
     * @throws RuntimeException when the keyring, the signing key or the portal refuses
     */
    public boolean runOnce(PortalJobAssertionSigner job) {
        if (!enabled.getAsBoolean() || !portalConfigured.getAsBoolean()) {
            return false;
        }
        if (job == null || job.job() != PortalJob.KEY_PUBLISH) {
            throw new IllegalArgumentException("the key-publish job identity is required");
        }
        PortalMyCarlosInboxKeyring keys = keyring.get();
        String statement = PortalMyCarlosInboxKeyStatementComposer.statement(clinicId.get(), keys.active(),
                "active", clock.instant().getEpochSecond(), signer.get());
        portal.get().publishInboxKeyStatement(statement, keys.active().serial(), job);
        return true;
    }

    private void runSafely(PortalJobAssertionSigner job) {
        try {
            runOnce(job);
        } catch (RuntimeException failure) {
            LOGGER.warn("myCarlos inbox key statement was not published; exceptionClass={}",
                    failure.getClass().getSimpleName());
        }
    }

    private static PortalMyCarlosSendCompactComposer clinicSigner() {
        PDFSigningConfig signing = PDFSigningConfig.fromCarlosProperties();
        return new PortalMyCarlosSendCompactComposer(PortalMyCarlosSigningIdentity.currentPublicKey(),
                (payload, kid) -> PDFSigningUtil.signMyCarlosPayload(payload, kid, signing));
    }

    @PreDestroy
    public synchronized void close() {
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
    }
}
