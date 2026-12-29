/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.model.SecUserRole;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.GroupNoteDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.commn.model.GroupNoteLink;
import io.github.carlos_emr.carlos.daos.security.SecroleDaoImpl;
import io.github.carlos_emr.carlos.model.security.Secrole;
import io.github.carlos_emr.carlos.services.security.RolesManagerImpl;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/**
 * With programs on, a group note is shown only with an active assignment of the reporter's role.
 * While programs are off no role is recorded, and whoever may open the chart reads its group notes.
 */
@Tag("unit")
@Tag("security")
class CaseManagementGroupNoteDisplayRoleUnitTest extends CarlosUnitTestBase {
    private CaseManagementViewController action;
    private SecUserRoleDao heldRoles;
    private DemographicDao demographics;
    private CaseManagementNoteDAO notes;
    private LoggedInInfo user;
    private CaseManagementNote note;
    private MockedStatic<CarlosProperties> programsOn;

    @BeforeEach
    void prepare() {
        heldRoles = mock(SecUserRoleDao.class);
        demographics = mock(DemographicDao.class);
        notes = mock(CaseManagementNoteDAO.class);
        GroupNoteDao groups = mock(GroupNoteDao.class);
        // The real lookup, because it refuses a number that is not positive.
        EntityManager storedRoles = mock(EntityManager.class);
        SecroleDaoImpl roleDao = new SecroleDaoImpl();
        ReflectionTestUtils.setField(roleDao, "entityManager", storedRoles);
        RolesManagerImpl reporters = new RolesManagerImpl();
        reporters.setSecroleDao(roleDao);
        PageRequests.open(new MockHttpServletRequest(), new MockHttpServletResponse());
        action = newController(CaseManagementViewController.class, heldRoles, demographics, notes, groups, reporters);
        user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("4249");
        SystemPreferencesDao sysPrefs = createAndRegisterMock(SystemPreferencesDao.class);
        when(sysPrefs.isReadBooleanPreference(SystemPreferences.CLINIC_SETTINGS_KEYS.enable_group_notes)).thenReturn(true);
        GroupNoteLink link = new GroupNoteLink();
        link.setNoteId(502);
        link.setDemographicNo(101);
        link.setActive(true);
        when(groups.findLinksByDemographic(101)).thenReturn(List.of(link));
        note = new CaseManagementNote();
        note.setId(502L);
        note.setDemographic_no("202");
        note.setReporter_caisi_role("1");
        when(notes.getNote(502L)).thenReturn(note);
        Secrole doctor = new Secrole();
        doctor.setRoleName("doctor");
        when(storedRoles.find(Secrole.class, 1L)).thenReturn(doctor);
    }

    /** The released configuration keeps programs off; the role rules stay covered for a clinic that has them on. */
    private void turnProgramsOn() {
        CarlosProperties settings = spy(CarlosProperties.getInstance());
        when(settings.isProgramsEnabled()).thenReturn(true);
        programsOn = mockStatic(CarlosProperties.class);
        programsOn.when(CarlosProperties::getInstance).thenReturn(settings);
    }

    @AfterEach
    void releasePrograms() {
        if (programsOn != null) programsOn.close();
        PageRequests.clear();
    }

    private SecUserRole role(String name, boolean active) {
        SecUserRole role = new SecUserRole();
        role.setRoleName(name);
        role.setActive(active);
        return role;
    }

