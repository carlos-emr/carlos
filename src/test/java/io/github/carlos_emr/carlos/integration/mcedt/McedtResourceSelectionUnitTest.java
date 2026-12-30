/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.mcedt;

import static io.github.carlos_emr.carlos.integration.mcedt.McedtConstants.SESSION_KEY_UPLOAD_DETAILS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ca.ontario.health.edt.Detail;
import ca.ontario.health.edt.EDTDelegate;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.math.BigInteger;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletResponse;

/** Opening details needs a selection. Returning to the update list does not. */
@Tag("unit")
@Tag("mcedt")
class McedtResourceSelectionUnitTest extends CarlosUnitTestBase {

    private PageServletFixture pages() {
        createAndRegisterMock(UserPropertyDAO.class);
        authorizeEndpoint("r", McedtSecurity.PRIVILEGE);
        return PageServletFixture.withRegisteredMocks(InfoController.class, UpdateController.class, McedtFailures.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST"})
    void shouldRequireAResource_beforeLookingUpDetails(String verb) throws Exception {
        try (var pages = pages(); var factory = mockStatic(DelegateFactory.class)) {
            factory.when(DelegateFactory::getEDTDelegateInstance).thenThrow(new IllegalStateException("FAKE missing service"));

            MockHttpServletResponse reply = pages.send(pages.signedIn(verb, "/mcedt/info"));

            assertThat(reply.getStatus()).isEqualTo(400);
            assertThat(reply.getForwardedUrl()).isNull();
            factory.verifyNoInteractions();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST"})
    void shouldShowAnEmptyUpdateList_withoutAskingForFilesWhenNothingIsSelected(String verb) throws Exception {
        try (var pages = pages(); var factory = mockStatic(DelegateFactory.class)) {
            factory.when(DelegateFactory::getEDTDelegateInstance).thenThrow(new IllegalStateException("FAKE missing service"));
            var request = pages.signedIn(verb, "/mcedt/update");

            MockHttpServletResponse reply = pages.send(request);

            assertThat(reply.getStatus()).isEqualTo(200);
            assertThat(reply.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/mcedt/update.jsp");
            assertThat(request.getSession().getAttribute(SESSION_KEY_UPLOAD_DETAILS)).isNull();
            factory.verifyNoInteractions();
        }
    }

    @Test
    void shouldKeepTheList_whenReturningFromTheFileForm() throws Exception {
        try (var pages = pages(); var factory = mockStatic(DelegateFactory.class)) {
            var request = pages.signedIn("GET", "/mcedt/update");
            Detail existing = new Detail();
            request.getSession().setAttribute(SESSION_KEY_UPLOAD_DETAILS, existing);

            MockHttpServletResponse reply = pages.send(request);

            assertThat(reply.getStatus()).isEqualTo(200);
            assertThat(reply.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/mcedt/update.jsp");
            assertThat(request.getSession().getAttribute(SESSION_KEY_UPLOAD_DETAILS)).isSameAs(existing);
            factory.verifyNoInteractions();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"info", "update"})
    void shouldAskForTheSelectedResources_whenOpeningThePage(String page) throws Exception {
        try (var pages = pages(); var factory = mockStatic(DelegateFactory.class)) {
            var service = mock(EDTDelegate.class);
            factory.when(DelegateFactory::getEDTDelegateInstance).thenReturn(service);
            List<BigInteger> ids = List.of(BigInteger.valueOf(42), new BigInteger("4294967306"));
            Detail detail = new Detail();
            when(service.info(ids)).thenReturn(detail);
            var request = pages.signedIn(page.equals("info") ? "GET" : "POST", "/mcedt/" + page);
            request.setParameter("resourceId", "42", "4294967306");

            MockHttpServletResponse reply = pages.send(request);

            assertThat(reply.getStatus()).isEqualTo(200);
            assertThat(reply.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/mcedt/" + page + ".jsp");
            verify(service).info(ids);
            if (page.equals("info")) {
                assertThat(request.getAttribute("detail")).isSameAs(detail);
            } else {
                assertThat(request.getSession().getAttribute(SESSION_KEY_UPLOAD_DETAILS)).isSameAs(detail);
            }
        }
    }
}
