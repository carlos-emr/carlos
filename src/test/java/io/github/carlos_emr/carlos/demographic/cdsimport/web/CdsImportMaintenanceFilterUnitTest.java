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

import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportMaintenanceService;
import io.github.carlos_emr.carlos.utility.ClinicalStartupCoordinator;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.bind.annotation.RequestMapping;
import jakarta.servlet.FilterChain;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("unit")
class CdsImportMaintenanceFilterUnitTest {
    @Test
    void shouldAllowOnlySessionHeartbeatReads_duringMaintenance() throws Exception {
        var service = mock(CdsImportMaintenanceService.class);
        for (String method : new String[] {"GET", "HEAD"}) {
            for (String suffix : new String[] {"", ".do", ".action"}) {
                var request =
                        new MockHttpServletRequest(
                                method, "/carlos/status/SessionHeartbeat" + suffix);
                request.setContextPath("/carlos");
                var response = new MockHttpServletResponse();
                var chain = mock(FilterChain.class);
                new CdsImportMaintenanceFilter(service).doFilter(request, response, chain);
                verify(chain).doFilter(request, response);
            }
        }
        verifyNoInteractions(service);
        when(service.isClinicalAccessBlocked()).thenReturn(true);
        for (String method : new String[] {"POST", "PUT", "DELETE", "PATCH", "TRACE", "OPTIONS"}) {
            var request = new MockHttpServletRequest(method, "/status/SessionHeartbeat");
            var response = new MockHttpServletResponse();
            var chain = mock(FilterChain.class);
            new CdsImportMaintenanceFilter(service).doFilter(request, response, chain);
            assertThat(response.getStatus()).isEqualTo(503);
            verifyNoInteractions(chain);
        }
        for (String path :
                new String[] {
                    "/status/SessionHeartbeat/extra",
                    "/status/SessionHeartbeat;ignored",
                    "/status/%53essionHeartbeat",
                    "/status/Other"
                }) {
            var response = new MockHttpServletResponse();
            var chain = mock(FilterChain.class);
            new CdsImportMaintenanceFilter(service)
                    .doFilter(new MockHttpServletRequest("GET", path), response, chain);
            assertThat(response.getStatus()).isEqualTo(503);
            verifyNoInteractions(chain);
        }
    }

