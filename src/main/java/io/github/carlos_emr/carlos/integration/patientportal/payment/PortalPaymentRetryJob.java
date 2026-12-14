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
package io.github.carlos_emr.carlos.integration.patientportal.payment;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.PortalPaymentRequest;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportMaintenanceService;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalException;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalService;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalSettings;
import io.github.carlos_emr.carlos.integration.patientportal.PortalJobAssertionSigner;
import io.github.carlos_emr.carlos.utility.DeamonThreadFactory;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Finishes what a payment save could not: closes the requests of invoices whose balance is cleared
 * and reports paid requests the portal has not confirmed. It never writes a billing payment.
 *
 * <p><b>Always on while the portal is configured</b>, every {@link #RETRY_MINUTES} minutes: a
 * portal outage, a full report queue or a restart after a payment save must never leave a patient
 * shown an unpaid request for a paid invoice. Reports go out as CARLOS itself, with the payment
 * settlement job key; without one, nothing can be reported (and no request is sent, see
 * {@link PortalPaymentRequestService#send}), so only the local close runs.
 *
 * <p>{@code patient_portal.payment.settlement.enabled} no longer switches reporting on. It now
 * only adds the expiry of requests past their due date to each pass (a request the patient can
 * still see expires at the portal by itself; this only tidies the local row).
 */
@Service
public class PortalPaymentRetryJob {
    private static final Logger LOGGER = MiscUtils.getLogger();
    static final int PAGE_SIZE = 100;
    /** Minutes between passes: soon enough that a patient rarely sees a paid request as unpaid. */
    static final int RETRY_MINUTES = 15;
    static final String ENABLED = "patient_portal.payment.settlement.enabled";
    private final PortalPaymentRequestService requests;
    private final BooleanSupplier configured;
    private final BooleanSupplier expire;
    private final BooleanSupplier maintenance;
    private ScheduledExecutorService executor;
    private long afterId;
    private int reconcileAfter;
    private long throughId;

    @Autowired
    public PortalPaymentRetryJob(PortalPaymentRequestService requests, CdsImportMaintenanceService maintenance) {
        this(requests, PatientPortalSettings::isConfigured,
                () -> Boolean.parseBoolean((String) CarlosProperties.getInstance().get(ENABLED)),
                maintenance::isClinicalAccessBlocked);
    }

    /** Tests: one switch for both "configured" and "expire". */
    PortalPaymentRetryJob(PortalPaymentRequestService requests, BooleanSupplier enabled, BooleanSupplier maintenance) {
        this(requests, enabled, enabled, maintenance);
    }

    PortalPaymentRetryJob(PortalPaymentRequestService requests, BooleanSupplier configured, BooleanSupplier expire,
            BooleanSupplier maintenance) {
        this.requests = requests;
        this.configured = configured;
        this.expire = expire;
        this.maintenance = maintenance;
    }

    @PostConstruct
    public void start() {
        if (!configured.getAsBoolean()) {
            return;
        }
        if (requests.settlementSigner().isEmpty()) {
            // Requests cannot be sent without the key either, so this only matters for rows sent
            // before the key was removed; they are closed locally and reported once a key is set.
            LOGGER.warn("Portal payment requests cannot be reported paid until the payment settlement key is set");
        }
        executor = Executors.newSingleThreadScheduledExecutor(
                new DeamonThreadFactory(getClass().getSimpleName(), Thread.NORM_PRIORITY));
        executor.scheduleWithFixedDelay(this::runOnce, 1, RETRY_MINUTES, TimeUnit.MINUTES);
    }

    /** Whether passes are scheduled: from {@link #start()} until {@link #shutdown()}. */
    boolean isRunning() {
        return executor != null && !executor.isShutdown();
    }

    /** One pass with the key as it is now, so a key set (or replaced) later is used without a restart. */
    void runOnce() {
        PortalJobAssertionSigner job;
        try {
            job = requests.settlementSigner().orElse(null);
        } catch (RuntimeException unreadable) {
            job = null;
        }
        runSafely(job);
    }

    @PreDestroy
    public void shutdown() {
        if (executor != null) {
            executor.shutdownNow();
        }
    }

    void runSafely(PortalJobAssertionSigner job) {
        try {
            if (paused()) {
                return;
            }
            // First close what a committed payment left open (the after-save step can be lost to a
            // crash, a restart or a disabled portal) and, when opted in, expire what ran past its
            // due date. It needs no portal call, so it runs even when the portal is down.
            // With the key it also finishes replacing requests whose balance changed (withdraw first,
            // then the request for the new balance); those steps call the portal and defer if it is down.
            reconcileAfter = requests.reconcileUnsettled(reconcileAfter, PAGE_SIZE, expire.getAsBoolean(), job);
            if (job == null) {
                // No settlement key: nothing can be reported, the rows stay unsynced for when one is set.
                return;
            }
            if (afterId == 0) {
                throughId = requests.lastPaidRequestId();
            }
            if (throughId == 0) {
                return;
            }
            List<PortalPaymentRequest> page = requests.paidPageAfter(afterId, throughId, PAGE_SIZE);
            if (page.isEmpty()) {
                afterId = 0;
                return;
            }
            long lastInPass = page.size() < PAGE_SIZE ? page.getLast().getId() : throughId;
            for (PortalPaymentRequest row : page) {
                if (paused()) {
                    return;
                }
                // Move the in-memory scan before I/O. A row-specific outage or local ack failure
                // must not monopolize the first slot on every tick. The durable row stays pending.
                afterId = row.getId() == lastInPass ? 0 : row.getId();
                try {
                    if (!requests.reportSettlement(row, job)) {
                        // The patient was never shown this payment: staff withdrew the request first,
                        // or its create never arrived and can no longer. Nothing more can be
                        // reported, so the row stops retrying; no ids are logged.
                        LOGGER.warn("Portal payment settlement stopped; the request is closed at the portal or never arrived");
                    }
                } catch (PatientPortalException failure) {
                    LOGGER.warn("Portal payment settlement deferred; kind={}", failure.kind());
                    // A row may still be awaiting its remote create. Continue past that row,
                    // but avoid sending a batch to an unavailable portal or using a refused key.
                    if (failure.kind() == PatientPortalException.Kind.TRANSPORT_FAILURE
                            || failure.kind() == PatientPortalException.Kind.THROTTLED
                            || failure.statusCode() >= 500 || failure.statusCode() == 401
                            || failure.statusCode() == 403 || (failure.statusCode() == 404
                            && !PatientPortalService.PAYMENT_REQUEST_NOT_FOUND_DETAIL.equals(failure.detail()))) {
                        return;
                    }
                }
            }
        } catch (RuntimeException failure) {
            // A thrown task cancels future fixed-delay runs. Durable rows must survive any outage.
            LOGGER.warn("Portal payment settlement run deferred; exceptionClass={}",
                    failure.getClass().getSimpleName());
        }
    }

    private boolean paused() {
        return Thread.currentThread().isInterrupted() || !configured.getAsBoolean() || maintenance.getAsBoolean();
    }
}
