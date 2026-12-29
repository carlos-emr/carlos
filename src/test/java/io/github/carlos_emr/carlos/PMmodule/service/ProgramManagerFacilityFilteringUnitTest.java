/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.PMmodule.service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

@Tag("unit")
class ProgramManagerFacilityFilteringUnitTest {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldReturnUnfilteredProgramLists_afterFacilityFilteringRetired(boolean enabled) {
        var settings = mock(CarlosProperties.class);
        when(settings.isFacilityFilteringEnabled()).thenReturn(enabled);
        var dao = mock(ProgramDao.class);
        var allPrograms = List.of(new Program());
        var communityPrograms = List.of(new Program());
        when(dao.getAllPrograms()).thenReturn(allPrograms);
        when(dao.getPrograms()).thenReturn(communityPrograms);
        var manager = new ProgramManagerImpl();
        manager.setProgramDao(dao);

        try (var config = mockStatic(CarlosProperties.class)) {
            config.when(CarlosProperties::getInstance).thenReturn(settings);
            assertThat(manager.getPrograms(7)).isSameAs(allPrograms);
            assertThat(manager.getCommunityPrograms(7)).isSameAs(communityPrograms);
        }
    }
}
