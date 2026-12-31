/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.EncounterWindowDao;
import io.github.carlos_emr.carlos.commn.model.EncounterWindow;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("integration")
@Tag("encounter")
@Transactional
class EncounterLayoutPersisterIntegrationTest extends CarlosTestBase {
    @Autowired
    private EncounterWindowDao windows;

    @Test
    void shouldStoreTheFirstLayoutAndReplaceIt_forItsProviderOnly() {
        EncounterLayoutPersister layouts = new EncounterLayoutPersister(windows);
        layouts.save(layout("FAKEa", 100));
        layouts.save(layout("FAKEb", 200));

        layouts.save(layout("FAKEa", 300));

        assertThat(windows.findByProvider("FAKEa").getRowOneSize()).isEqualTo(300);
        assertThat(windows.findByProvider("FAKEb").getRowOneSize()).isEqualTo(200);
    }

    private static EncounterWindow layout(String provider, int height) {
        EncounterWindow layout = new EncounterWindow();
        layout.setProviderNo(provider);
        layout.setRowOneSize(height);
        return layout;
    }
}
