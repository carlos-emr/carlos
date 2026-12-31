/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.mds.web;

import java.util.List;

/**
 * What the choice of the providers shows to whom a lab or document is forwarded.
 *
 * @param favourites the providers whom the user has kept for forwarding, in the order in which they were added
 * @param window     whether this is a window of its own, with its own button; the dialog of the Inbox has another one
 * @since 2026-12-31
 */
public record ForwardRecipientsViewModel(List<Favourite> favourites, boolean window) {

    public ForwardRecipientsViewModel {
        favourites = List.copyOf(favourites);
    }

    public record Favourite(String providerNo, String name) { }
}
