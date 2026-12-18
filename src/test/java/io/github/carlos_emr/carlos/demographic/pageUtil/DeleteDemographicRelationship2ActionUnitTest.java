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
import io.github.carlos_emr.carlos.utility.RefusalNotice;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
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
        loggedInInfoMock.when(() -> LoggedInInfo.requireLoggedInInfoFromSession(any(HttpServletRequest.class)))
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
    void shouldRejectTheRequest_whenTheSessionHasEnded() {
        loggedInInfoMock.when(() -> LoggedInInfo.requireLoggedInInfoFromSession(request)).thenReturn(null);

        assertThatThrownBy(() -> action().execute()).isInstanceOf(SecurityException.class);
        verifyNoInteractions(relationships);
    }

    @ParameterizedTest
    @CsvSource({"origDemo, 0", "id, 0", "id, non-numeric"})
    void shouldRejectAnInvalidIdentifier_beforeLookingUpRelationships(String parameter, String value) {
        allowWrite();
        request.setParameter(parameter, value);

        assertThat(action().execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verifyNoInteractions(relationships);
    }

    @Test
    void shouldReturnNotFound_whenTheRelatedPatientDisappearsBeforeLocking() {
        allowWrite();
        var stored = relationship(10, 1, 2);
        when(relationships.findActive(10)).thenReturn(stored);
        when(demographicDao.lockForMerge(2)).thenReturn(false);

        assertThat(action().execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        verify(relationships, never()).merge(any());
    }

    @Test
    void shouldDeleteRelationshipAndInverse_whenBothStoredPatientsAreAuthorized() {
        allowWrite();
        request.setParameter("demo", "3");
        request.setParameter("remarks", "4");
        var stored = relationship(10, 1, 2);
        var inverse = relationship(20, 2, 1);
        stamp(stored, 5000);
        stamp(inverse, 5000);
        var otherFacility = relationship(21, 2, 1);
        otherFacility.setFacilityId(3);
        when(relationships.findActive(10)).thenReturn(stored);
        when(relationships.findByDemographicNumber(1)).thenReturn(List.of(stored));
        when(relationships.findByDemographicNumber(2)).thenReturn(List.of(otherFacility, inverse));

        assertThat(action().execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(relationships).merge(stored);
        verify(relationships).merge(inverse);
        verify(relationships, never()).merge(otherFacility);
        assertThat(request.getAttribute("demo")).isEqualTo("1");
    }

    @Test
    void shouldPreserveIndependentInverseRows_whenOneRowSharesTheOriginalTimestamp() {
        allowWrite();
        var parent = new CtlRelationships();
        parent.setMaleInverse("Son");
        parent.setFemaleInverse("Daughter");
        when(relationshipTypes.findByValue("Parent")).thenReturn(parent);
        var stored = relationship(10, 1, 2);
        stored.setRelation("Parent");
        stamp(stored, 5000);
        var paired = relationship(20, 2, 1);
        paired.setRelation("Son");
        stamp(paired, 5000);
        var separate = relationship(21, 2, 1);
        separate.setRelation("Daughter");
        stamp(separate, 8000);
        var independent = relationship(22, 2, 1);
        independent.setRelation("Son");
        independent.setSubDecisionMaker("0");
        stamp(independent, 5000);
        when(relationships.findActive(10)).thenReturn(stored);
        when(relationships.findByDemographicNumber(1)).thenReturn(List.of(stored));
        when(relationships.findByDemographicNumber(2)).thenReturn(List.of(separate, independent, paired));

        assertThat(action().execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(relationships).merge(stored);
        verify(relationships).merge(paired);
        verify(relationships, never()).merge(separate);
        verify(relationships, never()).merge(independent);
    }

    @ParameterizedTest
    @CsvSource({"true, 0", "false, 1000", "true, 5000", "false, 5000"})
    void shouldRemoveTheRecordedPair_afterSexCorrectionAndDespiteDifferentTimestamps(boolean selectInverse, long timestampDifference) {
        allowWrite();
        if (selectInverse) {
            request.setParameter("origDemo", "2");
            request.setParameter("id", "20");
        }
        var originalPatient = new Demographic();
        originalPatient.setSex("F");
        var relatedPatient = new Demographic();
        relatedPatient.setSex("F");
        when(demographicDao.getDemographicById(1)).thenReturn(originalPatient);
        when(demographicDao.getDemographicById(2)).thenReturn(relatedPatient);
        var father = new CtlRelationships();
        father.setFemaleInverse("Daughter");
        var son = new CtlRelationships();
        son.setMaleInverse("Father");
        son.setFemaleInverse("Mother");
        when(relationshipTypes.findByValue("Father")).thenReturn(father);
        when(relationshipTypes.findByValue("Son")).thenReturn(son);
        var reciprocal = relationship(20, 2, 1);
        reciprocal.setRelation("Father");
        reciprocal.setReciprocalToken(UUID.randomUUID().toString());
        stamp(reciprocal, 5000 + timestampDifference);
        var original = relationship(10, 1, 2);
        original.setRelation("Son");
        original.setReciprocalToken(reciprocal.getReciprocalToken());
        stamp(original, 5000);
        var independent = relationship(30, 1, 2);
        independent.setRelation("Daughter");
        independent.setCreator("999997");
        independent.setCreationDate(new Date(10000));
        if (selectInverse) when(relationships.findActive(20)).thenReturn(reciprocal);
        else when(relationships.findActive(10)).thenReturn(original);
        when(relationships.findByDemographicNumber(1)).thenReturn(List.of(independent, original));
        when(relationships.findByDemographicNumber(2)).thenReturn(List.of(reciprocal));

        assertThat(action().execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(relationships).merge(reciprocal);
        verify(relationships).merge(original);
        verify(relationships, never()).merge(independent);
        verify(demographicDao, never()).getDemographicById(anyInt());
    }

    @Test
    void shouldArchiveOnlyTheIndependentRow_whenACompatibleRelationshipExistsOnTheOtherChart() {
        allowWrite();
        var selected = relationship(10, 1, 2);
        selected.setRelation("Uncle");
        selected.setReciprocalToken(Relationships.UNPAIRED_TOKEN);
        var independent = relationship(20, 2, 1);
        independent.setRelation("Niece");
        independent.setReciprocalToken(Relationships.UNPAIRED_TOKEN);
        stamp(selected, 5000);
        stamp(independent, 5000);
        var uncle = new CtlRelationships();
        uncle.setFemaleInverse("Niece");
        when(relationshipTypes.findByValue("Uncle")).thenReturn(uncle);
        when(relationships.findActive(10)).thenReturn(selected);
        when(relationships.findByDemographicNumber(2)).thenReturn(List.of(independent));

        assertThat(action().execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(selected.getDeleted()).isTrue();
        assertThat(independent.getDeleted()).isFalse();
        verify(relationships).merge(selected);
        verify(relationships, never()).merge(independent);
    }

    @Test
    void shouldRequireReconciliation_whenLegacyRolesMatchButThereIsNoSharedCreationEvidence() {
        allowWrite();
        var selected = relationship(10, 1, 2);
        var reverse = relationship(20, 2, 1);
        stamp(selected, 5000);
        stamp(reverse, 10000);
        when(relationships.findActive(10)).thenReturn(selected);
        when(relationships.findByDemographicNumber(2)).thenReturn(List.of(reverse));

        assertThat(action().execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(response.getErrorMessage()).contains("Reconcile");
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo("error.refusal.demographicRelationshipConflict");
        verify(relationships, never()).merge(any());
    }

    @Test
    void shouldRequireReconciliation_whenTheRecordedPairIsMissingItsInverse() {
        allowWrite();
        var selected = relationship(10, 1, 2);
        selected.setReciprocalToken(UUID.randomUUID().toString());
        when(relationships.findActive(10)).thenReturn(selected);

        assertThat(action().execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        verify(relationships, never()).merge(any());
    }

    @Test
    void shouldPropagateAResponseFailure_whenReportingAnUncertainPair() throws IOException {
        allowWrite();
        var selected = relationship(10, 1, 2);
        selected.setReciprocalToken(UUID.randomUUID().toString());
        when(relationships.findActive(10)).thenReturn(selected);
        var failedResponse = mock(HttpServletResponse.class);
        servletContextMock.when(ServletActionContext::getResponse).thenReturn(failedResponse);
        doThrow(new IOException("Synthetic response failure")).when(failedResponse).sendError(anyInt(), anyString());

        assertThatThrownBy(action()::execute).isInstanceOf(UncheckedIOException.class).hasCauseInstanceOf(IOException.class);
        verify(relationships, never()).merge(any());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldLeaveBothChartsUntouched_whenEitherDirectionHasAmbiguousLegacyRows(boolean ambiguousSource) {
        allowWrite();
        var selected = relationship(10, 1, 2);
        var reverse = relationship(20, 2, 1);
        var competing = ambiguousSource ? relationship(30, 1, 2) : relationship(30, 2, 1);
        stamp(selected, 5000);
        stamp(reverse, 5000);
        stamp(competing, 5000);
        when(relationships.findActive(10)).thenReturn(selected);
        when(relationships.findByDemographicNumber(2)).thenReturn(ambiguousSource ? List.of(reverse) : List.of(reverse, competing));
        if (ambiguousSource) when(relationships.findByDemographicNumber(1)).thenReturn(List.of(selected, competing));

        assertThat(action().execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        verify(relationships, never()).merge(any());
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

    private static void stamp(Relationships row, long timestamp) {
        row.setCreator("999998");
        row.setCreationDate(new Date(timestamp));
    }
}
