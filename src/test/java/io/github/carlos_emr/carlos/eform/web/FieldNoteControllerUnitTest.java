/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.web;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.commn.service.FieldNoteManager;
import io.github.carlos_emr.carlos.commn.service.FieldNoteService;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("eform")
class FieldNoteControllerUnitTest extends CarlosUnitTestBase {

    private static final String PAGES = "/eform/fieldNoteReport/";
    private static final String[] PERIOD = {"residentId", "200", "residentName", "FAKE-O'Neil, Zo\u00eb A",
        "date_start", "2026-07-01", "date_end", "2026-07-31"};

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final FieldNoteService fieldNotes = mock(FieldNoteService.class);
    private final FieldNoteManager report = mock(FieldNoteManager.class);
    private PageServletFixture pages;
    private MockHttpServletRequest request;

    @BeforeEach
    void open() {
        when(fieldNotes.report()).thenReturn(report);
        pages = PageServletFixture.with(rights, FieldNoteController.class,
                () -> new FieldNoteController(fieldNotes, rights, new FieldNoteReportViewModelAssembler()));
    }

    @AfterEach
    void close() {
        pages.close();
    }

    private void grant(String object, String level) {
        when(rights.hasPrivilege(any(), eq(object), eq(level), isNull())).thenReturn(true);
    }

    private static Date startOf(String day) {
        return Date.from(LocalDate.parse(day).atStartOfDay(ZoneId.systemDefault()).toInstant());
    }

    private MockHttpServletResponse send(String method, String page, String... values) throws Exception {
        request = pages.signedIn(method, PAGES + page);
        for (int i = 0; i < values.length; i += 2) {
            request.addParameter(values[i], values[i + 1]);
        }
        return pages.send(request);
    }

