/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.form;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Properties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

@DisplayName("Ticks that were taken away on the page of a form (COR-125)")
@Tag("unit")
@Tag("form")
class ShownTicksUnitTest {
    private static final String TICK = "checked='checked'";
    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/form/formname");
    private final Properties lastRecord = new Properties();

    private void shown(String names) {
        request.setParameter("carlosShownTicks", names);
        ShownTicks.clearAbsent(lastRecord, request);
    }

    @Test
    void shouldRemoveATick_whenThePageShowedItEmpty() {
        lastRecord.setProperty("ar2_hivNo", TICK);
        lastRecord.setProperty("ar2_hivYes", TICK);
        request.setParameter("ar2_hivYes", "on");

        shown("ar2_hivNo,ar2_hivYes");

        assertThat(lastRecord).containsOnlyKeys("ar2_hivYes");
    }

    @Test
    void shouldKeepBothAnswers_whenBothAreStillTicked() {
        lastRecord.setProperty("ar2_hivNo", TICK);
        lastRecord.setProperty("ar2_hivYes", TICK);
        request.setParameter("ar2_hivNo", "on");
        request.setParameter("ar2_hivYes", "on");

        shown("ar2_hivNo,ar2_hivYes");

        assertThat(lastRecord).containsOnlyKeys("ar2_hivNo", "ar2_hivYes");
    }

    @Test
    void shouldKeepAnAnswer_whenThePageDidNotShowIt() {
        lastRecord.setProperty("pg2_other", TICK);
        lastRecord.setProperty("ar2_text", "FAKE note");

        shown("ar2_hivNo");

        assertThat(lastRecord).containsOnlyKeys("pg2_other", "ar2_text");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", ",", ",,,", " "})
    void shouldRemoveNothing_whenThePageDoesNotSayWhatItShowed(String names) {
        lastRecord.setProperty("ar2_hivNo", TICK);
        if (names != null) request.setParameter("carlosShownTicks", names);

        ShownTicks.clearAbsent(lastRecord, request);

        assertThat(lastRecord).containsOnlyKeys("ar2_hivNo");
    }

    @ParameterizedTest
    @ValueSource(strings = {"demographic_no", "DEMOGRAPHIC_NO", "provider_no", "ID", "id", "formCreated", "formEdited", "formId", "form_class",
            "form_link", "c_lastVisited", "commonField", "demographicNo", "providerNo", "provNo", "appointmentNo", "submit"})
    void shouldKeepTheIdentityOfTheRecord_whenItIsNamedAsATick(String name) {
        lastRecord.setProperty(name, "1");

        shown(name);

        assertThat(lastRecord).containsEntry(name, "1");
    }

    @ParameterizedTest
    @ValueSource(strings = {" ar2_hivNo", "ar2.hivNo", "ar2_hivNo;", "ar2-hivNo", "é"})
    void shouldIgnoreAName_withOtherCharacters(String name) {
        lastRecord.setProperty(name, TICK);
        lastRecord.setProperty(name.strip(), TICK);

        shown(name);

        assertThat(lastRecord).containsKeys(name, name.strip());
    }

    @Test
    void shouldLeaveTheRecordAlone_whenANameIsNoAnswerOfIt() {
        lastRecord.setProperty("ar2_hivNo", TICK);

        shown("ar2_unknown");

        assertThat(lastRecord).containsOnlyKeys("ar2_hivNo");
    }
}
