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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.fax.core.FaxImporter;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Saves the accounts of "Configure Fax" and then lets the server use them: it forgets the failures of the old settings, and
 * the scheduler runs if an account is active. Whatever goes wrong there, the accounts are saved, and the answer says so.
 *
 * @since 2026-12-31
 */
@Service
public class FaxAccountSettingsService {

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final String NOT_SAVED = "There was a problem saving your configuration. Check the logs for details.";

    private final FaxAccountPersister accounts;
    private final FaxImporter importer;
    private final FaxManager faxes;

    public FaxAccountSettingsService(FaxAccountPersister accounts, FaxImporter importer, FaxManager faxes) {
        this.accounts = accounts;
        this.importer = importer;
        this.faxes = faxes;
    }

    public FaxSettingsAnswerDto save(LoggedInInfo user, FaxAccountsForm form, Locale language) {
        FaxAccountPersister.Stored stored;
        try {
            stored = accounts.store(form, language);
        } catch (FaxAccountRefusedException refused) {
            LOGGER.warn("The fax accounts of a form were refused");
            return FaxSettingsAnswerDto.refused(refused.getMessage());
        } catch (RuntimeException failure) {
            LOGGER.error("The fax accounts cannot be saved{}", LogSafe.exceptionTrace(failure));
            return FaxSettingsAnswerDto.refused(NOT_SAVED);
        }
        String warning = forgetFailures(stored.accountIds());
        String message = stored.anyActive() && !startScheduler(user)
                ? "Configuration saved, but fax scheduler failed to start. Use the Restart button to start it manually."
                : "Configuration saved!";
        return new FaxSettingsAnswerDto(true, stored.accountIds().size() == 1 ? stored.accountIds().getFirst() : null,
                message + warning);
    }

    /** After failures an account waits longer and longer for its next poll. With new settings it need not wait. */
    private String forgetFailures(List<Integer> accountIds) {
        List<Integer> failed = new ArrayList<>();
        for (Integer account : accountIds) {
            try {
                importer.resetPollingBackoff(account);
            } catch (RuntimeException failure) {
                failed.add(account);
                LOGGER.warn("The next poll of fax account {} cannot be moved forward{}", account,
                        LogSafe.exceptionTrace(failure));
            }
        }
        return failed.isEmpty() ? "" : " Fax polling retry reset failed for account IDs " + failed + ".";
    }

    private boolean startScheduler(LoggedInInfo user) {
        try {
            faxes.startFaxSchedulerIfNotRunning(user);
            return true;
        } catch (RuntimeException failure) {
            LOGGER.error("The fax scheduler cannot be started after the accounts were saved{}",
                    LogSafe.exceptionTrace(failure));
            return false;
        }
    }
}
