/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsUploadDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportAccessService;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportService;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsUploadService;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsUploadSubmissionService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.ServletInputStream;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class CdsWebContractUnitTest extends CarlosUnitTestBase {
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

    static Stream<Arguments> unsupportedVersions() {
        return Stream.of(
                Arguments.of((Object) null), Arguments.of((Object) new String[0]),
                Arguments.of((Object) new String[] {"1"}),
                        Arguments.of((Object) new String[] {"3"}),
                Arguments.of((Object) new String[] {"02"}),
                        Arguments.of((Object) new String[] {" 2"}),
                Arguments.of((Object) new String[] {"2", "2"}),
                        Arguments.of((Object) new String[] {"2", "1"}));
    }

    @ParameterizedTest
    @MethodSource("unsupportedVersions")
    void shouldDenyChunkBodiesQuotaAcceptAndRunControl_forIncompatibleClients(String[] versions)
            throws Exception {
        var access = mock(CdsImportAccessService.class);
        var uploads = mock(CdsUploadService.class);
        var imports = mock(CdsImportService.class);
        var submissions = mock(CdsUploadSubmissionService.class);
        LoggedInInfo actor = mock(LoggedInInfo.class);
        Security security = new Security();
        security.setSecurityNo(42);
        when(actor.getLoggedInSecurity()).thenReturn(security);
        when(actor.getLoggedInProviderNo()).thenReturn("999998");
        for (String operation :
                new String[] {
                    "begin", "chunk", "finish", "abandon", "submit", "resume", "cancel", "review"
                }) {
            var request =
                    new MockHttpServletRequest() {
                        @Override
                        public ServletInputStream getInputStream() {
                            throw new AssertionError("incompatible client body must not be opened");
                        }
                    };
            request.setMethod("POST");
            request.setContentType("application/octet-stream");
            request.getSession()
                    .setAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", actor);
            if (versions != null)
                request.addParameter(CdsWebService.API_VERSION_PARAMETER, versions);
            var response = new MockHttpServletResponse();
            if ("submit".equals(operation)) {
                new SubmitCdsImportController(
                                new CdsWebService(access), submissions, securityInfoManager)
                        .execute(request, response, new SubmitCdsImportForm(), PageRequests.noProblems(), PageRequests.messages());
            } else if (Set.of("resume", "cancel", "review").contains(operation)) {
                var action =
                        new CdsImportControlController(
                                new CdsWebService(access), imports, securityInfoManager);
                CdsImportControlForm form = new CdsImportControlForm();
                form.setOperation(operation);
                action.execute(request, response, form, PageRequests.noProblems(), PageRequests.messages());
            } else {
                var action =
                        new CdsUploadController(
                                new CdsWebService(access), uploads, securityInfoManager);
                CdsUploadForm actionForm = new CdsUploadForm();
                actionForm.setOperation(operation);
                action.execute(request, response, actionForm, PageRequests.noProblems(), PageRequests.messages());
            }
            assertThat(response.getStatus()).as(operation).isEqualTo(409);
            assertThat(response.getHeader(CdsWebService.API_VERSION_HEADER)).isEqualTo("2");
            assertThat(response.getContentAsString())
                    .contains("IMPORT_CLIENT_REFRESH_REQUIRED", "\"apiVersion\":2");
            verifyNoInteractions(uploads, imports, submissions);
        }
    }

    @Test
    void shouldKeepSupportedJsonParametersStrict_withoutOverridingResponseContract()
            throws Exception {
        var request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.addParameter("apiVersion", "2");
        request.addParameter("operation", "begin");
        web.parameters(request, Set.of("operation"));
        request.addParameter("path", "/private/source");
        assertThatThrownBy(() -> web.parameters(request, Set.of("operation")))
                .hasMessage("IMPORT_PARAMETERS_INVALID");
        var response = new MockHttpServletResponse();
        web.json(response, 200, Map.of("ok", true, "apiVersion", 1));
        assertThat(response.getHeader(CdsWebService.API_VERSION_HEADER)).isEqualTo("2");
        assertThat(response.getContentAsString())
                .contains("\"ok\":true", "\"apiVersion\":2")
                .doesNotContain("\"apiVersion\":1");
    }

    @Test
    void shouldKeepVersionlessLinksForExplicitReadOnlyCallersOnly_withoutAdmittingPost() {
        var request = new MockHttpServletRequest();
        request.setMethod("GET");
        request.addParameter("type", "event");
        web.readOnlyParameters(request, Set.of("type"));
        assertThatThrownBy(() -> web.parameters(request, Set.of("type")))
                .hasMessage("IMPORT_CLIENT_REFRESH_REQUIRED");
        request.setMethod("POST");
        request.addParameter("apiVersion", "2");
        assertThatThrownBy(() -> web.readOnlyParameters(request, Set.of("type")))
                .hasMessage("IMPORT_PARAMETERS_INVALID");
    }

    @Test
    void shouldPreserveRequestContractUnderFrameworkBinding_withoutActionPropertyOrWorkflowError()
            throws Exception {
        var uploads = mock(CdsUploadService.class);
        var receipt =
                new CdsUploadDto(
                        "FAKE-upload", "FAKE.xml", 12, 0, 8, 0, "RECEIVING", null, null, null, null, 1, null);
        when(uploads.begin("web-42", "FAKE.xml", 12)).thenReturn(receipt);
        LoggedInInfo actor = mock(LoggedInInfo.class);
        Security security = new Security();
        security.setSecurityNo(42);
        when(actor.getLoggedInSecurity()).thenReturn(security);
        when(actor.getLoggedInProviderNo()).thenReturn("999998");
        try (var pages =
                PageServletFixture.with(
                        securityInfoManager,
                        CdsUploadController.class,
                        () ->
                                new CdsUploadController(
                                        new CdsWebService(mock(CdsImportAccessService.class)),
                                        uploads,
                                        securityInfoManager))) {
            var request = pages.signedIn("POST", "/form/cdsUpload");
            LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
            // No property of the action takes the version; that must be no reason to refuse the form.
            request.addParameter("apiVersion", "2");
            request.addParameter("operation", "begin");
            request.addParameter("fileName", "FAKE.xml");
            request.addParameter("expectedBytes", "12");

            var response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getHeader(CdsWebService.API_VERSION_HEADER)).isEqualTo("2");
            assertThat(response.getContentAsString()).contains("\"ok\":true", "\"apiVersion\":2");
            verify(uploads).begin("web-42", "FAKE.xml", 12);

            // The service reads the parameters itself, and still refuses one that it does not know.
            request.addParameter("path", "/private/source");
            response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getContentAsString()).contains("IMPORT_PARAMETERS_INVALID");
            verifyNoMoreInteractions(uploads);
        }
    }
}