    @ParameterizedTest
    @CsvSource({"GET, fieldnotereport, r", "GET, fieldnotereportdetail, r", "GET, DownloadFieldNoteReport, r",
        "GET, fieldnoteselect, w", "POST, SelectFieldNoteEForms, w", "POST, UnselectFieldNoteEForm, w"})
    void shouldRefuse_withoutTheRightForFieldNotes(String method, String page, String level) throws Exception {
        grant("_eform", "w");
        grant("_admin", "w");
        grant("_admin.fieldnote", "w".equals(level) ? "r" : "u");
        assertThat(send(method, page, "selected_eform", "7", "unselect_eform", "7").getStatus()).isEqualTo(403);
        verifyNoInteractions(fieldNotes);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldOfferTheChoiceOfForms_onlyToThoseWhoMayChangeIt(boolean writable) throws Exception {
        grant("_admin.fieldnote", "r");
        when(rights.hasPrivilege(any(), eq("_admin.fieldnote"), eq("w"), isNull())).thenReturn(writable);
        assertThat(send("GET", "fieldnotereport").getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/eform/fieldNoteReport/fieldnotereport.jsp");
        assertThat(request.getAttribute("canManageFieldNotes")).isEqualTo(writable);
        assertThat(request.getAttribute("fieldNotes")).isSameAs(report);
    }

    @Test
    void shouldShowTheNotesOfTheResident_forWholeDays() throws Exception {
        grant("_admin.fieldnote", "r");
        MockHttpServletResponse response = send("GET", "fieldnotereportdetail", PERIOD);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/eform/fieldNoteReport/fieldnotereportdetail.jsp");
        assertThat(response.getHeader("Content-Disposition")).isNull();
        assertThat(request.getAttribute("download")).isNull();
        verify(report).loadResidentReport("200", startOf("2026-07-01"), startOf("2026-08-01"));
    }

    @Test
    void shouldSendTheSameReportAsAFile_withTheNameOfTheResident() throws Exception {
        grant("_admin.fieldnote", "r");
        MockHttpServletResponse response = send("GET", "DownloadFieldNoteReport", PERIOD);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/eform/fieldNoteReport/fieldnotereportdetail.jsp");
        assertThat(response.getContentType()).startsWith("application/msword");
        assertThat(response.getHeader("Content-Disposition")).startsWith("attachment; ")
                .contains("FAKE-O%27NeilZo%C3%ABA.doc");
        assertThat(request.getAttribute("download")).isEqualTo(true);
        verify(report).loadResidentReport(eq("200"), any(), any());
    }

    @Test
    void shouldNameTheFileReport_withoutAUsableName() throws Exception {
        grant("_admin.fieldnote", "r");
        for (String name : List.of("", " ", "\r\n")) {
            assertThat(send("GET", "DownloadFieldNoteReport", "residentId", "200", "residentName", name, "date_start", "2026-07-01",
                    "date_end", "2026-07-31").getHeader("Content-Disposition")).isEqualTo("attachment; filename=\"report.doc\"");
        }
    }

    @ParameterizedTest
    @CsvSource({"2026-02-30, 2026-03-02", "2026-03-02, 2026-03-01", "'', 2026-03-01", "2026-03-01, x"})
    void shouldAnswer400_forDatesThatMakeNoPeriod(String start, String end) throws Exception {
        grant("_admin.fieldnote", "r");
        for (String page : List.of("fieldnotereportdetail", "DownloadFieldNoteReport")) {
            assertThat(send("GET", page, "residentId", "200", "date_start", start, "date_end", end).getStatus()).isEqualTo(400);
        }
        assertThat(send("GET", "fieldnotereportdetail", "residentId", "200").getStatus()).isEqualTo(400);
        verify(report, never()).loadResidentReport(any(), any(), any());
    }

    @Test
    void shouldShowTheFormsWithTheName_besideTheChosenOnes() throws Exception {
        grant("_admin.fieldnote", "w");
        EForm chosen = new EForm();
        EForm offered = new EForm();
        when(fieldNotes.selected()).thenReturn(List.of(chosen));
        when(fieldNotes.offered("FAKE name")).thenReturn(List.of(offered));
        assertThat(send("GET", "fieldnoteselect", "custom_name", "FAKE name").getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/eform/fieldNoteReport/fieldnoteselect.jsp");
        assertThat(request.getAttribute("selectedForms")).isEqualTo(List.of(chosen));
        assertThat(request.getAttribute("offeredForms")).isEqualTo(List.of(offered));
    }

    @Test
    void shouldChangeTheChoice_andShowItAgain() throws Exception {
        grant("_admin.fieldnote", "w");
        assertThat(send("POST", "SelectFieldNoteEForms", "selected_eform", "7", "selected_eform", "8").getRedirectedUrl())
                .isEqualTo("/carlos/eform/fieldNoteReport/fieldnoteselect");
        verify(fieldNotes).select(List.of(7, 8));
        assertThat(send("POST", "UnselectFieldNoteEForm", "unselect_eform", "7").getRedirectedUrl())
                .isEqualTo("/carlos/eform/fieldNoteReport/fieldnoteselect");
        verify(fieldNotes).unselect(7);
        assertThat(send("POST", "SelectFieldNoteEForms", "custom_name", "FAKE & name").getRedirectedUrl())
                .isEqualTo("/carlos/eform/fieldNoteReport/fieldnoteselect?custom_name=FAKE+%26+name");
        verify(fieldNotes, never()).select(List.of());
    }

    @ParameterizedTest
    @ValueSource(strings = {"SelectFieldNoteEForms", "UnselectFieldNoteEForm"})
    void shouldChangeNothing_forGetOrAnUnreadableNumber(String page) throws Exception {
        grant("_admin.fieldnote", "w");
        for (String method : List.of("GET", "HEAD")) {
            MockHttpServletResponse response = send(method, page, "selected_eform", "7", "unselect_eform", "7");
            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
        }
        assertThat(send("POST", page, "selected_eform", "7x", "unselect_eform", "7x").getStatus()).isEqualTo(400);
        verifyNoInteractions(fieldNotes);
    }
}
