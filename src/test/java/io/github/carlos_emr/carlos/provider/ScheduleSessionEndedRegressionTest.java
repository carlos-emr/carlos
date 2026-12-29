/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.provider;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A logout that lands between LoginFilter and the schedule page hands the page a new, empty
 * session. The page's "no user" guard must log that ordinary sign-out at INFO: an ERROR there
 * failed the installed checks' server-log audit whenever a teardown logout raced a schedule load.
 * It sends that user straight to the sign-in page rather than {@code /logoutPage}, whose logout
 * POST would end a sign-in made since in another tab.
 */
@DisplayName("Schedule page sign-out during a request")
@Tag("unit")
@Tag("provider")
class ScheduleSessionEndedRegressionTest {

    private static final Path PROVIDER_CONTROL =
            Path.of("src", "main", "webapp", "WEB-INF", "jsp", "provider", "providercontrol.jsp");

    @Test
    @DisplayName("should keep the ERROR and logout page for a live session, and send an ended one to sign in at INFO")
    void shouldLogEndedSessionAtInfo_beforeTheSignInRedirect() throws Exception {
        String page = Files.readString(PROVIDER_CONTROL, StandardCharsets.UTF_8);
        int guard = page.indexOf("if (session.getAttribute(\"userrole\") == null");
        assertThat(guard).isPositive();
        String body = page.substring(guard, page.indexOf("return;", guard));

        // The ended session goes straight to the sign-in page: /logoutPage would POST /logout with
        // whatever session the browser holds by then and end a sign-in made since in another tab.
        // A live session that lost its user still goes through the logout page, as before.
        assertThat(body).containsPattern(
                "if\\s*\\(\\s*SessionEndedDuringRequest\\.sessionEnded\\(request\\)\\s*\\)\\s*\\{[^}]*"
                        + "getLogger\\(\\)\\.info\\([^}]*"
                        + "response\\.sendRedirect\\(request\\.getContextPath\\(\\) \\+ \"/index\"\\);\\s*}\\s*else\\s*\\{[^}]*"
                        + "getLogger\\(\\)\\.error\\(\"userrole is null\\? logging user out\"\\);\\s*"
                        + "response\\.sendRedirect\\(request\\.getContextPath\\(\\) \\+ \"/logoutPage\"\\);\\s*}");
    }
}
