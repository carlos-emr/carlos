/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020Dao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020DataDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020TextDao;
import io.github.carlos_emr.carlos.form.model.FormBCAR2020;
import io.github.carlos_emr.carlos.form.model.FormBCAR2020Data;
import io.github.carlos_emr.carlos.form.model.FormBCAR2020Text;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RefusalNotice;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ConcurrentModel;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * BC-AR 2020's save and print require the form rights and the rights to the named patient's record, and only accept
 * a stored form that belongs to that patient.
 *
 * @since 2026-10-18
 */
@DisplayName("BC-AR 2020 save and print: patient rights and the form's patient")
@Tag("unit")
@Tag("form")
@Tag("security")
class FrmBCAR2020ControllerPatientAccessUnitTest extends CarlosUnitTestBase {

    private static final int PATIENT = 42;
    private static final int OTHER_PATIENT = 43;
    private static final int OWN_FORM = 7;
    private static final int OTHER_PATIENTS_FORM = 8;
    private static final int NEW_FORM = 9;
    /** A row that CARLOS has stored always has a date. */
    private static final Date ANSWERED = new Date(1_614_852_000_000L);

    private final HttpServletRequest request = mock(HttpServletRequest.class);
    private final HttpServletResponse response = mock(HttpServletResponse.class);
    private final LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
    private final SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
    private final FormBCAR2020Dao formDao = mock(FormBCAR2020Dao.class);
    private final FormBCAR2020DataDao dataDao = mock(FormBCAR2020DataDao.class);
    private final FormBCAR2020TextDao textDao = mock(FormBCAR2020TextDao.class);
    private final DemographicManager demographics = mock(DemographicManager.class);

    private MockedStatic<LoggedInInfo> loggedInInfoStatic;

    @BeforeEach
    void setUp() {
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(DemographicDao.class, mock(DemographicDao.class));
        registerMock(FormBCAR2020Dao.class, formDao);
        registerMock(FormBCAR2020DataDao.class, dataDao);
        registerMock(FormBCAR2020TextDao.class, textDao);
        registerMock(BCAR2020FormSaveService.class,
                new BCAR2020FormSaveService(formDao, dataDao, textDao, securityInfoManager, mock(OriginalFormTable.class)));
        // FrmBCAR2020Record's constructor (through FrmRecordFactory) looks these up.
        registerMock(DemographicManager.class, demographics);
        registerMock(DemographicExtDao.class, mock(DemographicExtDao.class));

        loggedInInfoStatic = mockStatic(LoggedInInfo.class);
        loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(loggedInInfo);

        // The database assigns the new version's id; the model has no setter.
        doAnswer(call -> {
            FormBCAR2020 created = call.getArgument(0);
            ReflectionTestUtils.setField(created, "formId", NEW_FORM);
            return null;
        }).when(formDao).persist(any(FormBCAR2020.class));
        when(formDao.find(OWN_FORM)).thenReturn(form(PATIENT));
        when(formDao.find(OTHER_PATIENTS_FORM)).thenReturn(form(OTHER_PATIENT));
        when(dataDao.findFields(anyInt())).thenReturn(List.of());
        when(textDao.findFields(anyInt())).thenReturn(List.of());
        when(request.getMethod()).thenReturn("POST");
        when(formDao.lockLatestRevision(PATIENT)).thenReturn(OWN_FORM);
        when(request.getParameterMap()).thenReturn(Map.of());
        when(request.getParameter("demographicNo")).thenReturn(String.valueOf(PATIENT));
        when(request.getParameter("provNo")).thenReturn("999998");
    }

    @AfterEach
    void tearDown() {
        loggedInInfoStatic.close();
    }

    private static FormBCAR2020 form(int demographicNo) {
        FormBCAR2020 form = new FormBCAR2020();
        form.setDemographicNo(demographicNo);
        return form;
    }

