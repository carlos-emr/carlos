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

import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.GroupNoteDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.GroupNoteLink;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.web.util.UriComponentsBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The window that chooses the patients of a group note, asked as the browser asks.
 *
 * @since 2026-10-25
 */
@Tag("unit")
@Tag("casemgmt")
class GroupNoteSelectControllerUnitTest extends CarlosUnitTestBase {

    private static final String WINDOW = "/casemgmt/ViewGroupNoteSelect";
    private static final String SAVING = "/casemgmt/SaveGroupNoteSelection";
    private static final String PAGE = "/WEB-INF/jsp/casemgmt/groupNoteSelect.jsp";

    /** The parameters and the session of the window; sent to either address. */
    private MockHttpServletRequest request;
    private MockHttpServletRequest sent;
    private MockHttpSession session;
    private SecurityInfoManager security;
    private CaseManagementManager notes;
    private DemographicDao demographics;
    private GroupNoteDao links;
    private SystemPreferencesDao preferences;
    private GroupNotePersister groups;
    private LoggedInInfo login;
    private CaseManagementEntryFormBean form;
    private CaseManagementNote note;
    private String key;
    private String token;
    private PageServletFixture pages;

    @BeforeEach
    void openTheChartWithANote() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        notes = createAndRegisterMock(CaseManagementManager.class);
        demographics = createAndRegisterMock(DemographicDao.class);
        links = createAndRegisterMock(GroupNoteDao.class);
        preferences = createAndRegisterMock(SystemPreferencesDao.class);
        groups = createAndRegisterMock(GroupNotePersister.class);
        login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("4250");
        when(preferences.isReadBooleanPreference(SystemPreferences.CLINIC_SETTINGS_KEYS.enable_group_notes)).thenReturn(true);
        session = new MockHttpSession();
        session.setAttribute("user", "4250");
        LoggedInInfo.setLoggedInInfoIntoSession(session, login);
        request = new MockHttpServletRequest();
        request.setSession(session);
        request.setParameter("demographicNo", "101");
        request.setParameter("noteId", "51");
        request.setParameter("programId", "7");
        ChartProgramContext.remember(request, "7");
        token = ChartProgramContext.token(request);
        request.setParameter("chartContext", token);
        when(security.hasPrivilege(eq(login), anyString(), anyString(), anyString())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(eq(login), anyInt())).thenReturn(true);
        when(notes.isClientInProgramDomain(eq("4250"), anyString())).thenReturn(true);
        note = selectedNote(51L);
        when(notes.getNote("51")).thenReturn(note);
        when(notes.filterNotes(eq(login), eq("4250"), anyCollection(), eq("7"))).thenReturn(List.of(note));
        // The editor keeps the note itself and leaves the number field of its form empty.
        form = new CaseManagementEntryFormBean();
        form.setCaseNote(note);
        key = ChartProgramContext.formKey(request, "101");
        session.setAttribute(key, form);
        when(demographics.getDemographicNosByProvider("4250", true)).thenReturn(List.of(202));
        Demographic client = new Demographic();
        client.setDemographicNo(202);
        client.setLastName("FAKE-Recipient <患者>");
        when(demographics.getDemographic("202")).thenReturn(client);
        when(links.findLinksOfEveryRevision(51)).thenReturn(List.of());
        pages = PageServletFixture.withRegisteredMocks(GroupNoteSelectController.class);
    }

    @AfterEach
    void closePages() {
        pages.close();
    }

    @Test
    void shouldKeepTheProgramOfItsWindow_whateverAnotherWindowOrTheRequestNames() throws Exception {
        MockHttpServletRequest other = new MockHttpServletRequest();
        other.setSession(session);
        other.setParameter("demographicNo", "101");
        ChartProgramContext.remember(other, "8");
        request.setParameter("programId", "999");

        assertThat(open().getForwardedUrl()).isEqualTo(PAGE);

        assertThat(sent.getAttribute("groupNoteProgram")).isEqualTo("7");
        assertThat(sent.getAttribute("groupNoteContext")).isEqualTo(token);
        assertThat(sent.getAttribute("groupNoteId")).isEqualTo("51");
        assertThat((List<?>) sent.getAttribute("groupNoteMembers")).hasSize(1);
        verifyNoInteractions(groups);
    }

    @Test
    void shouldSaveTheSelection_andSendTheBrowserOn() throws Exception {
        request.setParameter("group_client_id", "202");

        assertSentOn(save());

        verify(groups).replaceMembers(login, 51, "7", Set.of(202));
        assertThat(form.isGroupNote()).isTrue();
        assertThat(form.getGroupNoteClientIds()).containsExactly("202");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"52"})
    void shouldShowTheNoteOfTheEditor_whenTheNumberFieldOfItsFormIsEmptyOrOld(String numberField) throws Exception {
        form.setNoteId(numberField);

        assertThat(open().getForwardedUrl()).isEqualTo(PAGE);

        assertThat(sent.getAttribute("groupNoteId")).isEqualTo("51");
        assertThat(form.getNoteId()).isEqualTo(numberField);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"52"})
    void shouldSaveForTheNoteOfTheEditor_whenTheNumberFieldOfItsFormIsEmptyOrOld(String numberField) throws Exception {
        form.setNoteId(numberField);
        request.setParameter("group_client_id", "202");

        assertSentOn(save());

        verify(groups).replaceMembers(login, 51, "7", Set.of(202));
        assertThat(form.getNoteId()).isEqualTo(numberField);
        assertThat(form.getCaseNote()).isSameAs(note);
        assertThat(form.isGroupNote()).isTrue();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(longs = {0, -1})
    void shouldAskForASaveFirst_whenTheNoteHasNeverBeenSaved(Long number) throws Exception {
        CaseManagementNote unsaved = selectedNote(1L);
        unsaved.setId(number);
        form.setCaseNote(unsaved);
        request.setParameter("noteId", "0");

        assertThat(open().getForwardedUrl()).isEqualTo(PAGE);

        assertThat(sent.getAttribute("groupNoteUnsaved")).isEqualTo(true);
        verify(notes, never()).getNote(anyString());
        verifyNoInteractions(demographics, links, groups);
    }

    @Test
    void shouldRefuseTheWindowOfAnUnsavedNote_whenTheNoteOfTheEditorIsSaved() throws Exception {
        request.setParameter("noteId", "0");

        assertThat(open().getStatus()).isEqualTo(409);

        verify(notes, never()).getNote(anyString());
        verifyNoInteractions(demographics, links, groups);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRefuse_whenTheEditorHasNoNote(boolean saving) throws Exception {
        form.setCaseNote(null);
        form.setNoteId("51");

        assertThat((saving ? save() : open()).getStatus()).isEqualTo(409);

        verify(notes, never()).getNote(anyString());
        verifyNoInteractions(demographics, links, groups);
        assertThat(form.isGroupNote()).isFalse();
    }

    @Test
    void shouldWithdrawTheNoteEverywhere_whenNobodyIsSelected() throws Exception {
        assertSentOn(save());

        verify(groups).replaceMembers(login, 51, "7", Set.of());
        assertThat(form.getGroupNoteClientIds()).isEmpty();
        assertThat(form.getGroupNoteTotalAnonymous()).isZero();
    }

    @Test
    void shouldLeaveAnotherEditorAlone_whenItWasOpenedDuringTheSave() throws Exception {
        request.setParameter("group_client_id", "202");
        CaseManagementEntryFormBean replacement = new CaseManagementEntryFormBean();
        replacement.setCaseNote(selectedNote(52L));
        whileSaving(() -> session.setAttribute(key, replacement));

        assertSentOn(save());

        assertThat(session.getAttribute(key)).isSameAs(replacement);
        assertThat(replacement.isGroupNote()).isFalse();
        assertThat(form.isGroupNote()).isFalse();
    }

    @Test
    void shouldRefuseTheSave_whenTheEditorHasGoneOnToAnotherNote() throws Exception {
        form.setNoteId("51");
        request.setParameter("group_client_id", "202");
        CaseManagementNote replacement = selectedNote(52L);
        when(links.findLinksOfEveryRevision(51)).thenAnswer(call -> {
            form.setCaseNote(replacement);
            return List.of();
        });

        assertThat(save().getStatus()).isEqualTo(409);

        assertThat(form.getCaseNote()).isSameAs(replacement);
        verifyNoInteractions(groups);
        assertThat(form.isGroupNote()).isFalse();
    }

    @Test
    void shouldLeaveTheNextNoteAlone_whenTheSameEditorOpensItDuringTheSave() throws Exception {
        form.setNoteId("51");
        request.setParameter("group_client_id", "202");
        CaseManagementNote replacement = selectedNote(52L);
        whileSaving(() -> form.setCaseNote(replacement));

        assertSentOn(save());

        verify(groups).replaceMembers(login, 51, "7", Set.of(202));
        assertThat(session.getAttribute(key)).isSameAs(form);
        assertThat(form.getCaseNote()).isSameAs(replacement);
        assertThat(form.isGroupNote()).isFalse();
        assertThat(form.getGroupNoteClientIds()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE", "PATCH"})
    void shouldTakeOnlyAPost_forTheSave(String method) throws Exception {
        MockHttpServletResponse response = send(method, SAVING);

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(security, notes, demographics, links, groups);
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "DELETE"})
    void shouldOnlyBeRead_asAWindow(String method) throws Exception {
        assertThat(send(method, WINDOW).getStatus()).isEqualTo(405);

        verifyNoInteractions(security, notes, demographics, links, groups);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "0", "-1", "abc", "2147483901"})
    void shouldRefuseAPatientNumber_thatNamesNobody(String patient) throws Exception {
        setOrRemove("demographicNo", patient);

        assertThat(open().getStatus()).isEqualTo(400);

        verifyNoInteractions(security, notes, demographics, links);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "0", "-51", "51x", "2147483901"})
    void shouldRefuseTheSave_forANoteNumberThatNamesNone(String number) throws Exception {
        setOrRemove("noteId", number);

        assertThat(save().getStatus()).isEqualTo(400);

        verifyNoInteractions(security, notes, demographics, links, groups);
    }

    @Test
    void shouldRefuse_whenTwoNotesAreNamed() throws Exception {
        request.setParameter("noteId", "51", "52");

        assertThat(open().getStatus()).isEqualTo(400);

        verifyNoInteractions(security, notes, demographics, links);
    }

    @Test
    void shouldRefuseAForgedWindow_beforeAnyPatientDataIsRead() throws Exception {
        int signature = token.lastIndexOf('_') + 1;
        request.setParameter("chartContext", token.substring(0, signature)
                + (token.charAt(signature) == '0' ? "1" : "0") + token.substring(signature + 1));

        assertThat(open().getStatus()).isEqualTo(403);

        verifyNoInteractions(security, notes, demographics, links);
    }

    @ParameterizedTest
    @ValueSource(strings = {"_eChart", "_casemgmt.notes"})
    void shouldRefuse_withoutTheRightToWriteInTheChart(String right) throws Exception {
        when(security.hasPrivilege(login, right, "w", "101")).thenReturn(false);

        assertThat(open().getStatus()).isEqualTo(403);
        assertThat(save().getStatus()).isEqualTo(403);

        verifyNoInteractions(notes, demographics, links, groups);
    }

    @Test
    void shouldRefuse_whenTheChartIsLockedForTheUser() throws Exception {
        when(security.isAllowedAccessToPatientRecord(login, 101)).thenReturn(false);

        assertThat(open().getStatus()).isEqualTo(403);

        verifyNoInteractions(notes, demographics, links);
    }

    @Test
    void shouldRefuse_whenTheClinicHasNoGroupNotes() throws Exception {
        when(preferences.isReadBooleanPreference(SystemPreferences.CLINIC_SETTINGS_KEYS.enable_group_notes)).thenReturn(false);

        assertThat(open().getStatus()).isEqualTo(403);

        verifyNoInteractions(notes, demographics, links);
    }

    @Test
    void shouldRefuse_whenThePatientIsOutsideTheProgramsOfTheUser() throws Exception {
        when(notes.isClientInProgramDomain("4250", "101")).thenReturn(false);

        assertThat(open().getStatus()).isEqualTo(403);

        verifyNoInteractions(demographics, links);
    }

    @Test
    void shouldRefuse_whenTheProgramOnlyLetsTheUserRead() throws Exception {
        when(notes.hasAccessRight("note-read-only", "access", "4250", "101", "7")).thenReturn(true);

        assertThat(open().getStatus()).isEqualTo(403);

        verifyNoInteractions(demographics, links);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRefuse_whenTheWindowIsOfAnEarlierNote(boolean saving) throws Exception {
        form.setCaseNote(selectedNote(52L));
        form.setNoteId("51");

        assertThat((saving ? save() : open()).getStatus()).isEqualTo(409);

        assertThat(form.isGroupNote()).isFalse();
        verify(notes, never()).getNote(anyString());
        verifyNoInteractions(demographics, links, groups);
    }

    @Test
    void shouldRefuseANote_ofAnotherPatient() throws Exception {
        note.setDemographic_no("303");

        assertThat(open().getStatus()).isEqualTo(403);

        verifyNoInteractions(demographics, links);
    }

    @Test
    void shouldRefuseANote_thatTheRoleOfTheUserHides() throws Exception {
        when(notes.filterNotes(eq(login), eq("4250"), anyCollection(), eq("7"))).thenReturn(List.of());

        assertThat(open().getStatus()).isEqualTo(403);

        verifyNoInteractions(demographics, links);
    }

    /** 303 is not a patient of the user, 101 has the note itself. */
    @ParameterizedTest
    @ValueSource(strings = {"303", "101"})
    void shouldRefuseARecipient_whoIsNotOffered(String patient) throws Exception {
        request.setParameter("group_client_id", patient);

        assertThat(save().getStatus()).isEqualTo(403);

        verifyNoInteractions(groups);
        assertThat(form.isGroupNote()).isFalse();
    }

    @Test
    void shouldNotOfferARecipient_whoseChartIsLockedForTheUser() throws Exception {
        when(security.isAllowedAccessToPatientRecord(login, 202)).thenReturn(false);

        assertThat(open().getForwardedUrl()).isEqualTo(PAGE);
        assertThat((List<?>) sent.getAttribute("groupNoteMembers")).isEmpty();
        verify(demographics, never()).getDemographic("202");

        request.setParameter("group_client_id", "202");
        assertThat(save().getStatus()).isEqualTo(403);
        verifyNoInteractions(groups);
    }

    @ParameterizedTest
    @ValueSource(strings = {"_eChart", "_casemgmt.notes"})
    void shouldRefuseARecipient_inWhoseChartTheUserMayNotWrite(String right) throws Exception {
        request.setParameter("group_client_id", "202");
        when(security.hasPrivilege(login, right, "w", "202")).thenReturn(false);

        assertThat(save().getStatus()).isEqualTo(403);

        verifyNoInteractions(groups);
        assertThat(form.isGroupNote()).isFalse();
    }

    @Test
    void shouldRefuseARecipient_whomTheProgramOnlyLetsTheUserRead() throws Exception {
        request.setParameter("group_client_id", "202");
        when(notes.hasAccessRight("note-read-only", "access", "4250", "202", "7")).thenReturn(true);

        assertThat(save().getStatus()).isEqualTo(403);

        verifyNoInteractions(groups);
    }

    @Test
    void shouldRefuseARecipient_outsideTheProgramsOfTheUser() throws Exception {
        request.setParameter("group_client_id", "202");
        when(notes.isClientInProgramDomain("4250", "202")).thenReturn(false);

        assertThat(save().getStatus()).isEqualTo(403);

        verifyNoInteractions(groups);
    }

    @Test
    void shouldNotWithdrawTheNote_fromAChartInWhichTheUserMayNotWrite() throws Exception {
        GroupNoteLink link = new GroupNoteLink();
        link.setNoteId(51);
        link.setDemographicNo(202);
        link.setActive(true);
        when(links.findLinksOfEveryRevision(51)).thenReturn(List.of(link));
        when(security.hasPrivilege(login, "_casemgmt.notes", "w", "202")).thenReturn(false);

        assertThat(save().getStatus()).isEqualTo(403);

        verifyNoInteractions(groups);
        assertThat(link.isActive()).isTrue();
    }

    /** The field of the former window; it stood for visitors without a record of their own. */
    @ParameterizedTest
    @ValueSource(strings = {"", "-1", "1.5", "2147483901", "1000", "2", "-0", "+0", "0.0", "0e0"})
    void shouldRefuseUnnamedVisitors_beforeAnythingIsSaved(String count) throws Exception {
        request.setParameter("num_anonymous", count);

        assertThat(save().getStatus()).isEqualTo(400);

        verifyNoInteractions(groups);
        assertThat(form.isGroupNote()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "00", "000", "0000000000", "0,00,000"})
    void shouldAcceptAZero_forUnnamedVisitors(String counts) throws Exception {
        request.setParameter("num_anonymous", counts.split(","));

        assertSentOn(save());

        verify(groups).replaceMembers(login, 51, "7", Set.of());
    }

    @Test
    void shouldTellTheChartWindow_howManyChartsHoldTheNote() throws Exception {
        request.setParameter("group_client_id", "202");

        MockHttpServletResponse response = save();

        assertSentOn(response);
        URI next = URI.create(response.getHeader("Location"));
        assertThat(next.getPath()).isEqualTo("/carlos/casemgmt/ViewGroupNoteSelectAction");
        assertThat(UriComponentsBuilder.fromUri(next).build().getQueryParams().toSingleValueMap()).isEqualTo(Map.of(
                "demographicNo", "101", "programId", "7", "chartContext", token, "groupNoteId", "51", "groupNoteCharts", "1"));
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(PageRoutes.of("/casemgmt/ViewGroupNoteSelectAction").methods()).contains("GET");
    }

    @Test
    void shouldAskForPatientsByNumber_inTheWindow() throws Exception {
        assertThat(Files.readString(Path.of("src/main/webapp" + PAGE)))
                .contains("name=\"group_client_id\"").doesNotContain("num_anonymous");
        assertThat(Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/casemgmt/groupNoteSelectAction.jsp")))
                .doesNotContain("SpringUtils");
    }

    private void whileSaving(Runnable event) {
        doAnswer(call -> {
            event.run();
            return null;
        }).when(groups).replaceMembers(any(), anyInt(), any(), any());
    }

    private void setOrRemove(String name, String value) {
        if (value == null) {
            request.removeParameter(name);
        } else {
            request.setParameter(name, value);
        }
    }

    private MockHttpServletResponse open() throws Exception {
        return send("GET", WINDOW);
    }

    private MockHttpServletResponse save() throws Exception {
        return send("POST", SAVING);
    }

    private MockHttpServletResponse send(String method, String address) throws Exception {
        sent = pages.request(method, address);
        sent.setSession(session);
        sent.setParameters(request.getParameterMap());
        return pages.send(sent);
    }

    /** With 303 a reload of the window does not save the selection again. */
    private static void assertSentOn(MockHttpServletResponse response) {
        assertThat(response.getStatus()).isEqualTo(303);
        assertThat(response.getHeader("Location")).startsWith("/carlos/casemgmt/ViewGroupNoteSelectAction?");
    }

    private static CaseManagementNote selectedNote(long id) {
        CaseManagementNote selected = new CaseManagementNote();
        selected.setId(id);
        selected.setDemographic_no("101");
        return selected;
    }
}
