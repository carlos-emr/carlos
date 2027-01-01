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
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7LinkDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Link;
import io.github.carlos_emr.carlos.lab.service.LabAssignmentReviewService;
import io.github.carlos_emr.carlos.lab.service.PathNetReportService;
import io.github.carlos_emr.carlos.lab.service.PathnetPatientLinkService;
import io.github.carlos_emr.carlos.lab.service.PathnetPatientLinkService.Selection;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.support.ClinicSettings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("lab")
@DisplayName("The laboratory reports of PathNet")
class PathNetReportControllerUnitTest {

    private static final String LINK = "/lab/CA/BC/LinkPathnetPatients";
    private static final String SHOW = "/lab/CA/BC/ViewReport";
    private static final String SIGN = "/lab/CA/BC/SignPathnetReport";
    private static final String SAVE_NOTES = "/lab/CA/BC/SavePathnetReportNotes";
    private static final int PATIENT = 4410;

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final PathnetPatientLinkService patients = mock(PathnetPatientLinkService.class);
    private final Hl7LinkDao links = mock(Hl7LinkDao.class);
    private final PathNetReportService reports = mock(PathNetReportService.class);
    private final Hl7Link link = new Hl7Link();
    private ClinicSettings settings;
    private final PathNetReportViewModelAssembler reportPages = mock(PathNetReportViewModelAssembler.class);
    private PageServletFixture pages;

    @BeforeEach
    void open() {
        settings = new ClinicSettings().set("billregion", "BC");
        when(rights.hasPrivilege(any(), eq("_lab"), eq(SecurityInfoManager.WRITE), isNull())).thenReturn(true);
        when(links.find((Object) 16)).thenReturn(link);
        pages = PageServletFixture.with(rights, PathNetReportController.class,
                () -> new PathNetReportController(rights, patients, links, reports,
                        mock(PathNetIndexViewModelAssembler.class),
                        mock(PathNetDemoSelectViewModelAssembler.class),
                        reportPages,
                        mock(PathNetSearchReportsViewModelAssembler.class)));
    }

    @AfterEach
    void close() {
        pages.close();
        settings.close();
    }

    private MockHttpServletRequest links() {
        MockHttpServletRequest request = pages.signedIn("POST", LINK);
        request.setParameter("pid", "");
        request.setParameter("demo_id", "");
        request.setParameter("revision_16", "seen-16");
        request.setParameter("revision_17", "seen-17");
        return request;
    }

    private MockHttpServletResponse send(String method, String address) throws Exception {
        MockHttpServletRequest request = pages.signedIn(method, address);
        request.setParameter("pid", "16");
        request.setParameter("notes", "FAKE note");
        return pages.send(request);
    }

    @Test
    void shouldLinkThePatient_whoWasChosenInTheSearchWindow() throws Exception {
        MockHttpServletRequest request = links();
        request.setParameter("pid", "16");
        request.setParameter("demo_id", "4410");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/lab/CA/BC/index.jsp");

        verify(patients).linkAll(eq(List.of(new Selection(16, PATIENT, "seen-16"))), any());
    }

    @Test
    void shouldConfirmTheSuggestedPatient_ofEveryTickedReport() throws Exception {
        MockHttpServletRequest request = links();
        request.setParameter("chk", "16", "17");

        pages.send(request);

        verify(patients).linkAll(
                eq(List.of(new Selection(16, null, "seen-16"), new Selection(17, null, "seen-17"))), any());
    }

    @Test
    void shouldLinkNothing_whenOneOfTheNumbersIsUnreadable() throws Exception {
        MockHttpServletRequest request = links();
        request.setParameter("chk", "16", "FAKE");

        assertThat(pages.send(request).getStatus()).isEqualTo(400);

        verifyNoInteractions(patients);
    }

