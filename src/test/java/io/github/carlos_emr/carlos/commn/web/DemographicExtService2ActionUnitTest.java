/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.commn.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.log.LogAction;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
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

@Tag("unit")
class DemographicExtService2ActionUnitTest extends CarlosUnitTestBase {

    private static final String PROVIDER = "999998";

    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final LoggedInInfo info = mock(LoggedInInfo.class);
    private MockedStatic<ServletActionContext> context;
    private SecurityInfoManager security;
    private DemographicExtDao dao;

    @BeforeEach
    void setUp() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        when(info.getLoggedInProviderNo()).thenReturn(PROVIDER);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), info);
        context = mockStatic(ServletActionContext.class);
        context.when(ServletActionContext::getRequest).thenReturn(request);
        context.when(ServletActionContext::getResponse).thenReturn(response);
        dao = createAndRegisterMock(DemographicExtDao.class);
        when(security.hasPrivilege(info, "_demographic", "w", null)).thenReturn(true);
        request.addParameter("demographicNo", "42");
        request.addParameter("key", "test-key");
        request.addParameter("value", "test-value");
    }

    @AfterEach
    void tearDown() {
        context.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldRefuseWrite_whenRequestIsNotPost(String verb) throws Exception {
        request.setMethod(verb);

        assertThat(new DemographicExtService2Action().execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(dao);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldSaveExtension_whenPostedByAuthorizedProvider() throws Exception {
        request.setMethod("POST");
        doAnswer(call -> {
            DemographicExt value = call.getArgument(0);
            assertThat(value.getDemographicNo()).isEqualTo(42);
            assertThat(value.getKey()).isEqualTo("test-key");
            assertThat(value.getValue()).isEqualTo("test-value");
            assertThat(value.getProviderNo()).isEqualTo(PROVIDER);
            value.setId(7);
            return null;
        }).when(dao).persist(any(DemographicExt.class));

        assertThat(new DemographicExtService2Action().execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(new ObjectMapper().readTree(response.getContentAsString()).path("value").asText())
                .isEqualTo("7");
        verify(dao).persist(any(DemographicExt.class));
        logActionMock.verify(() -> LogAction.addLog(PROVIDER, "write", "7", "test-value"));
    }

    @Test
    void shouldUpdateExistingExtension_whenPostedByAuthorizedProvider() throws Exception {
        request.setMethod("POST");
        DemographicExt existing = new DemographicExt();
        existing.setId(7);
        existing.setValue("old-value");
        when(dao.getDemographicExt(42, "test-key")).thenReturn(existing);

        assertThat(new DemographicExtService2Action().execute()).isEqualTo(ActionSupport.NONE);
        assertThat(existing.getValue()).isEqualTo("test-value");
        verify(dao).merge(existing);
        logActionMock.verify(() -> LogAction.addLog(PROVIDER, "write", "7", "test-value"));
    }

    @Test
    void shouldRefuseWrite_withoutDemographicWrite() {
        request.setMethod("POST");
        when(security.hasPrivilege(info, "_demographic", "w", null)).thenReturn(false);

        assertThatThrownBy(new DemographicExtService2Action()::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");
        verifyNoInteractions(dao);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldRefuseWrite_whenLoggedInInfoIsMissing() {
        request.setMethod("POST");
        request.getSession().invalidate();

        assertThatThrownBy(new DemographicExtService2Action()::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_demographic");
        verifyNoInteractions(dao);
        logActionMock.verifyNoInteractions();
    }

}