    private void grant(String object, String rights, boolean granted) {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq(object), eq(rights), eq(PATIENT))).thenReturn(granted);
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "saveAndExit", "print"})
    void rejectsGetBeforeSavingPrintingOrCheckingPatientAccess(String handler) throws Exception {
        when(request.getMethod()).thenReturn("GET");
        MockHttpServletResponse target = new MockHttpServletResponse();
        DeclaredMethods.refuse(newController(FrmBCAR2020Controller.class), handler, request, target);
        assertThat(target.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(target.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(formDao, dataDao, textDao, securityInfoManager);
    }

    @Test
    void shouldDispatchReadOnlyPage_whenPatientAccessGranted() throws Exception {
        when(request.getMethod()).thenReturn("GET");
        String patient = String.valueOf(PATIENT);
        when(request.getParameter("demographic_no")).thenReturn(patient);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_form", "r", patient)).thenReturn(true);
        var controller = newController(FrmBCAR2020Controller.class);
        assertThatThrownBy(() -> controller.openPage(loggedInInfo, new ConcurrentModel(), request)).isInstanceOf(SecurityException.class);
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, PATIENT)).thenReturn(true);
        assertThat(controller.openPage(loggedInInfo, new ConcurrentModel(), request)).isEqualTo("form/formBCAR2020pg1");
        verifyNoInteractions(formDao, dataDao, textDao, response);
    }

    @Test
    void conflictsDoNotRedirectOrAppend() throws Exception {
        grant("_form", "w", true);
        grant("_demographic", "w", true);
        when(request.getParameter("formId")).thenReturn(String.valueOf(OWN_FORM));
        when(formDao.lockLatestRevision(PATIENT)).thenReturn(OWN_FORM + 1);
        assertThat(newController(FrmBCAR2020Controller.class).saveAndExit(request, response)).isNull();
        verify(response).sendError(HttpServletResponse.SC_CONFLICT);
        verify(response, never()).sendRedirect(anyString());
        verify(formDao, never()).persist(any(FormBCAR2020.class));
        verifyNoInteractions(dataDao, textDao);
    }

    @ParameterizedTest
    @CsvSource({"0,1", "7,1", "1,0", "1,7"})
    void rejectsInvalidSourceOrNavigationPageBeforeWriting(String page, String next) throws Exception {
        when(request.getParameter("pageNo")).thenReturn(page);
        when(request.getParameter("forwardTo")).thenReturn(next);
        MockHttpServletResponse target = new MockHttpServletResponse();
        newController(FrmBCAR2020Controller.class).save(request, target);
        assertThat(target.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verifyNoInteractions(formDao, dataDao, textDao);
    }

    @Test
    void missingPatientAndPageOutsideTheFormCannotCreateARevision() throws Exception {
        when(request.getParameter("demographicNo")).thenReturn("");
        when(request.getParameter("pageNo")).thenReturn("0");
        MockHttpServletResponse target = new MockHttpServletResponse();
        newController(FrmBCAR2020Controller.class).save(request, target);
        assertThat(target.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verifyNoInteractions(formDao, dataDao, textDao);
    }

    @ParameterizedTest
    @CsvSource({
            "abc,42,1,1",
            "-1,42,1,1",
            "2147483648,42,1,1",
            "' ',42,1,1",
            "0,NULL,1,1",
            "0,'',1,1",
            "0,0,1,1",
            "0,-5,1,1",
            "0,abc,1,1",
            "0,2147483648,1,1",
            "0,42,-1,1",
            "0,42,abc,1",
            "0,42,2147483648,1",
            "0,42,1,-1",
            "0,42,1,abc",
            "0,42,1,2147483648"
    })
    void shouldReturnBadRequest_whenSaveReceivesInvalidNumericParameters(
            String formId, String demographicNo, String pageNo, String forwardTo) throws Exception {
        when(request.getParameter("formId")).thenReturn("NULL".equals(formId) ? null : formId);
        when(request.getParameter("demographicNo")).thenReturn("NULL".equals(demographicNo) ? null : demographicNo);
        when(request.getParameter("pageNo")).thenReturn("NULL".equals(pageNo) ? null : pageNo);
        when(request.getParameter("forwardTo")).thenReturn("NULL".equals(forwardTo) ? null : forwardTo);
        var controller = newController(FrmBCAR2020Controller.class);
        MockHttpServletResponse saveTarget = new MockHttpServletResponse();
        controller.save(request, saveTarget);
        assertThat(saveTarget.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        MockHttpServletResponse exitTarget = new MockHttpServletResponse();
        assertThat(controller.saveAndExit(request, exitTarget)).isNull();
        assertThat(exitTarget.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verifyNoInteractions(formDao, dataDao, textDao);
    }

    @Test
    void shouldSaveAndExitWithoutRedirectingToAnAttachmentPage() throws Exception {
        grant("_form", "w", true);
        grant("_demographic", "w", true);
        when(request.getParameter("formId")).thenReturn(String.valueOf(OWN_FORM));
        when(request.getParameter("pageNo")).thenReturn("6");
        assertThat(newController(FrmBCAR2020Controller.class).saveAndExit(request, response)).isEqualTo("encounter/close");
        verify(formDao).persist(any(FormBCAR2020.class));
        verify(response, never()).sendRedirect(anyString());
    }

    @Test
    void shouldSaveANewVersion_whenTheRightsAreHeldAndTheFormIsThePatients() throws Exception {
        grant("_form", "w", true);
        grant("_demographic", "w", true);
        when(request.getParameter("formId")).thenReturn(String.valueOf(OWN_FORM));

        newController(FrmBCAR2020Controller.class).save(request, response);

        verify(formDao).persist(any(FormBCAR2020.class));
    }

    @Test
    void shouldUpdateOnlyTheSubmittedPage_whenFieldNamesAreSharedAcrossPages() throws Exception {
        grant("_form", "w", true);
        grant("_demographic", "w", true);
        when(request.getParameter("formId")).thenReturn(String.valueOf(OWN_FORM));
        when(request.getParameter("pageNo")).thenReturn("1");
        when(request.getParameterMap()).thenReturn(Map.of(
                "t_shared", new String[]{"changed"}, "mt_shared", new String[]{"changed prose"}));
        when(request.getParameter("t_shared")).thenReturn("changed");
        when(request.getParameter("mt_shared")).thenReturn("changed prose");
        List<FormBCAR2020Data> previousData = List.of(
                stored(1, "t_shared", "page one", ANSWERED), stored(2, "t_shared", "page two", ANSWERED));
        List<FormBCAR2020Text> previousText = List.of(
                storedText(1, "mt_shared", "prose one"), storedText(2, "mt_shared", "prose two"));
        when(dataDao.findFields(OWN_FORM)).thenReturn(previousData);
        when(textDao.findFields(OWN_FORM)).thenReturn(previousText);
        doAnswer(call -> {
            List<FormBCAR2020Data> rows = call.getArgument(0);
            assertThat(rows).filteredOn(row -> row.getPageNo() == 1).singleElement()
                    .satisfies(row -> assertThat(row.getValue()).isEqualTo("changed"));
            assertThat(rows).filteredOn(row -> row.getPageNo() == 2).singleElement()
                    .satisfies(row -> assertThat(row.getValue()).isEqualTo("page two"))
                    .satisfies(row -> assertThat(row.getFieldEdited()).isEqualTo(ANSWERED));
            return null;
        }).when(dataDao).batchPersistAtomically(any(), eq(50));
        doAnswer(call -> {
            List<FormBCAR2020Text> rows = call.getArgument(0);
            assertThat(rows).filteredOn(row -> row.getPageNo() == 1).singleElement()
                    .satisfies(row -> assertThat(row.getValue()).isEqualTo("changed prose"));
            assertThat(rows).filteredOn(row -> row.getPageNo() == 2).singleElement()
                    .satisfies(row -> assertThat(row.getValue()).isEqualTo("prose two"))
                    .satisfies(row -> assertThat(row.getFieldEdited()).isEqualTo(ANSWERED));
            return null;
        }).when(textDao).batchPersistAtomically(any(), eq(50));

        newController(FrmBCAR2020Controller.class).save(request, response);

        assertThat(previousData).extracting(FormBCAR2020Data::getValue).containsExactly("page one", "page two");
        assertThat(previousText).extracting(FormBCAR2020Text::getValue).containsExactly("prose one", "prose two");
        verify(dataDao).batchPersistAtomically(any(), eq(50));
        verify(textDao).batchPersistAtomically(any(), eq(50));
    }

    /** OSCAR 19 could store the zero date. Java has no such date, so only the database can carry this answer over as it is. */
    @Test
    void shouldLeaveAnAnswerWithoutADateToTheDatabase_unlessItWasChanged() throws Exception {
        grant("_form", "w", true);
        grant("_demographic", "w", true);
        when(request.getParameter("formId")).thenReturn(String.valueOf(OWN_FORM));
        when(request.getParameter("pageNo")).thenReturn("1");
        when(request.getParameterMap()).thenReturn(Map.of("t_changed", new String[]{"new"}));
        when(request.getParameter("t_changed")).thenReturn("new");
        List<FormBCAR2020Data> previous = List.of(stored(1, "t_changed", "old", null), stored(2, "t_kept", "kept", null));
        when(dataDao.findFields(OWN_FORM)).thenReturn(previous);
        List<FormBCAR2020Data> written = new ArrayList<>();
        doAnswer(call -> written.addAll(call.getArgument(0))).when(dataDao).batchPersistAtomically(any(), eq(50));

        newController(FrmBCAR2020Controller.class).save(request, response);

        assertThat(written).singleElement().satisfies(row -> {
            assertThat(row.getPageNo()).isEqualTo(1);
            assertThat(row.getValue()).isEqualTo("new");
        });
        verify(formDao).copyUndatedField(PATIENT, OWN_FORM, NEW_FORM, 2, "t_kept", false);
        verify(formDao, times(1)).copyUndatedField(anyInt(), anyInt(), anyInt(), anyInt(), anyString(), anyBoolean());
    }

    private static FormBCAR2020Data stored(int page, String field, String value, Date edited) {
        var row = new FormBCAR2020Data(OWN_FORM, "111111", page, field, value);
        row.setFieldEdited(edited);
        return row;
    }

    private static FormBCAR2020Text storedText(int page, String field, String value) {
        var row = new FormBCAR2020Text(OWN_FORM, "111111", page, field, value);
        row.setFieldEdited(ANSWERED);
        return row;
    }

    @Test
    void shouldStoreTheFormAsTheSignedInProviders_notTheRequestsProvider() throws Exception {
        grant("_form", "w", true);
        grant("_demographic", "w", true);
        when(request.getParameter("formId")).thenReturn("0");
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("111111");
        // The request names another provider (setUp sends provNo=999998).

        newController(FrmBCAR2020Controller.class).save(request, response);

        ArgumentCaptor<FormBCAR2020> stored = ArgumentCaptor.forClass(FormBCAR2020.class);
        verify(formDao).persist(stored.capture());
        assertThat(stored.getValue().getProviderNo()).isEqualTo("111111");
        verify(response).sendRedirect(org.mockito.ArgumentMatchers.contains("provNo=111111"));
    }

    @Test
    void shouldRefuseTheSave_withoutTheFormRights() {
        grant("_form", "w", false);
        grant("_demographic", "w", true);
        when(request.getParameter("formId")).thenReturn("0");

        assertThatThrownBy(() -> newController(FrmBCAR2020Controller.class).save(request, response))
                .isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_form)");
        verifyNoInteractions(dataDao, textDao);
        verify(formDao, never()).persist(any());
    }

    @Test
    void shouldRefuseTheSave_whenThePatientsRecordIsRestricted() {
        // A per-patient restriction is held on _demographic$N; _form alone does not see it.
        grant("_form", "w", true);
        grant("_demographic", "w", false);
        when(request.getParameter("formId")).thenReturn("0");

        assertThatThrownBy(() -> newController(FrmBCAR2020Controller.class).save(request, response))
                .isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_demographic)");
        verifyNoInteractions(dataDao, textDao);
        verify(formDao, never()).persist(any());
    }

    @Test
    void shouldRefuseTheSave_whenTheEarlierVersionIsAnotherPatients() {
        grant("_form", "w", true);
        grant("_demographic", "w", true);
        when(request.getParameter("formId")).thenReturn(String.valueOf(OTHER_PATIENTS_FORM));

        assertThatThrownBy(() -> newController(FrmBCAR2020Controller.class).save(request, response)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(dataDao, textDao);
        verify(formDao, never()).persist(any());
    }

    /** The six pages are pictures that travel with the package of the form, so the record itself cannot be printed without it. */
    @ParameterizedTest
    @ValueSource(strings = {"printPg1", "printPg6", "none"})
    void shouldExplainThatThePrintedPageIsMissing_whenTheRecordMayBeRead(String page) throws Exception {
        var target = new MockHttpServletResponse();
        grant("_form", "r", true);
        grant("_demographic", "r", true);
        when(request.getParameter("formId")).thenReturn(String.valueOf(OWN_FORM));
        when(request.getParameter(page)).thenReturn("true");

        newController(FrmBCAR2020Controller.class).print(request, target);

        assertThat(target.getStatus()).isEqualTo(HttpServletResponse.SC_UNPROCESSABLE_CONTENT);
        verify(request).setAttribute(RefusalNotice.KEY_ATTRIBUTE, "error.refusal.formPrintedPageMissing");
        assertThat(target.getHeader("Content-Disposition")).isNull();
        assertThat(target.getContentAsByteArray()).isEmpty();
        verifyNoInteractions(dataDao, textDao);
    }

    @ParameterizedTest
    @CsvSource({
            "NULL,7",
            "'',7",
            "0,7",
            "-1,7",
            "abc,7",
            "2147483648,7",
            "42,NULL",
            "42,''",
            "42,-1",
            "42,abc",
            "42,2147483648"
    })
    void shouldReturnBadRequest_whenPrintReceivesInvalidNumericParameters(
            String demographicNo, String formId) throws Exception {
        when(request.getParameter("demographicNo")).thenReturn("NULL".equals(demographicNo) ? null : demographicNo);
        when(request.getParameter("formId")).thenReturn("NULL".equals(formId) ? null : formId);
        MockHttpServletResponse target = new MockHttpServletResponse();

        newController(FrmBCAR2020Controller.class).print(request, target);

        assertThat(target.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verifyNoInteractions(formDao, dataDao, textDao, securityInfoManager);
    }

    @Test
    void shouldRefuseThePrint_whenTheFormIsAnotherPatients() {
        grant("_form", "r", true);
        grant("_demographic", "r", true);
        when(request.getParameter("formId")).thenReturn(String.valueOf(OTHER_PATIENTS_FORM));

        assertThatThrownBy(() -> newController(FrmBCAR2020Controller.class).print(request, response)).isInstanceOf(SecurityException.class);
        verify(response, never()).setContentType(anyString());
        verifyNoInteractions(dataDao, textDao);
    }

    @Test
    void shouldRefuseThePrint_whenTheFormDoesNotExist() {
        grant("_form", "r", true);
        grant("_demographic", "r", true);
        when(request.getParameter("formId")).thenReturn("999");

        assertThatThrownBy(() -> newController(FrmBCAR2020Controller.class).print(request, response)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(dataDao, textDao);
    }

    @Test
    void shouldRefuseThePrint_withoutTheRightsToThePatientsRecord() {
        grant("_form", "r", true);
        grant("_demographic", "r", false);
        when(request.getParameter("formId")).thenReturn(String.valueOf(OWN_FORM));

        assertThatThrownBy(() -> newController(FrmBCAR2020Controller.class).print(request, response))
                .isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_demographic)");
        verify(response, never()).setContentType(anyString());
        verifyNoInteractions(dataDao, textDao);
    }

    @Test
    void shouldRefuseThePrint_withoutTheFormRights() {
        grant("_form", "r", false);
        grant("_demographic", "r", true);
        when(request.getParameter("formId")).thenReturn(String.valueOf(OWN_FORM));

        assertThatThrownBy(() -> newController(FrmBCAR2020Controller.class).print(request, response))
                .isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_form)");
        verifyNoInteractions(dataDao, textDao);
    }
}
