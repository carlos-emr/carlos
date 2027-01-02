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
import java.util.stream.Stream;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.fax.provider.FaxRouting;
import io.github.carlos_emr.carlos.fax.provider.SRFaxProviderClient;

/**
 * Stores the accounts of "Configure Fax", all of them or none.
 *
 * @since 2026-12-31
 */
@Service
public class FaxAccountPersister {

    /**
     * @param accountIds the accounts of the form
     * @param anyActive  whether an account is active now, one that the form did not name included
     */
    public record Stored(List<Integer> accountIds, boolean anyActive) {
    }

    private final FaxConfigDao accounts;

    public FaxAccountPersister(FaxConfigDao accounts) {
        this.accounts = accounts;
    }

    /**
     * Nothing is changed before the whole form is checked. An account that the form does not name stays as it is: the page
     * shows one account, and a clinic can have others, retired ones among them (issue #6934).
     *
     * @throws FaxAccountRefusedException with the reason for the user
     */
    @Transactional
    public Stored store(FaxAccountsForm form, Locale language) {
        List<FaxConfig> before = accounts.findAll(null, null);
        List<FaxConfig> saved = new ArrayList<>();
        for (FaxAccountValidator.Checked checked : new FaxAccountValidator(before, language).check(form)) {
            FaxConfig account = checked.stored() == null ? new FaxConfig() : checked.stored();
            enter(checked, account);
            saved.add(account);
        }
        saved.forEach(accounts::saveEntity);
        boolean anyActive = Stream.concat(saved.stream(), FaxRouting.supportedAccounts(before).stream())
                .anyMatch(FaxConfig::isActive);
        return new Stored(saved.stream().map(FaxConfig::getId).toList(), anyActive);
    }

    private static void enter(FaxAccountValidator.Checked checked, FaxConfig account) {
        FaxAccountsForm.Account entered = checked.entered();
        account.setProviderType(FaxConfig.ProviderType.SRFAX);
        account.setUrl(SRFaxProviderClient.DEFAULT_SRFAX_API_URL);
        account.setFaxUser(entered.faxUser().trim());
        if (StringUtils.isNotBlank(entered.faxPassword())
                && !FaxAccountValidator.keepsPassword(entered.faxPassword())) {
            account.setFaxPasswd(entered.faxPassword().trim());
        }
        account.setFaxNumber(checked.line());
        account.setSenderEmail(entered.senderEmail());
        account.setQueue(Integer.valueOf(entered.inboxQueue()));
        account.setAccountName(entered.accountName());
        account.setActive(entered.active());
        account.setDownload(entered.download());
    }
}
