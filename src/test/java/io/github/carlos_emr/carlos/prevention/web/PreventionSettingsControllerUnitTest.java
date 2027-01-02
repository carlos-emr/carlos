/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.prevention.web;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("The settings of the preventions")
@Tag("unit")
@Tag("fast")
@Tag("prevention")
class PreventionSettingsControllerUnitTest {

    private static final String NOTIFICATIONS = "/carlos/prevention/ViewPreventionManager";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final PreventionManager preventions = mock(PreventionManager.class);
    private final PreventionSettingsController controller = new PreventionSettingsController(
            preventions,
            new PreventionManagerViewModelAssembler(preventions),
            new PreventionListManagerViewModelAssembler(preventions));
    private final ArrayList<HashMap<String, String>> types = new ArrayList<>();
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        when(rights.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        for (String name : List.of("FAKE Flu", "FAKE Td", "FAKE PAP")) {
            types.add(new HashMap<>(Map.of("name", name, "desc", "about " + name)));
        }
        when(preventions.getPreventionTypeDescList()).thenReturn(types);
        when(preventions.updateDisabledPreventions(any(), any())).thenReturn(true);
        pages = PageServletFixture.with(rights, PreventionSettingsController.class, () -> controller);
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    private MockHttpServletResponse send(String method, String operation, String... fields) throws Exception {
        MockHttpServletRequest request = pages.signedIn(method, "/prevention/" + operation);
        for (int field = 0; field < fields.length; field += 2) {
            request.addParameter(fields[field], fields[field + 1]);
        }
        return pages.send(request);
    }

    @Test
    void shouldNeedTheRightToChangePreventions_always() {
        for (String handler : List.of("showNotifications", "saveNotificationSwitch", "saveNotificationSelection", "showList", "saveList")) {
            DeclaredRights.assertNeeds(controller, handler, SecurityInfoManager.WRITE, "_prevention");
        }
    }

    @Test
    void shouldHandOverTheStoredSelection_withItsRevision() throws Exception {
        when(preventions.getDisabledPreventions()).thenReturn(List.of("FAKE Td"));
        MockHttpServletRequest request = pages.signedIn("GET", "/prevention/ViewPreventionManager");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/prevention/PreventionManager.jsp");

        PreventionManagerViewModel page = (PreventionManagerViewModel) request.getAttribute("page");
        assertThat(page.rows()).extracting(PreventionManagerViewModel.PreventionRow::name)
                .containsExactly("FAKE Flu", "FAKE Td", "FAKE PAP");
        assertThat(page.rows()).extracting(PreventionManagerViewModel.PreventionRow::disabled)
                .containsExactly(false, true, false);
        assertThat(page.revision()).isEqualTo(PreventionManager.selectionRevision(List.of("FAKE Td")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"master", "false"})
    void shouldStoreTheSwitch_andShowThePageAgain(String value) throws Exception {
        MockHttpServletResponse response = send("POST", "SavePreventionNotificationSwitch", "master_radio", value, "revision", "7");

        assertThat(response.getRedirectedUrl()).isEqualTo(NOTIFICATIONS);
        verify(preventions).updateDisabledPreventions(List.of(value), "7");
    }

    @ParameterizedTest
    @CsvSource({"true,7", "'',7", ",7", "master,"})
    void shouldRefuseTheSwitch_whenItsFieldsAreMissingOrUnknown(String value, String revision) throws Exception {
        List<String> fields = new ArrayList<>();
        if (value != null) fields.addAll(List.of("master_radio", value));
        if (revision != null) fields.addAll(List.of("revision", revision));

        assertThat(send("POST", "SavePreventionNotificationSwitch", fields.toArray(String[]::new)).getStatus()).isEqualTo(400);

        verify(preventions, never()).updateDisabledPreventions(any(), any());
    }

    @Test
    void shouldStoreThePreventions_thatArePutToSilence() throws Exception {
        assertThat(send("POST", "SavePreventionNotificationSelection", "revision", "7", "onOff0", "FAKE Flu", "onOff1", "0",
                "onOff2", "FAKE PAP").getRedirectedUrl()).isEqualTo(NOTIFICATIONS);

        verify(preventions).updateDisabledPreventions(List.of("FAKE Flu", "FAKE PAP"), "7");
    }

    @Test
    void shouldStoreTheValueForNone_whenAllNotificationsStay() throws Exception {
        send("POST", "SavePreventionNotificationSelection", "revision", "7", "onOff0", "0", "onOff1", "0", "onOff2", "0");

        verify(preventions).updateDisabledPreventions(List.of("false"), "7");
    }

    @ParameterizedTest
    @CsvSource({"FAKE Td", "FAKE other", "''", ","})
    void shouldRefuseTheSelection_whenANumberMeansAnotherPrevention(String second) throws Exception {
        List<String> fields = new ArrayList<>(List.of("revision", "7", "onOff0", "0", "onOff1", "0"));
        if (second != null) fields.addAll(List.of("onOff2", second));

        assertThat(send("POST", "SavePreventionNotificationSelection", fields.toArray(String[]::new)).getStatus()).isEqualTo(400);

        verify(preventions, never()).updateDisabledPreventions(any(), any());
    }

    @Test
    void shouldSayThatTheSettingsHaveChanged_whenTheFormIsOld() throws Exception {
        when(preventions.updateDisabledPreventions(any(), any())).thenReturn(false);

        MockHttpServletResponse response = send("POST", "SavePreventionNotificationSwitch", "master_radio", "false", "revision", "6");

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getErrorMessage()).contains("Reload the form");
    }

    @Test
    void shouldStoreTheHiddenTypes_andShowThePageAgain() throws Exception {
        assertThat(send("POST", "SavePreventionList", "prevention-bin", "FAKE Flu,FAKE Td").getRedirectedUrl())
                .isEqualTo("/carlos/prevention/ViewPreventionListManager");
        verify(preventions).addCustomPreventionItems("FAKE Flu,FAKE Td");

        when(preventions.getCustomPreventionItems()).thenReturn("FAKE Flu,FAKE Td");
        MockHttpServletRequest request = pages.signedIn("GET", "/prevention/ViewPreventionListManager");
        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/prevention/PreventionListManager.jsp");
        PreventionListManagerViewModel page = (PreventionListManagerViewModel) request.getAttribute("page");
        assertThat(page.hiddenPreventions()).isEqualTo("FAKE Flu,FAKE Td");
        assertThat(page.preventions()).extracting(PreventionListManagerViewModel.PreventionItem::name)
                .containsExactly("FAKE Flu", "FAKE Td", "FAKE PAP");
    }

    @Test
    void shouldOfferAllTypes_whenAnEmptyListIsSent() throws Exception {
        send("POST", "SavePreventionList", "prevention-bin", "");

        verify(preventions).addCustomPreventionItems("");
    }

    @ParameterizedTest
    @CsvSource({"SavePreventionNotificationSwitch,GET", "SavePreventionNotificationSelection,GET", "SavePreventionList,GET",
            "ViewPreventionManager,POST", "ViewPreventionListManager,POST"})
    void shouldRefuseTheOtherMethod_withoutStoring(String operation, String method) throws Exception {
        assertThat(send(method, operation, "formAction", "update", "master_radio", "master", "revision", "7", "prevention-bin", "x")
                .getStatus()).isEqualTo(405);

        verify(preventions, never()).updateDisabledPreventions(any(), any());
        verify(preventions, never()).addCustomPreventionItems(any());
    }
}
