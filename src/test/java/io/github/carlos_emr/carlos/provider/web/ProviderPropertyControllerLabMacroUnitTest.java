/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * All lab macros of a provider are one JSON text in {@code property.value}, a {@code varchar(4000)}. The packaged
 * database cuts a longer value without an error, and cut JSON loses every macro, so the save must refuse it.
 */
@Tag("unit")
@DisplayName("Lab macro preferences save")
class ProviderPropertyControllerLabMacroUnitTest extends CarlosUnitTestBase {

    private static final String PROVIDER = "999998";
    /** What a macro list costs besides its one name. */
    private static final int FRAME = macros("").length();

    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/setProviderStaleDate");
    private final UserPropertyDAO properties = mock(UserPropertyDAO.class);
    private MockedStatic<CurrentRequest> servlet;
    private MockedStatic<LoggedInInfo> loggedIn;
    private ProviderPropertyController action;

    @BeforeEach
    void setUp() {
        LoggedInInfo login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn(PROVIDER);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_lab"), eq(SecurityInfoManager.WRITE), isNull()))
                .thenReturn(true);
        registerMock(UserPropertyDAO.class, properties);
        registerMock(ProviderDao.class, mock(ProviderDao.class));
        registerMock(ProviderManager2.class, mock(ProviderManager2.class));
        registerMock(SecurityInfoManager.class, security);
        servlet = mockStatic(CurrentRequest.class);
        servlet.when(CurrentRequest::getRequest).thenReturn(request);
        servlet.when(CurrentRequest::getResponse).thenReturn(new MockHttpServletResponse());
        loggedIn = mockStatic(LoggedInInfo.class);
        loggedIn.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(login);
        action = newController(ProviderPropertyController.class);
    }

    @AfterEach
    void tearDown() {
        loggedIn.close();
        servlet.close();
    }

    private static String macros(String name) {
        return "[{\"name\":\"" + name + "\",\"acknowledge\":{\"comment\":\"FAKE\"},\"closeOnSuccess\":true}]";
    }

    private String save(String json) {
        UserProperty submitted = new UserProperty();
        submitted.setValue(json);
        action.setLabMacroJSON(submitted);
        return action.saveLabMacroPrefs();
    }

    @ParameterizedTest
    @ValueSource(strings = {"a", "\u00e9"})
    @DisplayName("a list one character too long is refused, kept for the page and not audited as saved")
    void shouldRefuseMacros_whenTheyDoNotFitTheColumn(String letter) {
        String json = macros(letter.repeat(4001 - FRAME));

        assertThat(save(json)).isEqualTo("genLabMacroPrefs");

        verify(properties, never()).saveProp(any(UserProperty.class));
        logActionMock.verifyNoInteractions();
        assertThat(request.getAttribute("status")).isEqualTo("tooLong");
        assertThat(request.getAttribute("submittedJSON")).isEqualTo(json);
        assertThat(request.getAttribute("labMacroLength")).isEqualTo(4001);
        assertThat(request.getAttribute("labMacroMaxLength")).isEqualTo(4000);
    }

    @ParameterizedTest
    @ValueSource(strings = {"a", "\u00e9", "\uD83E\uDE7A"})
    @DisplayName("a list that just fits is saved, counted in characters as the column counts them")
    void shouldSaveMacros_whenTheyJustFitTheColumn(String letter) {
        String json = macros(letter.repeat(4000 - FRAME));

        assertThat(save(json)).isEqualTo("genLabMacroPrefs");

        ArgumentCaptor<UserProperty> saved = ArgumentCaptor.forClass(UserProperty.class);
        verify(properties).saveProp(saved.capture());
        assertThat(saved.getValue().getValue()).isEqualTo(json);
        assertThat(saved.getValue().getProviderNo()).isEqualTo(PROVIDER);
        assertThat(request.getAttribute("status")).isEqualTo("success");
    }

    @Test
    @DisplayName("text that is not JSON is still reported as such, however long it is")
    void shouldReportInvalidJson_whenTheTextIsAlsoTooLong() {
        assertThat(save("[" + "a".repeat(5000))).isEqualTo("genLabMacroPrefs");

        verify(properties, never()).saveProp(any(UserProperty.class));
        assertThat(request.getAttribute("status")).isEqualTo("error");
    }
}
