/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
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
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.owasp.csrfguard.CsrfGuard;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.AppointmentStatusDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.demographic.DemographicPrintLabelSheetViewModel;
import io.github.carlos_emr.carlos.demographic.DemographicPrintLabelSheetViewModelAssembler;
import io.github.carlos_emr.carlos.demographic.data.DemographicListSearch;
import io.github.carlos_emr.carlos.managers.AppointmentManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.LookupListManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests covering DEF-045, DEF-056, custom-field parsing, and label-sheet clamping.
 *
 * @since 2027-01-01
 */
@Tag("unit")
@Tag("demographic")
@DisplayName("Demographic search and record view-model tests")
class DemographicSearchAndRecordViewModelUnitTest {

    @Test
    void shouldThrowSecurityException_whenAppointmentPrivilegeIsDenied() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        AppointmentManager appointments = mock(AppointmentManager.class);
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(security.hasPrivilege(user, "_appointment", SecurityInfoManager.READ, null)).thenReturn(false);

        DemographicApptHistoryViewModelAssembler assembler = new DemographicApptHistoryViewModelAssembler(
                security,
                mock(DemographicManager.class),
                appointments,
                mock(ProviderDataDao.class),
                mock(AppointmentStatusDao.class),
                mock(LookupListManager.class),
                mock(SiteDao.class));

