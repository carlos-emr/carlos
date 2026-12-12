/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.DemographicSets;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Creating a patient set from the numbered patient fields of the report page: who may do it, what is handed to the
 * set store, and how a size that is not a count within the limit, a blank patient field or a request that is not a
 * POST is refused or skipped. The set store ({@code DemographicSets}) is replaced by a recorder, so only the action's own decisions are
 * pinned. All names and numbers are FAKE.
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("report")
@DisplayName("Creating a patient set from the report page")
class RptCreateDemographicSet2ActionUnitTest extends CarlosUnitTestBase {

    private static final String SET_NAME = "FAKE set";

    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/report/CreateDemographicSet");
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    private SecurityInfoManager security;

    @BeforeEach
    void setUpRequest() {
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        request.getSession().setAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", loggedInInfo);
        request.setParameter("setName", SET_NAME);
        security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_report"), eq("w"), isNull())).thenReturn(true);
    }

    @Test
    @DisplayName("should refuse a user without the report write privilege before any set is built")
    void shouldRefuseTheRequest_whenTheReportWritePrivilegeIsMissing() {
        when(security.hasPrivilege(any(), eq("_report"), eq("w"), isNull())).thenReturn(false);
        request.setParameter("size", "1");
        request.setParameter("demoNo0", "1001");

        try (var created = mockConstruction(DemographicSets.class)) {
            assertThatThrownBy(() -> execute())
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_report)");
            assertThat(created.constructed()).isEmpty();
        }
    }

    @Test
    @DisplayName("should refuse a user who may only read reports, because creating a set needs write")
    void shouldRefuseTheRequest_whenTheUserMayOnlyReadReports() {
        when(security.hasPrivilege(any(), eq("_report"), eq("r"), isNull())).thenReturn(true);
        when(security.hasPrivilege(any(), eq("_report"), eq("w"), isNull())).thenReturn(false);
        request.setParameter("size", "1");
        request.setParameter("demoNo0", "1001");

        try (var created = mockConstruction(DemographicSets.class)) {
            assertThatThrownBy(() -> execute()).isInstanceOf(SecurityException.class);
            assertThat(created.constructed()).isEmpty();
        }
    }

    @Test
    @DisplayName("should hand the set name and the numbered patients, in order, to the set store")
    void shouldAddTheSet_withTheNumberedPatientsInOrder() throws Exception {
        request.setParameter("size", "3");
        request.setParameter("demoNo0", "1001");
        request.setParameter("demoNo1", "1002");
        request.setParameter("demoNo2", "1003");

        try (var created = mockConstruction(DemographicSets.class)) {
            assertThat(execute()).isEqualTo(ActionSupport.SUCCESS);

            assertThat(created.constructed()).hasSize(1);
            verify(created.constructed().get(0)).addDemographicSet(SET_NAME, List.of("1001", "1002", "1003"));
        }
    }

    @Test
    @DisplayName("should read only as many patient fields as the size says")
    void shouldIgnorePatientFieldsBeyondTheSize_whenTheSizeIsSmaller() throws Exception {
        request.setParameter("size", "2");
        request.setParameter("demoNo0", "1001");
        request.setParameter("demoNo1", "1002");
        request.setParameter("demoNo2", "1003");

        try (var created = mockConstruction(DemographicSets.class)) {
            assertThat(execute()).isEqualTo(ActionSupport.SUCCESS);

            verify(created.constructed().get(0)).addDemographicSet(SET_NAME, List.of("1001", "1002"));
        }
    }

    @Test
    @DisplayName("should create no set and still answer success when the size is zero")
    void shouldCreateNoSet_whenTheSizeIsZero() throws Exception {
        request.setParameter("size", "0");
        request.setParameter("demoNo0", "1001");

        try (var created = mockConstruction(DemographicSets.class)) {
            assertThat(execute()).isEqualTo(ActionSupport.SUCCESS);

            assertThat(created.constructed()).isEmpty();
        }
    }

    @Test
    @DisplayName("should skip a numbered patient field that is missing or blank")
    void shouldSkipThePatient_whenANumberedPatientFieldIsMissingOrBlank() throws Exception {
        request.setParameter("size", "3");
        request.setParameter("demoNo0", "1001");
        request.setParameter("demoNo2", " ");

        try (var created = mockConstruction(DemographicSets.class)) {
            assertThat(execute()).isEqualTo(ActionSupport.SUCCESS);

            verify(created.constructed().get(0)).addDemographicSet(SET_NAME, List.of("1001"));
        }
    }

    @ParameterizedTest(name = "size \"{0}\"")
    @ValueSource(strings = {"abc", "", "2.5", "-1", "10001"})
    @DisplayName("should answer 400 and build no set when the size is not a whole number from 0 to the limit")
    void shouldAnswerBadRequest_whenTheSizeIsNotAValidCount(String size) throws Exception {
        request.setParameter("size", size);
        request.setParameter("demoNo0", "1001");

        try (var created = mockConstruction(DemographicSets.class)) {
            assertThat(execute()).isEqualTo(ActionSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(created.constructed()).isEmpty();
        }
    }

    @Test
    @DisplayName("should answer 400 and build no set when no size is sent")
    void shouldAnswerBadRequest_whenNoSizeIsSent() throws Exception {
        try (var created = mockConstruction(DemographicSets.class)) {
            assertThat(execute()).isEqualTo(ActionSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(created.constructed()).isEmpty();
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"GET", "HEAD"})
    @DisplayName("should answer 405 and build no set when the request is not a POST")
    void shouldAnswerMethodNotAllowed_whenTheRequestIsNotAPost(String method) throws Exception {
        request.setMethod(method);
        request.setParameter("size", "1");
        request.setParameter("demoNo0", "1001");

        try (var created = mockConstruction(DemographicSets.class)) {
            assertThat(execute()).isEqualTo(ActionSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
            assertThat(created.constructed()).isEmpty();
        }
    }

    private String execute() throws java.io.IOException {
        try (ServletScope ignored = new ServletScope()) {
            return new RptCreateDemographicSet2Action().execute();
        }
    }

    /** The action reads the servlet request in a field initializer, so the static must answer while it is built. */
    private final class ServletScope implements AutoCloseable {
        private final org.mockito.MockedStatic<ServletActionContext> servlet = mockStatic(ServletActionContext.class);

        ServletScope() {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
        }

        @Override
        public void close() {
            servlet.close();
        }
    }
}
