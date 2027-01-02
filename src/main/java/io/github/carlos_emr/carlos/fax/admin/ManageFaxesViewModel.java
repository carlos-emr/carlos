/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.fax.admin;

import java.util.List;

/**
 * What can be chosen in the search of the page "Manage Faxes".
 *
 * @param accounts the user names of the fax accounts
 * @param statuses the names of {@link io.github.carlos_emr.carlos.commn.model.FaxJob.STATUS}
 * @since 2026-12-31
 */
public record ManageFaxesViewModel(List<Provider> providers, List<String> accounts, List<String> statuses) {

    public ManageFaxesViewModel {
        providers = List.copyOf(providers);
        accounts = List.copyOf(accounts);
        statuses = List.copyOf(statuses);
    }

    /** @param name last name, first name */
    public record Provider(String number, String name) {
    }
}