        assertThatThrownBy(() -> assembler.assemble(new MockHttpServletRequest(), user, "101"))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_appointment)");
        verifyNoInteractions(appointments);
    }

    @Test
    void shouldRejectInvalidAndDeniedPatients_forAppointmentHistory() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        DemographicApptHistoryViewModelAssembler assembler = mock(DemographicApptHistoryViewModelAssembler.class);
        LoggedInInfo user = mock(LoggedInInfo.class);
        MasterRecordWindowController controller = new MasterRecordWindowController(
                security, mock(FirstNationsModuleViewModelAssembler.class), assembler,
                mock(DemographicAuditViewModelAssembler.class), mock(FirstNationsDisplayViewModelAssembler.class),
                mock(EnrollmentHistoryViewModelAssembler.class));

        MockHttpServletRequest badRequest = new MockHttpServletRequest();
        badRequest.setParameter("demographic_no", "not-a-patient");
        assertThatThrownBy(() -> controller.showAppointments(badRequest, user, new ExtendedModelMap()))
                .isInstanceOf(ResponseStatusException.class);

        MockHttpServletRequest duplicateRequest = new MockHttpServletRequest();
        duplicateRequest.setParameter("demographic_no", new String[] {"101", "102"});
        assertThatThrownBy(() -> controller.showAppointments(duplicateRequest, user, new ExtendedModelMap()))
                .isInstanceOf(ResponseStatusException.class);

        MockHttpServletRequest conflictAliasRequest = new MockHttpServletRequest();
        conflictAliasRequest.setParameter("demographic_no", "101");
        conflictAliasRequest.setParameter("demographicNo", "102");
        assertThatThrownBy(() -> controller.showAppointments(conflictAliasRequest, user, new ExtendedModelMap()))
                .isInstanceOf(ResponseStatusException.class);

        MockHttpServletRequest deniedRequest = new MockHttpServletRequest();
        deniedRequest.setParameter("demographic_no", "101");
        when(security.isAllowedAccessToPatientRecord(user, 101)).thenReturn(true);
        when(security.hasPrivilege(user, "_demographic", SecurityInfoManager.READ, "101")).thenReturn(false);
        assertThatThrownBy(() -> controller.showAppointments(deniedRequest, user, new ExtendedModelMap()))
                .isInstanceOf(SecurityException.class);
        verifyNoInteractions(assembler);
    }

    @Test
    void shouldExcludeDuplicatePaginationFields_fromAppointmentPickerSearchForm() {
        DemographicDao demographicDao = mock(DemographicDao.class);
        when(demographicDao.searchForPatientList(any(), eq("999998"), eq(true))).thenReturn(List.of());
        DemographicPatientPickerViewModelAssembler assembler = new DemographicPatientPickerViewModelAssembler(
                demographicDao,
                mock(OscarLogDao.class),
                mock(DemographicMergedDao.class),
                mock(ProviderDao.class));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("keyword", "FAKE");
        request.setParameter("search_mode", "search_name");
        request.setParameter("orderby", "last_name");
        request.setParameter("limit1", "10");
        request.setParameter("limit2", "5");
        request.setParameter("provider_no", "999998");
        request.setParameter("extra_field", "kept");

        LoggedInInfo user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        CsrfGuard csrfGuard = mock(CsrfGuard.class);
        when(csrfGuard.getTokenName()).thenReturn("CSRF_TOKEN");
        request.setParameter("CSRF_TOKEN", "secret");

        DemographicPatientPickerViewModel model;
        try (MockedStatic<CsrfGuard> csrf = mockStatic(CsrfGuard.class)) {
            csrf.when(CsrfGuard::getInstance).thenReturn(csrfGuard);
            model = assembler.forAppointment(request, user, Set.of(), false);
        }

        List<String> hiddenNames = model.searchHiddenFields().stream()
                .map(DemographicPatientPickerViewModel.HiddenField::name)
                .toList();
        assertThat(hiddenNames)
                .doesNotContain("orderby", "limit1", "limit2", "CSRF_TOKEN")
                .containsOnlyOnce("provider_no")
                .contains("extra_field");
    }

    @Test
    void shouldClampPaginationFilterDeniedPatientsAndValidateOriginalPage_forReportPicker() {
        DemographicDao demographicDao = mock(DemographicDao.class);
        ArgumentCaptor<DemographicListSearch> searchCaptor = ArgumentCaptor.forClass(DemographicListSearch.class);
        when(demographicDao.searchForPatientList(searchCaptor.capture(), eq("999998"), eq(true))).thenReturn(List.of());
        DemographicPatientPickerViewModelAssembler assembler = new DemographicPatientPickerViewModelAssembler(
                demographicDao,
                mock(OscarLogDao.class),
                mock(DemographicMergedDao.class),
                mock(ProviderDao.class));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setContextPath("/carlos");
        request.setParameter("keyword", "FAKE");
        request.setParameter("limit1", "-5");
        request.setParameter("limit2", "9999");
        request.setParameter("provider_no", "attacker");
        request.setParameter("originalpage", "/carlos/billing/CA/ON/endYearStatement/demosearch\r\n");

        LoggedInInfo user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        CsrfGuard csrfGuard = mock(CsrfGuard.class);
        when(csrfGuard.getTokenName()).thenReturn("CSRF_TOKEN");

        DemographicPatientPickerViewModel model;
        try (MockedStatic<CsrfGuard> csrf = mockStatic(CsrfGuard.class)) {
            csrf.when(CsrfGuard::getInstance).thenReturn(csrfGuard);
            model = assembler.forReport(request, user, Set.of(42));
        }

        assertThat(model.offset()).isZero();
        assertThat(model.limit()).isEqualTo(500);
        assertThat(model.originalPage()).isEqualTo("/carlos/appointment/addappointment");
        assertThat(searchCaptor.getValue().offset()).isZero();
        assertThat(searchCaptor.getValue().limit()).isEqualTo(500);
        assertThat(searchCaptor.getValue().deniedPatients()).containsExactly(42);
    }

    @Test
    void shouldParseCustomFieldTemplates() {
        List<DemographicFormSupport.CustomFieldRow> rows = DemographicFormSupport.customFieldRows(
                "FAKE Choice|FAKE Note",
                "<SELECT name=\"FAKE_Choice\" multiple><OPTGROUP label=\"G\"><OPTION value=\"A &amp; B\">First</OPTION>"
                        + "<OPTION value=\"C\">Second</OPTION></OPTGROUP></SELECT>"
                        + "|<input type=\"text\" name=\"FAKE_Note\" value=\"\">",
                Map.of("FAKE_Choice", "A & B", "FAKE_Note", "hello"));

        assertThat(rows).hasSize(1);
        DemographicFormSupport.CustomControl select = rows.get(0).first().controls().get(0);
        assertThat(select.kind()).isEqualTo("select");
        assertThat(select.multiple()).isTrue();
        assertThat(select.groups()).hasSize(1);
        assertThat(select.groups().get(0).grouped()).isTrue();
        assertThat(select.groups().get(0).options().get(0).selected()).isTrue();
        assertThat(select.groups().get(0).options().get(1).selected()).isFalse();

        DemographicFormSupport.CustomControl input = rows.get(0).second().controls().get(0);
        assertThat(input.kind()).isEqualTo("input");
        assertThat(input.value()).isEqualTo("hello");
    }

    @Test
    void shouldClampLabelCountsAndDefaultInvalidOffsets_forPrintLabelSheet() {
        DemographicPrintLabelSheetViewModelAssembler assembler = new DemographicPrintLabelSheetViewModelAssembler();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("left", "bad");
        request.setParameter("top", "10");
        request.setParameter("height", "50");
        request.setParameter("gap", "5");
        request.setParameter("label1checkbox", "checked");
        request.setParameter("label1no", "250");

        DemographicPrintLabelSheetViewModel model = assembler.assemble(request);

        assertThat(model.blocks()).hasSize(100);
        assertThat(model.blocks().get(0).leftPx()).isZero();
        assertThat(model.blocks().get(0).topPx()).isEqualTo(10);
        assertThat(model.blocks().get(1).topPx()).isEqualTo(65);
    }
}
