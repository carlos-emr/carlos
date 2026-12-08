/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import io.github.carlos_emr.carlos.demographic.data.DemographicRelationship;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests verifying HTTP method enforcement and privilege checks on
 * {@link DeleteDemographicRelationship2Action}.
 *
 * @since 2026-12-04
 */
@Tag("unit")
@Tag("fast")
class DeleteDemographicRelationship2ActionUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private LoggedInInfo loggedInInfo;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<ServletActionContext> servletContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    @BeforeEach
    void setUp() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        loggedInInfo = mock(LoggedInInfo.class);
        request = new MockHttpServletRequest("POST", "/carlos/demographic/DeleteRelation");
        request.setContextPath("/carlos");
        response = new MockHttpServletResponse();

        servletContextMock = mockStatic(ServletActionContext.class);
        servletContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletContextMock.when(ServletActionContext::getResponse).thenReturn(response);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
    }

    @AfterEach
    void tearDown() {
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (servletContextMock != null) {
            servletContextMock.close();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT"})
    void shouldRejectNonPostRequest_withMethodNotAllowedBeforePrivilegeOrDelete(String httpMethod) {
        request.setMethod(httpMethod);
        request.setParameter("id", "10");

        try (MockedConstruction<DemographicRelationship> relationshipMock =
                mockConstruction(DemographicRelationship.class)) {
            String result = new DeleteDemographicRelationship2Action().execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
            verifyNoInteractions(securityInfoManager);
            assertThat(relationshipMock.constructed()).isEmpty();
        }
    }

    @Test
    void shouldThrowSecurityException_whenPostLacksDemographicWritePrivilege() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "w", null)).thenReturn(false);

        try (MockedConstruction<DemographicRelationship> relationshipMock =
                mockConstruction(DemographicRelationship.class)) {
            DeleteDemographicRelationship2Action action = new DeleteDemographicRelationship2Action();
            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_demographic)");
            assertThat(relationshipMock.constructed()).isEmpty();
        }
    }

    @Test
    void shouldDeleteRelationshipAndSubRelation_whenPostIsAuthorized() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "w", null)).thenReturn(true);
        request.setParameter("id", "10");
        request.setParameter("idRel", "20");

        try (MockedConstruction<DemographicRelationship> relationshipMock =
                mockConstruction(DemographicRelationship.class, (mock, context) -> {
                    when(mock.getDemographicRelationshipsByID("10")).thenReturn(new ArrayList<>(List.of(
                            Map.of("demographic_no", "1", "relation_demographic_no", "2", "relation", "Spouse"))));
                    when(mock.getDemographicRelationships("2")).thenReturn(new ArrayList<>(List.of(
                            Map.of("demographic_no", "1", "relation", "Spouse", "id", "20"))));
                })) {
            String result = new DeleteDemographicRelationship2Action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(relationshipMock.constructed()).hasSize(3);
            DemographicRelationship deleter = relationshipMock.constructed().get(2);
            verify(deleter).deleteDemographicRelationship("10");
            verify(deleter).deleteDemographicRelationship("20");
        }
    }
}
