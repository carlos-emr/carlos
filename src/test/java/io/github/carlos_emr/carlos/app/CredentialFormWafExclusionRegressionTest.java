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
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the packaged WAF's exemptions for the keys, certificates and passwords that an administrator
 * pastes into the OLIS and HRM settings pages (exclusion ids 1320 and 1321).
 *
 * <p>Random text matches the attack signatures by chance, so these fields are exempt from the families
 * that can match them, and the audit log leaves out the rule messages of these two routes, which repeat
 * the value. The password fields of every other page (ids 1322 to 1338) are exempt from the whole rule set,
 * with SMART client registration (1324) also applying the targeted key-material families to {@code jwksJson}.
 * {@code scripts/waf/check-clinical-policy.py} runs the same fields through the engine.</p>
 *
 * @since 2026-12-25
 */
@Tag("unit")
@Tag("security")
class CredentialFormWafExclusionRegressionTest {

    private static final Path EXCLUSIONS = resolveProjectPath(
            Path.of("debian", "assets", "modsecurity", "REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf"));
    private static final List<String> FAMILIES = List.of(
            "attack-sqli", "attack-rce", "attack-injection-php", "attack-protocol", "attack-xss");
    private static final Map<String, List<String>> TARGETED_KEY_FIELDS = Map.of("1324", List.of("jwksJson"));
    private static final Pattern CTL_ACTION = Pattern.compile("ctl:([^,\"\\\\\\s]+)");

    /** id, route, the exempt fields: the write-only inputs that hold a key, a certificate or a password. */
    static Stream<Arguments> credentialForms() {
        return Stream.of(
                Arguments.of("1320", "/carlos/admin/olis/settings/save", List.of("mtlsKeystoreBase64",
                        "mtlsPassword", "wssKeystoreBase64", "wssPassword", "customClientSecret", "truststorePem")),
                Arguments.of("1321", "/carlos/admin/SaveHrmConfig", List.of("sshPrivateKeyPem", "sshPassphrase")));
    }

    @ParameterizedTest(name = "rule {0}: POST {1}")
    @MethodSource("credentialForms")
    @DisplayName("each rule should exempt exactly the credential fields of its form, on POST only")
    void shouldExemptOnlyCredentialFields_forSettingsForm(String ruleId, String route, List<String> fields)
            throws IOException {
        String rule = readRule(ruleId);

        assertThat(rule)
                .contains("SecRule REQUEST_URI \"@rx ^" + route + "(?:[;?]|$)\"")
                .contains("\"id:" + ruleId + ",phase:1,pass,nolog,chain\"")
                .contains("SecRule REQUEST_METHOD \"@streq POST\"");
        List<String> expected = Stream.concat(
                fields.stream().flatMap(field -> FAMILIES.stream()
                        .map(family -> "ruleRemoveTargetByTag=" + family + ";ARGS:" + field)),
                Stream.of("ruleRemoveTargetById=921110;REQUEST_BODY", "auditLogParts=-H")).toList();
        assertThat(CTL_ACTION.matcher(rule).results().map(match -> match.group(1)).toList())
                .containsExactlyInAnyOrderElementsOf(expected);
    }

    @Test
    @DisplayName("the exempt fields should be inputs of the two settings pages")
    void shouldNameRealInputs_forBothPages() throws IOException {
        Path pages = resolveProjectPath(Path.of("src", "main", "webapp", "WEB-INF", "jsp"));
        String olis = Files.readString(pages.resolve(Path.of("admin", "olis", "settings.jsp")));
        String hrm = Files.readString(pages.resolve(Path.of("hospitalReportManager", "adminHrmConfig.jsp")));
        credentialForms().map(Arguments::get).forEach(row -> {
            for (Object field : (List<?>) row[2]) {
                assertThat("1320".equals(row[0]) ? olis : hrm).contains("name=\"" + field + "\"");
            }
        });
    }

