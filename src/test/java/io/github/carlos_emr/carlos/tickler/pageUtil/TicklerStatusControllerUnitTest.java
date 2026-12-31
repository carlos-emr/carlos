/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * You may redistribute it and/or modify it under the terms of the GNU Affero General
 * Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.github.carlos_emr.carlos.tickler.pageUtil;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.tickler.service.TicklerStatusService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/** The buttons below the list of ticklers of a provider and of a patient. */
@DisplayName("Complete and Delete below a list of ticklers")
@Tag("unit")
@Tag("tickler")
class TicklerStatusControllerUnitTest extends CarlosUnitTestBase {

    private static final String LIST = "/carlos/tickler/ViewTicklerMain";
    private static final String PATIENT_LIST = LIST + "?demoview=all&parentAjaxId=&updateParent=false";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final TicklerManager ticklers = mock(TicklerManager.class);
    private final TicklerStatusController controller = new TicklerStatusController(new TicklerStatusService(ticklers));
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        when(rights.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        when(ticklers.getTickler(any(), anyInt())).thenAnswer(call -> tickler(call.getArgument(1)));
        when(ticklers.updateStatusIfCurrent(any(), any(), any(), any(), any())).thenReturn(TicklerManager.StatusChange.APPLIED);
        pages = PageServletFixture.with(rights, TicklerStatusController.class, () -> controller);
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    private static Tickler tickler(Integer number) {
        Tickler tickler = new Tickler();
        tickler.setId(number);
        return tickler;
    }

    private MockHttpServletRequest request(String address, String... parameters) {
        MockHttpServletRequest request = pages.signedIn("POST", address);
        for (int i = 0; i < parameters.length; i += 2) {
            request.addParameter(parameters[i], parameters[i + 1]);
        }
        return request;
    }

    private String redirectOf(String address, String... parameters) throws Exception {
        return pages.send(request(address, parameters)).getRedirectedUrl();
    }

    @ParameterizedTest
    @ValueSource(strings = {"completeTicklers", "deleteTicklers", "completePatientTicklers", "deletePatientTicklers"})
    void shouldNeedTheRightToChangeTicklers_forEachButton(String handler) {
        DeclaredRights.assertNeeds(controller, handler, "u", "_tickler");
    }

    @ParameterizedTest
    @ValueSource(strings = {"CompleteTicklers", "DeleteTicklers", "CompletePatientTicklers", "DeletePatientTicklers"})
    void shouldChangeNothing_whenTheAddressIsOpened(String address) throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", "/tickler/" + address);
        request.addParameter("checkbox", "123");

        assertThat(pages.send(request).getStatus()).isEqualTo(405);
        verifyNoInteractions(ticklers);
    }

    @ParameterizedTest
    @CsvSource({"CompleteTicklers, C", "DeleteTicklers, D", "CompletePatientTicklers, C", "DeletePatientTicklers, D"})
    @DisplayName("should give the ticked ticklers the status of the button and never remove one")
    void shouldSetTheStatusOfTheButton_forEveryTickedTickler(String address, Tickler.STATUS status) throws Exception {
        String list = redirectOf("/tickler/" + address, "checkbox", "123", "checkbox", "124");

        for (int number : new int[] {123, 124}) {
            verify(ticklers).getTickler(any(), eq(number));
            verify(ticklers).updateStatusIfCurrent(any(), eq(number), eq("999998"), isNull(), eq(status));
        }
        verifyNoMoreInteractions(ticklers);
        assertThat(list).isEqualTo(address.contains("Patient") ? PATIENT_LIST : LIST);
    }

    @Test
    void shouldKeepTheNavigationOfTheSchedule_afterAChange() throws Exception {
        assertThat(redirectOf("/tickler/CompleteTicklers", "checkbox", "123", "scheduleNav", "1", "sort_column", "service_date"))
                .isEqualTo(LIST + "?scheduleNav=1");
    }

    @Test
    void shouldKeepTheOrderOfTheList_whenNothingIsTicked() throws Exception {
        assertThat(redirectOf("/tickler/DeleteTicklers", "sort_column", "creator", "sort_order", "desc", "scheduleNav", "1"))
                .isEqualTo(LIST + "?sort_column=creator&sort_order=desc&scheduleNav=1");
        assertThat(redirectOf("/tickler/DeleteTicklers"))
                .isEqualTo(LIST + "?sort_column=" + TicklerManager.SERVICE_DATE + "&sort_order=" + TicklerManager.SORT_ASC);
        verifyNoInteractions(ticklers);
    }

    @Test
    void shouldReturnToTheListOfThePatient_withWhatTheListSent() throws Exception {
        assertThat(redirectOf("/tickler/CompletePatientTicklers", "checkbox", "123", "demoview", "42", "parentAjaxId", "tickler",
                "updateParent", "true")).isEqualTo(LIST + "?demoview=42&parentAjaxId=tickler&updateParent=true");
        assertThat(redirectOf("/tickler/CompletePatientTicklers")).isEqualTo(PATIENT_LIST);
    }

    @Test
    @DisplayName("should change the other ticklers when one cannot be read or changed, and say how many failed")
    void shouldChangeTheOthersAndCountTheFailures_whenSomeTicklersFail() throws Exception {
        when(ticklers.getTickler(any(), eq(124))).thenThrow(new SecurityException("missing required sec object (_tickler)"));
        when(ticklers.getTickler(any(), eq(125))).thenReturn(null);

        String list = redirectOf("/tickler/CompleteTicklers", "checkbox", "FAKE", "checkbox", "124", "checkbox", "125",
                "checkbox", "123", "scheduleNav", "1");

        assertThat(list).isEqualTo(LIST + "?scheduleNav=1&failCount=2");
        verify(ticklers).updateStatusIfCurrent(any(), eq(123), any(), isNull(), eq(Tickler.STATUS.C));
        assertThat(redirectOf("/tickler/CompletePatientTicklers", "checkbox", "FAKE")).isEqualTo(PATIENT_LIST + "&failCount=1");
    }

    @ParameterizedTest
    @ValueSource(strings = {"CompleteTicklers", "CompletePatientTicklers"})
    @DisplayName("should leave a tickler that another user changed alone, change the others and name it once in the next list")
    void shouldNameTheTicklerOnce_whenAnotherUserHasChangedIt(String address) throws Exception {
        when(ticklers.updateStatusIfCurrent(any(), eq(123), any(), eq(Tickler.STATUS.A), eq(Tickler.STATUS.C)))
                .thenReturn(TicklerManager.StatusChange.STALE);
        MockHttpServletRequest request = request("/tickler/" + address, "checkbox", "123", "checkbox", "124",
                TicklerRenderedStatus.PARAMETER, "123:A,124:A,125,x:A,126:Z");

        MockHttpServletResponse response = pages.send(request);

        verify(ticklers).updateStatusIfCurrent(any(), eq(123), any(), eq(Tickler.STATUS.A), eq(Tickler.STATUS.C));
        verify(ticklers).updateStatusIfCurrent(any(), eq(124), any(), eq(Tickler.STATUS.A), eq(Tickler.STATUS.C));
        assertThat(response.getRedirectedUrl()).doesNotContain("failCount");
        assertThat(TicklerRenderedStatus.takeRefused(request.getSession())).containsExactly(123);
        assertThat(TicklerRenderedStatus.takeRefused(request.getSession())).isEmpty();
    }
}
