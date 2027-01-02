/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.web;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.EFormGroupDao;
import io.github.carlos_emr.carlos.eform.service.EFormGroupService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("eform")
class EFormGroupControllerUnitTest extends CarlosUnitTestBase {

    private static final String GROUPS = "/carlos/eform/efmmanageformgroups";
    private static final String GROUP = "FAKE group";
    private static final String GROUP_PAGE = GROUPS + "?group_view=FAKE+group";

    private final EFormGroupDao groups = mock(EFormGroupDao.class);

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private PageServletFixture pages;
    private MockHttpServletRequest request;

    @AfterEach
    void close() {
        pages.close();
    }

    private void grant(String object, String level) {
        when(rights.hasPrivilege(any(), eq(object), eq(level), isNull())).thenReturn(true);
    }

    /** @param values names and values in turn; a name with the value null is left out */
    private MockHttpServletResponse send(String method, String address, String... values) throws Exception {
        request = pages.signedIn(method, address);
        for (int i = 0; i < values.length; i += 2) {
            if (values[i + 1] != null) {
                request.addParameter(values[i], values[i + 1]);
            }
        }
        return pages.send(request);
    }

    @BeforeEach
    void open() {
        pages = PageServletFixture.with(rights, EFormGroupController.class, () -> new EFormGroupController(new EFormGroupService(groups)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/eform/addGroup", "/eform/addToGroup", "/eforms/removeFromGroup", "/eforms/delGroup"})
    void shouldAnswerPostOnly_forEveryChange(String address) throws Exception {
        grant("_admin.eform", "w");
        for (String method : List.of("GET", "HEAD")) {
            MockHttpServletResponse response = send(method, address, "groupName", GROUP, "group_name", GROUP, "fid", "7");
            assertThat(response.getStatus()).as(method).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
        }
        verifyNoInteractions(groups);
    }

    /** The right to fill in eForms and the right to look at the library are not enough. */
    @ParameterizedTest
    @ValueSource(strings = {"/eform/addGroup", "/eform/addToGroup", "/eforms/removeFromGroup", "/eforms/delGroup"})
    void shouldRefuse_withoutTheRightToChangeTheLibrary(String address) throws Exception {
        grant("_eform", "w");
        grant("_admin.eform", "r");
        assertThat(send("POST", address, "groupName", GROUP, "group_name", GROUP, "fid", "7").getStatus()).isEqualTo(403);
        verifyNoInteractions(groups);
    }

    @ParameterizedTest
    @ValueSource(strings = {"_admin.eform", "_admin"})
    void shouldChangeTheGroup_withEitherRight(String right) throws Exception {
        grant(right, "w");

        assertThat(send("POST", "/eform/addGroup", "groupName", GROUP).getRedirectedUrl()).isEqualTo(GROUP_PAGE);
        verify(groups).addActiveFormIfMissing(GROUP, 0);
        assertThat(send("POST", "/eform/addToGroup", "groupName", GROUP, "fid", "42").getRedirectedUrl()).isEqualTo(GROUP_PAGE);
        verify(groups).addActiveFormIfMissing(GROUP, 42);
        assertThat(send("POST", "/eforms/removeFromGroup", "groupName", GROUP, "fid", "42").getRedirectedUrl())
                .isEqualTo(GROUP_PAGE);
        verify(groups).deleteByNameAndFormId(GROUP, 42);
        assertThat(send("POST", "/eforms/delGroup", "group_name", GROUP).getRedirectedUrl()).isEqualTo(GROUPS);
        verify(groups).deleteByName(GROUP);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "FAKE-1234567890123456",
            "\u00a0", "\u2007", "\u202f", "\ufeff", "\u001c", "\u0085", " \t\u00a0\u202f\u2007 "})
    void shouldRefuseANewGroup_withoutAUsableName(String name) throws Exception {
        grant("_admin.eform", "w");
        MockHttpServletResponse response = send("POST", "/eform/addGroup", "groupName", name);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getRedirectedUrl()).isNull();
        verifyNoInteractions(groups);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "FAKE-123456789012345|FAKE-123456789012345",
        "'\u00a0FAKE\u00a0group\u202f'|%C2%A0FAKE%C2%A0group%E2%80%AF",
        "Intake & ${x}?a=b|Intake+%26+%24%7Bx%7D%3Fa%3Db"})
    void shouldKeepTheNameAsItWasTyped_inTheGroupAndInTheAddress(String name, String inAddress) throws Exception {
        grant("_admin.eform", "w");
        MockHttpServletResponse response = send("POST", "/eform/addGroup", "groupName", name);
        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getRedirectedUrl()).isEqualTo(GROUPS + "?group_view=" + inAddress);
        verify(groups).addActiveFormIfMissing(name, 0);
    }

    /** The page has nothing to choose while the library is empty. */
    @Test
    void shouldChangeNothing_whenNoFormWasChosen() throws Exception {
        grant("_admin.eform", "w");
        assertThat(send("POST", "/eform/addToGroup", "groupName", GROUP, "fid", null).getRedirectedUrl()).isEqualTo(GROUP_PAGE);
        verifyNoInteractions(groups);
    }

    /** The number 0 is the mark that keeps an empty group; a request without a number must not touch it. */
    @ParameterizedTest
    @CsvSource(value = {
        "/eform/addToGroup,not-a-form,FAKE group", "/eform/addToGroup,2147483648,FAKE group", "/eform/addToGroup,42,NULL",
        "/eforms/removeFromGroup,NULL,FAKE group", "/eforms/removeFromGroup,'',FAKE group",
        "/eforms/removeFromGroup,not-a-form,FAKE group", "/eforms/removeFromGroup,42,NULL",
        "/eforms/removeFromGroup,0,FAKE group", "/eforms/removeFromGroup,-1,FAKE group"}, nullValues = "NULL")
    void shouldRefuse_withoutAFormOrAGroup(String address, String fid, String group) throws Exception {
        grant("_admin.eform", "w");
        assertThat(send("POST", address, "fid", fid, "groupName", group).getStatus()).isEqualTo(400);
        verifyNoInteractions(groups);
    }

    // Back to the page the user came from

    /** The page posts the order of its list; the group is not taken from the names under which the changes send it. */
    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
        "NULL,NULL,/carlos/eform/efmmanageformgroups?orderby=form_name&group_view=Intake+%26+Triage",
        "1,NULL,/carlos/administration?show=FormsGroups&group_view=Intake+%26+Triage&scheduleNav=1",
        "1,XMLHttpRequest,/carlos/eform/efmmanageformgroups?orderby=form_name&group_view=Intake+%26+Triage&scheduleNav=1",
        "true&x=1,NULL,/carlos/eform/efmmanageformgroups?orderby=form_name&group_view=Intake+%26+Triage"})
    void shouldKeepOrderAndNavigation_afterAChange(String schedule, String requestedWith, String target) throws Exception {
        grant("_admin.eform", "w");
        MockHttpServletRequest change = pages.signedIn("POST", "/eform/addToGroup");
        change.setParameter("groupName", "Intake & Triage");
        change.setParameter("fid", "42");
        change.setParameter("orderby", "form_name");
        if (schedule != null) {
            change.setParameter("scheduleNav", schedule);
        }
        if (requestedWith != null) {
            change.addHeader("X-Requested-With", requestedWith);
        }
        assertThat(pages.send(change).getRedirectedUrl()).isEqualTo(target);
    }

    @Test
    void shouldGoBackToTheListOfGroups_afterADeletionFromTheSchedule() throws Exception {
        grant("_admin.eform", "w");
        assertThat(send("POST", "/eforms/delGroup", "group_name", GROUP, "scheduleNav", "1").getRedirectedUrl())
                .isEqualTo("/carlos/administration?show=FormsGroups&scheduleNav=1");
    }
}
