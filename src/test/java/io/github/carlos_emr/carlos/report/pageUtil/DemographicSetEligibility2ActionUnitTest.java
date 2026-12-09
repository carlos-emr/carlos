/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.DemographicSets;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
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
 * Marking the patients of a set ineligible, or deleting them from it, from the set edit page: who may do it, which
 * of the two the request means, and what the action does today when no patient is sent. The set store
 * ({@code DemographicSets}) is replaced by a recorder, so only the action's own decisions are pinned. All names and
 * numbers are FAKE.
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("report")
@DisplayName("Changing the eligibility of the patients in a set")
class DemographicSetEligibility2ActionUnitTest extends CarlosUnitTestBase {

    private static final String SET_NAME = "FAKE set";

    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/report/SetEligibility");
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
    @DisplayName("should refuse a user without the report write privilege before any set is touched")
    void shouldRefuseTheRequest_whenTheReportWritePrivilegeIsMissing() {
        when(security.hasPrivilege(any(), eq("_report"), eq("w"), isNull())).thenReturn(false);
        request.setParameter("demoNo", "1001");

        try (var created = mockConstruction(DemographicSets.class)) {
            assertThatThrownBy(() -> execute())
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_report)");
            assertThat(created.constructed()).isEmpty();
        }
    }

    @Test
    @DisplayName("should refuse a user who may only read reports, because changing eligibility needs write")
    void shouldRefuseTheRequest_whenTheUserMayOnlyReadReports() {
        when(security.hasPrivilege(any(), eq("_report"), eq("r"), isNull())).thenReturn(true);
        when(security.hasPrivilege(any(), eq("_report"), eq("w"), isNull())).thenReturn(false);
        request.setParameter("demoNo", "1001");

        try (var created = mockConstruction(DemographicSets.class)) {
            assertThatThrownBy(() -> execute()).isInstanceOf(SecurityException.class);
            assertThat(created.constructed()).isEmpty();
        }
    }

    @ParameterizedTest(name = "{0} with a delete request")
    @ValueSource(strings = {"GET", "HEAD"})
    @DisplayName("should answer 405 and touch no set when a delete is sent by GET or HEAD")
    void shouldAnswerMethodNotAllowed_whenTheRequestIsNotAPost(String method) {
        request.setMethod(method);
        request.setParameter("demoNo", "1001", "1002");
        request.setParameter("delete", "Delete");

        try (var created = mockConstruction(DemographicSets.class)) {
            assertThat(execute()).isEqualTo(ActionSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
            assertThat(created.constructed()).isEmpty();
        }
    }

    @ParameterizedTest(name = "{0} with no delete word")
    @ValueSource(strings = {"GET", "HEAD"})
    @DisplayName("should answer 405 and touch no set when patients are marked ineligible by GET or HEAD")
    void shouldAnswerMethodNotAllowed_whenAnIneligibleRequestIsNotAPost(String method) {
        request.setMethod(method);
        request.setParameter("demoNo", "1001", "1002");

        try (var created = mockConstruction(DemographicSets.class)) {
            assertThat(execute()).isEqualTo(ActionSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
            assertThat(created.constructed()).isEmpty();
        }
    }

    @Test
    @DisplayName("should refuse a GET from a user without the report write privilege with the security error, not a 405")
    void shouldRefuseTheRequest_whenAGetComesFromAUserWithoutWritePrivilege() {
        when(security.hasPrivilege(any(), eq("_report"), eq("w"), isNull())).thenReturn(false);
        request.setMethod("GET");

        try (var created = mockConstruction(DemographicSets.class)) {
            assertThatThrownBy(() -> execute())
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_report)");
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(created.constructed()).isEmpty();
        }
    }

    @Test
    @DisplayName("should mark every sent patient ineligible in the named set when the request is not a delete")
    void shouldMarkEachPatientIneligible_whenTheRequestIsNotADelete() {
        request.setParameter("demoNo", "1001", "1002");

        try (var created = mockConstruction(DemographicSets.class)) {
            assertThat(execute()).isEqualTo(ActionSupport.SUCCESS);

            DemographicSets sets = created.constructed().get(0);
            verify(sets).setDemographicIneligible(SET_NAME, "1001");
            verify(sets).setDemographicIneligible(SET_NAME, "1002");
            verify(sets, never()).setDemographicDelete(anyString(), anyString());
        }
    }

    @Test
    @DisplayName("should delete every sent patient from the named set when the request says Delete")
    void shouldDeleteEachPatient_whenTheRequestSaysDelete() {
        request.setParameter("demoNo", "1001", "1002");
        request.setParameter("delete", "Delete");

        try (var created = mockConstruction(DemographicSets.class)) {
            assertThat(execute()).isEqualTo(ActionSupport.SUCCESS);

            DemographicSets sets = created.constructed().get(0);
            verify(sets).setDemographicDelete(SET_NAME, "1001");
            verify(sets).setDemographicDelete(SET_NAME, "1002");
            verify(sets, never()).setDemographicIneligible(anyString(), anyString());
        }
    }

    @ParameterizedTest(name = "delete=\"{0}\"")
    @ValueSource(strings = {"delete", "DELETE", "Remove", ""})
    @DisplayName("should treat any delete value other than the exact word Delete as a plain ineligible request")
    void shouldMarkIneligible_whenTheDeleteValueIsNotTheExactWord(String value) {
        request.setParameter("demoNo", "1001");
        request.setParameter("delete", value);

        try (var created = mockConstruction(DemographicSets.class)) {
            assertThat(execute()).isEqualTo(ActionSupport.SUCCESS);

            DemographicSets sets = created.constructed().get(0);
            verify(sets).setDemographicIneligible(SET_NAME, "1001");
            verify(sets, never()).setDemographicDelete(anyString(), anyString());
        }
    }

    @Test
    @DisplayName("should change nothing and still answer success when no patient is sent and it is not a delete")
    void shouldChangeNothing_whenNoPatientIsSent() {
        try (var created = mockConstruction(DemographicSets.class)) {
            assertThat(execute()).isEqualTo(ActionSupport.SUCCESS);

            verifyNoMoreInteractions(created.constructed().get(0));
        }
    }

    /**
     * Current behaviour, pinned so that a change to it is deliberate: the delete branch reads the length of the
     * patient list before it checks that there is one, so a delete with no patient sent ends the request with a
     * {@code NullPointerException} (a server error) and the set is untouched.
     */
    @Test
    @DisplayName("should throw a null pointer error, as the current behaviour, when Delete is sent with no patient")
    void shouldThrowNullPointerException_asTheCurrentBehaviourWhenDeleteComesWithNoPatient() {
        request.setParameter("delete", "Delete");

        try (var created = mockConstruction(DemographicSets.class)) {
            assertThatThrownBy(() -> execute()).isInstanceOf(NullPointerException.class);

            verifyNoMoreInteractions(created.constructed().get(0));
        }
    }

    private String execute() {
        try (ServletScope ignored = new ServletScope()) {
            return new DemographicSetEligibility2Action().execute();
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
