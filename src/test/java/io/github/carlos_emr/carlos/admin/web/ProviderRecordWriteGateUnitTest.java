/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.admin.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.admin.service.ProviderRecordService;
import io.github.carlos_emr.carlos.admin.service.ProviderRecordValidator;
import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

@Tag("unit")
@Tag("admin")
@Tag("security")
@DisplayName("Who may write the record of a provider")
class ProviderRecordWriteGateUnitTest extends CarlosUnitTestBase {

    private final ProviderRecordController controller = new ProviderRecordController(mock(UserAdminTargetValidator.class),
            mock(ProviderRecordValidator.class), mock(ProviderRecordService.class),
            mock(ProviderAddFormViewModelAssembler.class), mock(ProviderSearchViewModelAssembler.class),
            mock(ProviderUpdateFormViewModelAssembler.class));

    private static MockHttpServletRequest request(String method) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, "");
        PageServletFixture.signIn(request.getSession());
        return request;
    }

    @ParameterizedTest
    @ValueSource(strings = {"add", "update"})
    void shouldRefuseProviderWrites_whenOnlyReadAccessIsGranted(String handler) {
        var rights = authorizeEndpoint("r", "_admin", "_admin.userAdmin");
        MockHttpServletRequest request = request("POST");

        assertThatThrownBy(() -> DeclaredRights.check(controller, handler, rights, request))
                .isInstanceOf(SecurityException.class);
    }

    @ParameterizedTest
    @CsvSource({"add, _admin", "add, _admin.userAdmin", "update, _admin", "update, _admin.userAdmin"})
    void shouldAllowProviderWrites_whenEitherWritePrivilegeIsGranted(String handler, String privilege) {
        var rights = authorizeEndpoint("w", privilege);
        MockHttpServletRequest request = request("POST");

        assertThatCode(() -> DeclaredRights.check(controller, handler, rights, request)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @CsvSource({"add, GET", "add, HEAD", "update, GET", "update, HEAD"})
    void shouldRefuseProviderWrites_whenRequestIsNotPost(String handler, String method) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        DeclaredMethods.refuse(controller, handler, request(method), response);

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
    }
}
