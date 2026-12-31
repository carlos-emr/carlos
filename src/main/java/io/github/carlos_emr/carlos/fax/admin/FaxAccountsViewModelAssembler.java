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
 *
 * Modifications by CARLOS Contributors, 2026.
 * Split off from ConfigureFaxController.java.
 */
package io.github.carlos_emr.carlos.fax.admin;

import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.QueueDao;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.fax.core.FaxImporter;
import io.github.carlos_emr.carlos.fax.provider.FaxRouting;
import io.github.carlos_emr.carlos.fax.provider.SRFaxProviderClient;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Collects what the page "Configure Fax" shows.
 *
 * @since 2026-12-31
 */
@Service
public class FaxAccountsViewModelAssembler {

    private static final int NEW_ACCOUNT = -1;

    private final SecurityInfoManager rights;
    private final FaxManager faxes;
    private final FaxImporter importer;
    private final QueueDao queues;

    public FaxAccountsViewModelAssembler(SecurityInfoManager rights, FaxManager faxes, FaxImporter importer,
            QueueDao queues) {
        this.rights = rights;
        this.faxes = faxes;
        this.importer = importer;
        this.queues = queues;
    }

    /**
     * @param chosen the account to edit, -1 for a new one, {@code null} for the first one
     * @return empty if there is no such account
     */
    public Optional<FaxAccountsViewModel> assemble(LoggedInInfo user, Integer chosen) {
        List<FaxConfig> all = faxes.getFaxConfigurationAccounts(user);
        List<FaxConfig> usable = FaxRouting.supportedAccounts(all);
        FaxConfig account = usable.stream().filter(one -> chosen == null || chosen.equals(one.getId())).findFirst()
                .orElse(null);
        if (account == null && chosen != null && chosen != NEW_ACCOUNT) {
            return Optional.empty();
        }
        return Optional.of(new FaxAccountsViewModel(
                usable.stream().map(one -> new FaxAccountsViewModel.Choice(one.getId(), one.getAccountName(),
                        one.getFaxNumber())).toList(),
                fields(account), failures(usable), importer.blockedAccounts(all),
                SRFaxProviderClient.DEFAULT_SRFAX_API_URL,
                rights.hasPrivilege(user, "_admin.fax.restart", "r", null)));
    }

    private FaxAccountsViewModel.Account fields(FaxConfig account) {
        Map<Integer, String> names = queues.getHashMapOfQueues();
        if (account == null) {
            int queue = firstOf(names);
            return new FaxAccountsViewModel.Account(NEW_ACCOUNT, "", "", "", "", "", queue, nameOf(queue, names), false,
                    false);
        }
        int queue = account.getQueue() != null && account.getQueue() > 0 ? account.getQueue() : firstOf(names);
        return new FaxAccountsViewModel.Account(account.getId(), account.getFaxUser(),
                FaxPasswordMask.maskPasswordForDisplay(account.getFaxPasswd()), account.getFaxNumber(),
                account.getSenderEmail(), account.getAccountName(), queue, nameOf(queue, names), account.isActive(),
                account.isDownload());
    }

    /** Usually the queue "default", which has the number 1. */
    private static int firstOf(Map<Integer, String> queues) {
        return queues.isEmpty() ? 1 : queues.keySet().iterator().next();
    }

    private static String nameOf(int queue, Map<Integer, String> queues) {
        return queues.getOrDefault(queue, "default");
    }

    private List<FaxAccountsViewModel.Failure> failures(List<FaxConfig> usable) {
        Map<Integer, FaxImporter.PollingFailure> failing = importer.getPollingFailures();
        return usable.stream()
                .filter(account -> account.isActive() && account.isDownload() && failing.containsKey(account.getId()))
                .map(account -> failure(account, failing.get(account.getId()))).toList();
    }

    private static FaxAccountsViewModel.Failure failure(FaxConfig account, FaxImporter.PollingFailure failure) {
        return new FaxAccountsViewModel.Failure(account.getId(),
                StringUtils.firstNonBlank(account.getAccountName(), account.getFaxUser(), account.getId().toString()),
                failure.attempts(), Date.from(failure.firstFailure()), Date.from(failure.nextRetry()));
    }
}
