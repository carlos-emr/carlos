/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/** The test helper itself: a check that never refuses would leave every refusal untested. */
@Tag("unit")
@DisplayName("Declared rights in a unit test")
class DeclaredRightsUnitTest {

    @Controller
    public static class Pages {

        @GetMapping("/one")
        @RequiresPrivilege({"_admin", "_admin.misc"})
        public String one() {
            return "admin/clinicAdmin";
        }

        @GetMapping("/two")
        public String two() {
            return "admin/clinicAdmin";
        }
    }

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);

    @Test
    @DisplayName("should refuse a user without any of the rights and nobody else")
    void shouldRefuse_withoutRight() {
        try (PageServletFixture pages = new PageServletFixture()) {
            MockHttpServletRequest request = pages.signedIn("GET", "/one");
            assertThatThrownBy(() -> DeclaredRights.check(new Pages(), "one", rights, request))
                    .isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_admin)");

            when(rights.hasPrivilege(any(), eq("_admin.misc"), eq("r"), isNull())).thenReturn(true);
            assertThatCode(() -> DeclaredRights.check(new Pages(), "one", rights, request)).doesNotThrowAnyException();
            assertThatThrownBy(() -> DeclaredRights.check(new Pages(), "one", rights, pages.request("GET", "/one")))
                    .isInstanceOf(SecurityException.class);
        }
    }

    @Test
    @DisplayName("should fail the test that names another right, another level or too few objects")
    void shouldFail_whenAnotherRightIsNeeded() {
        DeclaredRights.assertNeeds(new Pages(), "one", "r", "_admin", "_admin.misc");

        assertThatThrownBy(() -> DeclaredRights.assertNeeds(new Pages(), "one", "r", "_admin"))
                .isInstanceOf(AssertionError.class).hasMessageContaining("without r on one of [_admin]");
        assertThatThrownBy(() -> DeclaredRights.assertNeeds(new Pages(), "one", "w", "_admin", "_admin.misc"))
                .isInstanceOf(AssertionError.class).hasMessageContaining("without w");
        assertThatThrownBy(() -> DeclaredRights.assertNeeds(new Pages(), "one", "r", "_admin", "_admin.misc", "_rx"))
                .isInstanceOf(AssertionError.class).hasMessageContaining("with r on _rx");
    }

    @Test
    @DisplayName("should fail the test for a handler that declares nothing")
    void shouldFail_withoutDeclaration() {
        assertThatThrownBy(() -> DeclaredRights.check(new Pages(), "two", rights, new MockHttpServletRequest()))
                .isInstanceOf(AssertionError.class).hasMessageContaining("does not declare");
        assertThatThrownBy(() -> DeclaredRights.check(new Pages(), "three", rights, new MockHttpServletRequest()))
                .isInstanceOf(AssertionError.class).hasMessageContaining("has 0 handlers");
    }
}
