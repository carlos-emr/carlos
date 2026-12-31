/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 * Modifications by CARLOS Contributors, 2026: rewritten from AdminPrivilegeBoundaryAndMultisiteUnitTest.java.
 */

package io.github.carlos_emr.carlos.commn.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.model.MyGroup;
import io.github.carlos_emr.carlos.commn.model.MyGroupPrimaryKey;
import io.github.carlos_emr.carlos.commn.service.GroupBillingFormService.Group;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/** Administration > Group Preferences: which groups get a billing form as their default, and which lose it. */
@Tag("unit")
@Tag("web")
@DisplayName("GroupPreferenceController")
class GroupPreferenceControllerUnitTest extends CarlosUnitTestBase {

    private static final String SAVE = "/admin/GroupPreferenceSave";

    private MyGroupDao groups;
    private UserAdminTargetValidator targets;
    private SecurityInfoManager security;
    private PageServletFixture pages;
    private MockHttpServletRequest request;

    @BeforeEach
    void prepare() {
        groups = createAndRegisterMock(MyGroupDao.class);
        targets = createAndRegisterMock(UserAdminTargetValidator.class);
        createAndRegisterMock(CtlBillingServiceDao.class);
        security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_admin"), eq("w"), any())).thenReturn(true);
        pages = PageServletFixture.withRegisteredMocks(GroupPreferenceController.class);
    }

    @AfterEach
    void release() {
        pages.close();
    }

    private MockHttpServletResponse send(String verb, String address, Map<String, String[]> values) throws Exception {
        request = pages.signedIn(verb, address);
        values.forEach(request::setParameter);
        return pages.send(request);
    }

    private static MyGroup member(String group, String provider) {
        MyGroup member = new MyGroup();
        member.setId(new MyGroupPrimaryKey(group, provider));
        return member;
    }

    private static String[] of(String... values) {
        return values;
    }

    @Test
    void shouldTickTheGroups_thatUseTheChosenForm() throws Exception {
        when(groups.getGroups()).thenReturn(List.of("FAKE1", "FAKE2", "FAKE3"));
        when(groups.getDefaultBillingForm("FAKE1")).thenReturn("GP");
        when(groups.getDefaultBillingForm("FAKE2")).thenReturn("PSY");

        assertThat(send("GET", "/admin/GroupPreference", Map.of("chosenForm", of("GP"))).getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/admin/groupPreferences.jsp");

        assertThat(request.getAttribute("groups")).isEqualTo(
                List.of(new Group("FAKE1", true), new Group("FAKE2", false), new Group("FAKE3", false)));
        assertThat(request.getAttribute("saved")).isEqualTo(false);
    }

    @Test
    void shouldSetTheForm_forTheTickedGroups() throws Exception {
        MockHttpServletResponse response = send("POST", SAVE,
                Map.of("chosenForm", of("GP"), "data", of("FAKE1", "FAKE2"), "assigned", of("FAKE2")));

        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/admin/GroupPreference?chosenForm=GP&saved=true");
        verify(groups).setDefaultBillingForm("FAKE1", "GP");
        verify(groups).setDefaultBillingForm("FAKE2", "GP");
        verify(groups, never()).clearDefaultBillingForm(any(), any());
    }

    @Test
    void shouldTakeTheFormAway_fromTheGroupThatLostItsTick() throws Exception {
        send("POST", SAVE, Map.of("chosenForm", of("GP"), "assigned", of("FAKE1", "FAKE2"), "data", of("FAKE2")));

        verify(groups).clearDefaultBillingForm("FAKE1", "GP");
        verify(groups, never()).setDefaultBillingForm(eq("FAKE1"), any());
    }

    @Test
    void shouldStoreNothing_whenNoFormIsChosen() throws Exception {
        assertThat(send("POST", SAVE, Map.of("chosenForm", of(""), "data", of("FAKE1"))).getStatus()).isEqualTo(400);

        verifyNoInteractions(groups);
    }

    @Test
    void shouldStoreNothing_whenAMemberWorksAtNoneOfTheSitesOfTheUser() throws Exception {
        when(targets.isSiteScoped(any())).thenReturn(true);
        when(targets.sharesActiveSiteWith(any(), eq("101"))).thenReturn(true);
        when(groups.getGroupByGroupNo("FAKE1")).thenReturn(List.of(member("FAKE1", "101")));
        when(groups.getGroupByGroupNo("FAKE2")).thenReturn(List.of(member("FAKE2", "101"), member("FAKE2", "300")));

        assertThat(send("POST", SAVE, Map.of("chosenForm", of("GP"), "data", of("FAKE1", "FAKE2"))).getStatus()).isEqualTo(403);
        assertThat(send("POST", SAVE, Map.of("chosenForm", of("GP"), "data", of("FAKE1"), "assigned", of("FAKE2"))).getStatus())
                .isEqualTo(403);
        verify(groups, never()).setDefaultBillingForm(any(), any());
        verify(groups, never()).clearDefaultBillingForm(any(), any());

        assertThat(send("POST", SAVE, Map.of("chosenForm", of("GP"), "data", of("FAKE1"))).getStatus()).isEqualTo(302);
        verify(groups).setDefaultBillingForm("FAKE1", "GP");
    }

    @Test
    void shouldRefuse_withoutTheRightToAdminister() throws Exception {
        when(security.hasPrivilege(any(), eq("_admin"), eq("w"), any())).thenReturn(false);
        when(security.hasPrivilege(any(), eq("_pref"), anyString(), any())).thenReturn(true);

        assertThat(send("GET", "/admin/GroupPreference", Map.of()).getStatus()).isEqualTo(403);
        assertThat(send("POST", SAVE, Map.of("chosenForm", of("GP"), "data", of("FAKE1"))).getStatus()).isEqualTo(403);
        verifyNoInteractions(groups);
    }

    @Test
    void shouldRefuseTheSave_forALink() throws Exception {
        assertThat(send("GET", SAVE, Map.of("chosenForm", of("GP"), "data", of("FAKE1"))).getStatus()).isEqualTo(405);

        verifyNoInteractions(groups);
    }
}
