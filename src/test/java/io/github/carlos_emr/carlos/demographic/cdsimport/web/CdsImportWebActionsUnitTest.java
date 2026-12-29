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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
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
                        new CdsWebService(access), assembler, securityInfoManager);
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
                        new CdsWebService(access), assembler, securityInfoManager);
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
                        new CdsWebService(access), source, securityInfoManager);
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
        var upload = new CdsUploadController(new CdsWebService(access), uploads, securityInfoManager);
        assertThat(upload.execute(request, response, new CdsUploadForm(), PageRequests.noProblems(), PageRequests.messages())).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        verifyNoInteractions(uploads, imports);
        response = new MockHttpServletResponse();
        var control =
                new CdsImportControlController(
                        new CdsWebService(access), imports, securityInfoManager);
        assertThat(control.execute(request, response, new CdsImportControlForm(), PageRequests.noProblems(), PageRequests.messages())).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        verifyNoInteractions(uploads, imports);
        response = new MockHttpServletResponse();
        var submissions = mock(CdsUploadSubmissionService.class);
        var submit =
                new SubmitCdsImportController(
                        new CdsWebService(access), submissions, securityInfoManager);
        assertThat(submit.execute(request, response, new SubmitCdsImportForm(), PageRequests.noProblems(), PageRequests.messages())).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        verifyNoInteractions(submissions);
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
        var action =
                new SubmitCdsImportController(
                        new CdsWebService(access), submissions, securityInfoManager);
        SubmitCdsImportForm form = new SubmitCdsImportForm();
        form.setUploadId("22222222-2222-4222-8222-222222222222");
        form.setSourceNamespace("clinic");
        form.setSourceProfile("omd-5.2");
        form.setDryRun(true);
        assertThat(action.execute(request, response, form, PageRequests.noProblems(), PageRequests.messages())).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(202);
        assertThat(response.getContentAsString()).contains("\"accepted\":true", "\"apiVersion\":2");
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
        new SubmitCdsImportController(new CdsWebService(access), submissions, securityInfoManager)
                .execute(request, response, new SubmitCdsImportForm(), PageRequests.noProblems(), PageRequests.messages());
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(submissions);
    }

    @Test
    void shouldRefuseLegacyPostBeforeAcceptance_whenAnOldTabSubmits() throws Exception {
        request.setMethod("POST");
        var assembler = mock(CdsImportViewModelAssembler.class);
        assertThat(
                        new ViewCdsImportController(
                                        new CdsWebService(access), assembler, securityInfoManager)
                                .execute(request, response))
                .isEqualTo(PageSupport.NONE);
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
        assertThat(
                        new ViewCdsImportController(
                                        new CdsWebService(access), assembler, securityInfoManager)
                                .execute(request, response))
                .isEqualTo(PageSupport.SUCCESS);
        assertThat(request.getAttribute("model")).isSameAs(model);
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
            var action =
                    new CdsUploadController(new CdsWebService(access), uploads, securityInfoManager);
            CdsUploadForm form = new CdsUploadForm();
            form.setOperation("chunk");
            action.execute(request, response, form, PageRequests.noProblems(), PageRequests.messages());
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
        var action = new CdsUploadController(new CdsWebService(access), uploads, securityInfoManager);
        CdsUploadForm form = new CdsUploadForm();
        form.setOperation("chunk");
        action.execute(request, response, form, PageRequests.noProblems(), PageRequests.messages());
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
        request.addParameter("operation", "begin", "finish");
        var action = new CdsUploadController(new CdsWebService(access), uploads, securityInfoManager);
        CdsUploadForm form = new CdsUploadForm();
        form.setOperation("begin");
        action.execute(request, response, form, PageRequests.noProblems(), PageRequests.messages());
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(uploads);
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
        var action =
                new CdsImportStatusController(
                        new CdsWebService(access), imports, uploads, securityInfoManager);
        CdsImportStatusForm form = new CdsImportStatusForm();
        form.setRunId(run);
        assertThat(action.execute(request, response, form, PageRequests.noProblems(), PageRequests.messages())).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString())
                .contains(
                        "\"apiVersion\":2",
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
        var action =
                new CdsImportStatusController(
                        new CdsWebService(access), imports, uploads, securityInfoManager);
        CdsImportStatusForm form = new CdsImportStatusForm();
        form.setRunId("11111111-1111-4111-8111-111111111111");
        action.execute(request, response, form, PageRequests.noProblems(), PageRequests.messages());
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(imports, uploads);
    }

    @Test
    void shouldRejectRepeatedBackgroundFlags_beforeReadingJobData() throws Exception {
        request.addParameter("autoRefresh", "true", "false");
        new CdsImportStatusController(new CdsWebService(access), imports, uploads, securityInfoManager)
                .execute(request, response, new CdsImportStatusForm(), PageRequests.noProblems(), PageRequests.messages());
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(imports, uploads);
    }

    @Test
    void shouldReturnUnauthorizedWithoutRawExceptionDetails_whenSessionIsAbsent() throws Exception {
        request.setMethod("POST");
        request.getSession().invalidate();
        request.setSession(null);
        new CdsUploadController(new CdsWebService(access), uploads, securityInfoManager).execute(request, response, new CdsUploadForm(), PageRequests.noProblems(), PageRequests.messages());
        assertThat(response.getStatus()).isEqualTo(401);
        verifyNoInteractions(uploads);
        assertThat(response.getContentAsString()).doesNotContain("Exception", "java.");
    }

    @Test
    void shouldReturnRequiredReportError_withoutAcceptingAPathParameter() throws Exception {
        request.addParameter("path", "/private/secret");
        var report =
                new CdsImportReportController(new CdsWebService(access), imports, securityInfoManager);
        CdsImportReportForm form = new CdsImportReportForm();
        form.setRunId("11111111-1111-4111-8111-111111111111");
        form.setType("event");
        report.execute(request, response, form);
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
        var report =
                new CdsImportReportController(new CdsWebService(access), imports, securityInfoManager);
        CdsImportReportForm form = new CdsImportReportForm();
        form.setRunId(run);
        form.setType("units");
        report.execute(request, response, form);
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
        var report =
                new CdsImportReportController(new CdsWebService(access), imports, securityInfoManager);
        CdsImportReportForm form = new CdsImportReportForm();
        form.setRunId(run);
        form.setType("units");
        report.execute(request, response, form);
        assertThat(response.getStatus()).isEqualTo("anonymous".equals(principal) ? 401 : 403);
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
        var action =
                new CdsImportDiagnosticController(
                        new CdsWebService(access), imports, securityInfoManager);
        CdsImportDiagnosticForm form = new CdsImportDiagnosticForm();
        form.setRunId(run);
        form.setDiagnosticId(7L);
        action.execute(request, response, form, PageRequests.noProblems(), PageRequests.messages());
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
        var action =
                new CdsImportDiagnosticController(
                        new CdsWebService(access), imports, securityInfoManager);
        CdsImportDiagnosticForm form = new CdsImportDiagnosticForm();
        form.setRunId("11111111-1111-4111-8111-111111111111");
        form.setDiagnosticId(7L);
        action.execute(request, response, form, PageRequests.noProblems(), PageRequests.messages());
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(imports);
        request.setMethod("POST");
        response = new MockHttpServletResponse();
        action.execute(request, response, form, PageRequests.noProblems(), PageRequests.messages());
        assertThat(response.getStatus()).isEqualTo(405);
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