    @Test
    void shouldHoldOrdinaryRequests_whenDeferredStartupIsIncomplete() throws Exception {
        CdsImportMaintenanceService service = mock(CdsImportMaintenanceService.class);
        ClinicalStartupCoordinator startup = mock(ClinicalStartupCoordinator.class);
        var request = new MockHttpServletRequest("GET", "/provider/providercontrol");
        request.getServletContext().setAttribute(ClinicalStartupCoordinator.ATTRIBUTE, startup);
        var response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);
        new CdsImportMaintenanceFilter(service).doFilter(request, response, chain);
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getContentAsString()).contains("startup initialization is pending");
        verifyNoInteractions(chain);
        when(startup.isReady()).thenReturn(true);
        response = new MockHttpServletResponse();
        new CdsImportMaintenanceFilter(service).doFilter(request, response, chain);
        verify(chain).doFilter(request, response);
    }

    @Test
    void shouldKeepRecoveryAvailable_whenClinicalStartupIsDeferred() throws Exception {
        CdsImportMaintenanceService service = mock(CdsImportMaintenanceService.class);
        ClinicalStartupCoordinator startup = mock(ClinicalStartupCoordinator.class);
        for (String path :
                new String[] {
                    "/login",
                    "/form/importUpload",
                    "/form/cdsImportStatus",
                    "/form/cdsImportListPatients",
                    "/form/cdsImportListDiagnostics",
                    "/form/cdsImportCancel",
                    "/form/cdsImportResume",
                    "/form/cdsImportReview",
                    "/form/cdsUploadList",
                    "/form/cdsUploadAbandon",
                    "/form/cdsExportStatus",
                    "/form/cdsExportHistory",
                    "/form/cdsExportCancel",
                    "/form/cdsExportResume"
                }) {
            var request = new MockHttpServletRequest("GET", path);
            request.getServletContext().setAttribute(ClinicalStartupCoordinator.ATTRIBUTE, startup);
            var response = new MockHttpServletResponse();
            FilterChain chain = mock(FilterChain.class);
            new CdsImportMaintenanceFilter(service).doFilter(request, response, chain);
            verify(chain).doFilter(request, response);
        }
        verifyNoInteractions(service, startup);
    }

    @Test
    void shouldReadNativeLoginAssets_whenMaintenanceIsActive() throws Exception {
        CdsImportMaintenanceService service = mock(CdsImportMaintenanceService.class);
        for (String method : new String[] {"GET", "HEAD"}) {
            for (String path :
                    new String[] {
                        "/share/css/global.css",
                        "/share/css/login-shell.css",
                        "/share/css/searchBox.css",
                        "/share/css/transitions.css",
                        "/share/javascript/Oscar.js",
                        "/share/javascript/carlos-ajax.js"
                    }) {
                var request = new MockHttpServletRequest(method, "/carlos" + path);
                request.setContextPath("/carlos");
                var response = new MockHttpServletResponse();
                FilterChain chain = mock(FilterChain.class);
                new CdsImportMaintenanceFilter(service).doFilter(request, response, chain);
                verify(chain).doFilter(request, response);
            }
        }
        verifyNoInteractions(service);
    }

    @Test
    void shouldKeepSharedRoutesAndNoncanonicalAssetPathsClosed_whenMaintenanceIsActive()
            throws Exception {
        CdsImportMaintenanceService service = mock(CdsImportMaintenanceService.class);
        when(service.isClinicalAccessBlocked()).thenReturn(true);
        for (String path :
                new String[] {
                    "/share/css/reporting.css",
                    "/share/css/login-shell.css.map",
                    "/share/javascript/labFiling.js",
                    "/share/example.htm",
                    "/share/javascript/Oscar.js.do",
                    "/share/javascript/Oscar.js.action",
                    "/share/javascript/Oscar.js/extra",
                    "/share/css/../javascript/Oscar.js",
                    "/share/%63ss/global.css",
                    "/share/css/global.css;ignored",
                    "/share//css/global.css"
                }) {
            var request = new MockHttpServletRequest("GET", path);
            var response = new MockHttpServletResponse();
            FilterChain chain = mock(FilterChain.class);
            new CdsImportMaintenanceFilter(service).doFilter(request, response, chain);
            assertThat(response.getStatus()).as(path).isEqualTo(503);
            verifyNoInteractions(chain);
        }
    }

    @Test
    void shouldKeepAssetMutationsClosed_whenMaintenanceIsActive() throws Exception {
        CdsImportMaintenanceService service = mock(CdsImportMaintenanceService.class);
        when(service.isClinicalAccessBlocked()).thenReturn(true);
        for (String method : new String[] {"POST", "PUT", "DELETE", "PATCH", "TRACE", "OPTIONS"}) {
            for (String path :
                    new String[] {
                        "/share/css/global.css",
                        "/share/css/login-shell.css",
                        "/share/css/searchBox.css",
                        "/share/css/transitions.css",
                        "/share/javascript/Oscar.js",
                        "/share/javascript/carlos-ajax.js"
                    }) {
                var request = new MockHttpServletRequest(method, path);
                var response = new MockHttpServletResponse();
                FilterChain chain = mock(FilterChain.class);
                new CdsImportMaintenanceFilter(service).doFilter(request, response, chain);
                assertThat(response.getStatus()).as(method + " " + path).isEqualTo(503);
                verifyNoInteractions(chain);
            }
        }
    }

    @Test
    void shouldDenyClinicalReadsAndDownloads_whenMaintenanceOrHoldsExist() throws Exception {
        CdsImportMaintenanceService service = mock(CdsImportMaintenanceService.class);
        when(service.isClinicalAccessBlocked()).thenReturn(true);
        for (String context : new String[] {"", "/carlos", "/<img src=x onerror=alert(1)>"}) {
            for (String path :
                    new String[] {
                        "/demographic/demographiccontrol",
                        "/ws/PreventionService",
                        "/servlet/BackupDownload",
                        "/EFormViewForPdfGenerationServlet",
                        "/provider/providercontrol"
                    }) {
                var request = new MockHttpServletRequest("GET", context + path);
                request.setContextPath(context);
                var response = new MockHttpServletResponse();
                FilterChain chain = mock(FilterChain.class);
                new CdsImportMaintenanceFilter(service).doFilter(request, response, chain);
                assertThat(response.getStatus()).isEqualTo(503);
                assertThat(response.getContentType()).isEqualTo("text/plain;charset=UTF-8");
                assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
                assertThat(response.getHeader("Retry-After")).isEqualTo("60");
                assertThat(response.getContentAsString())
                        .contains(
                                "chart reconciliation",
                                "/form/importUpload",
                                "application base address");
                if (!context.isEmpty())
                    assertThat(response.getContentAsString()).doesNotContain(context);
                verifyNoInteractions(chain);
            }
        }
    }

    @Test
    void shouldPreserveLoginStaticAndAuthorizedImporterRoutes_duringMaintenance() throws Exception {
        CdsImportMaintenanceService service = mock(CdsImportMaintenanceService.class);
        when(service.isClinicalAccessBlocked()).thenReturn(true);
        for (String path :
                new String[] {
                    "/login",
                    "/css/fontawesome-all.min.css",
                    "/form/importUpload",
                    "/form/cdsImportStatus",
                    "/form/cdsImportDiagnostic",
                    "/WEB-INF/jsp/demographic/demographicImport.jsp",
                    // The mobile staff filter ends a staged sign-in itself; see MobileStaff#consent.
                    "/oauth2/consent",
                    "/WEB-INF/jsp/mobile/denied.jsp"
                }) {
            var request = new MockHttpServletRequest("GET", path);
            var response = new MockHttpServletResponse();
            FilterChain chain = mock(FilterChain.class);
            new CdsImportMaintenanceFilter(service).doFilter(request, response, chain);
            verify(chain).doFilter(request, response);
        }
        assertThat(CdsImportMaintenanceFilter.allowed("/css/../demographic/view")).isFalse();
        assertThat(CdsImportMaintenanceFilter.allowed("/css/%2e%2e/demographic/view")).isFalse();
        assertThat(CdsImportMaintenanceFilter.allowed("/oauth2/consent/extra")).isFalse();
        assertThat(CdsImportMaintenanceFilter.allowed("/admin/mobile")).isFalse();
        assertThat(CdsImportMaintenanceFilter.allowed("/WEB-INF/jsp/mobile/consent.jsp")).isFalse();
    }

    @Test
    void shouldAdmitTheWholeProtocolOfTheImporter_duringMaintenance() throws Exception {
        for (Class<?> pages : new Class<?>[] {CdsUploadController.class, CdsImportRunController.class}) {
            for (var handler : pages.getDeclaredMethods()) {
                var mapping = AnnotatedElementUtils.findMergedAnnotation(handler, RequestMapping.class);
                if (mapping == null) continue;
                assertThat(mapping.path()).isNotEmpty().allMatch(CdsImportMaintenanceFilter::allowed);
            }
        }
    }

    @Test
    void shouldKeepOrdinaryClinicalRoutesUnchanged_whenNoWindowOrHoldExists() throws Exception {
        CdsImportMaintenanceService service = mock(CdsImportMaintenanceService.class);
        var request = new MockHttpServletRequest("POST", "/demographic/add");
        var response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);
        new CdsImportMaintenanceFilter(service).doFilter(request, response, chain);
        verify(chain).doFilter(request, response);
    }
}
