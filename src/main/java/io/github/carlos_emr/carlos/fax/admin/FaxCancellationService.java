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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Split off from ManageFaxesController.java.
 */
package io.github.carlos_emr.carlos.fax.admin;

import java.util.Optional;

import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.dao.FaxJobDao;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.fax.provider.FaxProviderClientFactory;
import io.github.carlos_emr.carlos.fax.provider.FaxProviderException;
import io.github.carlos_emr.carlos.fax.provider.FaxRouting;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Takes a queued fax back. One that the provider has is taken back there, and what is stored is the answer of the provider,
 * also if that is "already sent". No transaction waits for the provider.
 *
 * @since 2026-12-31
 */
@Service
public class FaxCancellationService {

    private static final Logger LOGGER = MiscUtils.getLogger();

    private final FaxJobDao faxes;
    private final FaxConfigDao accounts;
    private final FaxProviderClientFactory providers;
    private final FaxJobPersister persister;

    public FaxCancellationService(FaxJobDao faxes, FaxConfigDao accounts, FaxProviderClientFactory providers,
            FaxJobPersister persister) {
        this.faxes = faxes;
        this.accounts = accounts;
        this.providers = providers;
        this.persister = persister;
    }

    /** Takes back a fax that waits on the line of a retired account, and nothing else. */
    public FaxQueueAnswerDto cancelLocally(int id) {
        boolean cancelled = faxes.cancelBlockedWaitingJob(id);
        LOGGER.info("Local cancellation of the blocked fax {}: {}", id, cancelled);
        return new FaxQueueAnswerDto(cancelled, cancelled ? FaxJobDao.LOCAL_CANCELLATION_MESSAGE : null, null);
    }

    /** @return empty if there is no such fax */
    public Optional<FaxQueueAnswerDto> cancel(int id) {
        return Optional.ofNullable(faxes.find(id)).map(this::cancel);
    }

    private FaxQueueAnswerDto cancel(FaxJob fax) {
        FaxConfig account = accounts.getConfigByNumber(fax.getFax_line());
        if (account == null) {
            LOGGER.error("There is no account for the line of the fax {}. Has the fax number changed?", fax.getId());
            return FaxQueueAnswerDto.refused(null);
        }
        if (!FaxRouting.supported(account)) {
            return FaxQueueAnswerDto.refused(
                    "Fax account disabled. Verify delivery and cancellation manually before migration.");
        }
        boolean waiting = fax.getStatus() == FaxJob.STATUS.WAITING;
        if (!account.isActive() || !waiting && fax.getStatus() != FaxJob.STATUS.SENT) {
            LOGGER.info("The fax {} cannot be cancelled in the status {}", fax.getId(), fax.getStatus());
            return FaxQueueAnswerDto.refused(null);
        }
        if (fax.getJobId() == null) {
            // The sender may have taken the fax since it was read above. The DAO looks again under a lock.
            return new FaxQueueAnswerDto(waiting && faxes.cancelWaiting(fax.getId(), fax.getFax_line()), null, null);
        }
        if (!FaxRouting.matchesSender(account.getFaxUser(), fax)) {
            return FaxQueueAnswerDto.refused(
                    "Sending account changed or missing. Verify cancellation with the original account.");
        }
        return cancelAtProvider(account, fax);
    }

    private FaxQueueAnswerDto cancelAtProvider(FaxConfig account, FaxJob fax) {
        try {
            FaxJob answer = providers.getClient(account).cancelFax(account, fax);
            String text = persister.storeAnswer(fax.getId(), answer.getStatus(), answer.getStatusString());
            return new FaxQueueAnswerDto(answer.getStatus() == FaxJob.STATUS.CANCELLED, text, null);
        } catch (FaxProviderException failure) {
            // The text of the failure can name a file or repeat an answer of the provider.
            LOGGER.error("Provider cancel could not be confirmed for the fax {} (HTTP {}, {})", fax.getId(),
                    failure.getHttpStatus(), failure.getClass().getSimpleName());
            return FaxQueueAnswerDto.refused(
                    "Unable to confirm fax cancellation. Check the fax status before retrying.");
        }
    }
}
