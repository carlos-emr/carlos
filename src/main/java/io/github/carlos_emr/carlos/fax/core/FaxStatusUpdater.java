/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2017-2024. Juno EMR. All Rights Reserved.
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
 * Originally written for the Department of Family Medicine, McMaster University.
 * Portions contributed by Juno EMR.
 * Now maintained by the CARLOS EMR Project.
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.fax.core;

import io.github.carlos_emr.carlos.fax.provider.FaxRouting;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.dao.FaxJobDao;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.fax.provider.FaxProviderClient;
import io.github.carlos_emr.carlos.fax.provider.FaxProviderClientFactory;
import io.github.carlos_emr.carlos.fax.provider.FaxProviderException;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Service responsible for polling remote fax providers for status updates on in-progress outbound faxes.
 *
 * <p>This service tracks the delivery status of faxes that have been submitted to providers but
 * have not yet reached a terminal state (such as COMPLETE, ERROR, or CANCELLED). It periodically polls the provider APIs
 * to update local FaxJob records with the latest delivery status, enabling real-time tracking
 * and troubleshooting of fax transmission.</p>
 *
 * <p><strong>Key Features:</strong></p>
 * <ul>
 *   <li><strong>In-Progress Polling:</strong> Only queries faxes in SENT or WAITING status
 *       with a non-null provider job ID</li>
 *   <li><strong>Multi-Account Support:</strong> Handles status updates across multiple FaxConfig accounts</li>
 *   <li><strong>Provider Abstraction:</strong> Operates on SRFax accounts only</li>
 *   <li><strong>Orphaned Fax Detection:</strong> Identifies faxes with deleted FaxConfig accounts</li>
 *   <li><strong>Error Resilience:</strong> Provider failures logged but do not stop processing queue</li>
 *   <li><strong>Status Synchronization:</strong> Updates both status enum and human-readable statusString</li>
 * </ul>
 *
 * <p><strong>Terminal vs In-Progress States:</strong></p>
 * <ul>
 *   <li><strong>In-Progress (polled by this service):</strong> Faxes with provider job IDs in
 *       SENT status (accepted by provider, awaiting delivery confirmation) or WAITING status
 *       with a non-null job ID (edge case from admin action or legacy code paths)</li>
 *   <li><strong>Terminal (not polled):</strong> COMPLETE (delivered), ERROR (permanent failure),
 *       CANCELLED (cancelled by user or system), RECEIVED (inbound import), RESOLVED (manually resolved),
 *       UNKNOWN (unrecognized provider status), RESENT (superseded by resend)</li>
 * </ul>
 *
 * @see FaxProviderClient#fetchFaxStatus
 * @see FaxProviderClientFactory
 * @see FaxConfig
 * @see FaxJob
 * @see FaxJobDao#getInprogressFaxesByJobId
 * @since 2014-08-29
 */
@Service
public class FaxStatusUpdater {

    private static final String STATUS_CHECK_FAILED_MESSAGE =
            "Status check failed. Delivery status has not been confirmed.";

    private final FaxJobDao faxJobDao;
    private final FaxConfigDao faxConfigDao;
    private final FaxProviderClientFactory faxProviderClientFactory;
    private Logger log = MiscUtils.getLogger();

    @Autowired
    public FaxStatusUpdater(FaxJobDao faxJobDao, FaxConfigDao faxConfigDao,
            FaxProviderClientFactory faxProviderClientFactory) {
        this.faxJobDao = faxJobDao;
        this.faxConfigDao = faxConfigDao;
        this.faxProviderClientFactory = faxProviderClientFactory;
    }