    private List<NoteDisplay> display() {
        ArrayList<NoteDisplay> visible = new ArrayList<>();
        ReflectionTestUtils.invokeMethod(action, "addGroupNotes", user, visible, 101, null);
        return visible;
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldTellTheLinkedChart_whetherTheNoteHasANewerVersion(boolean savedAgain) {
        when(heldRoles.getUserRoles("4249")).thenReturn(List.of(role("doctor", true)));
        when(notes.getSupersededNoteIds(List.of(502L))).thenReturn(savedAgain ? Set.of(502L) : Set.of());

        try (var displays = mockConstruction(NoteDisplayLocal.class)) {
            assertThat(display()).hasSize(1);
            verify(displays.constructed().getFirst()).setNewerRevision(savedAgain);
        }
    }

    @Test
    void shouldDisplayARecipientCopyWithRevisionMetadata_withoutMutatingOrHydratingTheOwner() {
        when(heldRoles.getUserRoles("4249")).thenReturn(List.of(role("doctor", true)));
        note.setDemographic_no("00202");
        note.setRevision("3");
        note.setRoleName("doctor");
        note.setProgramName("Group clinic");
        note.setUuid("shared-chain");
        note.setHistory("Original history");
        List<CaseManagementNote> copies = new ArrayList<>();
        try (var displays = mockConstruction(NoteDisplayLocal.class, (display, context) -> {
            assertThat(context.arguments().getFirst()).isSameAs(user);
            copies.add((CaseManagementNote) context.arguments().get(1));
        })) {
            assertThat(display()).containsExactlyElementsOf(displays.constructed());
            assertThat(displays.constructed()).hasSize(1);
            verify(displays.constructed().getFirst()).setReadOnly(true);
            verify(displays.constructed().getFirst()).setGroupNote(true);
            verify(displays.constructed().getFirst()).setLocation("202");
            assertThat(copies).hasSize(1);
            CaseManagementNote copy = copies.getFirst();
            assertThat(copy).isNotSameAs(note);
            assertThat(copy.getId()).isEqualTo(502L);
            assertThat(copy.getDemographic_no()).isEqualTo("101");
            assertThat(copy.getRevision()).isEqualTo("3");
            assertThat(copy.getRoleName()).isEqualTo("doctor");
            assertThat(copy.getProgramName()).isEqualTo("Group clinic");
            assertThat(copy.getUuid()).isEqualTo("shared-chain");
            assertThat(copy.getHistory()).isEqualTo("Original history");
            assertThat(note.getId()).isEqualTo(502L);
            assertThat(note.getDemographic_no()).isEqualTo("00202");
            assertThat(note.getRevision()).isEqualTo("3");
            assertThat(note.getRoleName()).isEqualTo("doctor");
            assertThat(note.getProgramName()).isEqualTo("Group clinic");
            assertThat(note.getHistory()).isEqualTo("Original history");
            verifyNoInteractions(demographics);
        }
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "0", "-1", "2147483648", "202');invalid()"})
    void shouldOmitTheGroupNote_whenTheOwnerIdentifierCannotBecomeANumericLocation(String owner) {
        when(heldRoles.getUserRoles("4249")).thenReturn(List.of(role("doctor", true)));
        note.setDemographic_no(owner);
        try (var displays = mockConstruction(NoteDisplayLocal.class)) {
            assertThat(display()).isEmpty();
            assertThat(displays.constructed()).isEmpty();
            verifyNoInteractions(demographics);
            assertThat(note.getDemographic_no()).isEqualTo(owner);
        }
    }

    @Test
    void shouldHideLinkedDoctorNote_whenOnlyTheNurseAssignmentIsActive() {
        turnProgramsOn();
        when(heldRoles.getUserRoles("4249")).thenReturn(List.of(role("doctor", false), role("nurse", true)));
        try (var displays = mockConstruction(NoteDisplayLocal.class)) {
            assertThat(display()).isEmpty();
            assertThat(displays.constructed()).isEmpty();
            verify(demographics, never()).getDemographic(anyString());
            assertThat(note.getDemographic_no()).isEqualTo("202");
        }
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "0", "1", "9"})
    void shouldShowTheGroupNote_whateverItsReporterRoleWhileProgramsAreOff(String reporterRole) {
        when(heldRoles.getUserRoles("4249")).thenReturn(List.of(role("nurse", true)));
        note.setReporter_caisi_role(reporterRole);
        try (var displays = mockConstruction(NoteDisplayLocal.class)) {
            assertThat(display()).containsExactlyElementsOf(displays.constructed()).hasSize(1);
            verify(displays.constructed().getFirst()).setReadOnly(true);
            verify(displays.constructed().getFirst()).setGroupNote(true);
        }
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "0", "-1", "doctor", "9"})
    void shouldHideTheGroupNote_withoutAKnownReporterRoleWhenProgramsAreOn(String reporterRole) {
        turnProgramsOn();
        when(heldRoles.getUserRoles("4249")).thenReturn(List.of(role("doctor", true)));
        note.setReporter_caisi_role(reporterRole);
        try (var displays = mockConstruction(NoteDisplayLocal.class)) {
            assertThat(display()).isEmpty();
            assertThat(displays.constructed()).isEmpty();
        }
    }
}
