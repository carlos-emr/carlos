/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import java.util.Properties;

import io.github.carlos_emr.carlos.commn.dao.EncounterWindowDao;
import io.github.carlos_emr.carlos.commn.model.EncounterWindow;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link EctWindowSizes}.
 */
@Tag("unit")
@Tag("encounter")
@DisplayName("EctWindowSizes unit tests")
class EctWindowSizesUnitTest {

    @Test
    @DisplayName("should return legacy defaults when provider has no saved layout")
    void shouldReturnDefaults_whenNoWindowLayoutStored() {
        EncounterWindowDao dao = mock(EncounterWindowDao.class);
        when(dao.findByProvider("999001")).thenReturn(null);

        Properties sizes = EctWindowSizes.getWindowSizes(dao, "999001");

        assertThat(sizes.getProperty("rowOneSize")).isEqualTo("60");
        assertThat(sizes.getProperty("rowTwoSize")).isEqualTo("60");
        assertThat(sizes.getProperty("rowThreeSize")).isEqualTo("378");
        assertThat(sizes.getProperty("presBoxSize")).isEqualTo("30");
        verify(dao).findByProvider("999001");
    }

    @Test
    @DisplayName("should return saved dimensions when provider has a stored layout")
    void shouldReturnSavedSizes_whenWindowLayoutExists() {
        EncounterWindowDao dao = mock(EncounterWindowDao.class);
        EncounterWindow window = new EncounterWindow();
        window.setRowOneSize(80);
        window.setRowTwoSize(90);
        window.setRowThreeSize(420);
        window.setPresBoxSize(45);
        when(dao.findByProvider("999002")).thenReturn(window);

        Properties sizes = EctWindowSizes.getWindowSizes(dao, "999002");

        assertThat(sizes.getProperty("rowOneSize")).isEqualTo("80");
        assertThat(sizes.getProperty("rowTwoSize")).isEqualTo("90");
        assertThat(sizes.getProperty("rowThreeSize")).isEqualTo("420");
        assertThat(sizes.getProperty("presBoxSize")).isEqualTo("45");
        verify(dao).findByProvider("999002");
    }
}
