/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.status.HandlerState;
import io.github.carlos_emr.carlos.form.engine.web.WebFixture.Exchange;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Optional;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

@Tag("unit")
class NativeFormAddressFilterUnitTest {
    private static final String URL = "/form/native?form=fake-visit&demographic_no=12";

    private final NativeFormRouter router = mock(NativeFormRouter.class);
    private final FormAudit audit = WebFixture.audit();
    private final MockFilterChain chain = new MockFilterChain();

    @AfterEach
    void tearDown() {
        PageRequests.clear();
    }

    private void claimed() throws RequestRefused {
        when(router.claim(any(), any())).thenReturn(Optional.of(new NativeFormRouter.Claim("fake-visit", WebFixture.plan(), URL, null)));
    }

    private void filter(HttpServletRequest request, MockHttpServletResponse response) throws Exception {
        new NativeFormAddressFilter(router, audit).doFilter(request, response, chain);
    }

    @Test
    void shouldPassEveryOtherRequestOn_unchanged() throws Exception {
        when(router.claim(any(), any())).thenReturn(Optional.empty());
        Exchange exchange = Exchange.get("/form/other");

        filter(exchange.request, exchange.response);

        assertThat(chain.getRequest()).isSameAs(exchange.request);
        assertThat(exchange.response.getHeaderNames()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldLeadAViewToTheEngine_insideThisApplication(String method) throws Exception {
        claimed();
        Exchange exchange = Exchange.get("/form/fakeold", "demographic_no", "12");
        exchange.request.setMethod(method);

        filter(exchange.request, exchange.response);

        assertThat(exchange.response.getRedirectedUrl()).isEqualTo("/carlos" + URL);
        assertThat(exchange.response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(chain.getRequest()).isNull();
    }

    /** What was typed in the old window can only be saved again by hand, so the page has to say that it was not saved. */
    @Test
    void shouldRefuseAWrite_whileThePackageOfTheFormHasAFault() throws Exception {
        HandlerProblem problem = HandlerProblem.of(HandlerState.UNREADABLE, "fake-broken", "FAKE broken", "FAKE digest");
        when(router.claim(any(), any())).thenReturn(Optional.of(new NativeFormRouter.Claim("fake-broken", null, URL, problem)));
        Exchange exchange = Exchange.get("/form/formname", "form_class", "FakeBroken");
        exchange.request.setMethod("POST");

        filter(exchange.request, exchange.response);

        assertThat(chain.getRequest()).isNull();
        assertThat(exchange.response.getStatus()).isEqualTo(503);
        FormExplanation page = (FormExplanation) exchange.request.getAttribute("formExplanation");
        assertThat(page.form()).isEqualTo("FAKE broken");
        assertThat(page.text()).startsWith("What you did last was not saved.").contains("The files of this form are damaged").doesNotContain("digest");
        assertThat(page.links()).isEmpty();
        verify(audit).write(same(WebFixture.USER), eq(FormAudit.Event.REFUSED), eq("fake-broken"), eq(null), eq(null), eq(0), eq("unavailable"));
    }

    /** The old writer and the engine must never both write the records of one form. */
    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "DELETE"})
    void shouldRefuseAWriteFromAnOldWindow_andOfferTheFormAgain(String method) throws Exception {
        claimed();
        Exchange exchange = Exchange.get("/form/formname", "form_class", "FakeVisit");
        exchange.request.setMethod(method);

        filter(exchange.request, exchange.response);

        assertThat(chain.getRequest()).isNull();
        assertThat(exchange.response.getStatus()).isEqualTo(409);
        assertThat(exchange.response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/form/engine/unavailable.jsp");
        FormExplanation page = (FormExplanation) exchange.request.getAttribute("formExplanation");
        assertThat(page.form()).isEqualTo("FAKE visit");
        assertThat(page.text()).contains("was not saved");
        assertThat(page.links()).isEqualTo(List.of(new FormExplanation.Link("Open the form again", URL)));
        verify(audit).write(same(WebFixture.USER), eq(FormAudit.Event.REFUSED), eq("fake-visit"), eq(null), eq(null), eq(0), eq("outdated"));
    }

    @Test
    void shouldExplainAnAmbiguousAddress_insteadOfChoosing() throws Exception {
        when(router.claim(any(), any())).thenThrow(new RequestRefused("FAKE"));
        Exchange exchange = Exchange.get("/form/fakeold");

        filter(exchange.request, exchange.response);

        assertThat(exchange.response.getStatus()).isEqualTo(400);
        assertThat(chain.getRequest()).isNull();
    }

    @Test
    void shouldAnswerBadRequest_forParametersThatCannotBeDecoded() throws Exception {
        when(router.claim(any(), any())).thenThrow(new InvalidParameterException("FAKE"));
        Exchange exchange = Exchange.get("/form/fakeold");

        filter(exchange.request, exchange.response);

        assertThat(exchange.response.getStatus()).isEqualTo(400);
        assertThat(chain.getRequest()).isNull();
        verifyNoInteractions(audit);
    }

    @Test
    void shouldAskWithTheDecodedPath_soThatNoSpellingPassesTheRouter() throws Exception {
        when(router.claim(any(), any())).thenReturn(Optional.empty());
        var request = new MockHttpServletRequest("GET", "/carlos/form/%66akeold;x=1");
        request.setContextPath("/carlos");
        request.setServletPath("/form/fakeold");

        filter(request, new MockHttpServletResponse());

        var path = ArgumentCaptor.forClass(String.class);
        verify(router).claim(path.capture(), any());
        assertThat(path.getValue()).isEqualTo("/form/fakeold");
    }

    @Test
    void shouldNotParseTheBody_untilTheRouterAsksForAParameter() throws Exception {
        when(router.claim(any(), any())).thenReturn(Optional.empty());
        var request = new MockHttpServletRequest("POST", "/carlos/documentManager/upload") {
            @Override
            public java.util.Map<String, String[]> getParameterMap() {
                throw new AssertionError("The body was parsed");
            }

            @Override
            public String[] getParameterValues(String name) {
                throw new AssertionError("The body was parsed");
            }
        };
        request.setServletPath("/documentManager/upload");

        filter(request, new MockHttpServletResponse());

        assertThat(chain.getRequest()).isSameAs(request);
    }

    @Test
    void shouldRefuseWriteWithoutAudit_whenLoggedInInfoIsAbsentFromSession() throws Exception {
        claimed();
        var request = new MockHttpServletRequest("POST", "/carlos/form/formname");
        request.setContextPath("/carlos");
        request.setServletPath("/form/formname");
        var response = new MockHttpServletResponse();

        filter(request, response);

        assertThat(chain.getRequest()).isNull();
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/form/engine/unavailable.jsp");
        verifyNoInteractions(audit);
    }
}
