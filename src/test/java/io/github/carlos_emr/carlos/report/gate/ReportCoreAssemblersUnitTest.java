/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.report.gate;

import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.BilledProviderReportDao;
import io.github.carlos_emr.carlos.commn.dao.BilledProviderReportDao.Category;
import io.github.carlos_emr.carlos.commn.dao.BilledProviderReportDao.Code;
import io.github.carlos_emr.carlos.commn.dao.BilledProviderReportDao.MetricCount;
import io.github.carlos_emr.carlos.commn.dao.BilledProviderReportDao.ProviderRole;
import io.github.carlos_emr.carlos.commn.dao.FormDao;
import io.github.carlos_emr.carlos.commn.dao.QuickListDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.ReportCohortAccessResolver;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for reporting view-model assemblers, calendar locale allowlists, DEF-054 validation,
 * and {@link ReportPageController#editCodeDescription} admin write authorization.
 *
 * @since 2027-01-01
 */
@Tag("unit")
@Tag("report")
@DisplayName("Report core assemblers and controller guards")
class ReportCoreAssemblersUnitTest {

    @ParameterizedTest
    @CsvSource({
            "abc, 1, 0",
            "2026, 0, 0",
            "2026, 13, 0",
            "2026, xyz, 0",
            "2026, 5, notanint",
            "0, 5, 0",
            "2026, 5, 2000"
    })
    void shouldReturnBadRequest_forInvalidCalendarPopupParameters(String year, String month, String delta) {
        ReportCalendarPopupViewModelAssembler assembler = new ReportCalendarPopupViewModelAssembler();

        assertThatThrownBy(() -> assembler.assemble(year, month, delta, "startDate", "reportForm"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void shouldAdvanceMonthGrid_whenDeltaCrossesYearBoundary() {
        ReportCalendarPopupViewModelAssembler assembler = new ReportCalendarPopupViewModelAssembler();

        ReportCalendarPopupViewModel model = assembler.assemble("2026", "12", "1", "endDate", "reportForm");

        assertThat(model.year()).isEqualTo(2027);
        assertThat(model.month()).isEqualTo(1);
        assertThat(model.fieldType()).isEqualTo("endDate");
        assertThat(model.formName()).isEqualTo("reportForm");
        assertThat(model.weeks()).isNotEmpty();
    }

    @Test
    void shouldAllowlistCalendarAndFlatpickrLocales() {
        assertThat(ReportCalendarLocale.calendarScript(Locale.FRENCH)).isEqualTo("calendar-fr.js");
        assertThat(ReportCalendarLocale.calendarScript(Locale.GERMAN)).isEqualTo("calendar-en.js");
        assertThat(ReportCalendarLocale.flatpickrLanguage(Locale.forLanguageTag("pt-BR"))).isEqualTo("pt");
        assertThat(ReportCalendarLocale.flatpickrLanguage(Locale.JAPANESE)).isEqualTo("en");
    }

    @Test
    void shouldRedirectToSecurityError_whenEditingCodeDescriptionWithoutAdminWrite() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(security.hasPrivilege(user, "_admin", SecurityInfoManager.WRITE, null)).thenReturn(false);

        ReportPageController controller = new ReportPageController(
                security,
                mock(ProviderDao.class),
                mock(ReportIndexViewModelAssembler.class),
                mock(EdbListReportViewModelAssembler.class),
                mock(BilledPhcpReportViewModelAssembler.class),
                mock(ProviderServiceReportExportService.class),
                mock(io.github.carlos_emr.carlos.commn.web.DxRegistryReportViewModelAssembler.class),
                new ReportCalendarPopupViewModelAssembler(),
                mock(QuickListDao.class));

        String view = controller.editCodeDescription(user, new MockHttpServletRequest(), new ExtendedModelMap());

        assertThat(view).isEqualTo("redirect:/securityError?type=_admin");
    }

    @Test
    void shouldPopulateCodeEditorModel_whenAdminWriteGranted() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(security.hasPrivilege(user, "_admin", SecurityInfoManager.WRITE, null)).thenReturn(true);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.getSession(true).setAttribute("editingCodeType", "icd9");
        request.getSession(false).setAttribute("editingCodeCode", "250");
        request.getSession(false).setAttribute("editingCodeDesc", "FAKE description");
        ExtendedModelMap model = new ExtendedModelMap();

        ReportPageController controller = new ReportPageController(
                security,
                mock(ProviderDao.class),
                mock(ReportIndexViewModelAssembler.class),
                mock(EdbListReportViewModelAssembler.class),
                mock(BilledPhcpReportViewModelAssembler.class),
                mock(ProviderServiceReportExportService.class),
                mock(io.github.carlos_emr.carlos.commn.web.DxRegistryReportViewModelAssembler.class),
                new ReportCalendarPopupViewModelAssembler(),
                mock(QuickListDao.class));

        String view = controller.editCodeDescription(user, request, model);

        assertThat(view).isEqualTo("oscarReport/editCodeDesc");
        assertThat(model.get("page")).isEqualTo(new EditCodeDescViewModel("icd9", "250", "FAKE description"));
    }

    @Test
    void shouldHighlightOnlyUnmappedDiagnosisCodesGold_andHandleAlphanumericCodes() {
        BilledProviderReportDao dao = mock(BilledProviderReportDao.class);
        when(dao.providerRoles()).thenReturn(List.of(new ProviderRole("999998", "FAKE", "Doctor", "doctor")));
        when(dao.categories()).thenReturn(List.of(new Category("250", "03 Endocrine", "Diabetes")));
        when(dao.codes(true, "2026/01/01", "2026/01/31")).thenReturn(List.of(
                new Code("250", "Diabetes"),
                new Code("A01", "Unmapped alphanumeric")));
        when(dao.counts(eq(true), eq("999998"), any(), any(), any(), any()))
                .thenReturn(List.of(new MetricCount("pat", 2L), new MetricCount("vis", 3L)));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("codeType", "DxCode");
        request.setParameter("startDate", "2026/01/01");
        request.setParameter("endDate", "2026/01/31");
        request.setParameter("providerNoDoctor", "999998");
        request.setParameter("submit", "Go");

        BilledPhcpReportViewModel model = new BilledPhcpReportViewModelAssembler(dao).assemble(request);

        assertThat(model.hasReport()).isTrue();
        assertThat(model.providerDisplayName()).isEqualTo("FAKE Doctor");
        assertThat(model.rows()).hasSize(3);
        assertThat(model.rows().get(0).categoryRow()).isTrue();
        assertThat(model.rows().get(0).categoryLabel()).isEqualTo("03 ENDOCRINE - Diabetes");
        assertThat(model.rows().get(1).rowColor()).isEqualTo("white");
        assertThat(model.rows().get(2).code()).isEqualTo("A01");
        assertThat(model.rows().get(2).rowColor()).isEqualTo("gold");
        assertThat(model.subTotals().get(0)).isEqualTo(4L);
        assertThat(model.subTotals().get(1)).isEqualTo(6L);
    }

    @Test
    void shouldRejectOutOfRangePagination_inEdbListAssembler() {
        EdbListReportViewModelAssembler assembler = new EdbListReportViewModelAssembler(
                mock(ProviderDao.class), mock(FormDao.class), mock(ReportCohortAccessResolver.class));

        assertThatThrownBy(() -> assembler.assemble(mock(LoggedInInfo.class), null, null, "-1", "10"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThatThrownBy(() -> assembler.assemble(mock(LoggedInInfo.class), null, null, "0", "1501"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThatThrownBy(() -> assembler.assemble(mock(LoggedInInfo.class), null, null, "abc", null))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }
}
