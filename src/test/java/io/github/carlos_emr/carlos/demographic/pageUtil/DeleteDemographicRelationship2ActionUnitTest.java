/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.CtlRelationshipsDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.RelationshipsDao;
import io.github.carlos_emr.carlos.commn.model.CtlRelationships;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Relationships;
import io.github.carlos_emr.carlos.demographic.service.DemographicRelationshipService;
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
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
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
    private RelationshipsDao relationships;
    private DemographicDao demographicDao;
    private CtlRelationshipsDao relationshipTypes;
    private LoggedInInfo loggedInInfo;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<ServletActionContext> servletContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    @BeforeEach
    void setUp() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        relationships = createAndRegisterMock(RelationshipsDao.class);
        demographicDao = mock(DemographicDao.class);
        relationshipTypes = mock(CtlRelationshipsDao.class);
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

    private DeleteDemographicRelationship2Action action() {
        return new DeleteDemographicRelationship2Action(securityInfoManager,
                new DemographicRelationshipService(securityInfoManager, demographicDao, relationships, relationshipTypes));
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

        assertThat(action().execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(securityInfoManager, relationships);
    }

    @Test
    void shouldThrowSecurityException_whenPostLacksDemographicWritePrivilege() {
        assertThatThrownBy(() -> action().execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");
        verifyNoInteractions(relationships);
    }

    @Test
    void shouldDeleteRelationshipAndInverse_whenBothStoredPatientsAreAuthorized() {
        allowWrite();
        var stored = relationship(10, 1, 2);
        var inverse = relationship(20, 2, 1);
        var otherFacility = relationship(21, 2, 1);
        otherFacility.setFacilityId(3);
        when(relationships.findActive(10)).thenReturn(stored);
        when(relationships.findByDemographicNumber(2)).thenReturn(List.of(otherFacility, inverse));

        assertThat(action().execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(relationships).merge(stored);
        verify(relationships).merge(inverse);
        verify(relationships, never()).merge(otherFacility);
        assertThat(request.getAttribute("demo")).isEqualTo("1");
    }

    @Test
    void shouldPreserveIndependentInverseRows_whenTheConfiguredInverseIsSexSpecific() {
        allowWrite();
        var origin = new Demographic();
        origin.setSex("M");
        when(demographicDao.getDemographicById(1)).thenReturn(origin);
        var parent = new CtlRelationships();
        parent.setMaleInverse("Son");
        parent.setFemaleInverse("Daughter");
        when(relationshipTypes.findByValue("Parent")).thenReturn(parent);
        var stored = relationship(10, 1, 2);
        stored.setRelation("Parent");
        var paired = relationship(20, 2, 1);
        paired.setRelation("Son");
        var wrongSex = relationship(21, 2, 1);
        wrongSex.setRelation("Daughter");
        var independent = relationship(22, 2, 1);
        independent.setRelation("Son");
        independent.setSubDecisionMaker("0");
        when(relationships.findActive(10)).thenReturn(stored);
        when(relationships.findByDemographicNumber(2)).thenReturn(List.of(wrongSex, independent, paired));

        assertThat(action().execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(relationships).merge(stored);
        verify(relationships).merge(paired);
        verify(relationships, never()).merge(wrongSex);
        verify(relationships, never()).merge(independent);
    }

    @ParameterizedTest
    @ValueSource(longs = {0, 1000})
    void shouldRemoveAnAsymmetricPair_whenTheReciprocalRowIsSelected(long timestampDifference) {
        allowWrite();
        request.setParameter("origDemo", "2");
        request.setParameter("id", "20");
        var originalPatient = new Demographic();
        originalPatient.setSex("M");
        var relatedPatient = new Demographic();
        relatedPatient.setSex("F");
        when(demographicDao.getDemographicById(1)).thenReturn(originalPatient);
        when(demographicDao.getDemographicById(2)).thenReturn(relatedPatient);
        var father = new CtlRelationships();
        father.setFemaleInverse("Daughter");
        var son = new CtlRelationships();
        son.setMaleInverse("Father");
        when(relationshipTypes.findByValue("Father")).thenReturn(father);
        when(relationshipTypes.findByValue("Son")).thenReturn(son);
        var reciprocal = relationship(20, 2, 1);
        reciprocal.setRelation("Father");
        reciprocal.setCreator("999998");
        reciprocal.setCreationDate(new java.util.Date(5000 + timestampDifference));
        var original = relationship(10, 1, 2);
        original.setRelation("Son");
        original.setCreator("999998");
        original.setCreationDate(new java.util.Date(5000));
        var independent = relationship(30, 1, 2);
        independent.setRelation("Daughter");
        independent.setCreator("999998");
        independent.setCreationDate(new java.util.Date(10000));
        when(relationships.findActive(20)).thenReturn(reciprocal);
        when(relationships.findByDemographicNumber(1)).thenReturn(List.of(independent, original));

        assertThat(action().execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(relationships).merge(reciprocal);
        verify(relationships).merge(original);
        verify(relationships, never()).merge(independent);
    }

    @ParameterizedTest
    @ValueSource(strings = {"owner", "related patient"})
    void shouldLeaveBothRowsUntouched_whenOwnershipOrRelatedPatientAccessFails(String denied) {
        allowWrite();
        var stored = relationship(10, "owner".equals(denied) ? 3 : 1, 2);
        when(relationships.findActive(10)).thenReturn(stored);
        if ("related patient".equals(denied)) {
            when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 2)).thenReturn(false);
        }

        assertThatThrownBy(() -> action().execute())
                .isInstanceOf(SecurityException.class);
        verify(relationships, never()).findByDemographicNumber(2);
        verify(relationships, never()).merge(any());
    }

    private void allowWrite() {
        request.setParameter("origDemo", "1");
        request.setParameter("id", "10");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "w", null)).thenReturn(true);
        for (int id : List.of(1, 2)) {
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "w", Integer.toString(id))).thenReturn(true);
            when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, id)).thenReturn(true);
            when(demographicDao.lockForMerge(id)).thenReturn(true);
        }
    }

    private static Relationships relationship(int id, int owner, int related) {
        var row = new Relationships();
        row.setId(id);
        row.setDemographicNo(owner);
        row.setRelationDemographicNo(related);
        row.setRelation("Spouse");
        row.setEmergencyContact("1");
        row.setSubDecisionMaker("1");
        row.setDeleted(false);
        return row;
    }
}
