/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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

import io.github.carlos_emr.carlos.form.structured.controller.NativeFormController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** A rejected legacy submission must not consume the right to complete an already-open editor. */
@Tag("unit")
@Tag("form")
class Frm2ActionLabCoverageUnitTest extends CarlosUnitTestBase {
    @ParameterizedTest
    @CsvSource({"LabReq07,psa,save", "LabReq10,psa,exit", "LabReq10,vitd,printall"})
    void shouldRefuseBeforePrintingOrSaving_whenTwoCoverageOptionsAreSubmitted(
            String edition, String test, String submit) {
        var request = new MockHttpServletRequest("POST", "/form/formname");
        request.setParameter("form_class", edition);
        request.setParameter("demographic_no", "1");
        request.setParameter("formId", "7");
        request.setParameter("submit", submit);
        request.setParameter(test + "_insured", "on");
        request.setParameter(test + "_uninsured", "on");
        var response = new MockHttpServletResponse();
        var actor = mock(LoggedInInfo.class);
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(actor, "_form", "w", null)).thenReturn(true);
        when(security.hasPrivilege(actor, "_form", "w", "1")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(actor, 1)).thenReturn(true);
        var formRecord = mock(FrmRecord.class);
        try (var servlet = mockStatic(ServletActionContext.class);
             var login = mockStatic(LoggedInInfo.class);
             var editor = mockStatic(NativeFormController.class);
             var factory = mockConstruction(FrmRecordFactory.class,
                     (created, context) -> when(created.factory(edition)).thenReturn(formRecord))) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(actor);
            assertThat(new Frm2Action().execute()).isEqualTo(ActionSupport.NONE);
            assertThat(factory.constructed()).hasSize(1);
            editor.verifyNoInteractions();
        }
        verifyNoInteractions(formRecord);
        assertThat(response.getStatus()).isEqualTo(422);
        assertThat(response.getErrorMessage()).contains("coverage");
        assertThat(response.getContentAsByteArray()).isEmpty();
    }
}
