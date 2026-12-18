/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.fax.provider;

import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.commn.model.FaxJob;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/** Old jobs identify their account by line alone. A legacy line must never switch transports. */
public final class FaxRouting {
    private FaxRouting() {}

    public static boolean supported(FaxConfig account) {
        return account != null && account.getProviderType() == FaxConfig.ProviderType.SRFAX;
    }

    /** A line can change hands. Provider job IDs belong to the original sending account. */
    public static boolean matchesSender(String accountUser, FaxJob job) {
        return accountUser != null && !accountUser.isBlank() && accountUser.equals(job.getUser());
    }

    /** Old databases and job rows may store either domestic form or a formatted legacy string. */
    public static Set<String> storedForms(String line) {
        if (line == null || line.isBlank()) return Set.of();
        String number = FaxDestination.accountNumber(line);
        if (number == null) return Set.of(line);
        Set<String> forms = new HashSet<>();
        forms.add(number);
        forms.add("1" + number);
        forms.add(line);
        String trimmed = line.trim();
        if (!trimmed.isEmpty()) forms.add(trimmed);
        return Set.copyOf(forms);
    }

    /** Reserve inactive retired lines too. Jobs cannot distinguish two accounts on the same line. */
    public static Set<String> blockedLines(List<FaxConfig> accounts) {
        Set<String> seen = new HashSet<>();
        Set<String> blocked = new HashSet<>();
        for (FaxConfig account : accounts) {
            if (account == null) continue;
            String line = account.getFaxNumber();
            Set<String> keys = storedForms(line);
            if (!supported(account) || !java.util.Collections.disjoint(seen, keys)) {
                blocked.addAll(keys);
            }
            seen.addAll(keys);
        }
        return blocked;
    }

    public static boolean sameLine(String left, String right) {
        return !java.util.Collections.disjoint(storedForms(left), storedForms(right));
    }

    public static boolean isBlocked(Set<String> blocked, String line) {
        return !java.util.Collections.disjoint(blocked, storedForms(line));
    }

    public static boolean ownsLine(FaxConfig account, String line) {
        return account != null && sameLine(account.getFaxNumber(), line);
    }

    /** SRFax inbox requests are scoped to the access ID, independent of the line. */
    public static boolean downloadsInbox(FaxConfig account, String accessId) {
        return supported(account) && account.isActive() && account.isDownload()
                && accessId != null && account.getFaxUser() != null
                && accessId.trim().equals(account.getFaxUser().trim());
    }

    /** Apply the same eligibility rules to toolbar buttons and per-job actions. */
    public static Set<String> activeLines(List<FaxConfig> accounts) {
        return supportedAccounts(accounts).stream().filter(FaxConfig::isActive)
                .map(account -> FaxDestination.accountNumber(account.getFaxNumber()))
                .filter(Objects::nonNull).collect(Collectors.toSet());
    }

    /** Callers apply the normal activation, download and backoff rules after this check. */
    public static List<FaxConfig> supportedAccounts(List<FaxConfig> accounts) {
        Set<String> reserved = blockedLines(accounts);
        return accounts.stream().filter(FaxRouting::supported)
                .filter(account -> java.util.Collections.disjoint(reserved, storedForms(account.getFaxNumber())))
                .toList();
    }
}
