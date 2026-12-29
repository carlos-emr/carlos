/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.tickler;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.app.mvc.PageRoutes;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Guards the "8 gated tickler JSPs return 404 when hit directly" promise of
 * PR #1670. A relocated JSP becomes publicly reachable again if a controller
 * shows a {@code /tickler/*.jsp} outside {@code /WEB-INF/jsp/}, and it is lost
 * if no controller shows it any more.
 *
 * @since 2026-04-13
 */
@DisplayName("Tickler pages")
@Tag("unit")
@Tag("fast")
@Tag("tickler")
class TicklerRoutesTest {

    private static final List<PageRoutes.Route> TICKLER = PageRoutes.all().stream()
            .filter(route -> route.address().startsWith("/tickler/")).toList();

    @Test
    @DisplayName("should show no page that a browser could open directly")
    void shouldForbidPublicPages_forTicklers() {
        assertThat(TICKLER).hasSizeGreaterThan(10).allSatisfy(route ->
                assertThat(route.pages()).as(route.address()).filteredOn(page -> page.endsWith(".jsp"))
                        .allMatch(page -> page.startsWith("/WEB-INF/jsp/")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"index", "ticklerAdd", "ticklerDemoMain", "ticklerEdit", "ticklerEditAttachmentsRefused",
            "ticklerEditSuccess", "ticklerMain", "ticklerSuggestedText"})
    @DisplayName("should show every page that PR #1670 moved below WEB-INF")
    void shouldShowMovedPage_fromSomeAddress(String page) {
        assertThat(TICKLER).flatExtracting(PageRoutes.Route::pages).contains("/WEB-INF/jsp/tickler/" + page + ".jsp");
    }

    /** Every caller goes through these addresses; without one, its page answers 404 although the file exists. */
    @ParameterizedTest
    @CsvSource({"ViewIndex, index", "ViewTicklerMain, ticklerMain", "ViewTicklerDemoMain, ticklerDemoMain",
            "ViewTicklerEdit, ticklerEdit", "ViewTicklerSuggestedText, ticklerSuggestedText",
            "ViewAddTickler, ticklerAdd"})
    @DisplayName("should keep the address of every page that has one of its own")
    void shouldKeepAddress_forEachViewGate(String address, String page) {
        assertThat(PageRoutes.of("/tickler/" + address).page("success"))
                .isEqualTo("/WEB-INF/jsp/tickler/" + page + ".jsp");
    }
}
