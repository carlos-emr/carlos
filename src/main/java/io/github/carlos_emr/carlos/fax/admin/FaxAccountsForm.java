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
import java.util.stream.Stream;

import org.apache.commons.lang3.StringUtils;

/**
 * The fields of "Configure Fax". The page sends one account. Each field is a list, because a program may send several
 * accounts: the values with the same position belong together.
 *
 * @param id           -1 for a new account
 * @param faxUser      the number of the account at SRFax, not the address of its user
 * @param faxPassword  the new password, or the stars that keep the stored one
 * @param providerType only {@code SRFAX}
 * @param faxUrl       this one, {@code siteUser} and {@code sitePasswd} belong to a relay that CARLOS no longer uses. An old
 *                     page that still sends them is told so
 * @since 2026-12-31
 */
public record FaxAccountsForm(List<String> id, List<String> faxUser, List<String> faxPassword, List<String> inboxQueue,
        List<String> activeState, List<String> faxNumber, List<String> senderEmail, List<String> accountName,
        List<String> downloadState, List<String> providerType, String faxUrl, String siteUser, String sitePasswd) {

    /** One account as it was entered. */
    record Account(String id, String faxUser, String faxPassword, String inboxQueue, boolean active, String faxNumber,
            String senderEmail, String accountName, boolean download) {

        /** Names no value: it carries a password. */
        @Override
        public String toString() {
            return "Account";
        }
    }

    /**
     * The accounts that carry a number. No account at all is an incomplete form and never means that the stored ones are to
     * be deleted.
     *
     * @throws FaxAccountRefusedException if a field is missing or no account is named
     */
    List<Account> accounts() {
        if (id == null) {
            throw new FaxAccountRefusedException(MISSING_ACCOUNT);
        }
        int count = id.size();
        if (Stream.of(listOf(faxUser), listOf(faxNumber), listOf(senderEmail), listOf(accountName), listOf(inboxQueue),
                listOf(activeState), listOf(downloadState)).anyMatch(values -> values.size() < count)) {
            throw new FaxAccountRefusedException("Form submission is incomplete — some account fields are missing. "
                    + "Please reload the page and try again.");
        }
        List<Account> accounts = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            if (StringUtils.isNotBlank(id.get(i))) {
                accounts.add(new Account(id.get(i), faxUser.get(i), i < listOf(faxPassword).size() ? faxPassword.get(i) : null,
                        inboxQueue.get(i), Boolean.parseBoolean(activeState.get(i)), faxNumber.get(i), senderEmail.get(i),
                        accountName.get(i), Boolean.parseBoolean(downloadState.get(i))));
            }
        }
        if (accounts.isEmpty()) {
            throw new FaxAccountRefusedException(MISSING_ACCOUNT);
        }
        return accounts;
    }

    /** @throws FaxAccountRefusedException if the form names another provider or a relay */
    void requireSrfax() {
        requireSrfax(listOf(providerType), faxUrl, siteUser, sitePasswd);
    }

    static void requireSrfax(List<String> providerTypes, String... relayFields) {
        if (!providerTypes.stream().allMatch("SRFAX"::equals)) {
            throw new FaxAccountRefusedException("Invalid provider type. Only SRFax is supported.");
        }
        if (Stream.of(relayFields).anyMatch(StringUtils::isNotBlank)) {
            throw new FaxAccountRefusedException("Relay settings are no longer supported. Reload Configure Fax.");
        }
    }

    private static List<String> listOf(List<String> values) {
        return values == null ? List.of() : values;
    }

    /** Names no value: it carries passwords. */
    @Override
    public String toString() {
        return "FaxAccountsForm";
    }

    private static final String MISSING_ACCOUNT = "Form submission is incomplete — the fax account is missing. "
            + "Please reload the page and try again.";
}
