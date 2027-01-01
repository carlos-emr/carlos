/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.i18n;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * How an apostrophe is written in a message depends on the code that shows the message, not on the message.
 *
 * <p>{@code fmt:message} without {@code fmt:param} shows the text as typed, so a doubled apostrophe stays doubled.
 * {@code fmt:message} with {@code fmt:param}, {@code PageMessages} and {@code getText} (with or without arguments) and
 * {@code MessageFormat} read a single apostrophe as the start of quoted text: it disappears and every value after it
 * is shown as {@code {0}}. The test therefore reads the callers and holds each message to the rule of its caller.</p>
 */
@Tag("unit")
@Tag("i18n")
@DisplayName("Apostrophes in the messages")
class MessageApostropheUnitTest {

    private static final Pattern FMT_MESSAGE =
            Pattern.compile("<fmt:message\\s+((?:[^<>\"']|\"[^\"]*\"|'[^']*')*?)(/?)>");
    private static final Pattern KEY_ATTRIBUTE = Pattern.compile("\\bkey\\s*=\\s*[\"']([^\"'$<]+)[\"']");
    private static final Pattern FORMATTING_CALL = Pattern.compile(
            "(?:\\bgetText|\\bMessageFormat\\.format|new (?:java\\.text\\.)?MessageFormat|\\baddValidationError"
                    + "|new ValidationFailure)\\(");
    /** A call of {@code PageMessages}. The key is its first argument, that of {@code addFieldError} its second. */
    private static final Pattern PAGE_MESSAGES_CALL =
            Pattern.compile("\\b(?:m|\\w*M)essages\\.(?:text|addError|addNote|(addFieldError))\\(");
    static final Pattern STRING_LITERAL = Pattern.compile("\"([\\w.\\-]+)\"");

    /** Keys the scan cannot see because the caller holds them in a variable. */
    private static final Set<String> FORMATTED_THROUGH_A_VARIABLE = Set.of("errors.billing.ca.on.database",
            "error.billingReport.invalidPatientName", "error.billingReport.notSelectivePatientName",
            "admin.providerrole.msgAdded", "admin.providerrole.msgNotAdded", "admin.providerrole.msgUpdated",
            "admin.providerrole.msgNotUpdated", "admin.providerrole.msgDeleted", "admin.providerrole.msgNotDeleted",
            "admin.providerPrivilege.msgAdded", "admin.providerPrivilege.msgUpdated", "admin.providerPrivilege.msgUpdateFailed",
            "admin.providerPrivilege.msgDeleted", "admin.providerPrivilege.msgDeleteFailed",
            "admin.manageFlowsheets.msgFileName", "admin.manageFlowsheets.msgInvalid", "admin.manageFlowsheets.msgUnverified",
            "admin.manageFlowsheets.msgPending", "admin.manageFlowsheets.msgUploadFailed", "admin.manageFlowsheets.msgChangeFailed");
    private static final Set<String> SHOWN_AS_TYPED_THROUGH_A_VARIABLE = Set.of(
            "oscarMDS.patientSearch.errorInvalidDate", "oscarMDS.patientSearch.errorDatabase",
            "oscarMDS.patientSearch.errorInvalidParams",
            "provider.appointmentProviderAdminDay.confirmOnCall");

    private static final Set<String> SHOWN_AS_TYPED = new TreeSet<>(SHOWN_AS_TYPED_THROUGH_A_VARIABLE);
    private static final Set<String> FORMATTED = new TreeSet<>(FORMATTED_THROUGH_A_VARIABLE);
    private static final Set<String> GIVEN_TO_PAGE_MESSAGES = new TreeSet<>();

    @BeforeAll
    static void readTheCallers() throws IOException {
        for (Path page : files("src/main/webapp", ".jsp", ".jspf", ".tag", ".tagf")) {
            String source = Files.readString(page, StandardCharsets.UTF_8);
            readMessageTags(source);
            readFormattingCalls(source);
        }
        for (Path java : files("src/main/java", ".java")) {
            readFormattingCalls(Files.readString(java, StandardCharsets.UTF_8));
        }
    }

    static List<Path> files(String root, String... suffixes) throws IOException {
        try (Stream<Path> files = Files.walk(Path.of(root))) {
            return files.filter(file -> Stream.of(suffixes).anyMatch(file.toString()::endsWith)).toList();
        }
    }

    private static void readMessageTags(String source) {
        Matcher tag = FMT_MESSAGE.matcher(source);
        while (tag.find()) {
            Matcher key = KEY_ATTRIBUTE.matcher(tag.group(1));
            if (!key.find()) {
                continue;
            }
            int end = tag.group(2).isEmpty() ? source.indexOf("</fmt:message>", tag.end()) : tag.end();
            boolean hasParameters = end > tag.end() && source.substring(tag.end(), end).contains("<fmt:param");
            (hasParameters ? FORMATTED : SHOWN_AS_TYPED).add(key.group(1));
        }
    }

    private static void readFormattingCalls(String source) {
        Matcher call = FORMATTING_CALL.matcher(source);
        while (call.find()) {
            readKeys(firstArgument(source, call.end()));
        }
        Matcher message = PAGE_MESSAGES_CALL.matcher(source);
        while (message.find()) {
            String key = firstArgument(source, message.end());
            if (message.group(1) != null) {
                key = firstArgument(source, message.end() + key.length() + 1);
            }
            GIVEN_TO_PAGE_MESSAGES.addAll(readKeys(key));
        }
    }

