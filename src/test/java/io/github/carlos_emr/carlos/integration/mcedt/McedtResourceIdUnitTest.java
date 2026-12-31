/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.mcedt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigInteger;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.IncidentLog;
import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Pins how MCEDT reads posted resource ids and how a malformed one is answered.
 *
 * <p>{@link ActionUtils#getResourceIds} keeps ids larger than an {@code int} intact and refuses
 * anything but ASCII digits with {@link McedtResourceIdException}. For the integration pages that is
 * an expected condition: the answer is HTTP 400, not 500, and one log line names only the exception
 * type.</p>
 *
 * @since 2026-12-10
 */
@DisplayName("MCEDT resource id parsing and its HTTP 400 answer")
@Tag("unit")
@Tag("fast")
class McedtResourceIdUnitTest extends CarlosUnitTestBase {

    @Test
    @DisplayName("should return no ids when the request posts none")
    void shouldReturnNoIds_whenNoneArePosted() {
        assertThat(ActionUtils.getResourceIds(new MockHttpServletRequest())).isEmpty();
    }

    @Test
    @DisplayName("should keep every posted id in order, including ids larger than an int or a long")
    void shouldKeepEveryId_inRequestOrder() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("resourceId", "57", "3000000000", "007", "123456789012345678901234567890");

        assertThat(ActionUtils.getResourceIds(request)).containsExactly(
                BigInteger.valueOf(57),
                new BigInteger("3000000000"),
                BigInteger.valueOf(7),
                new BigInteger("123456789012345678901234567890"));
    }

    @ParameterizedTest(name = "[{index}] \"{0}\"")
    @ValueSource(strings = {"", " ", "abc", "12abc", " 12", "12 ", "-1", "+1", "1.0", "1e3", "0x1F",
            "١٢", "12\n"})
    @DisplayName("should refuse a posted id that is not plain ASCII digits, without repeating it")
    void shouldRefuseTheId_whenItIsNotAWholeNumber(String posted) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("resourceId", "12", posted);

        assertThatThrownBy(() -> ActionUtils.getResourceIds(request))
                .isInstanceOf(McedtResourceIdException.class)
                .hasMessage("MCEDT resource id must be a whole number")
                .hasNoCause();
    }

    @Test
    @DisplayName("should refuse a missing value among the posted ids rather than fail with a null pointer")
    void shouldRefuseTheId_whenTheRequestReportsANullValue() {
        // Tomcat never reports a null element, but a wrapped or test request can.
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getParameterValues("resourceId")).thenReturn(new String[] {"12", null});

        assertThatThrownBy(() -> ActionUtils.getResourceIds(request))
                .isInstanceOf(McedtResourceIdException.class)
                .hasMessage("MCEDT resource id must be a whole number")
                .hasNoCause();
    }

    @ParameterizedTest(name = "{0} {1} {2}")
    @CsvSource({"POST, /mcedt/mcedtDelete, ", "POST, /mcedt/mcedtSubmit, ", "POST, /mcedt/mcedtDownload, ",
            "GET, /mcedt/info, ", "GET, /mcedt/update, ", "POST, /mcedt/resourceInfo, ",
            "POST, /mcedt/resourceInfo, deleteFiles", "POST, /mcedt/download, download",
            "POST, /mcedt/download, userDownload", "POST, /mcedt/kaiautodl, download",
            "POST, /mcedt/kaiautodl, userDownload", "POST, /mcedt/reSubmit, "})
    @DisplayName("should answer 400 without a page, and log only the exception type")
    void shouldAnswerBadRequest_whenAPostedIdIsNotAWholeNumber(String httpMethod, String address,
            String method) throws Exception {
        SecurityInfoManager security = authorizeEndpoint("r", "_admin.billing");
        grantEndpointPrivileges(security, "w", "_admin.billing");

        try (PageServletFixture pages = PageServletFixture.withRegisteredMocks(
                PageRoutes.of(address).controllerType(), McedtFailures.class);
             LogCapture log = LogCapture.forLogger(IncidentLog.class)) {
            MockHttpServletRequest request = pages.signedIn(httpMethod, address);
            request.setParameter("resourceId", "secret-looking-value");
            if (method != null) {
                request.setParameter("method", method);
            }

            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getErrorMessage()).isNull();
            assertThat(response.getForwardedUrl()).isNull();
            assertThat(log.messages()).singleElement().asString()
                    .contains(McedtResourceIdException.class.getName())
                    .doesNotContain("secret-looking-value");
        }
    }
}
