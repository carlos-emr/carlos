/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import java.util.List;

/**
 * What the list of the login records shows.
 *
 * @param keyword what the user has searched for, as typed; empty if nothing
 * @param logins  the logins that were found and that the user may administer
 * @since 2026-12-31
 */
public record LoginSearchViewModel(String keyword, List<Login> logins) {

    public LoginSearchViewModel {
        logins = List.copyOf(logins);
    }

    /** One line of the list. */
    public record Login(int number, String userName, String providerNo) {
    }
}