    @Test
    void shouldAnswerWithAConflict_whenTheAssignmentHasChangedMeanwhile() throws Exception {
        doThrow(new LabAssignmentReviewService.Changed()).when(patients).linkAll(anyList(), any());

        assertThat(pages.send(links()).getStatus()).isEqualTo(409);
    }

    @Test
    void shouldRefuseTheChoice_whenTheReportOrThePatientIsGone() throws Exception {
        doThrow(new IllegalArgumentException("FAKE")).when(patients).linkAll(anyList(), any());

        assertThat(pages.send(links()).getStatus()).isEqualTo(400);
    }

    @Test
    void shouldShowTheSignature_whenTheReportIsSigned() throws Exception {
        Hl7Link signed = new Hl7Link();
        PathNetReportViewModel model = new PathNetReportViewModel("16", true, "FAKE Signer", "2026-03-04 05:06:07",
                null, List.of(), List.of(), List.of());
        when(reports.sign(16, "999998")).thenReturn(signed);
        when(reportPages.assemble(signed)).thenReturn(model);
        MockHttpServletRequest request = pages.signedIn("POST", SIGN);
        request.setParameter("pid", "16");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/lab/CA/BC/report.jsp");

        assertThat(request.getAttribute("page")).isSameAs(model);
    }

    @Test
    void shouldStoreTheNotes_andShowTheReportAgain() throws Exception {
        assertThat(send("POST", SAVE_NOTES).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/lab/CA/BC/report.jsp");

        verify(reports).saveNotes(16, "FAKE note");
    }

    @ParameterizedTest
    @CsvSource({"ViewSearchReports, searchreports", "ViewDemoSelect, demo_select"})
    void shouldSearch_forEverybodyWhoMayReadReports(String address, String page) throws Exception {
        when(rights.hasPrivilege(any(), eq("_lab"), any(), isNull())).thenReturn(false);
        for (String method : List.of("GET", "POST")) {
            assertThat(send(method, "/lab/CA/BC/" + address).getStatus()).isEqualTo(403);
        }

        when(rights.hasPrivilege(any(), eq("_lab"), eq(SecurityInfoManager.READ), isNull())).thenReturn(true);
        for (String method : List.of("GET", "POST")) {
            assertThat(send(method, "/lab/CA/BC/" + address).getForwardedUrl())
                    .isEqualTo("/WEB-INF/jsp/lab/CA/BC/" + page + ".jsp");
        }
    }

    @ParameterizedTest
    @CsvSource({"GET," + SHOW, "POST," + SIGN, "POST," + SAVE_NOTES})
    void shouldAskForThePatientOfTheReport_onceItHasOne(String method, String address) throws Exception {
        link.setDemographicNo(PATIENT);
        when(rights.hasPrivilege(any(), eq("_lab"), eq(SecurityInfoManager.WRITE), eq("4410"))).thenReturn(true);

        assertThat(send(method, address).getStatus()).isEqualTo(403);
        verifyNoInteractions(reports);

        when(reports.sign(16, "999998")).thenReturn(link);
        when(rights.isAllowedAccessToPatientRecord(any(), eq(PATIENT))).thenReturn(true);
        assertThat(send(method, address).getStatus()).isEqualTo(200);
    }

    @ParameterizedTest
    @ValueSource(strings = {SIGN, SAVE_NOTES})
    void shouldAnswerNotFound_withoutSuchAReport(String address) throws Exception {
        when(links.find((Object) 16)).thenReturn(null);

        assertThat(send("POST", address).getStatus()).isEqualTo(404);

        verifyNoInteractions(reports);
    }

    @Test
    void shouldAnswerNotFound_outsideBritishColumbia() throws Exception {
        settings.set("billregion", "ON");

        assertThat(send("GET", "/lab/CA/BC/ViewIndex").getStatus()).isEqualTo(404);
        assertThat(send("GET", SHOW).getStatus()).isEqualTo(404);
        assertThat(send("POST", SIGN).getStatus()).isEqualTo(404);

        verifyNoInteractions(links, reports);
    }
}
