/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.integration.patientportal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosClinicKeyAdminService;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosClinicKeyAdminService.Outcome;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** The clinic-key admin route: GET shows the page; only a POST adds the key, and the page is redirected to after. */
@Tag("unit")
class PortalMyCarlosClinicKey2ActionUnitTest {
    private PortalMyCarlosClinicKeyAdminService service;
    private AtomicInteger fetched;
    private Supplier<PortalMyCarlosClinicKeyAdminService> supplier;

    @BeforeEach
    void setUp() {
        service = mock(PortalMyCarlosClinicKeyAdminService.class);
        fetched = new AtomicInteger();
        supplier = () -> {
            fetched.incrementAndGet();
            return service;
        };
    }

    @Test
    void shouldRefuseTheAdd_whenSentAsGetOrHead() throws Exception {
        for (String method : new String[] {"GET", "HEAD"}) {
            var request = request(method);
            request.setParameter("method", "addFirstKey");
            request.setParameter("expectedGeneration", "0");
            request.setParameter("declaredComplete", "true");
            var response = new MockHttpServletResponse();

            assertThat(run(request, response)).isEqualTo("none");
            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
        }
        assertThat(fetched).hasValue(0);
        verifyNoInteractions(service);
    }

    @Test
    void shouldRefuseHeadOrPost_withoutTheAddOperation() throws Exception {
        for (String method : new String[] {"HEAD", "POST"}) {
            var response = new MockHttpServletResponse();
            assertThat(run(request(method), response)).isEqualTo("none");
            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("GET");
        }
        assertThat(fetched).hasValue(0);
    }

    @Test
    void shouldRefuseAnUnknownOperation_beforeTheService() throws Exception {
        var request = request("POST");
        request.setParameter("method", "replaceKey");
        var response = new MockHttpServletResponse();

        assertThat(run(request, response)).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(fetched).hasValue(0);
    }

    @Test
    void shouldAddAndRedirectBack_withTheOutcome() throws Exception {
        when(service.addFirstKey(isNull(), eq(0L), eq(true))).thenReturn(Outcome.ALREADY_LISTED);
        var request = request("POST");
        request.setParameter("method", "addFirstKey");
        request.setParameter("expectedGeneration", "0");
        request.setParameter("declaredComplete", "true");
        var response = new MockHttpServletResponse();

        assertThat(run(request, response)).isEqualTo("none");
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/admin/mycarlosClinicKey?result=already_listed");
    }

    @Test
    void shouldPassANeverMatchingGenerationAndNoStatement_forMalformedFields() throws Exception {
        when(service.addFirstKey(isNull(), eq(-1L), eq(false))).thenReturn(Outcome.STATEMENT_REQUIRED);
        var request = request("POST");
        request.setParameter("method", "addFirstKey");
        request.setParameter("expectedGeneration", "zero");
        request.setParameter("declaredComplete", "yes");
        var response = new MockHttpServletResponse();

        run(request, response);

        verify(service).addFirstKey(null, -1L, false);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/admin/mycarlosClinicKey?result=statement_required");
    }

    @Test
    void shouldShowThePage_keepingOnlyAKnownResult() throws Exception {
        var view = new PortalMyCarlosClinicKeyAdminService.View(null, null, 0, java.util.List.of(), false,
                PortalMyCarlosClinicKeyAdminService.Publication.NO_INVENTORY, false, null, false);
        when(service.view(null)).thenReturn(view);
        var known = request("GET");
        known.setParameter("result", "added");
        var unknown = request("GET");
        unknown.setParameter("result", "<script>");

        assertThat(run(known, new MockHttpServletResponse())).isEqualTo("success");
        assertThat(run(unknown, new MockHttpServletResponse())).isEqualTo("success");

        assertThat(known.getAttribute("clinicKey")).isSameAs(view);
        assertThat(known.getAttribute("clinicKeyResult")).isEqualTo("added");
        assertThat(unknown.getAttribute("clinicKeyResult")).isNull();
    }

    private static MockHttpServletRequest request(String method) {
        var request = new MockHttpServletRequest(method, "/carlos/admin/mycarlosClinicKey");
        request.setContextPath("/carlos");
        return request;
    }

    private String run(MockHttpServletRequest request, MockHttpServletResponse response) throws Exception {
        try (var context = mockStatic(ServletActionContext.class)) {
            context.when(ServletActionContext::getRequest).thenReturn(request);
            context.when(ServletActionContext::getResponse).thenReturn(response);
            return new PortalMyCarlosClinicKey2Action(supplier).execute();
        }
    }
}
