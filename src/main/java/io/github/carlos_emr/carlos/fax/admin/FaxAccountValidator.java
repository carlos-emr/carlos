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

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.fax.provider.FaxDestination;
import io.github.carlos_emr.carlos.fax.provider.FaxNumberRefusedException;
import io.github.carlos_emr.carlos.fax.provider.FaxRouting;
import io.github.carlos_emr.carlos.phone.PhoneNumber;
import io.github.carlos_emr.carlos.utility.LocaleUtils;

/**
 * Checks the accounts of one form against the stored ones and against each other. Made for one form: it remembers the lines
 * and the inboxes that the form has named so far.
 *
 * @since 2026-12-31
 */
final class FaxAccountValidator {

    /**
     * An account that may be saved.
     *
     * @param stored the account that is changed, {@code null} for a new one
     * @param line   the fax number as it is stored
     */
    record Checked(FaxAccountsForm.Account entered, FaxConfig stored, String line) {
    }

    private final List<FaxConfig> storedAccounts;
    private final Locale language;
    private final Set<String> blockedLines;
    private final Set<String> namedLines = new HashSet<>();
    private final Set<String> namedInboxes = new HashSet<>();

    FaxAccountValidator(List<FaxConfig> storedAccounts, Locale language) {
        this.storedAccounts = storedAccounts;
        this.language = language;
        this.blockedLines = FaxRouting.blockedLines(storedAccounts);
    }

    /** @throws FaxAccountRefusedException with the first thing that is wrong */
    List<Checked> check(FaxAccountsForm form) {
        form.requireSrfax();
        return form.accounts().stream().map(this::check).toList();
    }

    private Checked check(FaxAccountsForm.Account entered) {
        int id = accountNo(entered.id());
        checkFields(entered, id);
        FaxConfig stored = stored(id);
        boolean isSameAccount = stored != null
                && StringUtils.equals(StringUtils.trim(stored.getFaxUser()), entered.faxUser().trim());
        if (!isSameAccount && (StringUtils.isBlank(entered.faxPassword()) || keepsPassword(entered.faxPassword()))) {
            throw new FaxAccountRefusedException("Re-enter the password for the selected fax account before saving.");
        }
        String line = line(entered.faxNumber(), isSameAccount ? stored.getFaxNumber() : null);
        checkLine(line, stored);
        checkInbox(entered, stored);
        return new Checked(entered, stored, line);
    }

    private static int accountNo(String id) {
        try {
            return Integer.parseInt(id);
        } catch (NumberFormatException _) {
            throw new FaxAccountRefusedException("Invalid fax configuration id.");
        }
    }

    private void checkFields(FaxAccountsForm.Account entered, int id) {
        require(StringUtils.isNotBlank(entered.faxUser()), "SRFax account number is required.");
        require(isSrfaxAccountNumber(entered.faxUser()),
                LocaleUtils.getMessage(language, "admin.configureFax.test.accountNumberNotNumeric"));
        require(StringUtils.isNotBlank(entered.faxNumber()), "Your SRFax fax number is required.");
        require(StringUtils.isNotBlank(entered.senderEmail()), "Sender email is required.");
        require(StringUtils.isNotBlank(entered.inboxQueue()), "Inbox queue is required.");
        require(isNumber(entered.inboxQueue()), "Inbox queue must be a numeric value.");
        require(entered.senderEmail().contains("@"),
                "Sender email must be a valid email address (for example, you@clinic.example).");
        require(id > 0 || StringUtils.isNotBlank(entered.faxPassword()),
                "SRFax password is required for a new SRFax account.");
    }

    private FaxConfig stored(int id) {
        if (id <= 0) {
            return null;
        }
        FaxConfig stored = storedAccounts.stream().filter(account -> Objects.equals(account.getId(), id)).findFirst()
                .orElseThrow(() -> new FaxAccountRefusedException("The fax account changed. Reload the page."));
        require(FaxRouting.supported(stored), FaxConnectionTestService.RETIRED_ACCOUNT);
        return stored;
    }

    /**
     * The line as it is stored. A line of ten digits that is not changed stays as it is, even if today's rules for a number
     * would refuse it: other fields of the same account can then still be changed.
     */
    private static String line(String entered, String storedLine) {
        return entered.equals(storedLine) && entered.matches("[0-9]{10}") ? entered : normalizeFaxNumber(entered);
    }

    private void checkLine(String line, FaxConfig stored) {
        require(!FaxRouting.isBlocked(blockedLines, line),
                "This line has a disabled fax account. Reconcile its queue and inbox before reuse.");
        require(namedLines.add(line)
                        && storedAccounts.stream().noneMatch(owner -> owner != stored && FaxRouting.ownsLine(owner, line)),
                "Fax line already assigned to another account.");
    }

    /** SRFax gives a received fax to the first who asks for it, so only one account may ask for an inbox. */
    private void checkInbox(FaxAccountsForm.Account entered, FaxConfig stored) {
        String inbox = entered.faxUser().trim();
        require(!entered.active() || !entered.download()
                        || namedInboxes.add(inbox) && storedAccounts.stream()
                                .noneMatch(owner -> owner != stored && FaxRouting.downloadsInbox(owner, inbox)),
                "Fax inbox already assigned to another downloader.");
    }

    private static void require(boolean isRight, String message) {
        if (!isRight) {
            throw new FaxAccountRefusedException(message);
        }
    }

    private static boolean isNumber(String text) {
        try {
            Integer.parseInt(text);
            return true;
        } catch (NumberFormatException _) {
            return false;
        }
    }

    /** SRFax knows its accounts by a number. The usual mistake is the e-mail address with which one signs in there. */
    static boolean isSrfaxAccountNumber(String value) {
        return value != null && value.trim().matches("\\d+");
    }

    /** Whether the password field still shows the stars that stand for the stored password. */
    static boolean keepsPassword(String password) {
        return FaxPasswordMask.PASSWORD_MASK_SENTINEL.equals(password);
    }

    /** @return ten digits of a North American number without an extension */
    static String normalizeFaxNumber(String entered) {
        try {
            PhoneNumber number = FaxDestination.readTyped(entered);
            if (!number.areaCode().isEmpty() && number.extension().isEmpty()) {
                return number.dialDigits();
            }
        } catch (FaxNumberRefusedException _) {
            // The page has one text for every number that is no fax line.
        }
        throw new FaxAccountRefusedException("Fax number must be a 10-digit North American number.");
    }
}
