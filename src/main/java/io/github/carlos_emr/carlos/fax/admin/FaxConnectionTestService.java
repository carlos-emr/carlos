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

import java.text.MessageFormat;
import java.util.Locale;
import java.util.Objects;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.fax.core.FaxImporter;
import io.github.carlos_emr.carlos.fax.provider.FaxProviderClientFactory;
import io.github.carlos_emr.carlos.fax.provider.FaxProviderException;
import io.github.carlos_emr.carlos.fax.provider.FaxRouting;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Asks SRFax whether it accepts an account number and a password, by reading the list of received faxes. The values come from
 * the form, so they can be tried before they are saved. Neither the answer nor the log carries them.
 *
 * @since 2026-12-31
 */
@Service
public class FaxConnectionTestService {

    static final String RETIRED_ACCOUNT = "This account is disabled and requires manual migration.";

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final String TEXTS = "admin.configureFax.test.";

    private final FaxConfigDao accounts;
    private final FaxProviderClientFactory providers;
    private final FaxImporter importer;

    public FaxConnectionTestService(FaxConfigDao accounts, FaxProviderClientFactory providers, FaxImporter importer) {
        this.accounts = accounts;
        this.providers = providers;
        this.importer = importer;
    }

    public FaxSettingsAnswerDto test(FaxConnectionTestForm form, Locale language) {
        Integer accountId = accountId(form.id());
        try (FaxImporter.PollingBackoffProbe waiting = beginProbe(accountId)) {
            String refusal = refusal(form);
            if (refusal != null) {
                return FaxSettingsAnswerDto.refused(LocaleUtils.getMessage(language, TEXTS + refusal));
            }
            FaxConfig entered = entered(form, accountId);
            if (StringUtils.isBlank(entered.getFaxPasswd())) {
                return FaxSettingsAnswerDto.refused(LocaleUtils.getMessage(language, TEXTS + "missingCredential"));
            }
            providers.getClient(entered).verifyConnection(entered);
            pollAgain(accountId, entered, waiting);
            return FaxSettingsAnswerDto.done(LocaleUtils.getMessage(language, TEXTS + "success"));
        } catch (FaxAccountRefusedException refused) {
            LOGGER.warn("The test of a fax account was refused");
            return failed(language, refused.getMessage());
        } catch (FaxProviderException failure) {
            LOGGER.warn("The test of a fax account failed (HTTP {}){}", failure.getHttpStatus(),
                    LogSafe.exceptionTrace(failure));
            return failed(language, failure.getHttpStatus() > 0 ? "Provider HTTP " + failure.getHttpStatus()
                    : "Unable to verify the provider connection; check the account configuration");
        } catch (RuntimeException failure) {
            LOGGER.error("The test of a fax account failed unexpectedly{}", LogSafe.exceptionTrace(failure));
            return FaxSettingsAnswerDto.refused(LocaleUtils.getMessage(language, TEXTS + "unexpected"));
        }
    }

    /** @return the key of the text for what is missing in the form, or {@code null} */
    private static String refusal(FaxConnectionTestForm form) {
        if (StringUtils.isBlank(form.faxUser())) {
            return "missingAccountNumber";
        }
        form.requireSrfax();
        if (!FaxAccountValidator.isSrfaxAccountNumber(form.faxUser())) {
            return "accountNumberNotNumeric";
        }
        return StringUtils.isBlank(form.faxPassword()) ? "missingCredential" : null;
    }

    /** The account to try. It has no password if the form keeps the stored one and there is none for this number. */
    private FaxConfig entered(FaxConnectionTestForm form, Integer accountId) {
        FaxConfig stored = accountId == null ? null : accounts.find(accountId.intValue());
        if (stored != null && !FaxRouting.supported(stored)) {
            throw new FaxAccountRefusedException(RETIRED_ACCOUNT);
        }
        String accountNumber = form.faxUser().trim();
        FaxConfig entered = new FaxConfig();
        entered.setProviderType(FaxConfig.ProviderType.SRFAX);
        entered.setFaxUser(accountNumber);
        if (!FaxAccountValidator.keepsPassword(form.faxPassword())) {
            entered.setFaxPasswd(form.faxPassword().trim());
        } else if (stored != null && accountNumber.equals(StringUtils.trim(stored.getFaxUser()))) {
            entered.setFaxPasswd(stored.getFaxPasswd());
        }
        return entered;
    }

    private static FaxSettingsAnswerDto failed(Locale language, String reason) {
        return FaxSettingsAnswerDto.refused(
                new MessageFormat(LocaleUtils.getMessage(language, TEXTS + "failed"), language).format(new Object[] {reason}));
    }

    /** @return {@code null} for a new account */
    private static Integer accountId(String id) {
        try {
            int number = Integer.parseInt(StringUtils.trimToEmpty(id));
            return number > 0 ? number : null;
        } catch (NumberFormatException _) {
            return null;
        }
    }

    private FaxImporter.PollingBackoffProbe beginProbe(Integer accountId) {
        if (accountId == null) {
            return null;
        }
        try {
            return importer.beginPollingBackoffProbe(accountId);
        } catch (RuntimeException failure) {
            LOGGER.warn("The next poll of a fax account cannot be looked up{}", LogSafe.exceptionTrace(failure));
            return null;
        }
    }

    /** After failures an account waits for its next poll. It need not wait once its stored number and password are right. */
    private void pollAgain(Integer accountId, FaxConfig tried, FaxImporter.PollingBackoffProbe waiting) {
        if (waiting == null) {
            return;
        }
        try {
            FaxConfig stored = accounts.find(accountId.intValue());
            if (stored != null && stored.getProviderType() == tried.getProviderType()
                    && Objects.equals(stored.getFaxUser(), tried.getFaxUser())
                    && Objects.equals(stored.getFaxPasswd(), tried.getFaxPasswd())) {
                waiting.resetIfCurrent();
            }
        } catch (RuntimeException failure) {
            LOGGER.warn("The next poll of a fax account cannot be moved forward{}", LogSafe.exceptionTrace(failure));
        }
    }
}
