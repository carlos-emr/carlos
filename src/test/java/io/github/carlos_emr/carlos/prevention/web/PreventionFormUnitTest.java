/*
 * Copyright (C) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.prevention.web;

import java.io.IOException;
import java.lang.reflect.RecordComponent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.carlos.app.mvc.form.Forms;
import io.github.carlos_emr.carlos.prevention.service.PreventionCommand;

import static org.assertj.core.api.Assertions.assertThat;

/** What the window of a prevention and the window of an RH injection send, and under which names it is stored. */
@DisplayName("The fields of a prevention")
@Tag("unit")
@Tag("prevention")
class PreventionFormUnitTest {

    private static final Path PAGES = Path.of("src/main/webapp/WEB-INF/jsp");

    /** The charts have these names: a value that is stored under another one is not found again. */
    private static final List<String> STORED_AS_NAMED = List.of("location", "location2", "din", "route", "comments", "result",
            "reason", "neverReason", "manufacture", "dosage", "product", "workflowId", "formId", "dose1", "dose2", "chronic",
            "pregnant", "remote", "healthcareworker", "householdcontact", "firstresponderpolice", "firstresponderfire",
            "swineworker", "poultryworker", "firstnations", "name", "expiryDate", "lot", "dose");

    private static PreventionForm form(Map<String, String> fields) {
        return Forms.of(PreventionForm.class, fields);
    }

    private static Map<String, String> stored(Map<String, String> details) {
        return form(Map.of("demographic_no", "42")).toCommand(Forms.of(PreventionDetailsForm.class, details)).details();
    }

    @Test
    void shouldStoreEachDetail_underTheNameOfItsField() {
        Map<String, String> sent = STORED_AS_NAMED.stream().collect(Collectors.toMap(Function.identity(), name -> "FAKE " + name));

        assertThat(stored(sent)).isEqualTo(sent);
    }

    @Test
    void shouldStoreWhoGaveItAndTheBrand_withTheDetails() {
        PreventionCommand command = form(Map.of("demographic_no", "42", "providerName", "FAKE Nurse", "cvcName", "123456"))
                .toCommand(Forms.of(PreventionDetailsForm.class, Map.of()));

        assertThat(command.details()).isEqualTo(Map.of("providerName", "FAKE Nurse", "brandSnomedId", "123456"));
        assertThat(command.providerName()).isEqualTo("FAKE Nurse");
        assertThat(command.brand()).isEqualTo("123456");
    }

    @Test
    void shouldStoreAnEmptyField_butNothingForOneThatTheWindowDoesNotShow() {
        assertThat(stored(Map.of("comments", ""))).isEqualTo(Map.of("comments", ""));
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            FAKE-CHOSEN, FAKE-TYPED, FAKE-CHOSEN
            -1,          FAKE-TYPED, FAKE-TYPED
            0,           FAKE-TYPED, FAKE-TYPED
            ,            FAKE-TYPED, FAKE-TYPED
            """)
    void shouldStoreTheTypedLot_whenNoneWasChosen(String chosen, String typed, String stored) {
        Map<String, String> fields = chosen == null ? Map.of("lot", typed) : Map.of("lotItem", chosen, "lot", typed);

        PreventionCommand command = form(Map.of("demographic_no", "42")).toCommand(Forms.of(PreventionDetailsForm.class, fields));

        assertThat(command.lot()).isEqualTo(stored);
        assertThat(command.details()).isEqualTo(Map.of("lot", stored));
    }

    @ParameterizedTest
    @CsvSource({"0.5,ml,0.5 ml", "0.5,'',0.5", "'',ml,ml", "'','',''"})
    void shouldStoreTheUnit_behindTheDose(String dose, String unit, String stored) {
        assertThat(stored(Map.of("dose", dose, "doseUnit", unit))).isEqualTo(Map.of("dose", stored));
    }

    @ParameterizedTest
    @CsvSource({"'',", "null,", "100,100"})
    void shouldNameTheRecord_onlyIfTheWindowShowsOne(String sent, String record) {
        assertThat(form(Map.of("demographic_no", "42", "id", sent)).toDeletion().recordId()).isEqualTo(record);
    }

    @ParameterizedTest
    @CsvSource({"42,42", "'',", "null,", "-1,", "bad,"})
    void shouldNameThePatient_onlyIfTheNumberCanBeOne(String sent, String patient) {
        assertThat(form(Map.of("demographic_no", sent)).toDeletion().patient()).isEqualTo(patient);
    }

    /** A field that no form names would be lost without a word. The fields left out here only show or choose something. */
    @ParameterizedTest
    @CsvSource({"prevention/AddPreventionData.jsp,providerNo creator layoutType gender age cvcLot",
            "form/addRhInjection.jsp,reason_check reasonOtherText"})
    void shouldNameEveryField_thatAWindowSends(String page, String notStored) throws IOException {
        Set<String> named = Stream.of(PreventionForm.class, PreventionDetailsForm.class)
                .flatMap(form -> Stream.of(form.getRecordComponents())).map(RecordComponent::getName).collect(Collectors.toSet());
        named.addAll(List.of(notStored.split(" ")));
        String source = Files.readString(PAGES.resolve(page)).replaceAll("(?s)<%--.*?--%>", "").replaceAll("(?s)<%.*?%>", "")
                .replaceAll("(?s)<(?:carlos|fmt):\\w+ .*?/>", "");
        Set<String> sent = Pattern.compile("(?s)<(?:input|select|textarea)\\b[^>]*?\\sname=\"(\\w+)\"").matcher(source).results()
                .map(field -> field.group(1)).collect(Collectors.toCollection(TreeSet::new));

        assertThat(sent).contains("demographic_no", "prevention", "prevDate", "location", "lot");
        assertThat(named).containsAll(sent);
    }
}
