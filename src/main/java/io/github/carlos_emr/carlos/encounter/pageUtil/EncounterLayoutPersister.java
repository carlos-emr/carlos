/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.EncounterWindowDao;
import io.github.carlos_emr.carlos.commn.model.EncounterWindow;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Stores the sizes that a provider gave the parts of the legacy encounter page, one row for each provider. */
@Service
public class EncounterLayoutPersister {
    private final EncounterWindowDao layouts;

    public EncounterLayoutPersister(EncounterWindowDao layouts) {
        this.layouts = layouts;
    }

    /** Replaces the layout of its provider, or stores the first one. */
    @Transactional
    public void save(EncounterWindow layout) {
        layouts.merge(layout);
    }
}
