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

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import io.github.carlos_emr.carlos.clinical.gate.ViewClinicalController;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.GroupNoteDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.transaction.PlatformTransactionManager;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.registered;

/** Actual entry points plus the shipped routes; no JSP mutation or verb waiver.
 * @since 2026-10-25
 */
@Tag("unit") @Tag("casemgmt")
class GroupNoteSelectControllerUnitTest extends CarlosUnitTestBase {
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockHttpSession session;
    private SecurityInfoManager security;
    private CaseManagementManager notes;
    private DemographicDao demographics;
    private GroupNoteDao links;
    private LoggedInInfo login;
    private CaseManagementEntryFormBean form;
    private CaseManagementNote note;
    private String key;
    private String token;
    private TestAction action;

    class TestAction extends GroupNoteSelectController {
        TestAction() {
            super(registered(SecurityInfoManager.class), registered(CaseManagementManager.class), registered(DemographicDao.class), registered(GroupNoteDao.class), registered(PlatformTransactionManager.class), registered(SystemPreferencesDao.class));
        }

        CaseManagementEntryFormBean saved;
        String savedProgram;
        Runnable duringSave;
        @Override protected void saveGroupNote(LoggedInInfo user, CaseManagementEntryFormBean value, String program) {
            assertThat(user).isSameAs(login);
            saved = value; savedProgram = program;
            if (duringSave != null) duringSave.run();
        }
    }

