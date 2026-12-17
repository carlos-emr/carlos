/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.i18n;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.MessageFormat;
import java.text.SimpleDateFormat;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.ResourceBundle;
import java.util.TimeZone;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * Regression tests guarding against malformed entries in the {@code oscarResources_*.properties}
 * bundles.
 *
 * <p>Background: a malformed {@code &#92;uxxxx} escape in {@code oscarResources_pl.properties}
 * caused {@link Properties#load(InputStream)} to throw
 * {@link IllegalArgumentException}. When a Tomcat JVM was started with a Polish default locale
 * (e.g. {@code -Duser.language=pl}), the exception propagated out of
 * {@link ResourceBundle#getBundle(String, Locale)} calls in JSPs such as
 * {@code demographiceditdemographic.jsp}, producing an HTTP 500 for non-English users.</p>
 *
 * @since 2026-04-20
 */
@DisplayName("oscarResources bundle parse regression")
@Tag("unit")
@Tag("i18n")
class OscarResourcesBundleParseUnitTest {

    private static final Path RESOURCE_DIR = Path.of("src/main/resources");
    private static final Path MFA_HANDLER_JSP =
            Path.of("src/main/webapp/WEB-INF/jsp/mfa/mfa_handler.jsp");
    private static final Path MFA_REGISTRATION_JSP =
            Path.of("src/main/webapp/WEB-INF/jsp/mfa/mfa_registration.jsp");
    private static final Path MFA_OTP_HANDLER_JSP =
            Path.of("src/main/webapp/WEB-INF/jsp/mfa/mfa_otp_handler.jsp");
    private static final Path CARLOS_PROPERTIES = Path.of("src/main/resources/carlos.properties");
    private static final Path MFA_MANAGER_IMPL =
            Path.of("src/main/java/io/github/carlos_emr/carlos/managers/MfaManagerImpl.java");
    private static final String[] LOCALES = {"en", "fr", "es", "pt_BR", "pl"};
    private static final String[] LOGIN_ERROR_KEYS = {
            "login.errorApplicationError",
            "login.errorAccountLocked",
            "login.errorSignInBusy",
            "login.errorUnableToProcess",
            "login.errorSecurityRecordMissing",
            "login.errorAccountInactive",
            "login.errorAccountExpired",
            "login.errorInvalidCredentials",
            "login.errorResetStaging",
            "login.errorResetPersistence",
            "login.passwordUpdatedLoginAgain",
            "login.errorMfaRegistrationPersistence"
    };
    private static final String[] MFA_COPY_KEYS = {
            "admin.securityAddRecord.mfa.reset.confirm",
            "admin.securityAddRecord.mfa.reset.link",
            "mfa.otp.handler.instruction",
            "mfa.otp.handler.placeholder",
            "mfa.otp.handler.verify.button",
            "mfa.registration.instruct.1",
            "mfa.registration.instruct.2",
            "mfa.registration.qr.alt"
    };

    /**
     * Discovers shipped bundles and validates every effective date pattern, reporting
     * the bundle, key and value when a translated pattern cannot compile.
     */
    @Test
    @DisplayName("should compile every date pattern in every shipped bundle")
    void shouldCompileDatePatterns_inEveryBundle() throws Exception {
        try (var files = Files.newDirectoryStream(RESOURCE_DIR, "oscarResources*.properties")) {
            for (Path file : files) {
                Properties bundle = new Properties();
                try (var reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                    bundle.load(reader);
                }
                for (String key : bundle.stringPropertyNames()) {
                    if (key.startsWith("date.")) {
                        String pattern = bundle.getProperty(key);
                        assertThat(pattern).as("%s: %s", file, key).isNotBlank();
                        assertThatCode(() -> new SimpleDateFormat(pattern, Locale.ROOT))
                                .as("%s: %s=%s", file, key, pattern).doesNotThrowAnyException();
                    }
                }
            }
        }
    }

    /**
     * Verifies localized calendar and time fields in UTC near a year boundary, where
     * valid but incorrect pattern letters can silently render the wrong values.
     */
    @Test
    @DisplayName("should preserve calendar fields in localized date patterns")
    void shouldFormatCalendarFields_inEveryLocale() throws Exception {
        // Late December catches day-of-year and week-year substitutions; minutes differ from months.
        Date date = Date.from(Instant.parse("2025-12-29T17:43:56Z"));
        for (String localeName : LOCALES) {
            Locale locale = Locale.forLanguageTag(localeName.replace('_', '-'));
            Properties bundle = loadBundle(localeName);
            String day = localeName.equals("pt_BR") ? "29-12-2025" : "2025-12-29";
            for (String key : new String[]{"date.yyyy-MM-dd", "date.EEEyyyyMMdd",
                    "date.yyyyMMddHHmm", "date.yyyyMMddHHmmss"}) {
                SimpleDateFormat formatter =
                        new SimpleDateFormat(bundle.getProperty(key), locale);
                formatter.setTimeZone(TimeZone.getTimeZone("UTC"));
                SimpleDateFormat weekday = new SimpleDateFormat("EEE", locale);
                weekday.setTimeZone(TimeZone.getTimeZone("UTC"));
                String expected = key.equals("date.EEEyyyyMMdd") ? weekday.format(date) + ", " + day : day;
                if (key.equals("date.yyyyMMddHHmm")) {
                    expected += " 17:43";
                }
                if (key.equals("date.yyyyMMddHHmmss")) {
                    expected += " 17:43:56";
                }
                assertThat(formatter.format(date)).as("%s: %s", localeName, key).isEqualTo(expected);
            }
        }
    }

    /**
     * {@code Properties.load} knows only Java's backslash-u escapes. It reads a C-style
     * backslash-x escape such as the one for "é" as the plain letters {@code xe9}, so the user
     * sees "envoyxe9" instead of "envoyé". Every line of every shipped bundle must use the Java form.
     */
    @Test
    @DisplayName("should never carry a C-style hex escape in any shipped bundle")
    void shouldUseJavaUnicodeEscapes_inEveryBundle() throws Exception {
        var hexEscape = java.util.regex.Pattern.compile("(?<!\\\\)\\\\x\\p{XDigit}{2}");
        List<String> offenders = new ArrayList<>();
        try (var files = Files.newDirectoryStream(RESOURCE_DIR, "oscarResources*.properties")) {
            for (Path file : files) {
                List<String> lines = Files.readAllLines(file, StandardCharsets.ISO_8859_1);
                for (int i = 0; i < lines.size(); i++) {
                    if (hexEscape.matcher(lines.get(i)).find()) {
                        offenders.add(file.getFileName() + ":" + (i + 1));
                    }
                }
            }
        }
        assertThat(offenders).isEmpty();
    }

    @Test
    @DisplayName("should parse every oscarResources locale file without IllegalArgumentException")
    void shouldParseAllLocaleBundles_withoutException() {
        for (String locale : LOCALES) {
            String resource = "/oscarResources_" + locale + ".properties";
            assertThatCode(() -> {
                try (InputStream is = OscarResourcesBundleParseUnitTest.class.getResourceAsStream(resource)) {
                    assertThat(is).as("resource %s must exist on the classpath", resource).isNotNull();
                    Properties p = new Properties();
                    p.load(is);
                    assertThat(p).as("%s should contain at least one key", resource).isNotEmpty();
                }
            }).as("Properties.load must succeed for %s (malformed \\uxxxx escapes cause 500s)",
                    resource).doesNotThrowAnyException();
        }
    }

    @Test
    @DisplayName("should load Polish bundle even when JVM default locale is Polish")
    void shouldLoadPolishBundle_whenDefaultLocaleIsPolish() {
        Locale originalDefault = Locale.getDefault();
        try {
            Locale.setDefault(new Locale("pl"));
            ResourceBundle.clearCache();
            ResourceBundle bundle = ResourceBundle.getBundle("oscarResources", new Locale("pl"));
            assertThat(bundle.getLocale().getLanguage()).isEqualTo("pl");
            // sanity check on a previously-broken key
            assertThat(bundle.getString("form.bcnewborn.retroplacentalClot"))
                    .isNotBlank();
        } finally {
            Locale.setDefault(originalDefault);
            ResourceBundle.clearCache();
        }
    }

    @Test
    @DisplayName("should define login error keys in every shipped locale bundle")
    void shouldDefineLoginErrorKeys_inEveryLocale() throws Exception {
        for (String locale : LOCALES) {
            Properties bundle = loadBundle(locale);
            for (String key : LOGIN_ERROR_KEYS) {
                assertThat(bundle.getProperty(key))
                        .as("oscarResources_%s.properties should define %s", locale, key)
                        .isNotBlank();
            }
        }
    }

    /**
     * The sign-in lockout counts wrong second-factor codes as well as wrong passwords (#7291), so
     * its notice must not blame the password. Each language's word for "password" is listed
     * lower-case, as it appears inside a sentence.
     */
    @Test
    @DisplayName("should not blame the password in the sign-in lockout notice in any locale")
    void shouldNotNameThePassword_inTheLockoutNoticeOfEveryLocale() throws Exception {
        String[][] passwordWords = {
                {"en", "password"}, {"fr", "mot de passe"}, {"es", "contraseña"},
                {"pt_BR", "senha"}, {"pl", "hasł"}};
        assertThat(Arrays.stream(passwordWords).map(entry -> entry[0]).toList())
                .containsExactlyInAnyOrder(LOCALES);
        for (String[] entry : passwordWords) {
            String notice = loadBundle(entry[0]).getProperty("login.errorAccountLocked");
            assertThat(notice.toLowerCase(Locale.ROOT))
                    .as("oscarResources_%s.properties login.errorAccountLocked", entry[0])
                    .doesNotContain(entry[1]);
        }
        assertThat(loadBundle("en").getProperty("login.errorAccountLocked"))
                .isEqualTo("Too many incorrect sign-in attempts. Try again later, or ask an "
                        + "administrator to unlock your account.");
    }

    @Test
    @DisplayName("should define every English key in every shipped locale bundle")
    void shouldDefineEnglishKeys_inEveryLocale() throws Exception {
        Properties english = loadBundle("en");
        for (String locale : LOCALES) {
            Properties bundle = loadBundle(locale);

            assertThat(bundle.stringPropertyNames())
                    .as("oscarResources_%s.properties should define every key from English", locale)
                    .containsAll(english.stringPropertyNames());
        }
    }

    @Test
    @DisplayName("should decode French MFA copy without mojibake")
    void shouldDecodeFrenchMfaCopy_withoutMojibake() throws Exception {
        Properties french = loadBundle("fr");

        assertThat(french.getProperty("mfa.registration.instruct.1"))
                .contains("g\u00e9n\u00e9rer un code de v\u00e9rification")
                .doesNotContain("\u00c3", "\u00c2");
        assertThat(french.getProperty("mfa.otp.handler.instruction"))
                .isEqualTo("Entrez le code de v\u00e9rification de votre application d'authentification.");
        assertThat(french.getProperty("admin.securityAddRecord.mfa.reset.confirm"))
                .contains("se r\u00e9inscrire", "\u00cates-vous s\u00fbr", "param\u00e8tres");

        for (String key : MFA_COPY_KEYS) {
            assertThat(french.getProperty(key))
                    .as("French MFA key %s should not contain UTF-8 mojibake sentinels", key)
                    .doesNotContain("\u00c3", "\u00c2");
        }
    }

    @Test
    @DisplayName("should decode Spanish MFA copy without mojibake")
    void shouldDecodeSpanishMfaCopy_withoutMojibake() throws Exception {
        Properties spanish = loadBundle("es");

        assertThat(spanish.getProperty("admin.securityAddRecord.mfa.reset.confirm"))
                .contains("deber\u00e1 volver", "\u00bfEst\u00e1 seguro", "configuraci\u00f3n de MFA");
        assertThat(spanish.getProperty("mfa.registration.instruct.1"))
                .contains("aplicaci\u00f3n", "c\u00f3digo de verificaci\u00f3n");

        for (String key : MFA_COPY_KEYS) {
            assertThat(spanish.getProperty(key))
                    .as("Spanish MFA key %s should not contain UTF-8 mojibake sentinels", key)
                    .doesNotContain("\u00c3", "\u00c2");
        }
    }

    @Test
    @DisplayName("should render MFA JSPs with UTF-8 and localized strings")
    void shouldRenderMfaJsps_withUtf8LocalizedStrings() throws Exception {
        String mfaHandler = Files.readString(MFA_HANDLER_JSP, StandardCharsets.UTF_8);
        String mfaRegistration = Files.readString(MFA_REGISTRATION_JSP, StandardCharsets.UTF_8);
        String mfaOtpHandler = Files.readString(MFA_OTP_HANDLER_JSP, StandardCharsets.UTF_8);

        assertThat(mfaHandler)
                .contains("<%@ page contentType=\"text/html;charset=UTF-8\" pageEncoding=\"UTF-8\" %>")
                .contains("<meta charset=\"UTF-8\">");
        assertThat(mfaRegistration)
                .contains("<fmt:message key=\"mfa.registration.qr.alt\" var=\"mfaQrAlt\"/>")
                .contains("alt=\"${carlos:forHtmlAttribute(mfaQrAlt)}\"")
                .doesNotContain("<html>")
                .doesNotContain("<body")
                .doesNotContain("QR Code for Multi-Factor Authentication Setup");
        assertThat(mfaOtpHandler)
                .contains("<fmt:message key=\"mfa.otp.handler.placeholder\" var=\"otpPlaceholder\"/>")
                .contains("<fmt:message key=\"mfa.otp.handler.verify.button\" var=\"otpVerifyButton\"/>")
                .contains("placeholder=\"${carlos:forHtmlAttribute(otpPlaceholder)}\"")
                .contains("aria-label=\"${carlos:forHtmlAttribute(otpPlaceholder)}\"")
                .contains("value=\"${carlos:forHtmlAttribute(otpVerifyButton)}\"")
                .contains(":where([autocomplete=one-time-code]):focus-visible")
                .contains("this.form.requestSubmit")
                .doesNotContain("this.form.submit()")
                .doesNotContain("placeholder=\"Enter code\"")
                .doesNotContain("value=\"Verify Code\"");
    }

    @Test
    @DisplayName("should use CARLOS EMR branding for MFA QR issuer")
    void shouldUseCarlosEmrBranding_forMfaQrIssuer() throws Exception {
        Properties carlos = new Properties();
        try (InputStream is = Files.newInputStream(CARLOS_PROPERTIES)) {
            carlos.load(is);
        }
        String mfaManagerImpl = Files.readString(MFA_MANAGER_IMPL, StandardCharsets.UTF_8);

        assertThat(carlos.getProperty("mfa.registration.qrcode.provider.name"))
                .isEqualTo("CARLOS EMR");
        assertThat(mfaManagerImpl)
                .contains("getProperty(MFA_PROVIDER_NAME_KEY, \"CARLOS EMR\")");
    }

    @Test
    @DisplayName("should keep properties source files ASCII-only")
    void shouldKeepPropertiesSourceFiles_asciiOnly() throws Exception {
        for (String locale : LOCALES) {
            Path bundlePath = RESOURCE_DIR.resolve("oscarResources_" + locale + ".properties");
            byte[] bytes = Files.readAllBytes(bundlePath);
            List<String> nonAsciiBytes = new ArrayList<>();
            int line = 1;
            for (byte value : bytes) {
                int unsigned = Byte.toUnsignedInt(value);
                if (unsigned == '\n') {
                    line++;
                    continue;
                }
                if (unsigned > 0x7F) {
                    nonAsciiBytes.add(String.format(Locale.ROOT, "line %d byte 0x%02X", line, unsigned));
                }
            }

            assertThat(nonAsciiBytes)
                    .as("%s must use \\uXXXX escapes so Properties.load(InputStream) decodes consistently",
                            bundlePath)
                    .isEmpty();
        }
    }

    private static final String ICD9_HINT_KEY = "oscarResearch.oscarDxResearch.icd9NoDecimalHint";
    private static final String ICD9_WITH_DECIMAL_KEY = "oscarResearch.oscarDxResearch.error.icd9WithDecimal";
    private static final String ICD9_DID_YOU_MEAN_KEY = "oscarResearch.oscarDxResearch.error.icd9DidYouMean";
    private static final String[] ICD9_DECIMAL_KEYS = {ICD9_HINT_KEY, ICD9_WITH_DECIMAL_KEY, ICD9_DID_YOU_MEAN_KEY};

    @Test
    @DisplayName("should translate the ICD-9 decimal-point hint and errors in every locale")
    void shouldTranslateIcd9DecimalPointText_inEveryLocale() throws Exception {
        Properties english = loadBundle("en");
        for (String locale : LOCALES) {
            Properties bundle = loadBundle(locale);
            for (String key : ICD9_DECIMAL_KEYS) {
                String value = bundle.getProperty(key);
                assertThat(value).as("%s in %s", key, locale).isNotBlank().contains(icd9Name(locale))
                        .doesNotContain("<", "&#");
                if (!"en".equals(locale)) {
                    assertThat(value).as("%s in %s must be a real translation, not the English text", key, locale)
                            .isNotEqualTo(english.getProperty(key));
                }
            }
            // The hint goes through fmt:message without arguments, which prints a doubled apostrophe as is.
            assertThat(bundle.getProperty(ICD9_HINT_KEY)).as("hint in %s", locale).doesNotContain("''");
            // The errors go through Struts' MessageFormat: a lone apostrophe would swallow text, so each must
            // format to its pattern with the doubled apostrophes undone and the arguments filled in. Both show
            // the code as typed ({0}); the suggestion also shows the code without the point ({1}).
            assertThat(bundle.getProperty(ICD9_WITH_DECIMAL_KEY)).as("%s in %s", ICD9_WITH_DECIMAL_KEY, locale)
                    .contains("{0}");
            assertThat(bundle.getProperty(ICD9_DID_YOU_MEAN_KEY)).as("%s in %s", ICD9_DID_YOU_MEAN_KEY, locale)
                    .contains("{0}", "{1}");
            for (String key : new String[]{ICD9_WITH_DECIMAL_KEY, ICD9_DID_YOU_MEAN_KEY}) {
                String pattern = bundle.getProperty(key);
                assertThat(new MessageFormat(pattern).format(new Object[]{"151.9", "1519"}))
                        .as("formatted %s in %s", key, locale)
                        .isEqualTo(pattern.replace("''", "'").replace("{0}", "151.9").replace("{1}", "1519"));
            }
        }
    }

    /** The usual local abbreviation of ICD-9 in each language, pinned so the three keys stay consistent. */
    private static String icd9Name(String locale) {
        return switch (locale) {
            case "fr" -> "CIM-9";
            case "es" -> "CIE-9";
            case "pt_BR" -> "CID-9";
            default -> "ICD-9";
        };
    }

    @Test
    @DisplayName("should keep markup out of the invalid-code message, which the page HTML-encodes")
    void shouldKeepMarkupOut_ofInvalidCodeMessage() throws Exception {
        for (String locale : LOCALES) {
            String pattern = loadBundle(locale).getProperty("errors.codeNotFound");
            String formatted = new MessageFormat(pattern).format(new Object[]{"151.9", "icd9"});

            assertThat(formatted).as("errors.codeNotFound in %s", locale)
                    .doesNotContain("<", "&#").contains("151.9").contains("icd9");
        }
        assertThat(new MessageFormat(loadBundle("fr").getProperty("errors.codeNotFound"))
                .format(new Object[]{"151.9", "icd9"})).isEqualTo("151.9 n'est pas un code icd9 valide");
    }

    private Properties loadBundle(String locale) throws Exception {
        String resource = "/oscarResources_" + locale + ".properties";
        try (InputStream is = OscarResourcesBundleParseUnitTest.class.getResourceAsStream(resource)) {
            assertThat(is).as("resource %s must exist on the classpath", resource).isNotNull();
            Properties p = new Properties();
            p.load(is);
            return p;
        }
    }
}
