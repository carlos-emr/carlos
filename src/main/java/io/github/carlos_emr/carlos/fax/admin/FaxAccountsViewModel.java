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

import io.github.carlos_emr.carlos.fax.core.FaxImporter;

/**
 * What the page "Configure Fax" shows.
 *
 * @param accounts the SRFax accounts to choose from
 * @param account  the fields of the chosen one, or those of a new one
 * @param failures active accounts whose received faxes cannot be fetched at present
 * @param retired  accounts that can no longer be used and have to be sorted out by hand
 * @param apiUrl   where SRFax is asked
 * @param maySeeScheduler whether the user sees the state of the scheduler and can restart it
 * @since 2026-12-31
 */
public record FaxAccountsViewModel(List<Choice> accounts, Account account, List<Failure> failures,
        List<FaxImporter.BlockedAccount> retired, String apiUrl, boolean maySeeScheduler) {

    public FaxAccountsViewModel {
        accounts = List.copyOf(accounts);
        failures = List.copyOf(failures);
        retired = List.copyOf(retired);
    }

    public record Choice(int id, String name, String faxNumber) {
    }

    /**
     * @param id       -1 for a new account
     * @param password stars if a password is stored, never the password
     */
    public record Account(int id, String faxUser, String password, String faxNumber, String senderEmail, String name,
            int queue, String queueName, boolean active, boolean download) {
    }

    /** @param account its name, or what else it is known by */
    public record Failure(int accountId, String account, int attempts, Date since, Date nextRetry) {
    }
}
