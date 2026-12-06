/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.admin.web;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Source regression for issue #2152: the Job Type Management page must show a Job Type
 * Management browser tab title, not the copy-pasted "Manage REST Clients (OAuth)" title
 * left over from another admin page. The title goes through the shared oscarResources
 * bundle key {@code admin.jobtypes.title}, which every bundled language already translates.
 */
@DisplayName("Job Type Management page title")
@Tag("unit")
class JobTypesPageTitleRegressionTest {

    private static final Path JOB_TYPES_JSP =
            Path.of("src/main/webapp/WEB-INF/jsp/admin/jobTypes.jsp");
    private static final List<String> LOCALES = List.of("en", "fr", "es", "pt_BR", "pl");
    private static final String TITLE_KEY = "admin.jobtypes.title";

    @Test
    @DisplayName("should render the Job Type Management title from the shared resource key, not OAuth copy")
    void shouldRenderJobTypeManagementTitle_whenLoadingJobTypesPage() throws IOException {
        String jsp = Files.readString(JOB_TYPES_JSP, StandardCharsets.UTF_8);

        assertThat(jsp)
                .contains("<fmt:setBundle basename=\"oscarResources\"/>")
                .contains("<title><fmt:message key=\"" + TITLE_KEY + "\"/></title>")
                .doesNotContain("<title>Manage REST Clients (OAuth)</title>");

        for (String locale : LOCALES) {
            Properties bundle = new Properties();
            try (InputStream in = Files.newInputStream(
                    Path.of("src/main/resources/oscarResources_" + locale + ".properties"))) {
                bundle.load(in);
            }
            assertThat(bundle.getProperty(TITLE_KEY))
                    .as("oscarResources_%s", locale)
                    .isNotBlank();
        }
    }
}
