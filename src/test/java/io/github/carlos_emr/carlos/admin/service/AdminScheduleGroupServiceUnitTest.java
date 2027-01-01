/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.service;

import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.model.MyGroup;
import io.github.carlos_emr.carlos.commn.model.MyGroupPrimaryKey;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link AdminScheduleGroupService}.
 */
@Tag("unit")
@Tag("admin")
@Tag("security")
@DisplayName("AdminScheduleGroupService")
class AdminScheduleGroupServiceUnitTest {

    private MyGroupDao myGroupDao;
    private UserAdminTargetValidator scope;
    private AdminScheduleGroupService service;
    private LoggedInInfo user;

    @BeforeEach
    void setUp() {
        myGroupDao = mock(MyGroupDao.class);
        scope = mock(UserAdminTargetValidator.class);
        service = new AdminScheduleGroupService(myGroupDao, scope);
        user = new LoggedInInfo();
    }

    @Test
    void shouldReturnZero_whenNoRowsSelected() {
        assertThat(service.saveGroup(user, Map.of("mygroup_no", new String[] {"GRP1"}))).isZero();
        verifyNoInteractions(myGroupDao);
    }

    @Test
    void shouldRefuseAllWrites_whenSiteScopedActorSelectsOutOfScopeProvider() {
        when(scope.isSiteScoped(user)).thenReturn(true);
        when(scope.sharesActiveSiteWith(user, "101")).thenReturn(true);
        when(scope.sharesActiveSiteWith(user, "999")).thenReturn(false);

        Map<String, String[]> params = Map.of(
                "mygroup_no", new String[] {"GRP1"},
                "data", new String[] {"1", "2"},
                "provider_no1", new String[] {"101"},
                "provider_no2", new String[] {"999"});

        assertThatThrownBy(() -> service.saveGroup(user, params))
                .isInstanceOf(SecurityException.class)
                .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
        verifyNoInteractions(myGroupDao);
    }

    @Test
    void shouldPersistMissingMembershipAndCountExistingRow_whenSavingGroup() {
        when(myGroupDao.find(new MyGroupPrimaryKey("GRP1", "101"))).thenReturn(null);
        when(myGroupDao.find(new MyGroupPrimaryKey("GRP1", "102"))).thenReturn(new MyGroup());

        Map<String, String[]> params = Map.of(
                "mygroup_no", new String[] {"GRP1"},
                "data", new String[] {"1", "2"},
                "provider_no1", new String[] {"101"},
                "first_name1", new String[] {"FAKE-One"},
                "last_name1", new String[] {"FAKE-Alpha"},
                "provider_no2", new String[] {"102"},
                "first_name2", new String[] {"FAKE-Two"},
                "last_name2", new String[] {"FAKE-Beta"});

        int count = service.saveGroup(user, params);

        assertThat(count).isEqualTo(2);
        ArgumentCaptor<MyGroup> saved = ArgumentCaptor.forClass(MyGroup.class);
        verify(myGroupDao).persist(saved.capture());
        assertThat(saved.getValue().getId().getMyGroupNo()).isEqualTo("GRP1");
        assertThat(saved.getValue().getId().getProviderNo()).isEqualTo("101");
        assertThat(saved.getValue().getFirstName()).isEqualTo("FAKE-One");
        assertThat(saved.getValue().getLastName()).isEqualTo("FAKE-Alpha");
        verify(myGroupDao, never()).merge(any());
    }
}
