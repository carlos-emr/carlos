/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.sec;

import java.lang.annotation.Annotation;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.app.mvc.access.AccessInterceptor;
import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Compares the two places that say that a page needs no sign-in: the list of the sign-in filter, which opens it, and the
 * mark at its controller.
 *
 * @since 2026-12-29
 */
@Tag("unit")
@Tag("security")
@DisplayName("Pages without a sign-in")
class PublicPagesUnitTest {

    @Test
    void shouldBeMarkedAsPublic_whenTheSignInFilterOpensThem() {
        assertThat(PageRoutes.all()).allSatisfy(route -> assertThat(declared(route) == PublicPage.class)
                .as("%s has the mark of a public page", route.address())
                .isEqualTo(LoginFilter.isPublic("/carlos" + route.address(), "/carlos")));
    }

    @Test
    void shouldOpenOnlyThePage_andNotItsFolder() {
        assertThat(LoginFilter.isPublic("/carlos/mfa/loginMfa", "/carlos")).isTrue();
        assertThat(LoginFilter.isPublic("/carlos/mfa/other", "/carlos")).isFalse();
    }

    private static Class<? extends Annotation> declared(PageRoutes.Route route) {
        Class<?> type = route.controllerType();
        return Stream.of(type.getMethods()).filter(method -> method.getName().equals(route.handler()) && !method.isBridge())
                .flatMap(method -> AccessInterceptor.mark(method, type).stream()).findFirst()
                .orElseThrow(() -> new AssertionError("Nothing says who may use " + route.address())).getType();
    }
}
