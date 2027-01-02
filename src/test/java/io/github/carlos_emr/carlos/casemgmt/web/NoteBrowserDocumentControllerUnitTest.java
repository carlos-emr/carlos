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

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * The browser is always sent back to the note browser of the same
 * patient and chart window, with the view it had, and is told there when the change failed.
 */
@Tag("unit")
@Tag("caseManagement")
class NoteBrowserDocumentControllerUnitTest extends CarlosUnitTestBase {

    private static final String BROWSER = "/carlos/casemgmt/ViewNoteBrowser?demographic_no=1001";

    private PageServletFixture pages;
    private MockedStatic<EDocUtil> documentChanges;
    private io.github.carlos_emr.carlos.documentManager.StoredDocumentLifecycleService documentLifecycle;
    private SecurityInfoManager security;
    private RuntimeException failure;

    static Stream<Arguments> mutations() {
        return Stream.of(
                arguments("/casemgmt/NoteBrowserDocumentDelete", Map.of("delDocumentNo", "42")),
                arguments("/casemgmt/NoteBrowserDocumentUndelete", Map.of("undelDocumentNo", "42")),
                arguments("/casemgmt/NoteBrowserDocumentRefile", Map.of("refileDocumentNo", "42", "queueId", "7")));
    }

    @BeforeEach
    void startWithADocumentOfThePatient() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        CtlDocument link = new CtlDocument();
        link.setId(new CtlDocumentPK("demographic", 1001, 42));
        link.setStatus("A");
        when(createAndRegisterMock(CtlDocumentDao.class).findByDocumentNoAndModule(42, "demographic"))
                .thenReturn(List.of(link));
        Document document = new Document();
        document.setDocumentNo(42);
        document.setRestrictToProgram(false);
        when(createAndRegisterMock(DocumentDao.class).find(anyInt())).thenReturn(document);
        createAndRegisterMock(PatientLabRoutingDao.class);
        createAndRegisterMock(QueueDocumentLinkDao.class);
        documentChanges = mockStatic(EDocUtil.class, change -> {
            if (failure != null) throw failure;
            return null;
        });
        documentLifecycle = org.mockito.Mockito.mock(
                io.github.carlos_emr.carlos.documentManager.StoredDocumentLifecycleService.class, change -> {
                    if (failure != null) throw failure;
                    return null;
                });
        registerMock(io.github.carlos_emr.carlos.documentManager.StoredDocumentLifecycleService.class,
                documentLifecycle);
        pages = PageServletFixture.withRegisteredMocks(NoteBrowserDocumentController.class);
    }

    @AfterEach
    void stop() {
        if (pages != null) pages.close();
        if (documentChanges != null) documentChanges.close();
    }

    @ParameterizedTest
    @MethodSource("mutations")
    void shouldGoBackToTheNoteBrowser_afterTheChange(String address, Map<String, String> document) throws Exception {
        MockHttpServletRequest request = request("POST", address, document);
        ChartProgramContext.remember(request, "7");
        String chart = ChartProgramContext.token(request);
        request.setParameter("chartContext", chart);
        request.setParameter("view", "all");
        request.setParameter("viewstatus", "deleted & active");
        request.setParameter("sortorder", "Content");

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getRedirectedUrl()).isEqualTo(BROWSER + "&chartContext=" + chart
                + "&view=all&viewstatus=deleted+%26+active&sortorder=Content");
        assertChangeIsMade(address);
    }

    @ParameterizedTest
    @MethodSource("mutations")
    void shouldOmitMissingAndEmptyValues_fromTheNoteBrowserAddress(String address, Map<String, String> document) throws Exception {
        MockHttpServletRequest request = request("POST", address, document);
        request.setParameter("view", "");

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getRedirectedUrl()).isEqualTo(BROWSER);
        assertChangeIsMade(address);
    }

    @ParameterizedTest
    @MethodSource("mutations")
    void shouldTellTheNoteBrowser_whenTheChangeFails(String address, Map<String, String> document) throws Exception {
        // The second is what a missing folder of documents gives: the rights were asked before.
        for (RuntimeException cause : List.of(new IllegalStateException("FAKE failure"), new SecurityException("FAKE path"))) {
            failure = cause;

            MockHttpServletResponse response = pages.send(request("POST", address, document));

            assertThat(response.getStatus()).isEqualTo(302);
            assertThat(response.getRedirectedUrl()).isEqualTo(BROWSER + "&errorMessage=Document+update+failed.");
        }
    }

    @ParameterizedTest
    @MethodSource("mutations")
    void shouldTakeOnlyAPost_forAChange(String address, Map<String, String> document) throws Exception {
        for (String method : List.of("GET", "HEAD")) {
            MockHttpServletResponse response = pages.send(request(method, address, document));

            assertThat(response.getStatus()).as(method).isEqualTo(405);
            assertThat(response.getRedirectedUrl()).as(method).isNull();
        }
        documentChanges.verifyNoInteractions();
        org.mockito.Mockito.verifyNoInteractions(documentLifecycle);
    }

    @ParameterizedTest
    @MethodSource("mutations")
    void shouldRefuse_withoutTheRightToWriteTheChart(String address, Map<String, String> document) throws Exception {
        when(security.hasPrivilege(any(), eq("_eChart"), eq("w"), isNull())).thenReturn(false);

        // The number is not readable: the refusal comes first.
        MockHttpServletRequest request = request("POST", address, document);
        document.keySet().forEach(field -> request.setParameter(field, "FAKE"));
        assertThat(pages.send(request).getStatus()).isEqualTo(403);

        documentChanges.verifyNoInteractions();
        org.mockito.Mockito.verifyNoInteractions(documentLifecycle);
    }

    @ParameterizedTest
    @MethodSource("mutations")
    void shouldAskForASignIn_beforeAChange(String address, Map<String, String> document) throws Exception {
        MockHttpServletRequest request = pages.request("POST", address);
        request.setParameter("demographicNo", "1001");
        document.forEach(request::setParameter);

        assertThat(pages.send(request).getStatus()).isEqualTo(403);

        documentChanges.verifyNoInteractions();
        org.mockito.Mockito.verifyNoInteractions(documentLifecycle);
    }

    @ParameterizedTest
    @CsvSource(value = {"Delete,delDocumentNo,NULL", "Delete,delDocumentNo,''", "Delete,delDocumentNo,0",
            "Delete,delDocumentNo,-42", "Undelete,undelDocumentNo,NULL", "Undelete,undelDocumentNo,''",
            "Undelete,undelDocumentNo,42x", "Refile,refileDocumentNo,NULL", "Refile,refileDocumentNo,''",
            "Refile,refileDocumentNo,42x", "Refile,refileDocumentNo,99999999999", "Refile,queueId,NULL",
            "Refile,queueId,''", "Refile,queueId,queue-1", "Refile,queueId,0"}, nullValues = "NULL")
    void shouldRefuseANumber_thatNamesNothing(String operation, String field, String number) throws Exception {
        MockHttpServletRequest request = request("POST", "/casemgmt/NoteBrowserDocument" + operation,
                "Refile".equals(operation) ? Map.of("refileDocumentNo", "42", "queueId", "7") : Map.of());
        request.removeParameter(field);
        if (number != null) {
            request.setParameter(field, number);
        }

        assertThat(pages.send(request).getStatus()).isEqualTo(400);

        documentChanges.verifyNoInteractions();
        org.mockito.Mockito.verifyNoInteractions(documentLifecycle);
    }

    /** Another window of the same user has the same patient open in program 8 meanwhile. */
    @ParameterizedTest
    @MethodSource("mutations")
    void shouldKeepTheProgramOfTheWindow_whenAnotherWindowHasThePatientOpen(String address, Map<String, String> document)
            throws Exception {
        MockHttpServletRequest request = request("POST", address, document);
        String original = programToken(request, "1001", "7");
        String later = programToken(request, "1001", "8");
        assertThat(original).isNotEqualTo(later);
        request.setParameter("demographic_no", "1001");
        request.setParameter("chartContext", original);

        MockHttpServletRequest browser = pages.request("GET", "/casemgmt/ViewNoteBrowser");
        browser.setSession(request.getSession());
        UriComponentsBuilder.fromUriString(pages.send(request).getRedirectedUrl()).build().getQueryParams()
                .forEach((name, values) -> browser.setParameter(name, values.toArray(String[]::new)));

        assertChangeIsMade(address);
        assertThat(browser.getParameterValues("chartContext")).containsExactly(original);
        assertThat(ChartProgramContext.resolve(browser)).isEqualTo("7");
        browser.removeParameter("chartContext");
        assertThat(ChartProgramContext.resolve(browser)).isEqualTo("8");
    }

    static Stream<Arguments> refusedWindows() {
        return mutations().flatMap(mutation -> Stream.of("blank", "forged", "patient", "ambiguous")
                .map(window -> arguments(mutation.get()[0], mutation.get()[1], window)));
    }

    @ParameterizedTest
    @MethodSource("refusedWindows")
    void shouldRefuseAWindow_thatIsNotOneOfThisChart(String address, Map<String, String> document, String window)
            throws Exception {
        MockHttpServletRequest request = request("POST", address, document);
        String original = programToken(request, "1001", "7");
        String later = programToken(request, "1001", "8");
        request.setParameter("demographicNo", "patient".equals(window) ? "1002" : "1001");
        request.setParameter("chartContext", switch (window) {
            case "blank" -> new String[] {""};
            case "forged" -> new String[] {"forged.context"};
            case "ambiguous" -> new String[] {original, later};
            default -> new String[] {original};
        });

        assertThat(pages.send(request).getStatus()).isEqualTo(403);

        documentChanges.verifyNoInteractions();
        org.mockito.Mockito.verifyNoInteractions(documentLifecycle);
    }

    private static String programToken(MockHttpServletRequest request, String patient, String program) {
        MockHttpServletRequest chart = new MockHttpServletRequest();
        chart.setSession(request.getSession());
        chart.setParameter("demographicNo", patient);
        ChartProgramContext.remember(chart, program);
        return ChartProgramContext.token(chart);
    }

    private MockHttpServletRequest request(String method, String address, Map<String, String> document) {
        MockHttpServletRequest request = pages.signedIn(method, address);
        request.setParameter("demographicNo", "1001");
        document.forEach(request::setParameter);
        return request;
    }

    private void assertChangeIsMade(String address) {
        switch (address) {
            case "/casemgmt/NoteBrowserDocumentDelete" -> {
                org.mockito.Mockito.verify(documentLifecycle).deleteDocument(42);
                org.mockito.Mockito.verifyNoMoreInteractions(documentLifecycle);
                documentChanges.verifyNoInteractions();
            }
            case "/casemgmt/NoteBrowserDocumentUndelete" -> {
                org.mockito.Mockito.verify(documentLifecycle).undeleteDocument(42);
                org.mockito.Mockito.verifyNoMoreInteractions(documentLifecycle);
                documentChanges.verifyNoInteractions();
            }
            default -> {
                documentChanges.verify(() -> EDocUtil.refileDocument("42", "7"));
                documentChanges.verifyNoMoreInteractions();
                org.mockito.Mockito.verifyNoInteractions(documentLifecycle);
            }
        }
    }
}
