/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.fax.admin;

import java.util.List;

/**
 * The table of faxes on the page "Manage Faxes".
 *
 * @since 2026-12-31
 */
public record FaxQueueViewModel(List<Row> faxes) {

    public FaxQueueViewModel {
        faxes = List.copyOf(faxes);
    }

    /**
     * One fax.
     *
     * @param type        what was sent, in the words of the table
     * @param account     the user name of the fax account
     * @param statusText  the words of the provider
     * @param destination the fax number
     */
    public record Row(int id, String type, String provider, String account, String patient, String recipient, String status,
            String statusText, String date, String destination, Buttons buttons) {
    }

    /**
     * What the user can do with a fax besides looking at it.
     *
     * @param cancelLocally the fax waits on the line of a retired account
     */
    public record Buttons(boolean resend, boolean resolve, boolean verify, boolean cancel, boolean cancelLocally) {

        static final Buttons NONE = new Buttons(false, false, false, false, false);
    }
}
