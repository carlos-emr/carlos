/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.lab.service;

import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentResultsDao.InboxDocument;
import io.github.carlos_emr.carlos.commn.dao.DocumentResultsDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import io.github.carlos_emr.carlos.commn.model.QueueDocumentLink;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.daos.security.SecuserroleDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManagerImpl;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.anyCollection;
import static org.mockito.Mockito.anyList;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
class InboxReportAccessServiceUnitTest extends CarlosUnitTestBase {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldEvaluateEveryActiveQueueAndProviderOverrideInOneBatch(boolean reversed) {
        var user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("74");
        var security = new SecurityInfoManagerImpl();
        var roles = mock(SecuserroleDao.class);
        ReflectionTestUtils.setField(security, "secUserRoleDao", roles);
        ReflectionTestUtils.setField(security, "secRoleDao", mock(SecRoleDao.class));
        var doctor = new Secuserrole();
        doctor.setRoleName("doctor");
        doctor.setActiveyn(1);
        when(roles.findActiveByProviderNo("74")).thenReturn(List.of(doctor));
        var privileges = createAndRegisterMock(SecObjPrivilegeDao.class);
        when(privileges.findByObjectNames(anyList())).thenReturn(List.of(
                privilege("doctor", "_edoc", "r"), privilege("doctor", "_queue.5", "r"),
                privilege("doctor", "_queue.6", "x"), privilege("74", "_queue.6", "o")));
        var routes = mock(PatientLabRoutingDao.class);
        var links = mock(CtlDocumentDao.class);
        var docs = mock(DocumentResultsDao.class);
        var queues = mock(QueueDocumentLinkDao.class);
        var access = new InboxReportAccessService(security, routes, mock(HRMDocumentToDemographicDao.class),
                docs, queues, links, mock(ProgramManager2.class));
        var ids = List.of(60, 61, 62, 63, 64, 65, 66, 67, 68);
        var docsInStore = ids.stream().filter(id -> id != 68).map(id -> new InboxDocument(id, null, false)).toList();
        when(docs.findInboxAccess(ids)).thenReturn(docsInStore);
        when(docs.findSentToProvider(ids, "74")).thenReturn(Set.of(64, 65, 66, 68));
        var queueLinks = List.of(queue(60, 5, "A"), queue(60, 6, "A"), queue(61, 6, "A"),
                queue(62, 5, "I"), queue(63, 1, "A"), queue(64, 6, "A"), queue(66, 1, "A"),
                queue(67, 5, "A"), queue(67, 1, "A"));
        when(queues.findQueueLinksByDocumentIds(ids)).thenReturn(reversed ? queueLinks.reversed() : queueLinks);

        // A direct delivery is still subject to stored queue restrictions. A default queue
        // or an inactive grant alone never delivers an item to a different provider.
        assertThat(access.readableInboxDocuments(user, new java.util.LinkedHashSet<>(ids)))
                .containsExactlyInAnyOrder(60, 65, 66, 67);
        verify(roles).findActiveByProviderNo("74");
        verify(privileges).findByObjectNames(anyList());
        verify(docs).findInboxAccess(ids);
        verify(links).findDemographicLinksByDocumentNos(ids);
        verify(routes).findDocRoutesByDocumentNos(ids);
        verify(queues).findQueueLinksByDocumentIds(ids);
        verify(docs).findSentToProvider(ids, "74");
        verifyNoMoreInteractions(roles, privileges, docs, links, routes, queues);
    }

    private static QueueDocumentLink queue(int document, int queue, String status) {
        var link = new QueueDocumentLink();
        link.setDocId(document);
        link.setQueueId(queue);
        link.setStatus(status);
        return link;
    }

    private static SecObjPrivilege privilege(String role, String object, String rights) {
        var row = new SecObjPrivilege();
        row.setId(new SecObjPrivilegePrimaryKey(role, object));
        row.setPrivilege(rights);
        row.setPriority(0);
        return row;
    }

