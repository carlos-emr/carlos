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
 * session. The page's "no user" guard sends the user to log in either way, and must log that
 * ordinary sign-out at INFO: an ERROR there failed the installed checks' server-log audit whenever
 * a teardown logout raced a schedule load.
 */
@DisplayName("Schedule page sign-out during a request")
@Tag("unit")
@Tag("provider")
class ScheduleSessionEndedRegressionTest {

    private static final Path PROVIDER_CONTROL =
            Path.of("src", "main", "webapp", "WEB-INF", "jsp", "provider", "providercontrol.jsp");

    @Test
    @DisplayName("should keep the ERROR for a live session and log an ended one at INFO before the same redirect")
    void shouldLogEndedSessionAtInfo_beforeTheLoginRedirect() throws Exception {
        String page = Files.readString(PROVIDER_CONTROL, StandardCharsets.UTF_8);
        int guard = page.indexOf("if (session.getAttribute(\"userrole\") == null");
        assertThat(guard).isPositive();
        String body = page.substring(guard, page.indexOf("return;", guard));

        assertThat(body).containsPattern(
                "if\\s*\\(\\s*SessionEndedDuringRequest\\.sessionEnded\\(request\\)\\s*\\)\\s*\\{[^}]*"
                        + "getLogger\\(\\)\\.info\\([^}]*}\\s*else\\s*\\{[^}]*"
                        + "getLogger\\(\\)\\.error\\(\"userrole is null\\? logging user out\"\\)");
        assertThat(body).contains("response.sendRedirect(request.getContextPath() + \"/logoutPage\");");
    }
}
