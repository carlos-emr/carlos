/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Legacy Rourke 2017 note-parameter validation and storage-unavailable refusal handling in {@link Frm2Action}. */
@Tag("unit")
@Tag("form")
class Frm2ActionManualSaveUnitTest extends CarlosUnitTestBase {
    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/clinic/form/formname");
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final LoggedInInfo actor = mock(LoggedInInfo.class);
    private Frm2Action action;

    @BeforeEach
    void openForm() {
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(actor, "_form", "w", null)).thenReturn(true);
        when(security.hasPrivilege(actor, "_form", "w", "123")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(actor, 123)).thenReturn(true);
        when(actor.getLoggedInProviderNo()).thenReturn("999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
        request.setContextPath("/clinic");
        request.setParameter("form_class", "Rourke2017");
        request.setParameter("form_link", "formrourke2017p1.jsp");
        request.setParameter("demographic_no", "123");
        request.setParameter("formId", "7");
        request.setParameter("submit", "save");
        try (var servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            action = new Frm2Action();
        }
    }

    private void legacyPost(String submit) {
        createAndRegisterMock(DemographicManager.class);
        createAndRegisterMock(DemographicExtDao.class);
        request.setParameter("submit", submit);
        request.setParameter("__rourke2017NotesVersion", "1");
        request.setParameter("p3_immunization", "one\nline");
        request.setParameter("p4_immunization", "");
    }

    @ParameterizedTest
    @CsvSource({"save,p3_immunization", "exit,p4_immunization", "autosaveAjax,__rourke2017NotesVersion"})
    void shouldRejectRepeatedLegacyNoteValuesBeforeReducingTheRequestToProperties(String submit, String name) throws Exception {
        legacyPost(submit);
        request.addParameter(name, "duplicate");
        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("saveSuccess")).isNull();
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "autosaveAjax"})
    void shouldSendBothLegacyNotesAndRejectMissingStorageWithoutASuccessReceipt(String submit) throws Exception {
        legacyPost(submit);
        var record = mock(FrmRourke2017Record.class);
        when(record.saveFormRecord(eq(actor), any(Properties.class))).thenAnswer(call -> {
            Properties props = call.getArgument(1);
            assertThat(props).containsEntry("p3_immunization", "one\nline").containsEntry("p4_immunization", "")
                    .containsEntry("__rourke2017NotesVersion", "1").containsEntry("provider_no", "999998");
            throw new FormStorageUnavailableException();
        });
        try (var _ = mockConstruction(FrmRecordFactory.class,
                (factory, _) -> when(factory.factory("Rourke2017")).thenReturn(record))) {
            assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        }
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(request.getAttribute("nativeFormStorageUnavailable")).isEqualTo(true);
        assertThat(request.getAttribute("saveSuccess")).isNull();
        logActionMock.verifyNoInteractions();
    }
}