    @BeforeEach void prepare() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        notes = createAndRegisterMock(CaseManagementManager.class);
        demographics = createAndRegisterMock(DemographicDao.class);
        links = createAndRegisterMock(GroupNoteDao.class);
        login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("4250");
        SystemPreferencesDao sysPrefs = createAndRegisterMock(SystemPreferencesDao.class);
        when(sysPrefs.isReadBooleanPreference(SystemPreferences.CLINIC_SETTINGS_KEYS.enable_group_notes)).thenReturn(true);
        session = new MockHttpSession(); LoggedInInfo.setLoggedInInfoIntoSession(session, login);
        request = new MockHttpServletRequest(); request.setSession(session); request.setMethod("GET");
        request.setParameter("demographicNo", "101"); request.setParameter("noteId", "51");
        request.setParameter("programId", "7");
        ChartProgramContext.remember(request, "7"); token = ChartProgramContext.token(request);
        request.setParameter("chartContext", token);
        response = new MockHttpServletResponse();
        when(security.hasPrivilege(eq(login), anyString(), anyString(), anyString())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(eq(login), anyInt())).thenReturn(true);
        when(notes.isClientInProgramDomain(eq("4250"), anyString())).thenReturn(true);
        note = new CaseManagementNote(); note.setId(51L); note.setDemographic_no("101");
        when(notes.getNote("51")).thenReturn(note);
        when(notes.filterNotes(eq(login), eq("4250"), anyCollection(), eq("7"))).thenReturn(List.of(note));
        // Native edit publishes the selected clinical note without populating the legacy noteId field.
        form = new CaseManagementEntryFormBean(); form.setCaseNote(note);
        key = ChartProgramContext.formKey(request, "101"); session.setAttribute(key, form);
        when(demographics.getDemographicNosByProvider(login.getLoggedInProviderNo(), true)).thenReturn(List.of(202));
        Demographic client = new Demographic(); client.setDemographicNo(202); client.setLastName("Recipient <患者>");
        when(demographics.getDemographic("202")).thenReturn(client);
        when(links.findLinksOfEveryRevision(51)).thenReturn(List.of());
        action = new TestAction();
    }

    @Test
    void shouldRenderCapturedProgramDespiteOtherWindowAndForgedProgramHint_whenUsingNativeGroupSelection() throws Exception {
        var other = new MockHttpServletRequest(); other.setSession(session); other.setParameter("demographicNo", "101");
        ChartProgramContext.remember(other, "8");
        request.setParameter("programId", "999");
        assertThat(action.execute(request, response)).isEqualTo("success");
        assertThat(request.getAttribute("groupNoteProgram")).isEqualTo("7");
        assertThat(request.getAttribute("groupNoteContext")).isEqualTo(token);
        assertThat(request.getAttribute("groupNoteId")).isEqualTo("51");
        assertThat((List<?>) request.getAttribute("groupNoteMembers")).hasSize(1);
        verify(demographics).getDemographicNosByProvider(login.getLoggedInProviderNo(), true);
        assertThat(action.saved).isNull();
    }
    @Test
    void shouldSaveDetachedSelectionThenSendTheBrowserOn_whenUsingNativeGroupSelection() throws Exception {
        request.setMethod("POST"); request.setParameter("group_client_id", "202");
        assertSentOn(action.save(request, response));
        assertThat(action.saved).isNotSameAs(form);
        assertThat(action.saved.getNoteId()).isEqualTo("51");
        assertThat(action.saved.getGroupNoteClientIds()).containsExactly("202");
        assertThat(action.savedProgram).isEqualTo("7");
        assertThat(form.isGroupNote()).isTrue();
    }
    @ParameterizedTest @NullSource @ValueSource(strings={"52"})
    void shouldRenderSelectedClinicalNote_whenLegacyNoteIdIsAbsentOrStale(String legacyNoteId) throws Exception {
        form.setNoteId(legacyNoteId);
        String result = action.execute(request, response);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(result).isEqualTo("success");
        assertThat(request.getAttribute("groupNoteId")).isEqualTo("51");
        assertThat(form.getNoteId()).isEqualTo(legacyNoteId);
        assertThat(action.saved).isNull();
    }
    @ParameterizedTest @NullSource @ValueSource(strings={"52"})
    void shouldSaveSelectedClinicalNote_whenLegacyNoteIdIsAbsentOrStale(String legacyNoteId) throws Exception {
        form.setNoteId(legacyNoteId); request.setMethod("POST"); request.setParameter("group_client_id","202");
        assertSentOn(action.save(request, response));
        assertThat(action.saved.getNoteId()).isEqualTo("51");
        assertThat(action.saved.getGroupNoteClientIds()).containsExactly("202");
        assertThat(form.getNoteId()).isEqualTo(legacyNoteId);
        assertThat(form.getCaseNote()).isSameAs(note);
        assertThat(form.isGroupNote()).isTrue();
    }
    @ParameterizedTest @NullSource @ValueSource(longs={0,-1})
    void shouldPreserveNativeUnsavedMessageWithoutLoadingPatientRosterOrNote_whenUsingNativeGroupSelection(Long selectedId) throws Exception {
        var unsaved = new CaseManagementNote(); unsaved.setId(selectedId); unsaved.setDemographic_no("101");
        form.setCaseNote(unsaved); request.setParameter("noteId","0");
        assertThat(action.execute(request, response)).isEqualTo("success");
        assertThat(request.getAttribute("groupNoteUnsaved")).isEqualTo(true);
        verify(notes,never()).getNote(anyString());
        verifyNoInteractions(demographics, links);
        assertThat(action.saved).isNull();
    }
    @Test
    void shouldRefuseUnsavedGuidance_whenTheSelectedClinicalNoteIsSaved() throws Exception {
        request.setParameter("noteId","0");
        String result = action.execute(request, response);
        assertThat(response.getStatus()).isEqualTo(409); assertThat(result).isEqualTo("none");
        verify(notes,never()).getNote(anyString()); verifyNoInteractions(demographics,links);
        assertThat(action.saved).isNull();
    }
    @ParameterizedTest @ValueSource(strings={"GET","POST"})
    void shouldRefuseMissingClinicalEditor_whenLegacyNoteIdMatchesTheRequest(String method) throws Exception {
        form.setCaseNote(null); form.setNoteId("51"); request.setMethod(method);
        String result = "POST".equals(method) ? action.save(request, response) : action.execute(request, response);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(result).isEqualTo("none");
        verify(notes,never()).getNote(anyString()); verifyNoInteractions(demographics,links);
        assertThat(action.saved).isNull(); assertThat(form.isGroupNote()).isFalse();
    }
    @Test
    void shouldAllowEmptySelectionToClearExistingSharing_whenUsingNativeGroupSelection() throws Exception {
        request.setMethod("POST");
        assertSentOn(action.save(request, response));
        assertThat(action.saved.getGroupNoteClientIds()).isEmpty();
        assertThat(action.saved.getGroupNoteTotalAnonymous()).isZero();
    }
    @Test
    void shouldNotRepublishOverAnotherEditorDuringPersistence_whenUsingNativeGroupSelection() throws Exception {
        request.setMethod("POST"); request.setParameter("group_client_id", "202");
        var replacement = new CaseManagementEntryFormBean(); replacement.setCaseNote(selectedNote(52L));
        action.duringSave = () -> session.setAttribute(key, replacement);
        assertSentOn(action.save(request, response));
        assertThat(session.getAttribute(key)).isSameAs(replacement);
        assertThat(replacement.isGroupNote()).isFalse();
        assertThat(form.isGroupNote()).isFalse();
    }
    @Test
    void shouldRefuseChangedClinicalEditor_beforeGroupPersistence() throws Exception {
        // Keep the legacy value unchanged to ensure the second guard rechecks the actual editor.
        form.setNoteId("51"); request.setMethod("POST"); request.setParameter("group_client_id","202");
        var replacement = selectedNote(52L);
        when(links.findLinksOfEveryRevision(51)).thenAnswer(call -> { form.setCaseNote(replacement); return List.of(); });
        String result = action.save(request, response);
        assertThat(response.getStatus()).isEqualTo(409); assertThat(result).isEqualTo("none");
        assertThat(form.getCaseNote()).isSameAs(replacement);
        assertThat(action.saved).isNull(); assertThat(form.isGroupNote()).isFalse();
    }
    @Test
    void shouldNotRepublishSelection_whenTheSameFormChangesClinicalEditorDuringPersistence() throws Exception {
        form.setNoteId("51"); request.setMethod("POST"); request.setParameter("group_client_id","202");
        var replacement = selectedNote(52L);
        action.duringSave = () -> form.setCaseNote(replacement);
        assertSentOn(action.save(request, response));
        assertThat(action.saved.getNoteId()).isEqualTo("51");
        assertThat(session.getAttribute(key)).isSameAs(form);
        assertThat(form.getCaseNote()).isSameAs(replacement);
        assertThat(form.isGroupNote()).isFalse(); assertThat(form.getGroupNoteClientIds()).isNull();
    }
    @ParameterizedTest @ValueSource(strings={"GET","HEAD","PUT","DELETE","PATCH"})
    void shouldRefuseNonPostSaveBeforeAnyRead_whenUsingNativeGroupSelection(String method) throws Exception {
        request.setMethod(method);
        DeclaredMethods.refuse(action, "save", request, response);
        assertThat(response.getStatus()).isEqualTo(405); assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(security, notes, demographics, links);
    }
    @ParameterizedTest @ValueSource(strings={"POST","PUT","DELETE"})
    void shouldKeepPopupReadOnly_whenUsingNativeGroupSelection(String method) throws Exception {
        request.setMethod(method); DeclaredMethods.refuse(action, "execute", request, response);
        assertThat(response.getStatus()).isEqualTo(405); assertThat(response.getHeader("Allow")).isEqualTo("GET, HEAD");
        verifyNoInteractions(security, notes, demographics, links);
    }
    @Test
    void shouldAllowHeadWithoutSaving_whenUsingNativeGroupSelection() throws Exception {
        request.setMethod("HEAD"); assertThat(action.execute(request, response)).isEqualTo("success"); assertThat(action.saved).isNull();
    }
    @ParameterizedTest @NullSource @ValueSource(strings={"","0","-1","abc","2147483901"})
    void shouldRefuseMalformedPatientBeforeAnyLookup_whenUsingNativeGroupSelection(String patient) throws Exception {
        if (patient == null) request.removeParameter("demographicNo"); else request.setParameter("demographicNo", patient);
        assertThat(action.execute(request, response)).isEqualTo("none"); assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(security, notes, demographics, links);
    }
    @Test
    void shouldRefuseForgedOrForeignContextBeforeClinicalLookup_whenUsingNativeGroupSelection() {
        int signature = token.lastIndexOf('_') + 1;
        request.setParameter("chartContext", token.substring(0, signature)
                + (token.charAt(signature) == '0' ? "1" : "0") + token.substring(signature + 1));
        assertThatThrownBy(() -> action.execute(request, response)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(security, notes, demographics, links);
    }
    @ParameterizedTest @ValueSource(strings={"_eChart","_casemgmt.notes"})
    void shouldRefuseMissingWritePrivilege_whenUsingNativeGroupSelection(String module) throws Exception {
        request.setMethod("POST"); when(security.hasPrivilege(login,module,"w","101")).thenReturn(false);
        assertThat(action.save(request, response)).isEqualTo("none"); assertThat(response.getStatus()).isEqualTo(403);
        assertThat(action.saved).isNull(); verifyNoInteractions(notes, demographics, links);
    }
    @Test
    void shouldRefuseRecordExclusionBeforeClinicalLookup_whenUsingNativeGroupSelection() throws Exception {
        when(security.isAllowedAccessToPatientRecord(login,101)).thenReturn(false);
        assertThat(action.execute(request, response)).isEqualTo("none"); assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(notes, demographics, links);
    }
    @Test
    void shouldRefuseDisabledClinicGroupNotes_beforeReadingClinicalRows() throws Exception {
        when(io.github.carlos_emr.carlos.utility.SpringUtils.getBean(SystemPreferencesDao.class).isReadBooleanPreference(SystemPreferences.CLINIC_SETTINGS_KEYS.enable_group_notes)).thenReturn(false);
        assertThat(action.execute(request, response)).isEqualTo("none");assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(notes,demographics,links);
    }
    @Test
    void shouldRefuseSourceOutsideDomain_beforeReadingPatientRoster() throws Exception {
        when(notes.isClientInProgramDomain("4250","101")).thenReturn(false);
        assertThat(action.execute(request, response)).isEqualTo("none");assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(demographics,links);
    }
    @Test
    void shouldRefuseRecipientOutsideDomain_beforeAnyPersistence() throws Exception {
        when(notes.isClientInProgramDomain("4250","202")).thenReturn(false);
        request.setMethod("POST");request.setParameter("group_client_id","202");
        assertThat(action.save(request, response)).isEqualTo("none");assertThat(response.getStatus()).isEqualTo(403);assertThat(action.saved).isNull();
    }
    @Test
    void shouldRefuseReadOnlyProgramBeforePatientRoster_whenUsingNativeGroupSelection() throws Exception {
        when(notes.hasAccessRight("note-read-only","access","4250","101","7")).thenReturn(true);
        assertThat(action.execute(request, response)).isEqualTo("none"); assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(demographics, links);
    }
    @ParameterizedTest @ValueSource(strings={"GET","POST"})
    void shouldRefuseStalePopupBeforeLoadingNoteOrChangingForm_whenUsingNativeGroupSelection(String method) throws Exception {
        form.setCaseNote(selectedNote(52L)); form.setNoteId("51"); request.setMethod(method);
        String result = "POST".equals(method) ? action.save(request, response) : action.execute(request, response);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(result).isEqualTo("none");
        assertThat(form.isGroupNote()).isFalse(); verify(notes,never()).getNote(anyString());
        verifyNoInteractions(demographics, links);
    }
    @Test
    void shouldRefuseForeignOrRoleHiddenNoteBeforePatientRoster_whenUsingNativeGroupSelection() throws Exception {
        note.setDemographic_no("303");
        assertThat(action.execute(request, response)).isEqualTo("none"); assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(demographics, links);
    }
    @Test
    void shouldRefuseRoleHiddenNoteBeforePatientRoster_whenUsingNativeGroupSelection() throws Exception {
        when(notes.filterNotes(eq(login),eq("4250"),anyCollection(),eq("7"))).thenReturn(List.of());
        assertThat(action.execute(request, response)).isEqualTo("none"); assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(demographics, links);
    }
    @ParameterizedTest @ValueSource(strings={"303","101"})
    void shouldRefuseUnenrolledOrOwnerRecipientWithoutMutation_whenUsingNativeGroupSelection(String patient) throws Exception {
        request.setMethod("POST"); request.setParameter("group_client_id",patient);
        assertThat(action.save(request, response)).isEqualTo("none"); assertThat(response.getStatus()).isEqualTo(403);
        assertThat(action.saved).isNull(); assertThat(form.isGroupNote()).isFalse();
    }
    @Test
    void shouldOmitExcludedRecipientAndRejectForgedSelection_whenUsingNativeGroupSelection() throws Exception {
        when(security.isAllowedAccessToPatientRecord(login,202)).thenReturn(false);
        assertThat(action.execute(request, response)).isEqualTo("success");
        assertThat((List<?>)request.getAttribute("groupNoteMembers")).isEmpty();
        verify(demographics, never()).getDemographic("202");
        request.setMethod("POST");request.setParameter("group_client_id","202");
        assertThat(action.save(request, response)).isEqualTo("none");assertThat(response.getStatus()).isEqualTo(403);
        assertThat(action.saved).isNull();
    }
    @ParameterizedTest @ValueSource(strings={"_eChart","_casemgmt.notes"})
    void shouldRefuseRecipientWithoutModuleWriteBeforeAnyPersistence_whenUsingNativeGroupSelection(String module) throws Exception {
        request.setMethod("POST");request.setParameter("group_client_id","202");
        when(security.hasPrivilege(login,module,"w","202")).thenReturn(false);
        assertThat(action.save(request, response)).isEqualTo("none");assertThat(response.getStatus()).isEqualTo(403);
        assertThat(action.saved).isNull();assertThat(form.isGroupNote()).isFalse();
    }
    @Test
    void shouldRefuseReadOnlyRecipientInCapturedProgramBeforeAnyPersistence_whenUsingNativeGroupSelection() throws Exception {
        request.setMethod("POST");request.setParameter("group_client_id","202");
        when(notes.hasAccessRight("note-read-only","access","4250","202","7")).thenReturn(true);
        assertThat(action.save(request, response)).isEqualTo("none");assertThat(response.getStatus()).isEqualTo(403);
        assertThat(action.saved).isNull();assertThat(form.isGroupNote()).isFalse();
    }
    @Test
    void shouldRefuseClearingAnOldRecipientWithoutWriteAuthority_whenUsingNativeGroupSelection() throws Exception {
        var link=new io.github.carlos_emr.carlos.commn.model.GroupNoteLink();link.setNoteId(51);link.setDemographicNo(202);link.setActive(true);
        when(links.findLinksOfEveryRevision(51)).thenReturn(List.of(link));
        when(security.hasPrivilege(login,"_casemgmt.notes","w","202")).thenReturn(false);
        request.setMethod("POST");
        assertThat(action.save(request, response)).isEqualTo("none");assertThat(response.getStatus()).isEqualTo(403);
        assertThat(action.saved).isNull();assertThat(link.isActive()).isTrue();
    }
    @ParameterizedTest @ValueSource(strings={"","-1","1.5","2147483901","1000"})
    void shouldRefuseInvalidAnonymousCountBeforeAnySave_whenUsingLegacyParameters(String count) throws Exception {
        request.setMethod("POST");request.setParameter("num_anonymous",count);
        assertThat(action.save(request, response)).isEqualTo("none");assertThat(response.getStatus()).isEqualTo(400);
        assertThat(action.saved).isNull();assertThat(form.isGroupNote()).isFalse();
    }
    @Test
    void shouldDefaultAnonymousCountToZero_whenOmittedFromGroupNoteSelectionForm() throws Exception {
        request.setMethod("POST");request.setParameter("group_client_id","202");
        assertSentOn(action.save(request, response));
        assertThat(action.saved).isNotNull();assertThat(action.saved.getGroupNoteTotalAnonymous()).isZero();
    }
    @Test
    void shouldRenderTheActual303Location_whenTheOriginatingContextIsCaptured() throws Exception {
        request.setMethod("POST");request.setContextPath("/carlos");request.setParameter("group_client_id","202");
        assertSentOn(action.save(request, response));
        var location=java.net.URI.create(response.getHeader("Location"));
        assertThat(location.getPath()).isEqualTo("/carlos/casemgmt/ViewGroupNoteSelectAction");
        var values=java.util.Arrays.stream(location.getRawQuery().split("&")).map(value->value.split("=",2))
            .collect(java.util.stream.Collectors.toMap(value->value[0],value->java.net.URLDecoder.decode(value[1],java.nio.charset.StandardCharsets.UTF_8)));
        // The closing page tells the chart window which note is in how many charts.
        assertThat(values).containsOnly(entry("demographicNo","101"),entry("programId","7"),entry("chartContext",token),
            entry("groupNoteId","51"),entry("groupNoteCharts","1"));
        assertThat(response.getContentAsByteArray()).isEmpty();
    }
    @Test
    void shouldKeepNativeRoutesMappedAndRedirectPostToGet_whenUsingNativeGroupSelection() throws Exception {
        var saving=PageRoutes.of("/casemgmt/SaveGroupNoteSelection");
        assertThat(saving.controllerType()).isEqualTo(GroupNoteSelectController.class);
        assertThat(saving.handler()).isEqualTo("save");
        assertThat(saving.outcomes()).isEmpty();
        var closing=PageRoutes.of("/casemgmt/ViewGroupNoteSelectAction");
        assertThat(closing.controllerType()).isEqualTo(ViewClinicalController.class);
        assertThat(closing.methods()).contains("GET");
        assertThat(closing.page("success")).isEqualTo("/WEB-INF/jsp/casemgmt/groupNoteSelectAction.jsp");
        assertThat(Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/casemgmt/groupNoteSelect.jsp")))
                .contains("name=\"group_client_id\"").doesNotContain("num_anonymous");
        assertThat(Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/casemgmt/groupNoteSelectAction.jsp"))).doesNotContain("saveGroupNote","setGroupNote","SpringUtils");
    }
    @ParameterizedTest @ValueSource(strings={"0","00","000","0000000000"})
    void shouldAcceptLegacyZeroCount_whenDigitsContainLeadingZeros(String count) throws Exception {
        request.setMethod("POST");request.setParameter("num_anonymous",count);
        assertSentOn(action.save(request, response));
        assertThat(action.saved.getGroupNoteTotalAnonymous()).isZero();
    }
    @Test void shouldAcceptMatchingZeroAliases_whenCountsRepeat() throws Exception {
        request.setMethod("POST");request.setParameter("num_anonymous",new String[]{"0","00","000"});
        assertSentOn(action.save(request, response));assertThat(action.saved.getGroupNoteTotalAnonymous()).isZero();
    }
    @Test void shouldRejectPositiveAnonymousCounts_whenAnonymousClientsRetired() throws Exception {
        request.setMethod("POST");request.setParameter("num_anonymous",new String[]{"02","2"});
        assertThat(action.save(request, response)).isEqualTo("none");assertThat(response.getStatus()).isEqualTo(400);assertThat(action.saved).isNull();
    }
    @ParameterizedTest @ValueSource(strings={"-0","+0","0.0","0e0"})
    void shouldKeepNonDecimalCountsRefused_whenZeroCompatibilityIsAllowed(String count) throws Exception {
        request.setMethod("POST");request.setParameter("num_anonymous",count);
        assertThat(action.save(request, response)).isEqualTo("none");assertThat(response.getStatus()).isEqualTo(400);assertThat(action.saved).isNull();
    }

    /** A saved selection is answered by sending the browser on, so that a reload does not save it again. */
    private void assertSentOn(String result) {
        assertThat(result).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(303);
    }

    private static CaseManagementNote selectedNote(long id) {
        var selected = new CaseManagementNote(); selected.setId(id); selected.setDemographic_no("101");
        return selected;
    }

}