    @Test
    void shouldCheckAllChartLinksDisplayedPatientAndProgramsAndPropagateFailures() {
        var user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("74");
        var security = mock(SecurityInfoManager.class);
        var policy = mock(SecurityInfoManager.PrivilegeSnapshot.class);
        when(security.readOnlySnapshot(eq(user), anyCollection())).thenReturn(policy);
        when(policy.hasPrivilegeOrThrow("_edoc", "r", null)).thenReturn(true);
        when(policy.isAllowedAccessToPatientRecord(10)).thenReturn(true);
        when(policy.hasPrivilegeOrThrow("_edoc", "r", "10")).thenReturn(true);
        var routes = mock(PatientLabRoutingDao.class);
        var links = mock(CtlDocumentDao.class);
        var docs = mock(DocumentResultsDao.class);
        var queues = mock(QueueDocumentLinkDao.class);
        var programs = createAndRegisterMock(ProgramManager2.class);
        var access = new InboxReportAccessService(security, routes, mock(HRMDocumentToDemographicDao.class),
                docs, queues, links, programs);
        var membership = new ProgramProvider();
        membership.setProgramId(2L);
        when(programs.getProgramDomain(user, "74")).thenReturn(List.of(membership));
        when(docs.findInboxAccess(anyCollection())).thenReturn(List.of(
                new InboxDocument(60, 2, true), new InboxDocument(61, 3, true),
                new InboxDocument(62, null, false), new InboxDocument(63, null, false),
                new InboxDocument(64, null, false)));
        var link = new CtlDocument();
        link.setId(new CtlDocumentPK("demographic", 11, 62));
        when(links.findDemographicLinksByDocumentNos(anyCollection())).thenReturn(List.of(link));
        when(routes.findDocRoutesByDocumentNos(anyCollection())).thenReturn(List.of(
                new PatientLabRouting(63, "DOC", 10), new PatientLabRouting(63, "DOC", 11)));
        when(docs.findSentToProvider(anyCollection(), eq("74"))).thenReturn(Set.of(60, 61, 62, 63, 64));
        var displayed = Map.of(60, 10, 61, -1, 62, 10, 63, 10, 64, 11);
        assertThat(access.readableDisplayedDocuments(user, displayed)).containsExactly(60);
        verify(programs).getProgramDomain(user, "74");

        when(policy.isAllowedAccessToPatientRecord(11)).thenReturn(true);
        assertThat(access.readableDisplayedDocuments(user, displayed)).containsExactly(60);
        when(policy.hasPrivilegeOrThrow("_edoc", "r", "11")).thenReturn(true);
        assertThat(access.readableDisplayedDocuments(user, displayed)).containsExactly(60, 62, 63, 64);
        when(policy.hasPrivilegeOrThrow("_edoc", "r", null)).thenReturn(false);
        assertThat(access.readableDisplayedDocuments(user, displayed)).isEmpty();
        when(policy.hasPrivilegeOrThrow("_edoc", "r", null)).thenThrow(new IllegalStateException("offline"));
        assertThatThrownBy(() -> access.readableDisplayedDocuments(user, displayed))
                .isInstanceOf(IllegalStateException.class).hasMessage("offline");
    }

    @Test
    void shouldCountEveryPendingDeliveryWithoutLookingUpTheProviderAgain() {
        var user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("74");
        var security = mock(SecurityInfoManager.class);
        var policy = mock(SecurityInfoManager.PrivilegeSnapshot.class);
        when(security.readOnlySnapshot(eq(user), anyCollection())).thenReturn(policy);
        when(policy.hasPrivilegeOrThrow("_edoc", "r", null)).thenReturn(true);
        var links = mock(CtlDocumentDao.class);
        var docs = mock(DocumentResultsDao.class);
        var queues = mock(QueueDocumentLinkDao.class);
        var access = new InboxReportAccessService(security, mock(PatientLabRoutingDao.class),
                mock(HRMDocumentToDemographicDao.class), docs, queues, links, mock(ProgramManager2.class));
        when(docs.findInboxAccess(List.of(60))).thenReturn(List.of(new InboxDocument(60, null, false)));
        var pending = new ProviderLabRoutingModel();
        pending.setLabType("DOC");
        pending.setLabNo(60);
        assertThat(access.countVisible(user, List.of(pending, pending))).isEqualTo(2);
        verify(docs).findInboxAccess(List.of(60));
        verifyNoMoreInteractions(docs);
    }

