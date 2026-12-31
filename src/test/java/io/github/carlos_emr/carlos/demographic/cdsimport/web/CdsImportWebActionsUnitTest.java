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
package io.github.carlos_emr.carlos.demographic.cdsimport.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.demographic.cdsimport.assembler.CdsImportViewModelAssembler;
import io.github.carlos_emr.carlos.demographic.cdsimport.command.CdsUploadImportCommand;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsUploadSubmissionService;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsImportJobDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsImportStatusDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsImportDiagnosticDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportService;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsUploadService;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportAccessService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.Instant;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class CdsImportWebActionsUnitTest extends CarlosUnitTestBase {
    private final CdsWebService web =
            new CdsWebService(org.mockito.Mockito.mock(CdsImportAccessService.class));
    private final io.github.carlos_emr.carlos.managers.SecurityInfoManager securityInfoManager =
            allowedPrivileges();

    private static io.github.carlos_emr.carlos.managers.SecurityInfoManager allowedPrivileges() {
        var privileges = mock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class);
        when(privileges.hasPrivilege(
                        org.mockito.ArgumentMatchers.any(),
                        org.mockito.ArgumentMatchers.anyString(),
                        org.mockito.ArgumentMatchers.anyString(),
                        org.mockito.ArgumentMatchers.nullable(String.class)))
                .thenReturn(true);
        return privileges;
    }

    @TempDir Path directory;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private CdsImportAccessService access;
    private CdsImportService imports;
    private CdsUploadService uploads;
    private LoggedInInfo actor;

    @BeforeEach
    void prepare() {
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        request.setMethod("GET");
        request.getSession();
        request.addParameter(
                CdsWebService.API_VERSION_PARAMETER, Integer.toString(CdsWebService.API_VERSION));
        access = mock(CdsImportAccessService.class);
        imports = mock(CdsImportService.class);
        uploads = mock(CdsUploadService.class);
        actor = mock(LoggedInInfo.class);
        Security login = new Security();
        login.setSecurityNo(42);
        when(actor.getLoggedInSecurity()).thenReturn(login);
        when(actor.getLoggedInProviderNo()).thenReturn("999998");
        request.getSession()
                .setAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", actor);
    }

    private CdsUploadController uploadPages() {
        return new CdsUploadController(new CdsWebService(access), uploads, securityInfoManager);
    }

    private CdsImportRunController runPages(CdsUploadSubmissionService submissions, CdsImportViewModelAssembler assembler) {
        return new CdsImportRunController(new CdsWebService(access), imports, submissions, assembler, securityInfoManager);
    }

    private CdsImportRunController runPages() {
        return runPages(mock(CdsUploadSubmissionService.class), mock(CdsImportViewModelAssembler.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldRenderSourceFields_withPatientAndCategoryAuthorization(String method)
            throws Exception {
        request.setMethod(method);
        var assembler =
                mock(
                        io.github.carlos_emr.carlos.demographic.cdsimport.assembler
                                .CdsSourceFieldsViewModelAssembler.class);
        var model =
                new io.github.carlos_emr.carlos.demographic.cdsimport.viewmodel
                        .CdsSourceFieldsViewModel(
                        17,
                        "Immunizations",
                        java.util.List.of(),
                        null,
                        java.util.List.of(),
                        null,
                        "",
                        "");
        when(assembler.assemble(actor, 17, "Immunizations", "", "")).thenReturn(model);
        var action =
                new ViewCdsSourceFieldsController(
                        new CdsWebService(access), assembler);
        ViewCdsSourceFieldsForm form = new ViewCdsSourceFieldsForm();
        form.setDemographicNo(17);
        form.setCategory("Immunizations");
        assertThat(action.execute(request, response, form, PageRequests.noProblems(), PageRequests.messages())).isEqualTo(PageSupport.SUCCESS);
        assertThat(request.getAttribute("model")).isSameAs(model);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        org.mockito.Mockito.verify(assembler).assemble(actor, 17, "Immunizations", "", "");
    }

    @Test
    void shouldPropagateChartSecurityDenial_fromTheSourcePage() {
        var assembler =
                mock(
                        io.github.carlos_emr.carlos.demographic.cdsimport.assembler
                                .CdsSourceFieldsViewModelAssembler.class);
        when(assembler.assemble(actor, 17, "Immunizations", "", ""))
                .thenThrow(new SecurityException("chart denied"));
        var action =
                new ViewCdsSourceFieldsController(
                        new CdsWebService(access), assembler);
        ViewCdsSourceFieldsForm form = new ViewCdsSourceFieldsForm();
        form.setDemographicNo(17);
        form.setCategory("Immunizations");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> action.execute(request, response, form, PageRequests.noProblems(), PageRequests.messages()))
                .isInstanceOf(SecurityException.class)
                .hasMessage("chart denied");
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldDownloadAuthorizedOriginalSource_withHeadersAndHeadSemantics(String method)
            throws Exception {
        request.setMethod(method);
        var source =
                mock(
                        io.github.carlos_emr.carlos.demographic.cdsimport.service
                                .CdsClinicalSourceService.class);
        var field =
                mock(io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsImportFieldDto.class);
        String id = "a".repeat(64);
        byte[] original = "évidence".getBytes(StandardCharsets.UTF_8);
        when(field.id()).thenReturn(id);
        when(source.original(actor, 17, "Immunizations", id)).thenReturn(field);
        when(source.contentLength(field)).thenReturn((long) original.length);
        org.mockito.Mockito.doAnswer(
                        call -> {
                            ((java.io.OutputStream) call.getArgument(1)).write(original);
                            return null;
                        })
                .when(source)
                .writeOriginal(
                        org.mockito.ArgumentMatchers.same(field),
                        org.mockito.ArgumentMatchers.any());
        var action =
                new CdsSourceFieldContentController(
                        new CdsWebService(access), source);
        CdsSourceFieldContentForm form = new CdsSourceFieldContentForm();
        form.setDemographicNo(17);
        form.setCategory("Immunizations");
        form.setFieldId(id);
        assertThat(action.execute(request, response, form, PageRequests.noProblems(), PageRequests.messages())).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader("Content-Disposition")).contains(id + ".bin");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getContentLength()).isEqualTo(original.length);
        assertThat(response.getContentAsByteArray())
                .isEqualTo("HEAD".equals(method) ? new byte[0] : original);
        org.mockito.Mockito.verify(source).original(actor, 17, "Immunizations", id);
        org.mockito.Mockito.verify(source, org.mockito.Mockito.times("HEAD".equals(method) ? 0 : 1))
                .writeOriginal(
                        org.mockito.ArgumentMatchers.same(field),
                        org.mockito.ArgumentMatchers.any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldRejectUnsafeMethods_withoutAnyMutationDependency(String method) throws Exception {
        request.setMethod(method);
        for (String handler : new String[] {"begin", "append", "finish", "abandon"}) {
            response = new MockHttpServletResponse();
            DeclaredMethods.refuse(uploadPages(), handler, request, response);
            assertThat(response.getStatus()).as(handler).isEqualTo(405);
        }
        var submissions = mock(CdsUploadSubmissionService.class);
        var runs = runPages(submissions, mock(CdsImportViewModelAssembler.class));
        for (String handler : new String[] {"cancel", "resume", "review", "submit"}) {
            response = new MockHttpServletResponse();
            DeclaredMethods.refuse(runs, handler, request, response);
            assertThat(response.getStatus()).as(handler).isEqualTo(405);
        }
        verifyNoInteractions(uploads, imports, submissions);
    }

    @Test
    void shouldDelegateTypedUploadOptions_withoutAcceptingAServerPath() throws Exception {
        request.setMethod("POST");
        var submissions = mock(CdsUploadSubmissionService.class);
        var job =
                new CdsImportJobDto(
                        "11111111-1111-4111-8111-111111111111",
                        "web-42",
                        "999998",
                        "clinic",
                        "omd-5.2",
                        "CLI_ACCEPTED",
                        "a".repeat(64),
                        "b".repeat(64),
                        "c".repeat(64),
                        null,
                        0,
                        0,
                        0,
                        false,
                        Instant.now(),
                        Instant.now(),
                        0,
                        null,
                        null);
        when(submissions.submit(
                        org.mockito.ArgumentMatchers.same(actor),
                        org.mockito.ArgumentMatchers.any()))
                .thenReturn(job);
        request.addParameter("uploadId", "22222222-2222-4222-8222-222222222222");
        request.addParameter("sourceNamespace", "clinic");
        request.addParameter("sourceProfile", "omd-5.2");
        request.addParameter("dryRun", "true");
        PageRequests.call(runPages(submissions, mock(CdsImportViewModelAssembler.class)), "submit", request, response);
        assertThat(response.getStatus()).isEqualTo(202);
        assertThat(response.getContentAsString()).contains("\"accepted\":true", "\"apiVersion\":3");
        var options = org.mockito.ArgumentCaptor.forClass(CdsUploadImportCommand.class);
        org.mockito.Mockito.verify(submissions)
                .submit(org.mockito.ArgumentMatchers.same(actor), options.capture());
        assertThat(options.getValue())
                .isEqualTo(
                        new CdsUploadImportCommand(
                                "22222222-2222-4222-8222-222222222222",
                                null,
                                null,
                                null,
                                "clinic",
                                "omd-5.2",
                                false,
                                true,
                                true,
                                0,
                                null,
                                false));
        verifyNoInteractions(imports, uploads);
    }

    @Test
    void shouldRejectUnknownSubmissionParameters_beforeCallingTheApplicationService()
            throws Exception {
        request.setMethod("POST");
        request.addParameter("path", "/private/source.xml");
        var submissions = mock(CdsUploadSubmissionService.class);
        PageRequests.call(runPages(submissions, mock(CdsImportViewModelAssembler.class)), "submit", request, response);
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(submissions);
    }

    @Test
    void shouldRefuseLegacyPostBeforeAcceptance_whenAnOldTabSubmits() throws Exception {
        request.setMethod("POST");
        var assembler = mock(CdsImportViewModelAssembler.class);
        PageRequests.call(runPages(mock(CdsUploadSubmissionService.class), assembler), "refuseWholeFile", request, response);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).contains("IMPORT_CLIENT_REFRESH_REQUIRED");
        verifyNoInteractions(assembler, imports, uploads);
    }

    @Test
    void shouldRenderPreparedImportModel_whenAnAuthorizedOperatorOpensThePage() throws Exception {
        var assembler = mock(CdsImportViewModelAssembler.class);
        var model =
                mock(
                        io.github.carlos_emr.carlos.demographic.cdsimport.viewmodel
                                .CdsImportViewModel.class);
        when(assembler.assemble(actor)).thenReturn(model);
        assertThat(PageRequests.call(runPages(mock(CdsUploadSubmissionService.class), assembler), "show", request, response))
                .isEqualTo("demographic/demographicImport");
        assertThat(request.getAttribute("model")).isSameAs(model);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        org.mockito.Mockito.verify(assembler).assemble(actor);
        verifyNoInteractions(imports, uploads);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "application/octet-stream",
                "Application/Octet-Stream",
                "APPLICATION/OCTET-STREAM;x=1"
            })
    void shouldAcceptRawChunkBodyInAnyAsciiCase_underTurkishDefaultLocale(String type)
            throws Exception {
        java.util.Locale original = java.util.Locale.getDefault();
        try {
            java.util.Locale.setDefault(java.util.Locale.of("tr", "TR"));
            request.setMethod("POST");
            request.setContentType(type);
            request.addParameter("operation", "chunk");
            PageRequests.call(uploadPages(), "append", request, response);
            org.mockito.Mockito.verify(uploads)
                    .append(
                            org.mockito.ArgumentMatchers.any(),
                            org.mockito.ArgumentMatchers.any(),
                            org.mockito.ArgumentMatchers.anyLong(),
                            org.mockito.ArgumentMatchers.anyInt(),
                            org.mockito.ArgumentMatchers.any(),
                            org.mockito.ArgumentMatchers.any());
        } finally {
            java.util.Locale.setDefault(original);
        }
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "text/plain",
                "multipart/form-data",
                "application/octet-stream2",
                "appl\u0131cation/octet-stream"
            })
    void shouldRefuseChunkBody_whenContentTypeIsNotOctetStream(String type) throws Exception {
        // U+0131 is a dotless i, which String.equalsIgnoreCase takes for the i of "application".
        request.setMethod("POST");
        request.setContentType(type);
        request.addParameter("operation", "chunk");
        PageRequests.call(uploadPages(), "append", request, response);
        assertThat(response.getStatus()).isEqualTo(415);
        org.mockito.Mockito.verify(uploads, org.mockito.Mockito.never())
                .append(
                        org.mockito.ArgumentMatchers.any(),
                        org.mockito.ArgumentMatchers.any(),
                        org.mockito.ArgumentMatchers.anyLong(),
                        org.mockito.ArgumentMatchers.anyInt(),
                        org.mockito.ArgumentMatchers.any(),
                        org.mockito.ArgumentMatchers.any());
    }

    @Test
    void shouldRefuseDuplicateAndUnknownParameters_withoutUploadWrites() throws Exception {
        request.setMethod("POST");
        request.addParameter("fileName", "FAKE-1.xml", "FAKE-2.xml");
        request.addParameter("expectedBytes", "12");
        PageRequests.call(uploadPages(), "begin", request, response);
        assertThat(response.getStatus()).isEqualTo(400);

        response = new MockHttpServletResponse();
        request.setParameter("fileName", "FAKE-1.xml");
        request.setParameter("operation", "begin");
        PageRequests.call(uploadPages(), "begin", request, response);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("IMPORT_PARAMETERS_INVALID");
        verifyNoInteractions(uploads);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "begin", "finish", "abandon", "CHUNK"})
    void shouldTakeNothingButPieces_atTheAddressThatTheFirewallOpensForThem(String operation) throws Exception {
        request.setMethod("POST");
        request.setContentType("application/octet-stream");
        if (!operation.isEmpty()) request.addParameter("operation", operation);

        PageRequests.call(uploadPages(), "append", request, response);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("UPLOAD_OPERATION_INVALID");
        verifyNoInteractions(uploads);
    }

    @Test
    void shouldAnswerAnUnreadableNumberInJson_withoutUploadWrites() throws Exception {
        request.setMethod("POST");
        request.addParameter("fileName", "FAKE.xml");
        request.addParameter("expectedBytes", "twelve");

        PageRequests.call(uploadPages(), "begin", request, response);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("IMPORT_PARAMETERS_INVALID");
        verifyNoInteractions(uploads);
    }

    @ParameterizedTest
    @CsvSource({"cancel", "resume"})
    void shouldAnswerWithTheStateOfTheRun_afterARequestToStopOrGoOn(String handler) throws Exception {
        String run = "11111111-1111-4111-8111-111111111111";
        request.setMethod("POST");
        request.addParameter("runId", run);
        when(imports.status(actor, run)).thenReturn(job(run));

        PageRequests.call(runPages(), handler, request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).contains("\"job\":{", run);
        if ("cancel".equals(handler)) org.mockito.Mockito.verify(imports).cancel(actor, run);
        else org.mockito.Mockito.verify(imports).resume(actor, run);
        org.mockito.Mockito.verify(imports).status(actor, run);
        org.mockito.Mockito.verifyNoMoreInteractions(imports);
    }

    @ParameterizedTest
    @CsvSource({"listPatients,0", "listPatients,101", "listDiagnostics,0", "listDiagnostics,101"})
    void shouldRefuseAPageOutsideTheBounds_beforeReadingTheRun(String handler, String limit) throws Exception {
        request.addParameter("runId", "11111111-1111-4111-8111-111111111111");
        request.addParameter("limit", limit);

        PageRequests.call(runPages(), handler, request, response);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("IMPORT_PAGE_INVALID");
        verifyNoInteractions(imports);
    }

    @Test
    void shouldEndTheListWithoutACursor_whenThereAreNoMoreRows() throws Exception {
        String run = "11111111-1111-4111-8111-111111111111";
        request.addParameter("runId", run);
        when(imports.patients(actor, run, "", 50)).thenReturn(java.util.List.of());

        PageRequests.call(runPages(), "listPatients", request, response);

        assertThat(response.getContentAsString())
                .contains("\"rows\":[]", "\"nextCursor\":null", "\"pageLimit\":50");
    }

    private static CdsImportJobDto job(String run) {
        return new CdsImportJobDto(run, "web-42", "999998", "clinic", "omd-5.2", "RUNNING", "a".repeat(64),
                "b".repeat(64), "c".repeat(64), null, 1, 2, 1, false, Instant.EPOCH, Instant.EPOCH, 1, null, null);
    }

    @Test
    void shouldNotExposePhysicalLocations_whenProjectingJobOrSummary() throws Exception {
        var job =
                new CdsImportJobDto(
                        "11111111-1111-4111-8111-111111111111",
                        "web-42",
                        "999998",
                        "clinic",
                        "omd-5.2",
                        "RUNNING",
                        "a".repeat(64),
                        "b".repeat(64),
                        "c".repeat(64),
                        null,
                        1,
                        2,
                        1,
                        false,
                        Instant.now(),
                        Instant.now(),
                        1,
                        "/private/Synthetic-Patient/report",
                        "d".repeat(64));
        web.json(response, 200, web.job(job));
        assertThat(response.getContentAsString())
                .doesNotContain("Synthetic-Patient", "/private", "reportLocation");
        assertThat(web.summary(Map.of("lastCheckpoint", Instant.parse("2026-01-01T00:00:00Z"))))
                .isEqualTo(Map.of("lastCheckpoint", "2026-01-01T00:00:00Z"));
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> web.summary(Map.of("reportLocation", "/private")))
                .hasMessage("IMPORT_SUMMARY_INVALID");
    }

    @ParameterizedTest
    @CsvSource({"GET,", "HEAD,", "GET,true", "HEAD,true", "GET,false", "HEAD,false"})
    void shouldRenderOneCoherentStatus_withoutSeparateJobAndSummaryReads(
            String method, String background) throws Exception {
        String run = "11111111-1111-4111-8111-111111111111";
        request.setMethod(method);
        request.addParameter("runId", run);
        if (background != null) request.addParameter("autoRefresh", background);
        var job =
                new CdsImportJobDto(
                        run,
                        "web-42",
                        "999998",
                        "clinic",
                        "omd-5.2",
                        "INCOMPLETE",
                        "a".repeat(64),
                        "b".repeat(64),
                        "c".repeat(64),
                        null,
                        1,
                        8,
                        2,
                        true,
                        Instant.EPOCH,
                        Instant.EPOCH,
                        2,
                        "/private/protected-report.json",
                        "d".repeat(64));
        when(imports.observe(actor, run))
                .thenReturn(
                        new CdsImportStatusDto(
                                job,
                                Map.of(
                                        "operationTerminal",
                                        true,
                                        "reportsDelivered",
                                        true,
                                        "cleanComplete",
                                        false,
                                        "resumeRequested",
                                        false,
                                        "reportState",
                                        "DELIVERED")));
        // An adapter that splits these calls can combine an older generation with a terminal
        // summary.
        when(imports.status(actor, run)).thenThrow(new AssertionError("separate status snapshot"));
        when(imports.summary(actor, run))
                .thenThrow(new AssertionError("separate summary snapshot"));
        PageRequests.call(runPages(), "showStatus", request, response);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString())
                .contains(
                        "\"apiVersion\":3",
                        "\"reportGeneration\":2",
                        "\"cancelRequested\":true",
                        "\"reportsDelivered\":true",
                        "\"cleanComplete\":false")
                .doesNotContain("/private", "reportLocation", "documentLocation");
        org.mockito.Mockito.verify(imports).observe(actor, run);
        verifyNoInteractions(uploads);
    }

    @ParameterizedTest
    @ValueSource(strings = {"TRUE", "1", "invalid", ""})
    void shouldRejectMalformedBackgroundFlags_beforeReadingJobData(String flag) throws Exception {
        request.addParameter("autoRefresh", flag);
        request.addParameter("runId", "11111111-1111-4111-8111-111111111111");
        PageRequests.call(runPages(), "showStatus", request, response);
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(imports, uploads);
    }

    @Test
    void shouldRejectRepeatedBackgroundFlags_beforeReadingJobData() throws Exception {
        request.addParameter("autoRefresh", "true", "false");
        PageRequests.call(runPages(), "showStatus", request, response);
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(imports, uploads);
    }

    @Test
    void shouldRefuseBeforeAnyUpload_whenSessionIsAbsent() throws Exception {
        request.setMethod("POST");
        request.getSession().invalidate();
        request.setSession(null);
        for (String handler : new String[] {"begin", "append", "finish", "abandon"}) {
            assertThatThrownBy(() -> PageRequests.answer(uploadPages(), handler, securityInfoManager, request, response))
                    .as(handler).isInstanceOf(SecurityException.class);
        }
        verifyNoInteractions(uploads);
        assertThat(response.getContentAsString()).doesNotContain("Exception", "java.");
    }

    @Test
    void shouldReturnRequiredReportError_withoutAcceptingAPathParameter() throws Exception {
        request.addParameter("path", "/private/secret");
        request.addParameter("runId", "11111111-1111-4111-8111-111111111111");
        request.addParameter("type", "event");
        PageRequests.call(runPages(), "downloadReport", request, response);
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(imports);
        assertThat(response.getContentAsString()).doesNotContain("/private");
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldStreamTheCompleteItemLog_throughVersionlessAuthorizedReportReads(String method)
            throws Exception {
        String run = "11111111-1111-4111-8111-111111111111";
        byte[] bytes =
                ("{\"unitKey\":\"synthetic-unit\",\"state\":\"COMMITTED\"}\n".repeat(4096))
                        .getBytes(StandardCharsets.UTF_8);
        Path file = directory.resolve("protected-units.jsonl");
        Files.write(file, bytes);
        request.setMethod(method);
        request.removeParameter(CdsWebService.API_VERSION_PARAMETER);
        request.addParameter("runId", run);
        request.addParameter("type", "units");
        when(imports.report(actor, run, "units")).thenReturn(file);
        PageRequests.call(runPages(), "downloadReport", request, response);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).isEqualTo("application/octet-stream");
        assertThat(response.getHeader("Content-Length")).isEqualTo(Integer.toString(bytes.length));
        assertThat(response.getHeader("Content-Disposition"))
                .isEqualTo("attachment; filename=\"cds-import-" + run + "-units.log\"");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getHeader("Content-Security-Policy")).isEqualTo("sandbox");
        assertThat(response.getContentAsByteArray())
                .isEqualTo("HEAD".equals(method) ? new byte[0] : bytes);
        org.mockito.Mockito.verify(access).requireOperatorSession(actor);
        org.mockito.Mockito.verify(imports).report(actor, run, "units");
    }

    @ParameterizedTest
    @ValueSource(strings = {"anonymous", "nonoperator", "nonowner"})
    void shouldNeverDeliverTheItemLog_whenFreshAuthorizationOrOwnershipIsRefused(String principal)
            throws Exception {
        String run = "11111111-1111-4111-8111-111111111111";
        request.setParameter("runId", run);
        request.setParameter("type", "units");
        if ("anonymous".equals(principal)) {
            request.getSession().invalidate();
            request.setSession(null);
        } else if ("nonoperator".equals(principal))
            org.mockito.Mockito.doThrow(new SecurityException("private access detail"))
                    .when(access)
                    .requireOperatorSession(actor);
        else
            when(imports.report(actor, run, "units"))
                    .thenThrow(new SecurityException("private ownership detail"));
        var report = runPages();
        if ("anonymous".equals(principal)) {
            assertThatThrownBy(() -> PageRequests.answer(report, "downloadReport", securityInfoManager, request, response))
                    .isInstanceOf(SecurityException.class);
        } else {
            PageRequests.answer(report, "downloadReport", securityInfoManager, request, response);
            assertThat(response.getStatus()).isEqualTo(403);
        }
        assertThat(response.getHeader("Content-Disposition")).isNull();
        assertThat(response.getContentAsString()).doesNotContain("private", "unitKey", "Exception");
        if (!"nonowner".equals(principal)) verifyNoInteractions(imports);
    }

    @Test
    void shouldDeliverOnlyAuthorizedSafeEvidence_byRunAndDiagnosticIdentity() throws Exception {
        String run = "11111111-1111-4111-8111-111111111111";
        when(imports.diagnosticEvidence(actor, run, 7L))
                .thenReturn(
                        Map.of(
                                "version",
                                1,
                                "ownerEpoch",
                                2,
                                "causes",
                                java.util.List.of(
                                        Map.of(
                                                "type",
                                                "java.sql.SQLException",
                                                "sqlState",
                                                "45000",
                                                "frames",
                                                java.util.List.of("Known#method:12")))));
        request.addParameter("runId", run);
        request.addParameter("diagnosticId", "7");
        PageRequests.call(runPages(), "showDiagnostic", request, response);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString())
                .contains("45000", "Known#method:12")
                .doesNotContain("protectedDetailLocation", "/private");
        org.mockito.Mockito.verify(access).requireOperatorSession(actor);
        org.mockito.Mockito.verify(imports).diagnosticEvidence(actor, run, 7L);
    }

    @Test
    void shouldRefuseEvidencePathInjection_andUnsafeMethodBeforeEvidenceReads() throws Exception {
        request.addParameter("path", "/private/secret");
        request.addParameter("runId", "11111111-1111-4111-8111-111111111111");
        request.addParameter("diagnosticId", "7");
        PageRequests.call(runPages(), "showDiagnostic", request, response);
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(imports);
        request.setMethod("POST");
        response = new MockHttpServletResponse();
        DeclaredMethods.refuse(runPages(), "showDiagnostic", request, response);
        assertThat(response.getStatus()).isEqualTo(405);
        verifyNoInteractions(imports);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0", "-7", "7x", "../7", "1234567890123456789"})
    void shouldRefuseADiagnosticThatHasNoSuchNumber_beforeEvidenceReads(String diagnostic) throws Exception {
        request.addParameter("runId", "11111111-1111-4111-8111-111111111111");
        request.addParameter("diagnosticId", diagnostic);

        PageRequests.call(runPages(), "showDiagnostic", request, response);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("IMPORT_DIAGNOSTIC_INVALID");
        verifyNoInteractions(imports);
    }

    @Test
    void shouldAdvertiseSafeFailureEvidence_withoutLeakingItsPrivateLocation() {
        var row =
                new CdsImportDiagnosticDto(
                        7,
                        null,
                        null,
                        "ERROR",
                        "NATIVE_FAILURE",
                        "EXECUTION",
                        null,
                        "Safe summary",
                        "/private/job/diagnostics/failure-2-11111111-1111-4111-8111-111111111111.json",
                        true,
                        false,
                        Instant.now());
        assertThat(web.diagnostic(row))
                .containsEntry("hasEvidence", true)
                .doesNotContainKeys("protectedDetailLocation", "location");
        assertThat(web.diagnostic(row).toString()).doesNotContain("/private");
        var source =
                new CdsImportDiagnosticDto(
                        8,
                        null,
                        null,
                        "ERROR",
                        "XML_INVALID",
                        "PREFLIGHT",
                        null,
                        "Safe summary",
                        "/private/job/source.xml",
                        true,
                        false,
                        Instant.now());
        assertThat(web.diagnostic(source)).containsEntry("hasEvidence", false);
    }
}
