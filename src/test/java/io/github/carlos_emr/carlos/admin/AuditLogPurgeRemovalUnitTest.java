/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin;

import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Properties;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/** The audit trail is evidence: CARLOS offers no way to delete entries from it (#3407). */
@Tag("unit")
@Tag("admin")
@Tag("security")
@DisplayName("No purge of the audit log")
class AuditLogPurgeRemovalUnitTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "src/main/webapp/WEB-INF/jsp/administration/leftNav.jspf",
            "src/main/java/io/github/carlos_emr/carlos/app/HttpMethodGuardFilter.java"
    })
    @DisplayName("neither the menu nor the list of writing addresses offers it")
    void shouldNotOfferThePurge_inTheApplication(String file) throws IOException {
        assertThat(Files.readString(Path.of(file), StandardCharsets.UTF_8))
                .doesNotContainIgnoringCase("auditLogPurge");
    }

    @Test
    @DisplayName("no address, controller or page of that name is left")
    void shouldHaveNoPurgeRoute_inTheApplication() {
        assertThat(PageRoutes.all()).extracting(route -> route.toString().toLowerCase(Locale.ROOT))
                // The same search does find a route that exists.
                .anyMatch(route -> route.contains("providersearchresults"))
                .noneMatch(route -> route.contains("auditlogpurge"));
    }

    @Test
    @DisplayName("the page and the classes behind it are gone")
    void shouldHaveNoPurgeSource_inTheTree() throws IOException {
        try (Stream<Path> files = Files.walk(Path.of("src/main"))) {
            assertThat(files.filter(file -> file.getFileName().toString().toLowerCase(Locale.ROOT)
                    .contains("auditlogpurge"))).isEmpty();
        }
    }

    @Test
    @DisplayName("the audit log has no delete method of its own")
    void shouldHaveNoDeleteMethod_inTheAuditLogDao() {
        assertThat(OscarLogDao.class.getDeclaredMethods()).extracting(Method::getName)
                .noneMatch(name -> name.matches("(?i).*(purge|delete|remove).*"));
    }

    @Test
    @DisplayName("no shipped setting describes a retention window")
    void shouldShipNoPurgeSetting_inCarlosProperties() throws IOException {
        Properties settings = new Properties();
        try (InputStream in = Files.newInputStream(Path.of("src/main/resources/carlos.properties"))) {
            settings.load(in);
        }
        assertThat(settings.stringPropertyNames()).noneMatch(name -> name.startsWith("log.purge."));
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "es", "fr", "pl", "pt_BR"})
    @DisplayName("no message of the page is left")
    void shouldHaveNoPurgeMessages_inTheBundles(String language) throws IOException {
        assertThat(Files.readString(Path.of("src/main/resources/oscarResources_" + language + ".properties"),
                StandardCharsets.ISO_8859_1)).doesNotContainIgnoringCase("auditLogPurge");
    }
}