    /** The key is a literal in the argument; a condition there can name two keys. */
    private static List<String> readKeys(String argument) {
        List<String> keys = STRING_LITERAL.matcher(argument).results().map(literal -> literal.group(1)).toList();
        FORMATTED.addAll(keys);
        return keys;
    }

    private static String firstArgument(String source, int start) {
        int depth = 0;
        boolean quoted = false;
        for (int i = start; i < source.length(); i++) {
            char c = source.charAt(i);
            if (quoted) {
                if (c == '\\') {
                    i++;
                } else if (c == '"') {
                    quoted = false;
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == '(') {
                depth++;
            } else if (depth == 0 && (c == ',' || c == ')')) {
                return source.substring(start, i);
            } else if (c == ')') {
                depth--;
            }
        }
        return "";
    }

    static Properties messages(String language) throws IOException {
        Properties messages = new Properties();
        try (InputStream in = Files.newInputStream(
                Path.of("src/main/resources/oscarResources_" + language + ".properties"))) {
            messages.load(in);
        }
        return messages;
    }

    private static Map<String, String> messagesOf(String language, Set<String> keys) throws IOException {
        Properties messages = messages(language);
        Map<String, String> found = new TreeMap<>();
        for (String key : keys) {
            if (messages.getProperty(key) != null) {
                found.put(key, messages.getProperty(key));
            }
        }
        assertThat(found).as("messages found through their callers").hasSizeGreaterThan(50);
        return found;
    }

    @Test
    @DisplayName("the callers are recognised")
    void shouldRecogniseTheCallers_ofKnownMessages() {
        assertThat(SHOWN_AS_TYPED).contains("smart.denied.msgPaused", "admin.jobs.saveUnconfirmed",
                "provider.appointmentProviderAdminDay.confirmOnCall");
        assertThat(FORMATTED).contains("errors.range", "admin.providerrole.msgNotUpdated",
                "admin.providerPrivilege.msgDeleteFailed", "eform.submitUnavailable", "appointment.type.notfound.error",
                "encounter.oscarConsultationRequest.config.AddInstitution.msgInstitutionAdded",
                "oscarReport.CDMReport.msgNbOfPatientsIs");
        assertThat(FORMATTED).doesNotContain("smart.denied.msgPaused");
    }

    /** A missing text shows its key: a wrong blood pressure was answered with "error.bloodPressure". */
    @Test
    @DisplayName("every key a controller names has a text")
    void shouldFindAText_forEveryKeyGivenToPageMessages() throws IOException {
        Properties texts = messages("en");
        try (InputStream in = Files.newInputStream(Path.of("src/main/resources/MessageResources_mcedt.properties"))) {
            texts.load(in);
        }

        assertThat(GIVEN_TO_PAGE_MESSAGES).hasSizeGreaterThan(120);
        assertThat(texts.stringPropertyNames()).containsAll(GIVEN_TO_PAGE_MESSAGES);
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "es", "fr", "pl", "pt_BR"})
    @DisplayName("a message shown as typed has single apostrophes")
    void shouldHaveSingleApostrophes_whenShownAsTyped(String language) throws IOException {
        Map<String, String> doubled = messagesOf(language, SHOWN_AS_TYPED);
        doubled.values().removeIf(text -> !text.contains("''"));
        assertThat(doubled).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "es", "fr", "pl", "pt_BR"})
    @DisplayName("a formatted message has doubled apostrophes and placeholders the formatter accepts")
    void shouldKeepApostrophesAndValues_whenFormatted(String language) throws IOException {
        List<String> refused = new ArrayList<>();
        messagesOf(language, FORMATTED).forEach((key, text) -> {
            if (text.replace("''", "").contains("'")) {
                refused.add(key + " has a single apostrophe: " + text);
            }
            try {
                new MessageFormat(text, Locale.ROOT);
            } catch (IllegalArgumentException unreadable) {
                refused.add(key + " cannot be formatted (" + unreadable.getMessage() + "): " + text);
            }
        });
        assertThat(refused).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "es", "fr", "pl", "pt_BR"})
    @DisplayName("a message shown both ways has no apostrophe at all")
    void shouldHaveNoApostrophe_whenShownBothWays(String language) throws IOException {
        Properties messages = messages(language);
        Set<String> bothWays = new TreeSet<>(SHOWN_AS_TYPED);
        bothWays.retainAll(FORMATTED);

        assertThat(bothWays).contains("oscarMDS.patientSearch.errorDatabase").allSatisfy(key ->
                assertThat(messages.getProperty(key, "")).as(key).doesNotContain("'"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "fr|errors.range|Taille ne se retrouve pas dans l'\u00e9tendue 50 \u00e0 250",
            "fr|errors.codeNotFound|Taille n'est pas code 50 valide",
            "fr|admin.providerrole.msgNotAdded|Le r\u00f4le Taille n'est PAS ajout\u00e9. (50)",
            "fr|encounter.oscarConsultationRequest.config.AddInstitution.msgInstitutionAdded"
                    + "|L'\u00e9tablissement Taille a \u00e9t\u00e9 enregistr\u00e9."
    })
    @DisplayName("the values reach the reader")
    void shouldShowTheValues_whenTheTextHasAnApostrophe(String language, String key, String shown)
            throws IOException {
        assertThat(new MessageFormat(messages(language).getProperty(key), Locale.FRENCH)
                .format(new Object[]{"Taille", "50", "250"})).isEqualTo(shown);
    }
}