    @Test
    void shouldReleaseOwnershipBatches_whenCountingMoreThanOnePageOfPendingDocuments() throws Exception {
        var method = InboxReportAccessService.class.getMethod("countVisible", LoggedInInfo.class, List.class);
        var transactions = new AnnotationTransactionAttributeSource();
        assertThat(transactions.getTransactionAttribute(method, InboxReportAccessService.class))
                .as("The full backlog must not share a Hibernate persistence context").isNull();

        var user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("74");
        var security = mock(SecurityInfoManager.class);
        var policy = mock(SecurityInfoManager.PrivilegeSnapshot.class);
        when(security.readOnlySnapshot(eq(user), anyCollection())).thenReturn(policy);
        when(policy.hasPrivilegeOrThrow("_edoc", "r", null)).thenReturn(true);
        var routes = mock(PatientLabRoutingDao.class);
        var links = mock(CtlDocumentDao.class);
        var queues = mock(QueueDocumentLinkDao.class);
        var docs = mock(DocumentResultsDao.class);
        var access = new InboxReportAccessService(security, routes, mock(HRMDocumentToDemographicDao.class),
                docs, queues, links, mock(ProgramManager2.class));
        var backlog = java.util.stream.IntStream.rangeClosed(1, 501).mapToObj(id -> {
            var route = new ProviderLabRoutingModel();
            route.setLabType("DOC");
            route.setLabNo(id);
            return route;
        }).toList();
        var sizes = new java.util.ArrayList<Integer>();
        when(docs.findInboxAccess(anyCollection())).thenAnswer(call -> {
            java.util.Collection<Integer> ids = call.getArgument(0);
            sizes.add(ids.size());
            return ids.stream().map(id -> new InboxDocument(id, null, false)).toList();
        });
        assertThat(access.countVisible(user, backlog)).isEqualTo(501);
        assertThat(sizes).containsExactly(500, 1);
        var twoBatches = org.mockito.Mockito.times(2);
        verify(links, twoBatches).findDemographicLinksByDocumentNos(anyCollection());
        verify(queues, twoBatches).findQueueLinksByDocumentIds(anyCollection());
        verify(routes, twoBatches).findDocRoutesByDocumentNos(anyCollection());
        verifyNoMoreInteractions(links, queues, routes);
    }

    @Test
    void shouldCheckAllStoredPatients_evenWhenTheCountHasNoDisplayPatient() {
        var user = mock(LoggedInInfo.class);
        var security = mock(SecurityInfoManager.class);
        var routes = mock(PatientLabRoutingDao.class);
        var access = new InboxReportAccessService(security, routes, mock(HRMDocumentToDemographicDao.class));
        when(routes.findByLabNoAndLabType(17, "HL7")).thenReturn(List.of(
                new PatientLabRouting(17, "HL7", 42), new PatientLabRouting(17, "HL7", 43)));
        when(security.hasPrivilegeReadOnly(user, "_lab", "r", null)).thenReturn(true);
        when(security.hasPrivilegeReadOnly(user, "_lab", "r", "42")).thenReturn(true);
        when(security.hasPrivilegeReadOnly(user, "_lab", "r", "43")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(user, 42)).thenReturn(true);
        assertThat(access.canRead(user, 17, "HL7", null)).isFalse();
        assertThat(access.canRead(user, 17, "HL7", -1)).isFalse();
        assertThat(access.canRead(user, 18, "HL7", -1)).isTrue();
        assertThat(access.canRead(user, 18, "HL7", null)).isTrue();
        assertThat(access.canRead(user, 18, "HL7", 0)).isTrue();
        assertThat(access.canRead(user, 17, "HL7", 42)).isFalse();
        when(security.isAllowedAccessToPatientRecord(user, 43)).thenReturn(true);
        assertThat(access.canRead(user, 17, "HL7", 42)).isTrue();
        assertThat(access.canRead(user, 17, "HL7", 44)).isFalse();
        assertThat(access.canRead(user, 17, "DOC", 42)).isFalse();
        assertThat(access.canRead(user, 17, "HRM", 42)).isFalse();
        assertThat(access.canRead(user, 0, "HL7", null)).isFalse();
    }