    /** id, route, the page of the form, its password fields. */
    static Stream<Arguments> passwordForms() {
        return Stream.of(
                Arguments.of("1322", "admin/oneId/settings", "admin/oneid/settings", List.of("signingKeystorePassword",
                        "decryptionKeystorePassword", "gatewayClientSecret", "gatewayMtlsKeystorePassword")),
                Arguments.of("1323", "admin/ereferral/saveSettings", "integration/ereferral/adminSettings",
                        List.of("partnerCredential")),
                Arguments.of("1324", "admin/smart/saveClient", "integration/smart/adminClients", List.of("clientSecret")),
                Arguments.of("1325", "admin/ManageFax", "admin/configureFax", List.of("faxPassword")),
                Arguments.of("1326", "login", "login/index", List.of("password")),
                Arguments.of("1327", "forcepasswordresetSubmit", "login/forcepasswordreset",
                        List.of("oldPassword", "newPassword", "confirmPassword")),
                Arguments.of("1328", "provider/UserPreference", "provider/UserPreferences",
                        List.of("current_password", "new_password", "confirm_password")),
                Arguments.of("1329", "provider/ViewProviderUpdatePassword", "provider/providerchangepassword",
                        List.of("oldpassword", "mypassword", "confirmpassword")),
                Arguments.of("1330", "admin/SecurityAddSecurity", "admin/securityaddarecord",
                        List.of("password", "conPassword")),
                Arguments.of("1331", "admin/SecurityUpdate", "admin/securityupdatesecurity",
                        List.of("password", "conPassword")),
                Arguments.of("1332", "oneId/directChallenge", "login/oneIdDirectChallenge",
                        List.of("localPassword", "newPassword", "confirmNewPassword")),
                Arguments.of("1333", "oneId/linkStart", "provider/oneIdAccount", List.of("localPassword")),
                Arguments.of("1334", "oneId/unlink", "provider/oneIdAccount", List.of("localPassword")),
                Arguments.of("1335", "ws/oauth/authorize", "login/3rdpartyLogin", List.of("localPassword")),
                Arguments.of("1336", "mcedt/kaichpass", "mcedt/mailbox/changepass", List.of("password", "conPassword")),
                Arguments.of("1337", "billing/CA/BC/ManageTeleplanSetUserNameAndPassword",
                        "billing/CA/BC/teleplan/ManageTeleplan", List.of("pass")),
                Arguments.of("1339", "billing/CA/BC/ManageTeleplanSetPassword",
                        "billing/CA/BC/teleplan/ManageTeleplan", List.of("newpass")),
                Arguments.of("1344", "billing/CA/BC/ManageTeleplanChangePassword",
                        "billing/CA/BC/teleplan/ManageTeleplan", List.of("newpass", "confpass")),
                Arguments.of("1338", "setProviderStaleDate", "provider/setGenProperty", List.of("dateProperty2.value")));
    }

    @ParameterizedTest(name = "rule {0}: POST /carlos/{1}")
    @MethodSource("passwordForms")
    @DisplayName("each rule should exempt exactly the password fields of its form, and the page should have them")
    void shouldExemptOnlyPasswordFields_forEachForm(String ruleId, String route, String page, List<String> fields)
            throws IOException {
        String rule = readRule(ruleId);

        assertThat(rule)
                .contains("SecRule REQUEST_URI \"@rx ^/carlos/" + route + "(?:[;?]|$)\"")
                .contains("\"id:" + ruleId + ",phase:1,pass,nolog,chain\"")
                .contains("SecRule REQUEST_METHOD \"@streq POST\"");
        List<String> targetedFields = TARGETED_KEY_FIELDS.getOrDefault(ruleId, List.of());
        List<String> expectedActions = Stream.concat(
                fields.stream().map(field -> "ruleRemoveTargetByTag=OWASP_CRS;ARGS:" + field),
                targetedFields.stream().flatMap(field -> FAMILIES.stream()
                        .map(family -> "ruleRemoveTargetByTag=" + family + ";ARGS:" + field))).toList();
        assertThat(CTL_ACTION.matcher(rule).results().map(match -> match.group(1)).toList())
                .containsExactlyInAnyOrderElementsOf(expectedActions);
        List<String> allFields = Stream.concat(fields.stream(), targetedFields.stream()).toList();
        assertThat(Files.readString(resolveProjectPath(Path.of("src/main/webapp/WEB-INF/jsp", page + ".jsp"))))
                .contains(allFields.stream().map(field -> "name=\"" + field + "\"").toList());
    }

    private static String readRule(String ruleId) throws IOException {
        String exclusions = Files.readString(EXCLUSIONS, StandardCharsets.UTF_8).replace("\r\n", "\n");
        Matcher rule = Pattern.compile("(?m)^SecRule REQUEST_URI [^\\n]*\\n    \"id:" + ruleId + ",(?:.+\\n)+")
                .matcher(exclusions);
        assertThat(rule.find()).as("exclusion %s is present", ruleId).isTrue();
        return rule.group();
    }

    private static Path resolveProjectPath(Path relativePath) {
        Path current = Path.of(System.getProperty(
                "maven.multiModuleProjectDirectory",
                System.getProperty("user.dir"))).toAbsolutePath();
        while (current != null) {
            Path candidate = current.resolve(relativePath);
            if (Files.exists(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Could not locate " + relativePath + " from " + System.getProperty("user.dir"));
    }
}
