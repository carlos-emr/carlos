/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.fax.provider;

import io.github.carlos_emr.carlos.commn.model.FaxConfig;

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

    /** Includes inactive legacy accounts because their jobs and local inbox files still exist. */
    public static Set<String> retiredLines(List<FaxConfig> accounts) {
        return accounts.stream().filter(Objects::nonNull).filter(account -> !supported(account))
                .map(account -> FaxDestination.accountNumber(account.getFaxNumber()))
                .filter(Objects::nonNull).collect(Collectors.toSet());
    }

    /** Apply the same eligibility rules to toolbar buttons and per-job actions. */
    public static Set<String> activeLines(List<FaxConfig> accounts) {
        return supportedAccounts(accounts).stream().filter(FaxConfig::isActive)
                .map(account -> FaxDestination.accountNumber(account.getFaxNumber()))
                .filter(Objects::nonNull).collect(Collectors.toSet());
    }

    /** Callers apply the normal activation, download and backoff rules after this check. */
    public static List<FaxConfig> supportedAccounts(List<FaxConfig> accounts) {
        Set<String> reserved = retiredLines(accounts);
        return accounts.stream().filter(FaxRouting::supported)
                .filter(account -> !reserved.contains(FaxDestination.accountNumber(account.getFaxNumber())))
                .toList();
    }
}
