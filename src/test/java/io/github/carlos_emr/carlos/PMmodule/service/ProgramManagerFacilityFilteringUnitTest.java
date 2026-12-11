/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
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
    void shouldFilterProgramListsByFacility_onlyWhenFacilityFilteringIsEnabled(boolean enabled) {
        var settings = mock(CarlosProperties.class);
        when(settings.isFacilityFilteringEnabled()).thenReturn(enabled);
        var dao = mock(ProgramDao.class);
        var allPrograms = List.of(new Program());
        var facilityPrograms = List.of(new Program());
        var communityPrograms = List.of(new Program());
        var facilityCommunityPrograms = List.of(new Program());
        when(dao.getAllPrograms()).thenReturn(allPrograms);
        when(dao.getProgramsByFacilityId(7)).thenReturn(facilityPrograms);
        when(dao.getPrograms()).thenReturn(communityPrograms);
        when(dao.getCommunityProgramsByFacilityId(7)).thenReturn(facilityCommunityPrograms);
        var manager = new ProgramManagerImpl();
        manager.setProgramDao(dao);

        try (var config = mockStatic(CarlosProperties.class)) {
            config.when(CarlosProperties::getInstance).thenReturn(settings);
            assertThat(manager.getPrograms(7)).isSameAs(enabled ? facilityPrograms : allPrograms);
            assertThat(manager.getCommunityPrograms(7)).isSameAs(enabled ? facilityCommunityPrograms : communityPrograms);
        }
    }
}
