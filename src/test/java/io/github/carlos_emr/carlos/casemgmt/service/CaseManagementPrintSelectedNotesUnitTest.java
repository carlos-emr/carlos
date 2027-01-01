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
package io.github.carlos_emr.carlos.casemgmt.service;

import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.never;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;

import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Collections;

import org.openpdf.text.Document;
import org.openpdf.text.Font;
import org.openpdf.text.pdf.BaseFont;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.casemgmt.util.ExtPrint;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.util.ConcatPDF;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The chart print is authorized for one patient, but its note ids come from the request
 * (the REST {@code selectedList}, the classic encounter's {@code notes2print}). A selected id
 * that belongs to another patient must not reach the PDF (#2798).
 *
 * @since 2026-10-08
 */
@Tag("unit")
@DisplayName("Chart print keeps selected notes to the printed patient")
class CaseManagementPrintSelectedNotesUnitTest extends CarlosUnitTestBase {

    private static final int PATIENT = 900001;
    private static final int OTHER_PATIENT = 900002;

    @TempDir
    Path documentDirectory;

    @Test
    @DisplayName("should print only the selected notes that belong to the printed patient")
    void shouldDropSelectedNote_whenItBelongsToAnotherPatient() throws Exception {
        CaseManagementManager notes = createAndRegisterMock(CaseManagementManager.class);
        createAndRegisterMock(AllergyDao.class);
        createAndRegisterMock(NoteService.class);
        createAndRegisterMock(ProgramManager2.class);
        createAndRegisterMock(ProgramManager.class);
        createAndRegisterMock(PreventionManager.class);
        CaseManagementNote own = note(11L, PATIENT);
        CaseManagementNote foreign = note(12L, OTHER_PATIENT);
        when(notes.getNote("11")).thenReturn(own);
        org.mockito.Mockito.lenient().when(notes.filterNotes(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyCollection(),
                org.mockito.ArgumentMatchers.nullable(String.class)))
                .thenAnswer(call -> new java.util.ArrayList<CaseManagementNote>(call.getArgument(2)));
        when(notes.getNote("12")).thenReturn(foreign);
        CarlosProperties properties = mock(CarlosProperties.class);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        when(properties.getProperty("CMESort", "")).thenReturn("");
        when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documentDirectory.toString());

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("demographicNo", Integer.toString(PATIENT));
        ChartProgramContext.remember(request, null);
        try (var configuration = mockStatic(CarlosProperties.class);
             var pdfs = mockConstruction(CaseManagementPrintPdf.class);
             var _ = mockStatic(ConcatPDF.class)) {
            configuration.when(CarlosProperties::getInstance).thenReturn(properties);

            new CaseManagementPrint(new CaseManagementPrint.Collaborators(
                    notes, null, null, null, null, null, java.util.Map.of(),
                    () -> null, () -> null, () -> null)).doPrint(loggedInInfo, PATIENT, false, new String[]{"11", "12"},
                    false, false, false, false, false, false, null, null,
                    request, new ByteArrayOutputStream());

            assertThat(pdfs.constructed()).hasSize(1);
            @SuppressWarnings("unchecked")
            ArgumentCaptor<List<CaseManagementNote>> printed = ArgumentCaptor.forClass(List.class);
            verify(pdfs.constructed().getFirst()).printNotes(printed.capture());
            assertThat(printed.getValue()).containsExactly(own);
        }
    }

    @Test
    @DisplayName("should bind measurement extensions to the printed patient despite conflicting query parameters")
    void shouldBindExtensions_toAuthorizedPatient() throws Exception {
        createAndRegisterMock(CaseManagementManager.class);
        createAndRegisterMock(AllergyDao.class);
        createAndRegisterMock(PreventionManager.class);
        MeasurementDao measurements = createAndRegisterMock(MeasurementDao.class);
        when(measurements.findByDemographicId(PATIENT)).thenReturn(List.of());
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("CMESort", "")).thenReturn("");
        when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documentDirectory.toString());
        LoggedInInfo login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("999998");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("demographicNo", Integer.toString(PATIENT));
        ChartProgramContext.remember(request, null);
        request.setParameter("demographicNo", String.valueOf(OTHER_PATIENT), "900003");
        request.addParameter("extPrintMeasurements", "true");
        request.addParameter("pStartDate", "");
        request.addParameter("pEndDate", "");
        ExtPrint extension = (printer, scoped) -> {
            assertThat(scoped.getParameter("demographicNo")).isEqualTo(String.valueOf(PATIENT));
            assertThat(scoped.getParameterValues("demographicNo")).containsExactly(String.valueOf(PATIENT));
            assertThat(scoped.getParameterMap().get("demographicNo")).containsExactly(String.valueOf(PATIENT));
            assertThat(Collections.list(scoped.getParameterNames())).contains("demographicNo");
            MeasurementPrint measurementPrint = new MeasurementPrint();
            measurementPrint.setMeasurementDao(measurements);
            measurementPrint.printExt(printer, scoped);
        };
        // Register the actual extension boundary; the real MeasurementPrint must query only PATIENT.
        var security = createAndRegisterMock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class);
        when(security.hasPrivilege(login, "_measurement", "r", String.valueOf(PATIENT))).thenReturn(true);
        springUtilsMock.when(() -> SpringUtils.getBean("extPrintMeasurements")).thenReturn(extension);
        try (var configuration = mockStatic(CarlosProperties.class);
             var pdfs = mockConstruction(CaseManagementPrintPdf.class, (printer, _) -> {
                 when(printer.getDocument()).thenReturn(mock(Document.class));
                 when(printer.getBaseFont()).thenReturn(BaseFont.createFont());
                 when(printer.getFont()).thenReturn(new Font());
             });
             var _ = mockStatic(ConcatPDF.class)) {
            configuration.when(CarlosProperties::getInstance).thenReturn(properties);
            new CaseManagementPrint(new CaseManagementPrint.Collaborators(
                    createAndRegisterMock(CaseManagementManager.class), null, null, security, null, null,
                    java.util.Map.of("extPrintMeasurements", extension),
                    () -> null, () -> null, () -> null)).doPrint(login, PATIENT, false, new String[0],
                    false, false, false, false, false, false, null, null, request, new ByteArrayOutputStream());
            verify(measurements).findByDemographicId(PATIENT);
            verify(measurements, never()).findByDemographicId(OTHER_PATIENT);
            assertThat(request.getParameter("demographicNo")).isEqualTo(String.valueOf(OTHER_PATIENT));
        }
    }

    @Test
    @DisplayName("should check the same selected notes doPrint keeps before a print streams")
    void shouldCheckOnlyThePrintedPatientsNotes_whenRequiringAPrintableSelection() {
        CaseManagementManager notes = createAndRegisterMock(CaseManagementManager.class);
        createAndRegisterMock(AllergyDao.class);
        createAndRegisterMock(PreventionManager.class);
        CaseManagementNote own = note(11L, PATIENT);
        CaseManagementNote unassigned = note(13L, PATIENT);
        unassigned.setProviderNo("");
        CaseManagementNote system = note(14L, PATIENT);
        system.setProviderNo("-1");
        CaseManagementNote providerless = note(15L, PATIENT);
        providerless.setProviderNo(null);
        when(notes.getNote("11")).thenReturn(own);
        when(notes.getNote("12")).thenReturn(note(12L, OTHER_PATIENT));
        when(notes.getNote("13")).thenReturn(unassigned);
        when(notes.getNote("14")).thenReturn(system);
        when(notes.getNote("15")).thenReturn(providerless);
        LoggedInInfo login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("999998");
        when(notes.filterNotes(eq(login), eq("999998"), any(), eq("7")))
                .thenAnswer(call -> new ArrayList<>(call.<Collection<CaseManagementNote>>getArgument(2)));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("demographicNo", Integer.toString(PATIENT));
        ChartProgramContext.remember(request, "7");

        // Another patient's note, notes with no provider or the system provider, a missing note and
        // ids that are not positive numbers are left out, as doPrint leaves them out; none is refused.
        new CaseManagementPrint(new CaseManagementPrint.Collaborators(
                notes, null, null, null, null, null, java.util.Map.of(),
                () -> null, () -> null, () -> null)).requirePrintable(login, PATIENT, false,
                new String[]{"11", "12", "13", "14", "15", "16", "0", "FAKE"}, request);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Collection<CaseManagementNote>> checked = ArgumentCaptor.forClass(Collection.class);
        verify(notes).filterNotes(eq(login), eq("999998"), checked.capture(), eq("7"));
        assertThat(checked.getValue()).containsExactly(own, unassigned);
        verify(notes).getNote("16");
        verify(notes, never()).getNote("0");
    }

    private static CaseManagementNote note(long id, int demographicNo) {
        CaseManagementNote note = new CaseManagementNote();
        note.setId(id);
        note.setDemographic_no(String.valueOf(demographicNo));
        note.setProviderNo("999998");
        note.setObservation_date(new Date());
        note.setNote("synthetic note " + id);
        return note;
    }
}
