/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

/**
 * Reading a row of the table of page addresses, for both forms of a controller.
 *
 * @since 2026-12-29
 */
@Tag("unit")
@DisplayName("Rows of the table of page addresses")
class PageRoutesUnitTest {

    @Test
    void shouldGiveTheTargetOfEachOutcome_whenTheAnswersHaveNames() {
        PageRoutes.Route route = PageRoutes.route("/x/save\tGET,POST\ta.Save#save\tuploads on-failure:error"
                + "\terror=view:/WEB-INF/jsp/x/form.jsp success=redirect:/x/list?a=b");

        assertThat(route.outcomes()).containsEntry("success", "redirect:/x/list?a=b").hasSize(2);
        assertThat(route.answers()).isEmpty();
        assertThat(route.page("error")).isEqualTo("/WEB-INF/jsp/x/form.jsp");
        assertThat(route.page()).isEqualTo("/WEB-INF/jsp/x/form.jsp");
        assertThat(route.flags()).containsExactly("uploads", "on-failure:error");
    }

    @Test
    void shouldListOneFile_whenTwoOutcomesShowItWithDifferentParameters() {
        PageRoutes.Route route = PageRoutes.route("/x/save\tPOST\ta.Save#save\tsign-in"
                + "\terror=view:/WEB-INF/jsp/x/form.jsp?error success=view:/WEB-INF/jsp/x/form.jsp?saved=true");

        assertThat(route.targets()).containsExactlyInAnyOrder(
                "view:/WEB-INF/jsp/x/form.jsp?error", "view:/WEB-INF/jsp/x/form.jsp?saved=true");
        assertThat(route.page("error")).isEqualTo("/WEB-INF/jsp/x/form.jsp");
        assertThat(route.pages()).containsExactly("/WEB-INF/jsp/x/form.jsp");
    }

    @Test
    void shouldGiveThePages_whenTheAnswersHaveNoNames() {
        PageRoutes.Route route = PageRoutes.route("/x/show\tGET\ta.Show#show\tright:_x,_y:w"
                + "\tredirect:/x/list?a=* view:/WEB-INF/jsp/x/form.jsp view:/WEB-INF/jsp/x/other.jsp");

        assertThat(route.outcomes()).isEmpty();
        assertThat(route.answers()).hasSize(3).contains("redirect:/x/list?a=*");
        assertThat(route.pages()).containsExactly("/WEB-INF/jsp/x/form.jsp", "/WEB-INF/jsp/x/other.jsp");
        assertThat(route.flags()).containsExactly("right:_x,_y:w");
        assertThatExceptionOfType(AssertionError.class).isThrownBy(route::page).withMessageContaining("/x/show");
    }

    @Test
    void shouldTakeHead_withGetOnly() {
        PageRoutes.Route show = PageRoutes.route("/x\tGET\ta.X#show\tsign-in\t-");
        PageRoutes.Route save = PageRoutes.route("/x\tPOST\ta.X#save\tsign-in\t-");

        assertThat(show.takes("GET") && show.takes("HEAD")).isTrue();
        assertThat(show.takes("POST")).isFalse();
        assertThat(save.takes("GET") || save.takes("HEAD")).isFalse();
        assertThat(save.takes("POST")).isTrue();
    }

    @Test
    void shouldRefuseImplicitHead_whenTheProtocolRequiresGet() {
        PageRoutes.Route show = PageRoutes.route("/x\tGET\ta.X#show\tsign-in no-head\t-");

        assertThat(show.takes("GET")).isTrue();
        assertThat(show.takes("HEAD")).isFalse();
    }

    @Test
    void shouldAgreeWithTheExportHandlers_aboutImplicitHead() {
        for (String address : List.of("/form/cdsExport", "/form/cdsExportSettings", "/form/exportForms")) {
            PageRoutes.Route route = PageRoutes.of(address, "GET");
            boolean acceptsHead = address.equals("/form/cdsExport");

            assertThat(route.takes("HEAD")).as(address).isEqualTo(acceptsHead);
            assertThat(DeclaredMethods.of(route.controllerType(), route.handler()).contains("HEAD"))
                    .as(address).isEqualTo(acceptsHead);
        }
    }

    @Test
    void shouldFindTheHandler_byAddressAndMethod() {
        assertThat(PageRoutes.of("/login", "POST")).isEqualTo(PageRoutes.of("/login"));
        assertThatExceptionOfType(AssertionError.class).isThrownBy(() -> PageRoutes.of("/login", "DELETE"));
    }
}
