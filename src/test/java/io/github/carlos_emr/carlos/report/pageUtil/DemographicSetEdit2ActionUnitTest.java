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
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.DemographicSets;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import java.util.Map;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * The set edit page: who may open it and what it is given to show. The set store ({@code DemographicSets}) is
 * replaced by a stand-in that answers a fixed list, so only the action's own decisions are pinned. All names and
 * numbers are FAKE.
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("report")
@DisplayName("Opening the patient set edit page")
class DemographicSetEdit2ActionUnitTest extends CarlosUnitTestBase {

    private static final String SET_NAME = "FAKE set";
    private static final List<Map<String, String>> SET_ROWS = List.of(Map.of("demographic_no", "1001"));

    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/report/DemographicSetEdit");
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    private SecurityInfoManager security;

    @BeforeEach
    void setUpRequest() {
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        request.getSession().setAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", loggedInInfo);
        security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_report"), eq("r"), isNull())).thenReturn(true);
    }

    @Test
    @DisplayName("should refuse a user without the report read privilege before any set is read")
    void shouldRefuseTheRequest_whenTheReportReadPrivilegeIsMissing() {
        when(security.hasPrivilege(any(), eq("_report"), eq("r"), isNull())).thenReturn(false);
        request.setParameter("patientSet", SET_NAME);

        try (var created = mockConstruction(DemographicSets.class)) {
            assertThatThrownBy(() -> execute())
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_report)");
            assertThat(created.constructed()).isEmpty();
        }
    }

    @Test
    @DisplayName("should refuse a user who may only write reports, because opening the page asks for read")
    void shouldRefuseTheRequest_whenTheUserMayOnlyWriteReports() {
        when(security.hasPrivilege(any(), eq("_report"), eq("r"), isNull())).thenReturn(false);
        when(security.hasPrivilege(any(), eq("_report"), eq("w"), isNull())).thenReturn(true);
        request.setParameter("patientSet", SET_NAME);

        try (var created = mockConstruction(DemographicSets.class)) {
            assertThatThrownBy(() -> execute()).isInstanceOf(SecurityException.class);
            assertThat(created.constructed()).isEmpty();
        }
    }

    @Test
    @DisplayName("should hand the named set's rows and its name to the page")
    void shouldPublishTheRowsAndTheName_whenTheSetIsNamed() {
        request.setParameter("patientSet", SET_NAME);

        try (var created = mockConstruction(DemographicSets.class,
                (sets, context) -> when(sets.getDemographicSetExt(SET_NAME)).thenReturn(SET_ROWS))) {
            assertThat(execute()).isEqualTo(ActionSupport.SUCCESS);

            assertThat(created.constructed()).hasSize(1);
            assertThat(request.getAttribute("SET")).isSameAs(SET_ROWS);
            assertThat(request.getAttribute("setname")).isEqualTo(SET_NAME);
        }
    }

    @Test
    @DisplayName("should ask for the set with no name, as the current behaviour, when no set is named")
    void shouldAskForTheUnnamedSet_asTheCurrentBehaviour_whenNoSetIsNamed() {
        try (var created = mockConstruction(DemographicSets.class,
                (sets, context) -> when(sets.getDemographicSetExt(isNull())).thenReturn(SET_ROWS))) {
            assertThat(execute()).isEqualTo(ActionSupport.SUCCESS);

            assertThat(request.getAttribute("SET")).isSameAs(SET_ROWS);
            assertThat(request.getAttribute("setname")).isNull();
        }
    }

    private String execute() {
        try (ServletScope ignored = new ServletScope()) {
            return new DemographicSetEdit2Action().execute();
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
