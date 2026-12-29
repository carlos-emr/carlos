/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.integration.fhir.r4.FhirR4ResourcePolicy;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins which requests the packaged WAF leaves out of its audit log: those of a connected app (FHIR) and
 * of a ONE ID sign-in, whose address and headers carry health card numbers, sign-in codes and tokens.
 *
 * <p>The JSON audit format writes the address whatever audit parts a rule removes, so only
 * {@code ctl:auditEngine=Off} keeps it out. {@code scripts/waf/check-clinical-policy.py} reads the log
 * that the real engine writes for the same requests.</p>
 *
 * @since 2026-12-25
 */
@Tag("unit")
@Tag("security")
class WafAuditLogPrivacyRegressionTest {

    private static final String QUERY = "?identifier=urn:x%7CFAKE&birthdate=1950-01-01";
    private static final Pattern AUDIT_OFF_RULE = Pattern.compile(
            "(?m)^SecRule REQUEST_URI \"@rx ([^\"]+)\" \\\\\\n    \"id:\\d+,phase:1,pass,nolog,t:none,"
                    + "\\\\\\n    ctl:auditEngine=Off\"$");

    /** The addresses for which each file switches the audit record off. */
    private static List<Pattern> exclusionFile;
    private static List<Pattern> mainFile;

    @BeforeAll
    static void readRules() throws IOException {
        exclusionFile = auditOffRoutes("REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf");
        mainFile = auditOffRoutes("main.conf");
    }

    static Stream<String> connectedAppRequests() {
        return Stream.concat(
                Stream.concat(FhirR4ResourcePolicy.COMMON.stream(), FhirR4ResourcePolicy.REFERRAL.stream()).map(type -> "/carlos/fhir/r4/" + type + QUERY),
                Stream.of("/carlos/fhir/r4/Patient/123", "/carlos/fhir/r4/$process-message",
                        "/carlos/fhir/r4/%24process-message", "/carlos/fhir/r4/smart/authorize?state=x&launch=y",
                        "/carlos/fhir/r4/smart/token",
                        "/carlos;jsessionid=x/fhir;a=1/r4;b=2/Patient/123"));
    }

    @ParameterizedTest
    @MethodSource("connectedAppRequests")
    @DisplayName("both files should switch the audit record off for a connected app")
    void shouldLeaveOutOfAuditLog_forFhirRequests(String uri) {
        // The exclusion file decides for every request that reaches it; main.conf refuses a malformed
        // Content-Type before that file is read, so it needs the same rule in front of the refusal.
        assertThat(exclusionFile).as("REQUEST-900").anyMatch(route -> route.matcher(uri).find());
        assertThat(mainFile).as("main.conf").anyMatch(route -> route.matcher(uri).find());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/carlos/oneId/callback?code=x&state=y", "/carlos/oneId/callbackContinue",
            "/carlos/oneId/backchannelLogout", "/carlos/oneId/logoutReturn?state=x", "/carlos/oneId/login",
            "/carlos;x=1/oneId;y=2/callback?code=x&state=y",
            "/carlos/smart/consent?request=x", "/carlos/smart/consent",
            "/carlos;x=1/smart;y=2/consent;z=3?request=x",
            "/carlos/logout", "/carlos/logout?next=x", "/carlos;x=1/logout;jsessionid=1"})
    @DisplayName("both files should switch the audit record off for sign-in, consent, and logout requests")
    void shouldLeaveOutOfAuditLog_forSignInRequests(String uri) {
        assertThat(exclusionFile).as("REQUEST-900").anyMatch(route -> route.matcher(uri).find());
        assertThat(mainFile).as("main.conf").anyMatch(route -> route.matcher(uri).find());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/carlos/login", "/carlos/logoutOther", "/carlos/tickler/ListTicklers?demographic_no=1",
            "/carlos/oneIdOther/callback", "/carlos/smart/consentOther", "/carlos/admin/smart/saveClient",
            "/carlos/admin/oneid/settings", "/carlos/fhir/r4", "/other/carlos/fhir/r4/Patient"})
    @DisplayName("every other address should keep its audit record")
    void shouldKeepAuditRecord_forOtherRequests(String uri) {
        assertThat(exclusionFile).noneMatch(route -> route.matcher(uri).find());
        assertThat(mainFile).noneMatch(route -> route.matcher(uri).find());
    }

    @ParameterizedTest
    @ValueSource(strings = {"10090", "10091"})
    @DisplayName("main.conf should switch the audit record off before it refuses a Content-Type")
    void shouldPrecedeContentTypeRefusal_inMainFile(String refusingRule) throws IOException {
        String main = read("main.conf");
        assertThat(main.indexOf("ctl:auditEngine=Off\"")).isPositive().isLessThan(main.indexOf("id:" + refusingRule));
    }

    private static List<Pattern> auditOffRoutes(String file) throws IOException {
        return AUDIT_OFF_RULE.matcher(read(file)).results().map(rule -> Pattern.compile(rule.group(1))).toList();
    }

    private static String read(String file) throws IOException {
        Path current = Path.of(System.getProperty("user.dir")).toAbsolutePath();
        while (current != null) {
            Path candidate = current.resolve(Path.of("debian", "assets", "modsecurity", file));
            if (Files.exists(candidate)) {
                return Files.readString(candidate, StandardCharsets.UTF_8).replace("\r\n", "\n");
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Could not locate " + file + " from " + System.getProperty("user.dir"));
    }
}
