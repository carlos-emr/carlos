/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.service;

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.model.MyGroup;
import io.github.carlos_emr.carlos.commn.model.MyGroupPrimaryKey;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ScheduleGroupSaveService}.
 */
@Tag("unit")
@Tag("provider")
@DisplayName("ScheduleGroupSaveService")
class ScheduleGroupSaveServiceUnitTest {

    private final MyGroupDao myGroupDao = mock(MyGroupDao.class);
    private final ScheduleGroupSaveService service = new ScheduleGroupSaveService(myGroupDao);

    @Test
    void shouldReturnZero_whenParametersOrGroupNameMissing() {
        assertThat(service.saveNewGroup(null)).isZero();
        assertThat(service.saveNewGroup(Map.of())).isZero();
        assertThat(service.saveNewGroup(Map.of("mygroup_no", new String[]{""}, "data1", new String[]{"1"}))).isZero();
        verifyNoInteractions(myGroupDao);
    }

    @Test
    void shouldPersistSelectedProvidersAndIgnoreNonRowParameters_whenNewGroupSubmitted() {
        Map<String, String[]> params = new LinkedHashMap<>();
        params.put("mygroup_no", new String[]{"FAKEGrp"});
        params.put("CSRF-TOKEN", new String[]{"Q1W2-E3R4"});
        params.put("data1", new String[]{"1"});
        params.put("provider_no1", new String[]{"101"});
        params.put("first_name1", new String[]{"Ada"});
        params.put("last_name1", new String[]{"FAKE-Adams"});
        params.put("data2", new String[]{"2"});
        params.put("provider_no2", new String[]{""});

        assertThat(service.saveNewGroup(params)).isEqualTo(1);

        ArgumentCaptor<MyGroup> saved = ArgumentCaptor.forClass(MyGroup.class);
        verify(myGroupDao).persist(saved.capture());
        assertThat(saved.getValue().getId()).isEqualTo(new MyGroupPrimaryKey("FAKEGrp", "101"));
        assertThat(saved.getValue().getFirstName()).isEqualTo("Ada");
        assertThat(saved.getValue().getLastName()).isEqualTo("FAKE-Adams");
    }

    @Test
    void shouldSkipDuplicatePersistAndStillReturnOne_whenMembershipAlreadyExists() {
        MyGroupPrimaryKey existingKey = new MyGroupPrimaryKey("FAKEGrp", "101");
        when(myGroupDao.find(existingKey)).thenReturn(new MyGroup());

        Map<String, String[]> params = Map.of(
                "mygroup_no", new String[]{"FAKEGrp"},
                "data1", new String[]{"1"},
                "provider_no1", new String[]{"101"});

        assertThat(service.saveNewGroup(params)).isEqualTo(1);
        verify(myGroupDao, never()).persist(any());
    }
}
