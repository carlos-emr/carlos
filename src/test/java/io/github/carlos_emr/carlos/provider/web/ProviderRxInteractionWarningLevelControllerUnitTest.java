/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.provider.web;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.mockito.ArgumentCaptor;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
class ProviderRxInteractionWarningLevelControllerUnitTest extends CarlosUnitTestBase {

    private static final String PROVIDER = "999998";

    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final LoggedInInfo info = mock(LoggedInInfo.class);
    private MockedStatic<CurrentRequest> context;
    private SecurityInfoManager security;
    private UserPropertyDAO dao;

    @BeforeEach
    void setUp() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        when(info.getLoggedInProviderNo()).thenReturn(PROVIDER);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), info);
        context = mockStatic(CurrentRequest.class);
        context.when(CurrentRequest::getRequest).thenReturn(request);
        context.when(CurrentRequest::getResponse).thenReturn(response);
        dao = createAndRegisterMock(UserPropertyDAO.class);
        when(security.hasPrivilege(info, "_pref", "w", null)).thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        context.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "post"})
    void shouldRefuseWrite_whenRequestIsNotPost(String verb) throws Exception {
        request.setMethod(verb);
        request.addParameter("value", "4");

        assertThat(newController(ProviderRxInteractionWarningLevelController.class).execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(dao);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"5", "-1", "04", "none"})
    void shouldRefuseWrite_whenWarningLevelIsInvalid(String value) throws Exception {
        request.setMethod("POST");
        if (value != null) {
            request.addParameter("value", value);
        }

        assertThat(newController(ProviderRxInteractionWarningLevelController.class).execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(dao);
    }

    @Test
    void shouldSaveWarningLevel_forTheSessionProvider() throws Exception {
        request.setMethod("POST");
        request.addParameter("value", "4");

        assertThat(newController(ProviderRxInteractionWarningLevelController.class).execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getContentAsString()).isEqualToIgnoringWhitespace("ok");
        ArgumentCaptor<UserProperty> saved = ArgumentCaptor.forClass(UserProperty.class);
        verify(dao).saveProp(saved.capture());
        assertThat(saved.getValue().getProviderNo()).isEqualTo(PROVIDER);
        assertThat(saved.getValue().getName()).isEqualTo("rxInteractionWarningLevel");
        assertThat(saved.getValue().getValue()).isEqualTo("4");
    }

    @Test
    void shouldRefuseWrite_whenLoggedInInfoIsMissing() {
        request.setMethod("POST");
        request.addParameter("value", "4");
        request.getSession().invalidate();

        assertThatThrownBy(newController(ProviderRxInteractionWarningLevelController.class)::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_pref)");
        verifyNoInteractions(dao);
    }

    @Test
    void shouldRefuseWrite_withoutPreferenceWrite() {
        request.setMethod("POST");
        request.addParameter("value", "4");
        when(security.hasPrivilege(info, "_pref", "w", null)).thenReturn(false);

        assertThatThrownBy(newController(ProviderRxInteractionWarningLevelController.class)::execute)
                .isInstanceOf(SecurityException.class);
        verifyNoInteractions(dao);
    }

}
