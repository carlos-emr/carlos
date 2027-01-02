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
package io.github.carlos_emr.carlos.admin.web;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.admin.service.ManagedFlowsheetLoader;
import io.github.carlos_emr.carlos.admin.service.ManagedFlowsheetLoader.ManagedFlowsheet;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig.UploadResult;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@DisplayName("Manage Flowsheets")
@Tag("unit")
@Tag("admin")
class ManageFlowsheetsControllerUnitTest extends CarlosUnitTestBase {

    private static final String PAGE = "/WEB-INF/jsp/admin/manageFlowsheets.jsp";
    private static final String LIST = PageServletFixture.CONTEXT_PATH + "/admin/ManageFlowsheets";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ManagedFlowsheetLoader loader = mock(ManagedFlowsheetLoader.class);
    private final MeasurementTemplateFlowSheetConfig flowsheets = mock(MeasurementTemplateFlowSheetConfig.class);
    private MockedStatic<MeasurementTemplateFlowSheetConfig> registry;
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        registry = mockStatic(MeasurementTemplateFlowSheetConfig.class);
        registry.when(MeasurementTemplateFlowSheetConfig::getInstance).thenReturn(flowsheets);
        when(loader.load()).thenReturn(List.of(new ManagedFlowsheet("fake", "FAKE sheet", true, "", "", false, true, true)));
        pages = PageServletFixture.with(rights, ManageFlowsheetsController.class,
                () -> new ManageFlowsheetsController(loader, rights));
    }

    @AfterEach
    void tearDown() throws Exception {
        pages.close();
        registry.close();
    }

    /** One right on one object. Like in the application, a right to write is one to read as well. */
    private void grant(String object, String right) {
        when(rights.hasPrivilege(any(), eq(object), anyString(), nullable(String.class)))
                .thenAnswer(call -> "w".equals(right) || right.equals(call.getArgument(2)));
    }

    private MockHttpServletResponse send(String method, String address, String... field) throws Exception {
        MockHttpServletRequest request = pages.signedIn(method, address);
        for (int i = 0; i < field.length; i += 2) {
            request.setParameter(field[i], field[i + 1]);
        }
        return pages.send(request);
    }

    /** The shipped role "doctor" holds only the right to read flowsheets, and the menu offers it the page (issue #4623). */
    @ParameterizedTest
    @CsvSource({"_admin,r,false", "_admin.misc,r,false", "_admin.flowsheet,r,false",
            "_admin,w,true", "_admin.misc,w,true", "_admin.flowsheet,w,true"})
    void shouldOpenTheList_forEveryRightOfTheMenu(String object, String right, boolean mayChange) throws Exception {
        grant(object, right);
        for (String method : List.of("GET", "HEAD")) {
            MockHttpServletRequest request = pages.signedIn(method, "/admin/ManageFlowsheets");

            assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGE);

            assertThat(request.getAttribute("mayChange")).isEqualTo(mayChange);
            assertThat(request.getAttribute("flowsheets")).isEqualTo(loader.load());
        }
        verifyNoInteractions(flowsheets);
    }

    @Test
    void shouldRefuseEverything_withoutARight() throws Exception {
        assertThat(send("GET", "/admin/ManageFlowsheets").getStatus()).isEqualTo(403);
        verifyNoInteractions(loader);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Enable", "Disable", "Upload"})
    void shouldChangeNothing_forAReader(String operation) throws Exception {
        grant("_admin.flowsheet", "r");

        assertThat(send("POST", "/admin/ManageFlowsheets" + operation, "name", "fake").getStatus()).isEqualTo(403);

        verifyNoInteractions(flowsheets);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Enable", "Disable", "Upload"})
    void shouldChangeNothing_forALink(String operation) throws Exception {
        grant("_admin.flowsheet", "w");

        assertThat(send("GET", "/admin/ManageFlowsheets" + operation, "name", "fake").getStatus()).isEqualTo(405);

        verifyNoInteractions(flowsheets);
    }

    @ParameterizedTest
    @CsvSource({"_admin,Enable", "_admin.misc,Disable", "_admin.flowsheet,Enable", "_admin.flowsheet,Disable"})
    void shouldSwitchAFlowsheet_andReturnToTheList(String object, String operation) throws Exception {
        grant(object, "w");

        assertThat(send("POST", "/admin/ManageFlowsheets" + operation, "name", "FAKE sheet").getRedirectedUrl()).isEqualTo(LIST);

        if ("Enable".equals(operation)) {
            verify(flowsheets).enableFlowsheet("FAKE sheet");
        } else {
            verify(flowsheets).disableFlowsheet("FAKE sheet");
        }
        verifyNoMoreInteractions(flowsheets);
    }

    @Test
    void shouldAnswer400_withoutAName() throws Exception {
        grant("_admin", "w");

        assertThat(send("POST", "/admin/ManageFlowsheetsEnable").getStatus()).isEqualTo(400);
        assertThat(send("POST", "/admin/ManageFlowsheetsDisable", "name", "").getStatus()).isEqualTo(400);
        assertThat(send("POST", "/admin/ManageFlowsheetsEnable", "name", "   ").getStatus()).isEqualTo(400);

        verifyNoInteractions(flowsheets);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Enable", "Disable"})
    void shouldSayThatSomethingWentWrong_whenAChangeFails(String operation) throws Exception {
        grant("_admin.flowsheet", "w");
        doThrow(new QueryTimeoutException("FAKE text of the database")).when(flowsheets).enableFlowsheet("fake");
        doThrow(new QueryTimeoutException("FAKE text of the database")).when(flowsheets).disableFlowsheet("fake");

        assertThat(send("POST", "/admin/ManageFlowsheets" + operation, "name", "fake").getRedirectedUrl())
                .isEqualTo(LIST + "?problem=change");
    }

    @ParameterizedTest
    @CsvSource({"GET,400", "POST,405"})
    void shouldRefuseTheParameterMethod_atTheAddressOfTheList(String method, int status) throws Exception {
        grant("_admin", "w");

        assertThat(send(method, "/admin/ManageFlowsheets", "method", "disable", "name", "fake").getStatus()).isEqualTo(status);

        verifyNoInteractions(flowsheets);
    }

    private MockHttpServletRequest upload(String... part) {
        MockHttpServletRequest request = pages.signedIn("POST", "/admin/ManageFlowsheetsUpload");
        request.setContentType("multipart/form-data; boundary=FAKE");
        StringBuilder body = new StringBuilder();
        for (int i = 0; i < part.length; i += 3) {
            body.append("--FAKE\r\nContent-Disposition: form-data; name=\"").append(part[i]).append("\"; filename=\"")
                    .append(part[i + 1]).append("\"\r\nContent-Type: text/xml\r\n\r\n").append(part[i + 2]).append("\r\n");
        }
        // Each character of the test is one byte of the upload.
        request.setContent(body.append("--FAKE--\r\n").toString().getBytes(StandardCharsets.ISO_8859_1));
        return request;
    }

    private static String utf8(String text) {
        return new String(text.getBytes(StandardCharsets.UTF_8), StandardCharsets.ISO_8859_1);
    }

    @ParameterizedTest
    @CsvSource({"SAVED,", "INVALID,definition", "STORAGE_MISMATCH,unverified", "REFRESH_PENDING,pending"})
    void shouldSayWhatBecameOfAnUpload_inTheList(UploadResult result, String problem) throws Exception {
        grant("_admin.flowsheet", "w");
        when(flowsheets.saveUpload("<flowsheet name='FAKE é'/>")).thenReturn(result);

        String list = pages.send(upload("flowsheet_file", "fake.xml", utf8("<flowsheet name='FAKE é'/>"))).getRedirectedUrl();

        assertThat(list).isEqualTo(problem == null ? LIST : LIST + "?problem=" + problem);
    }

    @Test
    void shouldLogNoTextOfAFailure_whenAnUploadIsNotStored() throws Exception {
        grant("_admin.flowsheet", "w");
        when(flowsheets.saveUpload(anyString())).thenThrow(new QueryTimeoutException("FAKE text of the database"));
        try (LogCapture log = LogCapture.forLogger(ManageFlowsheetsController.class)) {
            assertThat(pages.send(upload("flowsheet_file", "fake.xml", "<flowsheet/>")).getRedirectedUrl())
                    .isEqualTo(LIST + "?problem=upload");
            assertThat(log.messages()).anyMatch(line -> line.contains("QueryTimeoutException"))
                    .noneMatch(line -> line.contains("FAKE text"));
        }
    }

    @Test
    void shouldStoreNothing_forAFileThatCannotBeUsed() throws Exception {
        grant("_admin.flowsheet", "w");

        assertThat(pages.send(upload("flowsheet_file", ".fake.xml", "<flowsheet/>")).getRedirectedUrl())
                .isEqualTo(LIST + "?problem=fileName");
        // Not UTF-8: the letter would be replaced without a word.
        assertThat(pages.send(upload("flowsheet_file", "fake.xml", "<flowsheet name='FAKE \u00e9'/>")).getRedirectedUrl())
                .isEqualTo(LIST + "?problem=upload");
        assertThat(pages.send(upload("other", "fake.xml", "<flowsheet/>")).getRedirectedUrl()).isEqualTo(LIST);

        verifyNoInteractions(flowsheets);
    }

    /** An upload is refused as a whole: the other file of the same request is not stored either. */
    @Test
    void shouldShowTheListWithTheReason_whenOneFileIsEmpty() throws Exception {
        grant("_admin.flowsheet", "w");
        MockHttpServletRequest request = upload("flowsheet_file", "empty.xml", "", "other", "flowsheet.xml", "<flowsheet/>");

        MockHttpServletResponse answer = pages.send(request);

        assertThat(answer.getStatus()).isEqualTo(200);
        assertThat(answer.getForwardedUrl()).isEqualTo(PAGE);
        assertThat((List<?>) request.getAttribute("actionErrors")).hasSize(1);
        assertThat(request.getAttribute("mayChange")).isEqualTo(true);
        verifyNoInteractions(flowsheets);
    }
}