    /**
     * Polls remote fax providers for status updates on all in-progress outbound faxes.
     *
     * <p><strong>Process Flow:</strong></p>
     * <ol>
     *   <li>Query FaxJobDao for faxes with SENT or WAITING status and a non-null provider job ID</li>
     *   <li>Log total number of faxes to check (INFO level for monitoring)</li>
     *   <li>For each in-progress fax:
     *     <ul>
     *       <li>Look up FaxConfig by fax_line field (sender account number)</li>
     *       <li>Handle missing FaxConfig (orphaned fax from deleted account)</li>
     *       <li>Skip inactive accounts (FaxConfig.active=false prevents polling)</li>
     *       <li>Fetch current status via FaxProviderClient.fetchFaxStatus()</li>
     *       <li>Update local FaxJob with latest status and statusString from provider</li>
     *       <li>Persist updated FaxJob to database via FaxJobDao.merge()</li>
     *       <li>Log successful update with job ID and new status</li>
     *     </ul>
     *   </li>
     * </ol>
     *
     * <p><strong>Orphaned Fax Detection:</strong></p>
     * <p>When FaxConfig lookup returns null (account deleted while fax in-progress), the service
     * marks the fax as ERROR with message: "Fax account configuration was deleted - cannot check status".
     * This prevents infinite polling attempts on orphaned faxes and alerts administrators via logs:</p>
     * <pre>
     * ERROR: Could not find faxConfig for fax id 123 with fax_line +16045551234 - marking as ERROR.
     *        Has the fax account been deleted?
     * </pre>
     *
     * <p><strong>Inactive Account Handling:</strong></p>
     * <p>Faxes from inactive accounts (FaxConfig.active=false) are skipped silently. This allows
     * temporary account suspension without marking all in-progress faxes as ERROR. When account is
     * reactivated, status polling resumes automatically.</p>
     *
     * <p><strong>Provider API Calls:</strong></p>
     * <p>For each in-progress fax, the service makes one API call to the provider:
     * <ul>
     *   <li><strong>SRFax:</strong> Get_FaxStatus with sFaxDetailsID parameter</li>
     * </ul>
     * Provider responses include status code (e.g., "Success", "Failed") and human-readable
     * message (e.g., "Delivered to recipient", "Busy - will retry").</p>
     *
     * <p><strong>Status Update Strategy:</strong></p>
     * <p>Both FaxJob fields are updated from provider response:</p>
     * <ul>
     *   <li><strong>status (enum):</strong> Machine-readable state (SENT, ERROR, COMPLETE, UNKNOWN)</li>
     *   <li><strong>statusString:</strong> Human-readable message for UI display</li>
     * </ul>
     * <p>Example provider responses:</p>
     * <pre>
     * Status: COMPLETE,   statusString: "Delivered to recipient"
     * Status: ERROR,      statusString: "Invalid fax number"
     * Status: SENT,       statusString: "Queued - awaiting delivery confirmation"
     * </pre>
     *
     * <p><strong>Error Handling:</strong></p>
     * <ul>
     *   <li><strong>FaxProviderException:</strong> Provider communication failures are logged at
     *       ERROR level but do NOT stop processing. The failing fax status remains unchanged,
     *       allowing retry on next poll.</li>
     *   <li><strong>Continue-on-Error:</strong> One failing fax does not block status updates for
     *       remaining faxes in the queue. This ensures maximum status synchronization even when
     *       individual providers are experiencing issues.</li>
     *   <li><strong>No Retry Limit:</strong> Failed status checks do not increment retry counters.
     *       Polling continues on every scheduled run until fax reaches terminal state or is
     *       manually marked complete.</li>
     * </ul>
     *
     * <p><strong>Concurrency Considerations:</strong></p>
     * <p>This method is designed to be called from a single-threaded scheduler ({@link FaxSchedulerJob}).
     * If invoked concurrently from multiple threads/nodes, race conditions may occur during
     * status updates. For distributed deployments, ensure only one instance polls status at
     * a time, or implement optimistic locking on FaxJob.</p>
     *
     * <p><strong>Performance Monitoring:</strong></p>
     * <p>Monitor these log messages to detect performance issues:</p>
     * <ul>
     *   <li>"CHECKING STATUS OF N FAXES" - High N may indicate status not transitioning to terminal state</li>
     *   <li>Excessive FaxProviderException errors - May indicate provider API issues or rate limiting</li>
     *   <li>Orphaned fax errors - Indicates improper FaxConfig deletion workflow</li>
     * </ul>
     *
     * <p>This method is typically invoked by {@link FaxSchedulerJob} at the configured poll interval
     * (default: 60 seconds, configurable via faxPollInterval property), but can also be triggered
     * manually via admin UI for immediate status refresh.</p>
     *
     * @see FaxJob.STATUS
     * @see FaxJobDao#getInprogressFaxesByJobId
     * @see FaxConfigDao#getConfigByNumber
     * @see FaxProviderClient#fetchFaxStatus
     * @since 2014-08-29
     */
    public void updateStatus() {

        List<FaxJob> faxJobList = faxJobDao.getInprogressFaxesByJobId();

        log.info("CHECKING STATUS OF {} FAXES", faxJobList.size());

        Map<String, Optional<FaxConfig>> configCache = new HashMap<>();
        Set<String> blockedLines = null;

        for (FaxJob faxJob : faxJobList) {
            try {
                String faxLine = faxJob.getFax_line();
                Optional<FaxConfig> cachedConfig = configCache.get(faxLine);
                FaxConfig faxConfig;
                if (cachedConfig != null) {
                    faxConfig = cachedConfig.orElse(null);
                } else {
                    // Only memoize after DAO succeeds so transient DB failures are not cached for the sweep.
                    faxConfig = faxConfigDao.getConfigByNumber(faxLine);
                    configCache.put(faxLine, Optional.ofNullable(faxConfig));
                }

                if (faxConfig == null) {
                    // Ownership can become ambiguous between the sweep and this lookup.
                    if (blockedLines == null) {
                        blockedLines = FaxRouting.blockedLines(faxConfigDao.findAll(null, null));
                    }
                    if (FaxRouting.isBlocked(blockedLines, faxLine)) {
                        continue;
                    }
                    log.error("Could not find faxConfig for fax id {} with fax_line {} - marking as ERROR. Has the fax account been deleted?",
                            faxJob.getId(), faxLine);
                    faxJob.setStatus(FaxJob.STATUS.ERROR);
                    faxJob.setStatusString("Fax account configuration was deleted - cannot check status");
                    faxJobDao.merge(faxJob);
                    continue;
                }

                if (FaxRouting.supported(faxConfig) && faxConfig.isActive()) {
                    if (!FaxRouting.matchesSender(faxConfig.getFaxUser(), faxJob)) {
                        // Preserve the in-progress state for polling if the original account is restored.
                        continue;
                    }
                    try {
                        FaxProviderClient providerClient = faxProviderClientFactory.getClient(faxConfig);
                        FaxJob faxJobUpdated = providerClient.fetchFaxStatus(faxConfig, faxJob);
                        if (FaxJob.STATUS.UNKNOWN.equals(faxJobUpdated.getStatus())) {
                            // An unrecognized/missing provider status is transient response noise, not a
                            // delivery state. Persisting UNKNOWN would permanently drop the job out of
                            // getInprogressFaxesByJobId (which selects only SENT/WAITING), ending status
                            // tracking after a single malformed response. Keep the current in-progress
                            // status so the job is re-polled next cycle.
                            log.warn("Provider returned unrecognized status for fax id {} - keeping status {} for re-poll",
                                    faxJob.getId(), faxJob.getStatus());
                            continue;
                        }
                        FaxJob.STATUS newStatus = faxJobUpdated.getStatus();
                        String newStatusString = faxJobUpdated.getStatusString();
                        if (Objects.equals(faxJob.getStatus(), newStatus)
                                && Objects.equals(faxJob.getStatusString(), newStatusString)) {
                            log.debug("Fax job id {} status unchanged ({}) - skipping merge",
                                    faxJob.getJobId(), faxJob.getStatus());
                            continue;
                        }
                        faxJob.setStatus(newStatus);
                        faxJob.setStatusString(newStatusString);
                        log.info("UPDATED FAX JOB ID {} WITH STATUS {}", faxJob.getJobId(), faxJob.getStatus());
                        try {
                            faxJobDao.merge(faxJob);
                        } catch (RuntimeException mergeEx) {
                            log.error("CRITICAL: Failed to persist status update for fax id {} - "
                                    + "provider reports {} but database still shows old status (type={})",
                                    faxJob.getId(), faxJob.getStatus(), mergeEx.getClass().getSimpleName());
                        }
                    } catch (FaxProviderException e) {
                        log.error("Failed to update fax status for fax id {} (HTTP {}, type={})",
                                faxJob.getId(), e.getHttpStatus(), e.getClass().getSimpleName());
                        if (Objects.equals(faxJob.getStatusString(), STATUS_CHECK_FAILED_MESSAGE)) {
                            continue;
                        }
                        // Replace rather than append to prevent unbounded growth on prolonged failures
                        faxJob.setStatusString(STATUS_CHECK_FAILED_MESSAGE);
                        try {
                            faxJobDao.merge(faxJob);
                        } catch (RuntimeException mergeEx) {
                            log.error("CRITICAL: Failed to persist error status for fax id {} - "
                                    + "status string update may be lost ({})",
                                    faxJob.getId(), mergeEx.getClass().getSimpleName());
                        }
                    }
                } else {
                    log.debug("Skipping status update for fax id {} - account {} is inactive",
                            faxJob.getId(), faxLine);
                }
            } catch (IllegalStateException e) {
                log.error("Credential decryption failed for fax id {} - re-enter password in "
                        + "Administration > Faxes > Configure Fax. Skipping this fax ({}).",
                        faxJob.getId(), e.getClass().getSimpleName());
            } catch (RuntimeException e) {
                log.error("Unexpected error updating status for fax id {} - continuing with remaining faxes ({})",
                        faxJob.getId(), e.getClass().getSimpleName());
            }
        }
    }

}
