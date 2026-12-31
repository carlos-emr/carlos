/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import java.util.List;

/**
 * What the page for new document queues shows.
 *
 * @param names of the queues that there are
 * @since 2026-12-31
 */
public record DocumentQueuesViewModel(List<String> names) {

    public DocumentQueuesViewModel {
        names = List.copyOf(names);
    }
}
