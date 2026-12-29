/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.common.NoteMarkdown;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.model.SecUserRole;
import io.github.carlos_emr.carlos.commn.dao.CaseManagementIssueNotesDao;
import io.github.carlos_emr.carlos.commn.dao.GroupNoteDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.commn.model.GroupNoteLink;
import io.github.carlos_emr.carlos.daos.security.SecroleDaoImpl;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secrole;
import io.github.carlos_emr.carlos.services.security.RolesManager;
import io.github.carlos_emr.carlos.services.security.RolesManagerImpl;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Expanding a shortened note and loading its editor use the same mapped viewNote method.
 * Neither a guessed note ID nor a token from another chart may bypass the list's patient,
 * record or reporter-role policy. The stored note's program can differ when that role is readable.
 *
 * @since 2026-10-25
 */
@Tag("unit")
@Tag("casemgmt")
class CaseManagementViewNoteAccessUnitTest extends CarlosUnitTestBase {
    private CaseManagementViewController action;
    private CaseManagementManager manager;
    private SecurityInfoManager security;
    private LoggedInInfo user;
    private MockHttpSession session;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private CaseManagementNote note;
    private GroupNoteDao groupNotes;
    private SecUserRoleDao heldRoles;
    private SystemPreferencesDao sysPrefs;
    private GroupNoteLink groupLink;
    private SecUserRole reporterAssignment;
    private MockedStatic<CarlosProperties> programsOn;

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
    }

    @BeforeEach
    void prepare() {
        manager = mock(CaseManagementManager.class);
        security = mock(SecurityInfoManager.class);
        user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("4249");
        session = new MockHttpSession();
        LoggedInInfo.setLoggedInInfoIntoSession(session, user);
        request = requestFor("101");
        response = new MockHttpServletResponse();
        when(security.hasPrivilege(eq(user), anyString(), eq("r"), eq("101"))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(user, 101)).thenReturn(true);
        note = new CaseManagementNote();
        note.setId(51L);
        note.setDemographic_no("101");
        note.setProgram_no("8");
        note.setReporter_caisi_role("3");
        note.setNote("Owned note <text>\n患者");
        when(manager.getNote("51")).thenReturn(note);
        when(manager.isClientInProgramDomain("4249", "101")).thenReturn(true);
        when(manager.filterNotes(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyCollection(), org.mockito.ArgumentMatchers.any()))
                .thenAnswer(call -> new java.util.ArrayList<>(call.<java.util.Collection<CaseManagementNote>>getArgument(2)));
        action = newController(CaseManagementViewController.class, manager, security);
    }

    private MockHttpServletRequest requestFor(String patient) {
        var result = new MockHttpServletRequest();
        result.setSession(session);
        result.setMethod("POST");
        if (patient != null) result.setParameter("demographicNo", patient);
        result.setParameter("method", "viewNote");
        result.setParameter("noteId", "51");
        result.setParameter("raw", "true");
        return result;
    }

    private void capture(String program) {
        var entry = requestFor("101");
        ChartProgramContext.remember(entry, program);
        request.setParameter("chartContext", ChartProgramContext.token(entry));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "0", "-1", "patient", "2147483648"})
    void shouldRefuseBeforeLoadingNote_whenPatientIsMissingOrMalformed(String patient) throws Exception {
        if (patient == null) request.removeParameter("demographicNo");
        else request.setParameter("demographicNo", patient);

        assertThat(action.execute(request, response)).isEqualTo("none");

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("noteStr")).isNull();
        verifyNoInteractions(manager, security);
    }

    @Test
    void shouldRefuseBeforeLoadingNote_whenPatientAliasesConflict() throws Exception {
        request.setParameter("demographic_no", "202");

        assertThat(action.viewNote(request, response)).isEqualTo("none");

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("noteStr")).isNull();
        verifyNoInteractions(manager, security);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "0", "-1", "1 OR 1=1", "9223372036854775808"})
    void shouldRefuseBeforeLoadingNote_whenNoteIdentityIsMissingOrMalformed(String id) throws Exception {
        if (id == null) request.removeParameter("noteId");
        else request.setParameter("noteId", id);

        assertThat(action.viewNote(request, response)).isEqualTo("none");

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("noteStr")).isNull();
        verifyNoInteractions(manager);
    }

    @Test
    void shouldRefuseBeforeLoadingNote_whenRepeatedNoteIdentitiesConflict() throws Exception {
        request.setParameter("noteId", "51", "52");

        assertThat(action.viewNote(request, response)).isEqualTo("none");

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("noteStr")).isNull();
        verifyNoInteractions(manager);
    }

    @ParameterizedTest
    @ValueSource(strings = {"_eChart", "_casemgmt.notes"})
    void shouldRefuseBeforeLoadingNote_whenPatientReadPrivilegeIsMissing(String object) {
        when(security.hasPrivilege(user, object, "r", "101")).thenReturn(false);

        assertThatThrownBy(() -> action.execute(request, response)).isInstanceOf(SecurityException.class);

        assertThat(request.getAttribute("noteStr")).isNull();
        verifyNoInteractions(manager);
    }

    @Test
    void shouldRefuseBeforeLoadingNote_whenPatientRecordIsLocked() {
        when(security.isAllowedAccessToPatientRecord(user, 101)).thenReturn(false);

        assertThatThrownBy(() -> action.viewNote(request, response)).isInstanceOf(SecurityException.class);

        assertThat(request.getAttribute("noteStr")).isNull();
        verifyNoInteractions(manager);
    }

    @Test
    void shouldRefuseWithoutPublishingText_whenStoredNoteBelongsToAnotherPatient() {
        note.setDemographic_no("202");

        assertThatThrownBy(() -> action.execute(request, response)).isInstanceOf(SecurityException.class);

        assertThat(request.getAttribute("noteStr")).isNull();
        verify(manager).isClientInProgramDomain("4249", "101");
        verify(manager).getNote("51");
        verifyNoMoreInteractions(manager);
        verify(security, never()).hasPrivilege(eq(user), anyString(), anyString(), eq("202"));
    }

    @Test
    void shouldAnswerNotFoundWithoutPublishingText_whenNoteWasRemoved() throws Exception {
        when(manager.getNote("51")).thenReturn(null);

        assertThat(action.viewNote(request, response)).isEqualTo("none");

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(request.getAttribute("noteStr")).isNull();
        verify(manager).isClientInProgramDomain("4249", "101");
        verify(manager).getNote("51");
        verifyNoMoreInteractions(manager);
    }

    @Test
    void shouldRefuseWithoutPublishingText_whenReporterRoleIsHiddenFromChartProgram() {
        capture("7");
        when(manager.filterNotes(user, "4249", List.of(note), "7")).thenReturn(List.of());

        assertThatThrownBy(() -> action.execute(request, response)).isInstanceOf(SecurityException.class);

        assertThat(request.getAttribute("noteStr")).isNull();
        verify(manager).filterNotes(user, "4249", List.of(note), "7");
    }

    @Test
    void shouldRefuseBeforeLoadingNote_whenPatientIsOutsideProgramAndReferralDomain() {
        when(manager.isClientInProgramDomain("4249", "101")).thenReturn(false);

        assertThatThrownBy(() -> action.viewNote(request, response)).isInstanceOf(SecurityException.class);

        assertThat(request.getAttribute("noteStr")).isNull();
        verify(manager).isClientInProgramDomain("4249", "101");
        verifyNoMoreInteractions(manager);
    }

    @Test
    void shouldRefuseBeforeLoadingNote_whenContextBelongsToAnotherPatient() {
        var otherEntry = requestFor("202");
        ChartProgramContext.remember(otherEntry, "9");
        request.setParameter("chartContext", ChartProgramContext.token(otherEntry));

        assertThatThrownBy(() -> action.viewNote(request, response)).isInstanceOf(SecurityException.class);

        assertThat(request.getAttribute("noteStr")).isNull();
        verifyNoInteractions(manager);
    }

    @Test
    void shouldRefuseBeforeLoadingNote_whenContextIsForged() {
        request.setParameter("chartContext", "forged");

        assertThatThrownBy(() -> action.viewNote(request, response)).isInstanceOf(SecurityException.class);

        assertThat(request.getAttribute("noteStr")).isNull();
        verifyNoInteractions(manager);
    }

    @ParameterizedTest
    @ValueSource(strings = {"true", "false"})
    void shouldRenderOwnedSharedNote_whenNativeRequestCarriesAuthorizedChartContext(String raw) throws Exception {
        capture("7");
        // Another window opened last must not change the originating chart's role policy.
        ChartProgramContext.remember(requestFor("101"), "9");
        when(manager.filterNotes(user, "4249", List.of(note), "7")).thenReturn(List.of(note));
        request.setParameter("raw", raw);

        assertThat(action.execute(request, response)).isEqualTo("displayNote");

        assertThat(request.getAttribute("noteStr")).isEqualTo(note.getNote());
        assertThat(request.getAttribute("raw")).isEqualTo(Boolean.parseBoolean(raw));
        verify(manager).filterNotes(user, "4249", List.of(note), "7");
        verify(security).hasPrivilege(user, "_eChart", "r", "101");
        verify(security).hasPrivilege(user, "_casemgmt.notes", "r", "101");
        assertThat(note.getProgram_no()).isEqualTo("8");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"0"})
    void shouldPreserveLegacyReadPolicy_whenChartHasNoProgram(String program) throws Exception {
        if (program != null) capture(program);
        request.setParameter("demographicNo", "00101", "101");
        request.setParameter("demographic_no", "101");
        request.setParameter("noteId", "051", "51");

        assertThat(action.viewNote(request, response)).isEqualTo("displayNote");

        assertThat(request.getAttribute("noteStr")).isEqualTo(note.getNote());
        verify(manager).isClientInProgramDomain("4249", "101");
        verify(manager).getNote("51");
        verify(manager).filterNotes(user, "4249", List.of(note), program);
        verifyNoMoreInteractions(manager);
    }

    @Test
    void editorReadsExactStoredTextAndPatientIdentity() throws Exception {
        request.setParameter("format", "json");
        note.setNote("  synthetic <sample> & café\nsecond line\n  ");
        assertThat(action.execute(request, response)).isEqualTo("none");
        var result = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString());
        assertThat(result.path("noteId").asText()).isEqualTo("51");
        assertThat(result.path("patient").asText()).isEqualTo("101");
        assertThat(result.path("text").asText()).isEqualTo(note.getNote());
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
    }

    private void prepareGroupRecipient() {
        note.setDemographic_no("202");
        request.setParameter("raw", "false");
        capture("7");
        sysPrefs = createAndRegisterMock(SystemPreferencesDao.class);
        when(sysPrefs.isReadBooleanPreference(SystemPreferences.CLINIC_SETTINGS_KEYS.enable_group_notes)).thenReturn(true);
        groupNotes = mock(GroupNoteDao.class);
        groupLink = new GroupNoteLink();
        groupLink.setDemographicNo(101);
        groupLink.setNoteId(51);
        groupLink.setActive(true);
        when(groupNotes.findLinksByDemographic(101)).thenReturn(List.of(groupLink));
        heldRoles = mock(SecUserRoleDao.class);
        reporterAssignment = new SecUserRole();
        reporterAssignment.setActive(true);
        reporterAssignment.setRoleName("doctor");
        when(heldRoles.getUserRoles("4249")).thenReturn(List.of(reporterAssignment));
        Secrole reporter = new Secrole();
        reporter.setRoleName("doctor");
        EntityManager storedRoles = mock(EntityManager.class);
        when(storedRoles.find(Secrole.class, 3L)).thenReturn(reporter);
        // The real lookup, because it refuses a number that is not positive.
        SecroleDaoImpl roleDao = new SecroleDaoImpl();
        ReflectionTestUtils.setField(roleDao, "entityManager", storedRoles);
        RolesManagerImpl reporters = new RolesManagerImpl();
        reporters.setSecroleDao(roleDao);
        registerMock(GroupNoteDao.class, groupNotes);
        registerMock(SecUserRoleDao.class, heldRoles);
        registerMock(RolesManager.class, reporters);
    }

    @Test
    void shouldExpandTheVisibleGroupNote_underItsRecipientReadOnlyPolicy() throws Exception {
        turnProgramsOn();
        prepareGroupRecipient();
        note.setHistory("Owner history stays private to its original object");

        assertThat(action.execute(request, response)).isEqualTo("displayNote");

        assertThat(request.getAttribute("noteStr")).isEqualTo(note.getNote());
        assertThat(request.getAttribute("raw")).isEqualTo(false);
        assertThat(note.getDemographic_no()).isEqualTo("202");
        assertThat(note.getId()).isEqualTo(51L);
        assertThat(note.getProgram_no()).isEqualTo("8");
        assertThat(note.getHistory()).isEqualTo("Owner history stays private to its original object");
        verify(groupNotes).findLinksByDemographic(101);
        verify(heldRoles).getUserRoles("4249");
        verify(manager, never()).filterNotes(eq(user), anyString(), org.mockito.ArgumentMatchers.anyList(), anyString());
        verify(security, never()).hasPrivilege(eq(user), anyString(), anyString(), eq("202"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "0", "3", "9"})
    void shouldExpandTheGroupNote_whateverItsReporterRoleWhileProgramsAreOff(String reporterRole) throws Exception {
        prepareGroupRecipient();
        reporterAssignment.setRoleName("nurse");
        note.setReporter_caisi_role(reporterRole);

        assertThat(action.execute(request, response)).isEqualTo("displayNote");

        assertThat(request.getAttribute("noteStr")).isEqualTo(note.getNote());
        assertThat(request.getAttribute("raw")).isEqualTo(false);
    }

    @ParameterizedTest
    @ValueSource(strings = {"record", "_eChart", "_casemgmt.notes"})
    void shouldRefuseAnActuallyLinkedGroupNote_beforeLookupWhenRecipientReadAccessIsMissing(String boundary) {
        prepareGroupRecipient();
        if ("record".equals(boundary)) when(security.isAllowedAccessToPatientRecord(user, 101)).thenReturn(false);
        else when(security.hasPrivilege(user, boundary, "r", "101")).thenReturn(false);

        assertThatThrownBy(() -> action.execute(request, response)).isInstanceOf(SecurityException.class);

        assertThat(request.getAttribute("noteStr")).isNull();
        assertThat(groupLink.isActive()).isTrue();
        assertThat(groupLink.getDemographicNo()).isEqualTo(101);
        assertThat(groupLink.getNoteId()).isEqualTo(51);
        assertThat(note.getDemographic_no()).isEqualTo("202");
        verifyNoInteractions(manager, groupNotes, heldRoles);
    }

    @ParameterizedTest
    @ValueSource(strings = {"inactive-link", "wrong-recipient", "wrong-note", "disabled-facility", "inactive-role",
            "wrong-role", "no-role", "invalid-role", "raw-editor", "missing-raw", "mixed-raw", "malformed-owner"})
    void shouldRefuseForeignNoteExpansion_whenTheExactGroupDisplayPolicyIsMissing(String boundary) {
        // Roles decide only with programs on; every other boundary also holds while programs are off.
        if (boundary.endsWith("-role")) turnProgramsOn();
        prepareGroupRecipient();
        switch (boundary) {
            case "inactive-link" -> groupLink.setActive(false);
            case "wrong-recipient" -> groupLink.setDemographicNo(303);
            case "wrong-note" -> groupLink.setNoteId(52);
            case "disabled-facility" -> when(sysPrefs.isReadBooleanPreference(SystemPreferences.CLINIC_SETTINGS_KEYS.enable_group_notes)).thenReturn(false);
            case "inactive-role" -> reporterAssignment.setActive(false);
            case "wrong-role" -> reporterAssignment.setRoleName("nurse");
            case "no-role" -> note.setReporter_caisi_role("0");
            case "invalid-role" -> note.setReporter_caisi_role("-1");
            case "raw-editor" -> request.setParameter("raw", "true");
            case "missing-raw" -> request.removeParameter("raw");
            case "mixed-raw" -> request.setParameter("raw", "false", "true");
            case "malformed-owner" -> note.setDemographic_no("invalid-owner");
            default -> throw new AssertionError(boundary);
        }
        String owner = note.getDemographic_no();

        assertThatThrownBy(() -> action.execute(request, response)).isInstanceOf(SecurityException.class);

        assertThat(request.getAttribute("noteStr")).isNull();
        assertThat(note.getDemographic_no()).isEqualTo(owner);
        assertThat(note.getId()).isEqualTo(51L);
        verify(manager, never()).filterNotes(eq(user), anyString(), org.mockito.ArgumentMatchers.anyList(), anyString());
    }

    /**
     * #4349: an expanded note shows formatted only when OSCAR 19's opt-in allows it, the clinic
     * property and then the viewer's own setting, and only for a note typed in the encounter.
     */
    @Nested
    class NoteFormatting {
        private String original;
        private EchartDisplayPreferenceResolver preferences;
        private CaseManagementIssueNotesDao issueNotes;

        @BeforeEach
        void prepareFormatting() {
            // Hashtable read: getProperty(String) would log a missing-key warning.
            original = (String) CarlosProperties.getInstance().get(NoteMarkdown.CLINIC_PROPERTY);
            preferences = createAndRegisterMock(EchartDisplayPreferenceResolver.class);
            issueNotes = createAndRegisterMock(CaseManagementIssueNotesDao.class);
            when(issueNotes.getNoteIssues(51)).thenReturn(List.of());
            // A typed note is told apart by its links (isDocumentNote, isEformData...); this one has none.
            createAndRegisterMock(io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAO.class);
            request.setParameter("raw", "false");
            action = newController(CaseManagementViewController.class, manager, security);
        }

        @AfterEach
        void restoreClinicProperty() {
            if (original == null) {
                CarlosProperties.getInstance().remove(NoteMarkdown.CLINIC_PROPERTY);
            } else {
                CarlosProperties.getInstance().setProperty(NoteMarkdown.CLINIC_PROPERTY, original);
            }
        }

        @Test
        void shouldShowTheNoteAsTyped_whenTheClinicHasNotTurnedFormattingOn() throws Exception {
            CarlosProperties.getInstance().remove(NoteMarkdown.CLINIC_PROPERTY);

            assertThat(action.viewNote(request, response)).isEqualTo("displayNote");

            assertThat(request.getAttribute("formattedNote")).isEqualTo(false);
            verifyNoInteractions(preferences, issueNotes);
        }

        @Test
        void shouldFormatAnEncounterNote_whenTheClinicAndTheViewerHaveFormattingOn() throws Exception {
            CarlosProperties.getInstance().setProperty(NoteMarkdown.CLINIC_PROPERTY, "true");
            when(preferences.isNoteFormattingShown("4249")).thenReturn(true);

            assertThat(action.viewNote(request, response)).isEqualTo("displayNote");

            assertThat(request.getAttribute("formattedNote")).isEqualTo(true);
        }

        @Test
        void shouldShowTheNoteAsTyped_whenTheViewerTurnedFormattingOff() throws Exception {
            CarlosProperties.getInstance().setProperty(NoteMarkdown.CLINIC_PROPERTY, "true");
            when(preferences.isNoteFormattingShown("4249")).thenReturn(false);

            assertThat(action.viewNote(request, response)).isEqualTo("displayNote");

            assertThat(request.getAttribute("formattedNote")).isEqualTo(false);
        }

        @Test
        void shouldShowADocumentNoteAsTyped_whenFormattingIsOn() throws Exception {
            CarlosProperties.getInstance().setProperty(NoteMarkdown.CLINIC_PROPERTY, "true");
            when(preferences.isNoteFormattingShown("4249")).thenReturn(true);
            CaseManagementNote document = org.mockito.Mockito.spy(note);
            when(document.isDocumentNote()).thenReturn(true);
            when(manager.getNote("51")).thenReturn(document);

            assertThat(action.viewNote(request, response)).isEqualTo("displayNote");

            assertThat(request.getAttribute("formattedNote")).isEqualTo(false);
        }

        @Test
        void shouldNeverFormat_forTheEditorsRawText() throws Exception {
            CarlosProperties.getInstance().setProperty(NoteMarkdown.CLINIC_PROPERTY, "true");
            when(preferences.isNoteFormattingShown("4249")).thenReturn(true);
            request.setParameter("raw", "true");

            assertThat(action.viewNote(request, response)).isEqualTo("displayNote");

            assertThat(request.getAttribute("formattedNote")).isEqualTo(false);
            verifyNoInteractions(preferences);
        }
    }
}
