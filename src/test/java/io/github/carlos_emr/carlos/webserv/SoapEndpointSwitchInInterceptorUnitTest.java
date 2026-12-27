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

package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.CarlosProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Disabled endpoint list matching, container servlet path resolution, and trailing-segment resistance. */
@Tag("unit")
@Tag("security")
@DisplayName("SoapEndpointSwitchInInterceptor")
class SoapEndpointSwitchInInterceptorUnitTest {

    @ParameterizedTest
    @CsvSource(value = {
            "LabUploadService,BookingService | /ws/LabUploadService | true",
            "  labuploadservice  | /ws/LabUploadService/ | true",
            "LoginService | /ws/LoginService/extra | true",
            "LoginService | /ws/LoginService/a/b/c | true",
            "LoginService | /carlos/ws/LoginService/extra | true",
            "LoginService | /ws/LoginService;jsessionid=ABC/extra | true",
            "* | /ws/LoginService | true",
            "Booking\u017Fervice | /ws/BookingService | false",
            "BookingService | /ws/Booking\u017Fervice | false",
            "LabUpload | /ws/LabUploadService | false",
            "BookingService | /ws/DocumentService | false",
            "BookingService | /ws/DocumentService/BookingService | false",
            " | /ws/LabUploadService | false"
    }, delimiter = '|')
    void shouldMatchConfiguredNames_againstTheSoapEndpoint(String disabled, String path, boolean expected) {
        assertThat(SoapEndpointSwitchInInterceptor.isDisabled(disabled, path)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
        "/carlos/ws/LoginService/extra, /ws, /LoginService/extra",
        "/carlos/ws/LoginService, /ws/LoginService,",
        "/carlos/ws/LoginService/, /ws/LoginService/,",
        "/carlos/ws/ignored, /ws/LoginService,",
        "/carlos/ws/LoginService/extra/path, /ws, /LoginService/extra/path"
    })
    void shouldUseTheContainerPath(String uri, String servletPath, String pathInfo) {
        var request = new MockHttpServletRequest("POST", uri);
        request.setContextPath("/carlos");
        request.setServletPath(servletPath);
        request.setPathInfo(pathInfo);
        String path = io.github.carlos_emr.carlos.app.ContainerRequestPath.of(request);
        assertThat(SoapEndpointSwitchInInterceptor.extractServiceNameFromPath(path)).isEqualTo("LoginService");
        assertThat(SoapEndpointSwitchInInterceptor.isDisabled("LoginService", path)).isTrue();
        assertThat(SoapEndpointSwitchInInterceptor.isDisabled("BookingService", path)).isFalse();
    }

    @Test
    void shouldFailClosed_whenDisabledConfiguredAndServiceUnresolvable() {
        assertThat(SoapEndpointSwitchInInterceptor.isDisabled("LoginService", "/ws/")).isTrue();
        assertThat(SoapEndpointSwitchInInterceptor.isDisabled("", "")).isFalse();
        assertThat(SoapEndpointSwitchInInterceptor.isDisabled(" , ", "")).isFalse();
    }

    @Test
    @DisplayName("should throw 404 Fault in handleMessage for disabled endpoint and allow enabled endpoints")
    void shouldThrow404Fault_whenHandleMessageReceivesDisabledEndpoint() {
        CarlosProperties mockProps = mock(CarlosProperties.class);
        when(mockProps.getProperty(SoapEndpointSwitchInInterceptor.DISABLED_ENDPOINTS))
                .thenReturn("LoginService");

        SoapEndpointSwitchInInterceptor interceptor = new SoapEndpointSwitchInInterceptor();
        var disabledMessage = new MockHttpServletRequest("GET", "/ws/LoginService");
        var enabledMessage = new MockHttpServletRequest("GET", "/ws/BookingService");

        try (MockedStatic<CarlosProperties> propsStatic = mockStatic(CarlosProperties.class)) {
            propsStatic.when(CarlosProperties::getInstance).thenReturn(mockProps);

            assertThatThrownBy(() -> interceptor.handleMessage(disabledMessage))
                    .isInstanceOf(SoapRequestRejection.class)
                    .satisfies(fault -> assertThat(((SoapRequestRejection) fault).getStatusCode()).isEqualTo(404));

            assertThatCode(() -> interceptor.handleMessage(enabledMessage)).doesNotThrowAnyException();
        }
    }
}
