/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.managers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.commn.dao.ConsultRequestDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultResponseDao;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.consultations.ConsultationRequestSearchFilter;
import io.github.carlos_emr.carlos.consultations.ConsultationResponseSearchFilter;
import io.github.carlos_emr.carlos.commn.exception.PatientDirectiveException;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.QueueDocumentLink;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.daos.security.SecuserroleDao;
import io.github.carlos_emr.carlos.documentManager.DocumentListAccess;
import io.github.carlos_emr.carlos.inboxhub.inboxdata.InboxPatientFilter;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpSession;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A privilege snapshot reads one identity's roles and security objects once and must answer
 * every question exactly as {@link SecurityInfoManager#hasPrivilegeReadOnly} and
 * {@link SecurityInfoManager#isAllowedAccessToPatientRecord} answer it from the same rows.
 */
@Tag("unit")
@Tag("security")
class SecurityPrivilegeSnapshotUnitTest extends CarlosUnitTestBase {
    private static final List<String> OBJECTS = List.of("_demographic", "_eChart", "_lab", "_rx", "_admin");
    private static final List<String> RIGHTS = List.of("r", "u", "w", "d");

    private final LoggedInInfo info = mock(LoggedInInfo.class);
    private final HttpSession session = mock(HttpSession.class);
    private final SecuserroleDao roles = mock(SecuserroleDao.class);
    private final SecObjPrivilegeDao privileges = mock(SecObjPrivilegeDao.class);
    private final SecurityInfoManagerImpl security = new SecurityInfoManagerImpl();
    private final List<SecObjPrivilege> stored = new ArrayList<>();

    @BeforeEach
    void prepare() {
        registerMock(SecObjPrivilegeDao.class, privileges);
        injectDependency(security, "secUserRoleDao", roles);
        injectDependency(security, "secRoleDao", mock(SecRoleDao.class));
        when(info.getLoggedInProviderNo()).thenReturn("900001");
        when(info.getSession()).thenReturn(session);
        when(roles.findActiveByProviderNo("900001")).thenReturn(List.of(role("doctor"), role("nurse")));
        // The stored rows in priority order, as the DAO returns them for any set of names.
        when(privileges.findByObjectNames(any()))
                .thenAnswer(
                        call -> {
                            Collection<String> names = call.getArgument(0);
                            return stored.stream()
                                    .filter(row -> names.contains(row.getId().getObjectName()))
                                    .sorted((a, b) -> Integer.compare(b.getPriority(), a.getPriority()))
                                    .toList();
                        });
    }

    private static Secuserrole role(String name) {
        Secuserrole role = new Secuserrole();
        role.setRoleName(name);
        role.setProviderNo("900001");
        return role;
    }

    private void grant(String object, String role, String right, int priority) {
        SecObjPrivilege value = new SecObjPrivilege();
        value.setId(new SecObjPrivilegePrimaryKey(role, object));
        value.setPrivilege(right);
        value.setPriority(priority);
        stored.add(value);
    }

    private static List<String> names(String... patients) {
        var names = new ArrayList<>(OBJECTS);
        for (String patient : patients) for (String object : OBJECTS) names.add(object + "$" + patient);
        return names;
    }

    @Test
    void shouldRespectEitherPatientDenialInWorkqueueAndFhir_whenOnlyOtherGlobalRightHeld() {
        for (String denied : List.of("_con", "_ereferral")) {
            stored.clear();
            grant(denied.equals("_con") ? "_ereferral" : "_con", "doctor", "r", 0);
            grant(denied + "$10", "doctor", "o", 0);
            var access = security.readOnlySnapshot(info, List.of("_con", "_ereferral", "_con$10", "_ereferral$10",
                    "_con$11", "_ereferral$11"));
            assertThat(SmartPrivileges.hasEReferralReadAccessOrThrow(access, 10)).isFalse();
            assertThat(SmartPrivileges.hasEReferralReadAccessOrThrow(access, 11)).isTrue();
            assertThat(SmartPrivileges.mayReadResourceType(security, info, "ServiceRequest", 10)).isFalse();
            assertThat(SmartPrivileges.mayReadResourceType(security, info, "Task", 11)).isTrue();
        }
        verifyNoInteractions(session);
    }

    /** Every question of the matrix, asked of both the snapshot and the ordinary check. */
    private void assertSameAnswers(SecurityInfoManager.PrivilegeSnapshot snapshot, String... patients) {
        var targets = new ArrayList<String>(Arrays.asList(patients));
        targets.add(null);
        for (String object : OBJECTS)
            for (String right : RIGHTS)
                for (String target : targets)
                    assertThat(snapshot.hasPrivilege(object, right, target))
                            .as("%s %s %s", object, right, target)
                            .isEqualTo(security.hasPrivilegeReadOnly(info, object, right, target))
                            .isEqualTo(snapshot.hasPrivilegeOrThrow(object, right, target));
        for (String patient : patients)
            assertThat(snapshot.isAllowedAccessToPatientRecord(Integer.valueOf(patient)))
                    .as("record %s", patient)
                    .isEqualTo(security.isAllowedAccessToPatientRecord(info, Integer.valueOf(patient)));
    }

    @Test
    @DisplayName("should answer every question as the ordinary check does for role, override and priority rules")
    void shouldAnswerAsTheOrdinaryCheck_forRoleOverrideAndPriorityRules() {
        grant("_demographic", "doctor", "x", 0);
        grant("_eChart", "doctor", "r", 0);
        grant("_lab", "nurse", "w", 0);
        grant("_rx", "receptionist", "x", 0);
        // Patient 10: a patient-specific row for one of the provider's roles replaces the general one.
        grant("_demographic$10", "doctor", "r", 0);
        grant("_lab$10", "nurse", "o", 0);
        // Patient 11: a row for a role the provider does not hold falls back to the general row.
        grant("_eChart$11", "receptionist", "o", 1);
        // Patient 12: the provider number is a role name; a positive priority stops later roles.
        grant("_eChart$12", "900001", "o", 0);
        grant("_rx$12", "nurse", "r", 1);
        grant("_rx$12", "doctor", "x", 0);
        // Patient 13: the legacy "only read" token.
        grant("_eChart$13", "doctor", "|or|", 0);

        var snapshot = security.readOnlySnapshot(info, names("10", "11", "12", "13"));

        assertSameAnswers(snapshot, "10", "11", "12", "13");
        // The expectations themselves, so two wrong answers cannot agree.
        assertThat(snapshot.hasPrivilege("_demographic", "w", null)).isTrue();
        assertThat(snapshot.hasPrivilege("_demographic", "w", "10")).isFalse();
        assertThat(snapshot.hasPrivilege("_demographic", "r", "10")).isTrue();
        assertThat(snapshot.hasPrivilege("_lab", "r", "10")).isFalse();
        assertThat(snapshot.hasPrivilege("_eChart", "r", "11")).isTrue();
        assertThat(snapshot.hasPrivilege("_rx", "w", "12")).isFalse();
        assertThat(snapshot.hasPrivilege("_rx", "r", null)).isFalse();
        assertThat(snapshot.isAllowedAccessToPatientRecord(12)).isFalse();
        assertThat(snapshot.isAllowedAccessToPatientRecord(13)).isTrue();
    }

    @Test
    @DisplayName("should read the roles and the named objects once for any number of questions")
    void shouldReadRolesAndNamedObjectsOnce_forAnyNumberOfQuestions() {
        grant("_demographic", "doctor", "x", 0);
        grant("_lab$10", "nurse", "o", 0);
        var snapshot = security.readOnlySnapshot(info, names("10"));
        verifyNoInteractions(roles, privileges);

        for (int pass = 0; pass < 3; pass++)
            for (String object : OBJECTS)
                for (String right : RIGHTS) {
                    snapshot.hasPrivilege(object, right, "10");
                    snapshot.hasPrivilege(object, right, null);
                }
        snapshot.isAllowedAccessToPatientRecord(10);

        verify(roles, times(1)).findActiveByProviderNo("900001");
        verify(privileges, times(1)).findByObjectNames(any());
    }

    @Test
    @DisplayName("should answer an object that was not named ahead from its own read")
    void shouldAnswerAnUnnamedObject_fromItsOwnRead() {
        grant("_edoc", "doctor", "r", 0);
        grant("_edoc$10", "doctor", "o", 0);
        var snapshot = security.readOnlySnapshot(info, List.of("_demographic"));

        assertThat(snapshot.hasPrivilege("_edoc", "r", null)).isTrue();
        assertThat(snapshot.hasPrivilege("_edoc", "r", "10")).isFalse();
        assertThat(snapshot.hasPrivilege("_edoc", "r", "10")).isFalse();

        // The named set once, then each unnamed object once however often it is asked.
        verify(privileges, times(3)).findByObjectNames(any());
        verify(roles, times(1)).findActiveByProviderNo("900001");
    }

    @Test
    @DisplayName("should not see a grant written after the snapshot read its rows")
    void shouldNotSeeALaterGrant_afterTheRowsWereRead() {
        var before = security.readOnlySnapshot(info, names());
        assertThat(before.hasPrivilege("_lab", "r", null)).isFalse();

        grant("_lab", "doctor", "r", 0);

        // The old snapshot is a view of the moment it was read; a new one reads the database.
        assertThat(before.hasPrivilege("_lab", "r", null)).isFalse();
        assertThat(security.readOnlySnapshot(info, names()).hasPrivilege("_lab", "r", null)).isTrue();
    }

    @Test
    @DisplayName("should refuse while the rows cannot be read and read them again for the next question")
    void shouldRefuseAndReadAgain_whenTheRowsCannotBeRead() {
        grant("_lab", "doctor", "r", 0);
        when(roles.findActiveByProviderNo("900001"))
                .thenThrow(new IllegalStateException("synthetic outage"))
                .thenReturn(List.of(role("doctor")));
        var snapshot = security.readOnlySnapshot(info, names());

        assertThat(snapshot.hasPrivilege("_lab", "r", null)).isFalse();
        assertThat(snapshot.hasPrivilege("_lab", "r", null)).isTrue();
    }

    @Test
    @DisplayName("should throw a failed read to a caller that asked to be told, and read again for the next question")
    void shouldThrowAndReadAgain_whenTheCallerAskedToBeTold() {
        grant("_lab", "doctor", "r", 0);
        var outage = new IllegalStateException("synthetic outage");
        when(roles.findActiveByProviderNo("900001"))
                .thenThrow(outage)
                .thenReturn(List.of(role("doctor")));
        var snapshot = security.readOnlySnapshot(info, names());

        assertThatThrownBy(() -> snapshot.hasPrivilegeOrThrow("_lab", "r", null)).isSameAs(outage);
        assertThat(snapshot.hasPrivilegeOrThrow("_lab", "r", null)).isTrue();
        assertThat(snapshot.hasPrivilegeOrThrow("_lab", "w", null)).isFalse();
    }

    @Test
    @DisplayName("should throw a failed read of the grants as it does one of the roles, and read again")
    void shouldThrowAndReadAgain_whenTheGrantsCannotBeRead() {
        grant("_lab", "doctor", "r", 0);
        var outage = new IllegalStateException("synthetic outage");
        var rows = privileges.findByObjectNames(names());
        doThrow(outage).doReturn(rows).when(privileges).findByObjectNames(any());
        var snapshot = security.readOnlySnapshot(info, names());

        assertThatThrownBy(() -> snapshot.hasPrivilegeOrThrow("_lab", "r", null)).isSameAs(outage);
        assertThat(snapshot.hasPrivilegeOrThrow("_lab", "r", null)).isTrue();
    }

    @Test
    @DisplayName("should answer as hasPrivilege does when an implementation cannot tell a failure from a refusal")
    void shouldAnswerAsHasPrivilege_forAnImplementationWithoutTheDistinction() {
        var snapshot = new SecurityInfoManager.PrivilegeSnapshot() {
            /** {@inheritDoc} */
            @Override
            public boolean hasPrivilege(String objectName, String privilege, String demographicNo) {
                return "_lab".equals(objectName);
            }

            /** {@inheritDoc} */
            @Override
            public boolean isAllowedAccessToPatientRecord(Integer demographicNo) {
                return false;
            }
        };

        assertThat(snapshot.hasPrivilegeOrThrow("_lab", "r", null)).isTrue();
        assertThat(snapshot.hasPrivilegeOrThrow("_rx", "r", null)).isFalse();
    }

    @Test
    @DisplayName("should refuse while the security objects cannot be read, without reading them one by one")
    void shouldRefuseWithoutSingleReads_whenTheObjectReadFails() {
        grant("_lab", "doctor", "r", 0);
        var snapshot = security.readOnlySnapshot(info, names());
        clearInvocations(privileges);
        doThrow(new IllegalStateException("synthetic outage")).when(privileges).findByObjectNames(any());

        assertThat(snapshot.hasPrivilege("_lab", "r", null)).isFalse();

        // One failed batch read; the failure is not answered by further reads.
        verify(privileges, times(1)).findByObjectNames(any());
    }

    @Test
    void shouldPreserveThePatientDirective_whenReadingSnapshotPermissions() {
        var directive = new PatientDirectiveException("restricted");
        doThrow(directive).when(privileges).findByObjectNames(any());
        var snapshot = security.readOnlySnapshot(info, names("10"));

        assertThatThrownBy(() -> snapshot.hasPrivilege("_eChart", "r", "10"))
                .isSameAs(directive);
    }

    @Test
    void shouldEvaluateCombinedObjectsIndependentlyWithoutBroadeningAnIndividualPrivilege() {
        grant("_lab", "doctor", "r", 0);
        var snapshot = security.readOnlySnapshot(info, Arrays.asList(null, "", "_lab", "_lab,_rx"));

        assertThat(snapshot.hasPrivilege("_lab,_rx", "r", null)).isTrue();

        // The granted first choice answers the menu question. Its grant does
        // not carry over to reading prescriptions directly.
        verify(privileges).findByObjectNames(List.of("_lab"));
        assertThat(snapshot.hasPrivilege("_rx", "r", null)).isFalse();
        assertThat(snapshot.hasPrivilege("_rx,_lab", "r", null)).isTrue();
        verify(privileges, never()).findByObjectNames(List.of("_lab", "_rx"));
    }

    @Test
    @DisplayName("should never change the session's account-lock state")
    void shouldNeverMarkTheSession_whenAPatientIsLockedOut() {
        grant("_eChart$10", "doctor", "o", 0);
        grant("_eChart", "doctor", "x", 0);
        var snapshot = security.readOnlySnapshot(info, names("10"));

        assertThat(snapshot.hasPrivilege("_eChart", "r", "10")).isFalse();

        verifyNoInteractions(session);
        verify(info, never()).setSession(any());
    }

    @Test
    @DisplayName("should fall back to the single-object reader when a stored name cannot be attributed")
    void shouldUseTheSingleObjectReader_whenAStoredNameCannotBeAttributed() {
        grant("_lab", "doctor", "r", 0);
        // The database's collation can return a row whose stored name is not letter-for-letter a
        // requested one; the batch reader cannot attribute it and the snapshot guesses nothing.
        SecObjPrivilege stray = new SecObjPrivilege();
        stray.setId(new SecObjPrivilegePrimaryKey("doctor", "_láb"));
        stray.setPrivilege("x");
        stray.setPriority(0);
        doAnswer(
                        call -> {
                            Collection<String> names = call.getArgument(0);
                            var rows = new ArrayList<SecObjPrivilege>();
                            if (names.contains("_lab")) {
                                rows.add(stray);
                                rows.addAll(stored);
                            }
                            return rows;
                        })
                .when(privileges)
                .findByObjectNames(any());
        var snapshot = security.readOnlySnapshot(info, names());

        // Exactly what the ordinary check decides from the same two rows.
        for (String right : RIGHTS)
            assertThat(snapshot.hasPrivilege("_lab", right, null))
                    .as(right)
                    .isEqualTo(security.hasPrivilegeReadOnly(info, "_lab", right, null));
        assertThat(snapshot.hasPrivilege("_lab", "r", null)).isTrue();
    }

    @Test
    @DisplayName("should answer each question from the database when an implementation has no snapshot")
    void shouldAnswerFromTheDatabaseEachTime_forTheInterfaceDefault() {
        SecurityInfoManager plain = mock(SecurityInfoManager.class);
        when(plain.readOnlySnapshot(any(), any())).thenCallRealMethod();
        when(plain.hasPrivilegeReadOnly(info, "_lab", "r", "10")).thenReturn(true);
        when(plain.isAllowedAccessToPatientRecord(info, 10)).thenReturn(true);
        var snapshot = plain.readOnlySnapshot(info, List.of("_lab"));
        clearInvocations(plain);

        assertThat(snapshot.hasPrivilege("_lab", "r", "10")).isTrue();
        assertThat(snapshot.hasPrivilege("_lab", "r", "10")).isTrue();
        assertThat(snapshot.hasPrivilege("_lab", "w", "10")).isFalse();
        when(plain.hasPrivilegeReadOnlyOrThrow(info, "_lab", "r", "10")).thenReturn(true);
        assertThat(snapshot.hasPrivilegeOrThrow("_lab", "r", "10")).isTrue();
        assertThat(snapshot.hasPrivilegeOrThrow("_lab", "w", "10")).isFalse();
        assertThat(snapshot.isAllowedAccessToPatientRecord(10)).isTrue();

        verify(plain, times(2)).hasPrivilegeReadOnly(info, "_lab", "r", "10");
        verify(plain, times(1)).isAllowedAccessToPatientRecord(info, 10);
    }

    @Test
    void shouldBatchConsultationVisibility_whenMorePatientsMatchTheSamePageSize() {
        var manager = new ConsultationManagerImpl();
        injectDependency(manager, "securityInfoManager", security);
        var requests = mock(ConsultRequestDao.class);
        var responses = mock(ConsultResponseDao.class);
        manager.consultationRequestDao = requests;
        manager.consultationResponseDao = responses;
        var request = new ConsultationRequestSearchFilter();
        var response = new ConsultationResponseSearchFilter();
        request.setNumToReturn(1);
        response.setNumToReturn(1);
        grant("_con", "doctor", "r", 0);
        grant("_con$2", "doctor", "o", 1);
        grant("_eChart$3", "doctor", "o", 1);

        for (int size : List.of(1, 100)) {
            var groups = new ArrayList<Object[]>();
            for (int id = 1; id <= size; id++) groups.add(new Object[]{id, 1L});
            when(requests.countsByPatient(request)).thenReturn(groups);
            when(responses.countsByPatient(response)).thenReturn(groups);
            clearInvocations(roles, privileges);
            int visible = size == 1 ? 1 : size - 2;
            assertThat(manager.searchPage(info, request).total()).isEqualTo(visible);
            assertThat(manager.searchPage(info, response).total()).isEqualTo(visible);
            // One general grant check and one batch per operation, including patient overrides.
            verify(roles, times(4)).findActiveByProviderNo("900001");
            verify(privileges, times(4)).findByObjectNames(any());
        }
    }

    @Test
    void shouldHideEveryLockedOwner_andReadPermissionsOncePerLabWindow() {
        grant("_lab", "doctor", "r", 0);
        grant("_lab$2", "doctor", "o", 0);
        grant("_eChart$3", "doctor", "o", 0);
        grant("_demographic$4", "nurse", "o", 0);
        grant("_demographic$5", "900001", "o", 0);
        grant("_lab$6", "doctor", "r", 1);
        grant("_lab$6", "nurse", "o", 0);
        grant("_lab$7", "nurse", "o", 1);
        grant("_lab$7", "doctor", "r", 0);
        var ids = IntStream.rangeClosed(1, 100).boxed().toList();
        var links = new ArrayList<PatientLabRouting>();
        for (int id : ids) links.add(new PatientLabRouting(id, "HL7", id));
        links.add(new PatientLabRouting(8, "HL7", 2));
        var filter = new InboxPatientFilter(security, info, ignored -> links, ignored -> List.of());
        var page = filter.prepareLabs(ids);
        var hidden = ids.stream().filter(id -> !page.test(id, id)).toList();
        verify(roles).findActiveByProviderNo("900001");
        verify(privileges).findByObjectNames(any());
        assertThat(hidden).containsExactly(2, 3, 4, 5, 7, 8);
        for (int id : ids) {
            boolean expected = links.stream().filter(link -> link.getLabNo() == id)
                    .map(PatientLabRouting::getDemographicNo)
                    .allMatch(patient -> security.hasPrivilegeReadOnly(info, "_lab", "r", patient.toString())
                            && security.isAllowedAccessToPatientRecord(info, patient));
            assertThat(page.test(id, id)).isEqualTo(expected);
        }

        grant("_lab$1", "doctor", "o", 0);
        var next = new InboxPatientFilter(security, info, ignored -> links, ignored -> List.of());
        assertThat(next.prepareLabs(ids).test(1, 1)).isFalse();
        when(roles.findActiveByProviderNo("900001")).thenReturn(List.of(role("receptionist")));
        var reception = new InboxPatientFilter(security, info, ignored -> links, ignored -> List.of());
        assertThat(reception.prepareLabs(ids).test(9, 9)).isFalse();
    }

    @Test
    void shouldCheckAllDocumentPatientsAndAnyActiveQueue_withOneBatchOfPermissionRows() {
        grant("_edoc", "doctor", "r", 0);
        grant("_edoc$2", "doctor", "o", 0);
        grant("_eChart$3", "doctor", "o", 0);
        grant("_demographic$4", "nurse", "o", 0);
        grant("_demographic$5", "900001", "o", 0);
        grant("_queue.22", "doctor", "r", 0);
        var ids = IntStream.rangeClosed(1, 100).boxed().toList();
        var links = createAndRegisterMock(CtlDocumentDao.class);
        var routes = createAndRegisterMock(PatientLabRoutingDao.class);
        var queues = createAndRegisterMock(QueueDocumentLinkDao.class);
        when(links.findDemographicLinksByDocumentNos(ids)).thenReturn(ids.stream().map(id -> {
            var link = new CtlDocument();
            link.setId(new CtlDocumentPK("demographic", id, id));
            return link;
        }).toList());
        when(routes.findDocRoutesByDocumentNos(ids)).thenReturn(List.of(new PatientLabRouting(6, "DOC", 2)));
        when(queues.findQueueLinksByDocumentIds(ids)).thenReturn(List.of(
                queue(7, 21), queue(8, 21), queue(8, 22), queue(9, 22)));
        var documents = ids.stream().map(Document::new).toList();
        var visible = DocumentListAccess.readableStoredDocuments(info, security, documents);
        // One global access check followed by one snapshot for all patients and queues.
        verify(privileges, times(2)).findByObjectNames(any());
        assertThat(visible).extracting(Document::getId)
                .containsExactlyElementsOf(ids.stream().filter(id -> id == 1 || id >= 8).toList());
        grant("_edoc$1", "doctor", "o", 0);
        assertThat(DocumentListAccess.readableStoredDocuments(info, security, documents))
                .extracting(Document::getId).doesNotContain(1);
    }

    private static QueueDocumentLink queue(int document, int queue) {
        var link = new QueueDocumentLink();
        link.setStatus("A");
        link.setDocId(document);
        link.setQueueId(queue);
        return link;
    }
}
