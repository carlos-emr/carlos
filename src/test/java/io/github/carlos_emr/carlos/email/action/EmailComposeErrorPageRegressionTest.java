/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.email.action;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Regression coverage for the blank-template and /email/ relative-link failure in #4477. */
@Tag("unit")
@Tag("email")
@DisplayName("eForm email preparation error page")
class EmailComposeErrorPageRegressionTest {

    @Test
    void shouldDisplayPreparationFailure_withoutDispatchingToEFormViewer() throws IOException {
        String page = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/email/emailComposeError.jsp"),
                StandardCharsets.UTF_8);
        String script = Files.readString(Path.of("src/main/webapp/js/email/emailComposeError.js"),
                StandardCharsets.UTF_8);
        String controller = Files.readString(
                Path.of("src/main/java/io/github/carlos_emr/carlos/email/action/EmailComposeController.java"),
                StandardCharsets.UTF_8);

        assertThat(page).contains("${carlos:forHtmlContent(requestScope.errorMessage)}",
                        "<carlos:scriptPolicy/>",
                        "<carlos:stylesheet href=\"/library/bootstrap/5.3.8/css/bootstrap.min.css\"/>",
                        "<carlos:script src=\"/js/email/emailComposeError.js\" defer=\"defer\"/>",
                        "data-on-click=\"email-error.retry\"",
                        "<c:if test=\"${not empty requestScope.composeLocale}\">",
                        "<fmt:setLocale value=\"${requestScope.composeLocale}\"/>",
                        "${carlos:forHtmlAttribute(not empty requestScope.composeLocale"
                                + " ? requestScope.composeLocale.toLanguageTag()"
                                + " : pageContext.request.locale.toLanguageTag())}")
                .doesNotContain("efmshowform_data", "efmformrtl_templates", "param.fid", "param.fdid", "onclick=");
        assertThat(script).contains("'email-error.retry'", "window.location.reload()");
        assertThat(controller).contains(
                "model.addAttribute(\"composeLocale\", LocaleUtils.resolveBundleLocale(request));",
                "return \"email/emailComposeError\";");
    }

    @Test
    void shouldProvideRecoveryInstructions_inEveryShippedLocale() throws IOException {
        for (String locale : List.of("en", "fr", "es", "pl", "pt_BR")) {
            Properties bundle = new Properties();
            try (var reader = Files.newBufferedReader(
                    Path.of("src/main/resources/oscarResources_" + locale + ".properties"), StandardCharsets.UTF_8)) {
                bundle.load(reader);
            }
            for (String key : List.of("title", "saved", "retry")) {
                assertThat(bundle.getProperty("email.compose.error." + key)).as("%s: %s", locale, key).isNotBlank();
            }
        }
    }
}