    @Test
    void shouldKeepUnlinkedLabsVisible_whenNoPositiveRouteIsRestricted() {
        var user = mock(LoggedInInfo.class);
        var security = mock(SecurityInfoManager.class);
        var routes = mock(PatientLabRoutingDao.class);
        var access = new InboxReportAccessService(security, routes, mock(HRMDocumentToDemographicDao.class));
        var unmatched = new PatientLabRouting(17, "HL7", PatientLabRoutingDao.UNMATCHED);
        var restricted = new PatientLabRouting(17, "HL7", 42);
        var lab = new io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel();
        lab.setLabNo(17);
        lab.setLabType("HL7");
        when(security.hasPrivilegeReadOnly(user, "_lab", "r", null)).thenReturn(true);
        when(routes.findByLabNoAndLabType(17, "HL7")).thenReturn(List.of(unmatched));
        when(routes.findRoutesByLabNos(List.of(17))).thenReturn(List.of(unmatched));
        assertThat(access.canRead(user, 17, "HL7", null)).isTrue();
        assertThat(access.canRead(user, 17, "HL7", 0)).isTrue();
        assertThat(access.countVisible(user, List.of(lab))).isOne();
        when(security.hasPrivilegeReadOnly(user, "_lab", "r", "42")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(user, 42)).thenReturn(true);
        assertThat(access.canRead(user, 17, "HL7", 42)).isFalse();
        when(security.isAllowedAccessToPatientRecord(user, 42)).thenReturn(false);
        when(routes.findByLabNoAndLabType(17, "HL7")).thenReturn(List.of(unmatched, restricted));
        when(routes.findRoutesByLabNos(List.of(17))).thenReturn(List.of(unmatched, restricted));
        assertThat(access.canRead(user, 17, "HL7", 0)).isFalse();
        assertThat(access.countVisible(user, List.of(lab))).isZero();
    }

    @Test
    void shouldUseOneBatchForLabCounts_whenIdenticalNumbersHaveDifferentTypes() {
        var user = mock(LoggedInInfo.class);
        var security = mock(SecurityInfoManager.class);
        var routes = mock(PatientLabRoutingDao.class);
        var access = new InboxReportAccessService(security, routes, mock(HRMDocumentToDemographicDao.class));
        var lab = new io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel();
        lab.setLabNo(17);
        lab.setLabType("HL7");
        var other = new io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel();
        other.setLabNo(17);
        other.setLabType("MDS");
        when(routes.findRoutesByLabNos(List.of(17))).thenReturn(List.of(
                new PatientLabRouting(17, "HL7", 42), new PatientLabRouting(17, "MDS", 43)));
        when(security.hasPrivilegeReadOnly(user, "_lab", "r", null)).thenReturn(true);
        when(security.hasPrivilegeReadOnly(user, "_lab", "r", "42")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(user, 42)).thenReturn(true);
        assertThat(access.countVisible(user, List.of(lab, other))).isEqualTo(1);
        org.mockito.Mockito.verify(routes).findRoutesByLabNos(List.of(17));
        org.mockito.Mockito.verifyNoMoreInteractions(routes);
    }

    @Test
    void shouldApplyInboxChartPolicy_whenHospitalReportIsRouted() {
        var user = mock(LoggedInInfo.class);
        var security = mock(SecurityInfoManager.class);
        var reports = mock(HRMDocumentToDemographicDao.class);
        var access = new InboxReportAccessService(security, mock(PatientLabRoutingDao.class), reports);
        when(user.getLoggedInProviderNo()).thenReturn("41");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> access.requireInbox(user)).isInstanceOf(SecurityException.class);
        when(security.hasPrivilegeReadOnly(user, "_lab", "r", null)).thenReturn(true);
        access.requireInbox(user);
        var link = new io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic();
        link.setDemographicNo(42);
        when(reports.findByHrmDocumentId(17)).thenReturn(List.of(link));
        when(security.hasPrivilegeReadOnly(user, "_demographic", "r", "42")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(user, 42)).thenReturn(true, false);
        assertThat(access.canRead(user, 17, "HRM", null)).isTrue();
        assertThat(access.canRead(user, 17, "HRM", null)).isFalse();
    }
}
