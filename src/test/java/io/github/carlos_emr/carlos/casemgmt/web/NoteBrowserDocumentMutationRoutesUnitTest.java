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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * Posts each change through the page servlet. The browser is always sent back to the note browser of the same
 * patient and chart window, with the view it had, and is told there when the change failed.
 */
@DisplayName("Note browser document mutation routes")
@Tag("unit")
@Tag("caseManagement")
class NoteBrowserDocumentMutationRoutesUnitTest extends CarlosUnitTestBase {

    private static final String BROWSER = "/carlos/casemgmt/ViewNoteBrowser?demographic_no=1001";

    private PageServletFixture pages;
    private MockedStatic<EDocUtil> documentChanges;
    private boolean failing;

    static Stream<Arguments> mutations() {
        return Stream.of(
                arguments("/casemgmt/NoteBrowserDocumentDelete", Map.of("delDocumentNo", "42")),
                arguments("/casemgmt/NoteBrowserDocumentUndelete", Map.of("undelDocumentNo", "42")),
                arguments("/casemgmt/NoteBrowserDocumentRefile", Map.of("refileDocumentNo", "42", "queueId", "7")));
    }

    @BeforeEach
    void startWithADocumentOfThePatient() {
        SecurityInfoManager security = createAndRegisterMock(SecurityInfoManager.class);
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
            if (failing) throw new IllegalStateException("FAKE failure");
            return null;
        });
        pages = PageServletFixture.withRegisteredMocks(NoteBrowserDocumentDeleteController.class,
                NoteBrowserDocumentUndeleteController.class, NoteBrowserDocumentRefileController.class);
    }

    @AfterEach
    void stop() {
        if (pages != null) pages.close();
        if (documentChanges != null) documentChanges.close();
    }

    @ParameterizedTest
    @MethodSource("mutations")
    @DisplayName("should redirect mutations to fixed note browser action")
    void shouldRedirectMutations_toFixedNoteBrowserAction(String address, Map<String, String> document) throws Exception {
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
        failing = true;

        MockHttpServletResponse response = pages.send(request("POST", address, document));

        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getRedirectedUrl()).isEqualTo(BROWSER + "&errorMessage=Document+update+failed.");
    }

    @ParameterizedTest
    @MethodSource("mutations")
    @DisplayName("should reject non-POST methods with HTTP 405")
    void shouldRejectGetRequests_withMethodNotAllowed(String address, Map<String, String> document) throws Exception {
        for (String method : List.of("GET", "HEAD")) {
            MockHttpServletResponse response = pages.send(request(method, address, document));

            assertThat(response.getStatus()).as(method).isEqualTo(405);
            assertThat(response.getRedirectedUrl()).as(method).isNull();
        }
        documentChanges.verifyNoInteractions();
    }

    private MockHttpServletRequest request(String method, String address, Map<String, String> document) {
        MockHttpServletRequest request = pages.signedIn(method, address);
        request.setParameter("demographicNo", "1001");
        document.forEach(request::setParameter);
        return request;
    }

    private void assertChangeIsMade(String address) {
        documentChanges.verify(() -> {
            switch (address) {
                case "/casemgmt/NoteBrowserDocumentDelete" -> EDocUtil.deleteDocument("42");
                case "/casemgmt/NoteBrowserDocumentUndelete" -> EDocUtil.undeleteDocument("42");
                default -> EDocUtil.refileDocument("42", "7");
            }
        });
        documentChanges.verifyNoMoreInteractions();
    }
}
