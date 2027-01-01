/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.model.MyGroup;
import io.github.carlos_emr.carlos.commn.model.MyGroupPrimaryKey;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link AdminScheduleGroupViewModelAssembler}.
 */
@Tag("unit")
@Tag("admin")
@DisplayName("AdminScheduleGroupViewModelAssembler")
@ResourceLock("io.github.carlos_emr.CarlosProperties")
class AdminScheduleGroupViewModelAssemblerUnitTest {

    private MyGroupDao myGroupDao;
    private ProviderDataDao providerDataDao;
    private SecurityInfoManager rights;
    private UserAdminTargetValidator scope;
    private AdminScheduleGroupViewModelAssembler assembler;
    private LoggedInInfo user;
    private String previousMultisites;

    @BeforeEach
    void setUp() {
        previousMultisites = CarlosProperties.getInstance().getProperty("multisites");
        myGroupDao = mock(MyGroupDao.class);
        providerDataDao = mock(ProviderDataDao.class);
        rights = mock(SecurityInfoManager.class);
        scope = mock(UserAdminTargetValidator.class);
        assembler = new AdminScheduleGroupViewModelAssembler(myGroupDao, providerDataDao, rights, scope);
        Provider provider = new Provider();
        provider.setProviderNo("101");
        user = new LoggedInInfo();
        user.setLoggedInProvider(provider);
    }

    @AfterEach
    void tearDown() {
        if (previousMultisites == null) {
            CarlosProperties.getInstance().remove("multisites");
        } else {
            CarlosProperties.getInstance().setProperty("multisites", previousMultisites);
        }
    }

    private static MyGroup group(String groupNo, String providerNo, String last, String first) {
        MyGroup row = new MyGroup();
        row.setId(new MyGroupPrimaryKey(groupNo, providerNo));
        row.setLastName(last);
        row.setFirstName(first);
        return row;
    }

    private static ProviderData providerData(String id, String last, String first) {
        ProviderData data = new ProviderData();
        data.set(id);
        data.setLastName(last);
        data.setFirstName(first);
        return data;
    }

    @Test
    void shouldSortAndAlternateShading_whenMultisitePrivacyIsOff() {
        CarlosProperties.getInstance().setProperty("multisites", "off");
        when(myGroupDao.findAll()).thenReturn(List.of(
                group("B", "202", "FAKE-Beta", "Two"),
                group("A", "101", "FAKE-Alpha", "One"),
                group("A", "102", "FAKE-Gamma", "Three")));

        AdminGroupListViewModel model = assembler.assembleList(user);

        assertThat(model.members()).hasSize(3);
        assertThat(model.members().get(0)).isEqualTo(
                new AdminGroupListViewModel.MemberRow("A", "A101", "FAKE-Alpha,One", false));
        assertThat(model.members().get(1)).isEqualTo(
                new AdminGroupListViewModel.MemberRow("A", "A102", "FAKE-Gamma,Three", false));
        assertThat(model.members().get(2)).isEqualTo(
                new AdminGroupListViewModel.MemberRow("B", "B202", "FAKE-Beta,Two", true));
    }

    @Test
    void shouldUseProviderGroups_whenMultisiteAndSiteAccessPrivacyAreOn() {
        CarlosProperties.getInstance().setProperty("multisites", "on");
        when(rights.hasPrivilege(user, "_site_access_privacy", SecurityInfoManager.READ, null)).thenReturn(true);
        when(myGroupDao.getProviderGroups("101")).thenReturn(List.of(group("S1", "101", "FAKE-Site", "One")));

        AdminGroupListViewModel model = assembler.assembleList(user);

        assertThat(model.members()).containsExactly(
                new AdminGroupListViewModel.MemberRow("S1", "S1101", "FAKE-Site,One", false));
    }

    @Test
    void shouldFilterProvidersBySharedSite_whenActorIsSiteScoped() {
        when(providerDataDao.findAll(false)).thenReturn(List.of(
                providerData("201", "FAKE-In", "Site"),
                providerData("202", "FAKE-Out", "Site")));
        when(scope.isSiteScoped(user)).thenReturn(true);
        when(scope.sharesActiveSiteWith(user, "201")).thenReturn(true);
        when(scope.sharesActiveSiteWith(user, "202")).thenReturn(false);

        AdminNewGroupViewModel model = assembler.assembleNewGroup(user);

        assertThat(model.providers()).containsExactly(
                new AdminNewGroupViewModel.ProviderRow("201", "FAKE-In", "Site"));
    }
}
