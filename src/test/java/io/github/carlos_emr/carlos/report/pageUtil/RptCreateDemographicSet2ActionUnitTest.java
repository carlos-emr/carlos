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
import java.util.Arrays;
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
 * set store, and what the action does today with a size that is not a number or with a patient field that is
 * missing. The set store ({@code DemographicSets}) is replaced by a recorder, so only the action's own decisions are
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

    @ParameterizedTest(name = "size \"{0}\"")
    @ValueSource(strings = {"0", "-1"})
    @DisplayName("should create no set and still answer success when the size is zero or negative")
    void shouldCreateNoSet_whenTheSizeIsNotPositive(String size) throws Exception {
        request.setParameter("size", size);
        request.setParameter("demoNo0", "1001");

        try (var created = mockConstruction(DemographicSets.class)) {
            assertThat(execute()).isEqualTo(ActionSupport.SUCCESS);

            assertThat(created.constructed()).isEmpty();
        }
    }

    /**
     * Current behaviour, pinned so that a change to it is deliberate: a patient field that is missing is not skipped,
     * it becomes a {@code null} entry in the list handed to the set store.
     */
    @Test
    @DisplayName("should pass a null entry on, as the current behaviour, when a numbered patient field is missing")
    void shouldPassANullEntryOn_asTheCurrentBehaviour_whenAPatientFieldIsMissing() throws Exception {
        request.setParameter("size", "2");
        request.setParameter("demoNo0", "1001");

        try (var created = mockConstruction(DemographicSets.class)) {
            assertThat(execute()).isEqualTo(ActionSupport.SUCCESS);

            verify(created.constructed().get(0)).addDemographicSet(SET_NAME, Arrays.asList("1001", null));
        }
    }

    /**
     * Current behaviour, pinned so that a change to it is deliberate: the size is parsed without a guard, so a size
     * that is not a whole number ends the request with a {@code NumberFormatException} (a server error) and no set
     * is built.
     */
    @ParameterizedTest(name = "size \"{0}\"")
    @ValueSource(strings = {"abc", "", "2.5", " 2"})
    @DisplayName("should throw a number format error, as the current behaviour, when the size is not a whole number")
    void shouldThrowNumberFormatException_asTheCurrentBehaviour_whenTheSizeIsNotANumber(String size) {
        request.setParameter("size", size);

        try (var created = mockConstruction(DemographicSets.class)) {
            assertThatThrownBy(() -> execute()).isInstanceOf(NumberFormatException.class);
            assertThat(created.constructed()).isEmpty();
        }
    }

    @Test
    @DisplayName("should throw a number format error, as the current behaviour, when no size is sent")
    void shouldThrowNumberFormatException_asTheCurrentBehaviour_whenNoSizeIsSent() {
        try (var created = mockConstruction(DemographicSets.class)) {
            assertThatThrownBy(() -> execute()).isInstanceOf(NumberFormatException.class);
            assertThat(created.constructed()).isEmpty();
        }
    }

    private String execute() {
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
