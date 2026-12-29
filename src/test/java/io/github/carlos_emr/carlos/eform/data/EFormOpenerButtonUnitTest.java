/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.eform.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.eform.EFormOpenerLinks;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/**
 * An {@code oscarOPEN} button opens another eForm from the one being filled in. Saving records
 * which copy the button opened ({@link EForm#setOpenerValues}); showing the form writes the
 * button's {@code onclick} ({@link EForm#setOscarOPEN}). Both still edit the form's text in place,
 * after {@link EForm#setValues} has finished with the parsed document (issue #6988), so these
 * cases pin where they write.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("eform")
@DisplayName("eForm oscarOPEN buttons")
class EFormOpenerButtonUnitTest extends CarlosUnitTestBase {

    private static final String ADD = "/carlos/eform/efmformadd_data";
    private static final String SHOW = "/carlos/eform/efmshowform_data";
    private static final String NEW_COPY = "window.open('" + ADD
            + "?fid=12&demographic_no=101&appointment=0&eform_link=999998_101_13_openReferral');";

    private final MockHttpSession session = new MockHttpSession();

    @BeforeEach
    void registerDependencies() {
        registerMock(NioFileManager.class, mock(NioFileManager.class));
        EFormDao forms = mock(EFormDao.class);
        when(forms.findMaxIdForActiveForm("FAKE Referral")).thenReturn(12);
        when(forms.findMaxIdForActiveForm("FAKE Retired form")).thenReturn(null);
        registerMock(EFormDao.class, forms);
    }

    @Test
    @DisplayName("should give a button without an onclick the link that opens its eForm")
    void shouldWriteTheOnclick_whenTheButtonHasNone() {
        EForm form = formOf("<input type=\"button\" name=\"openReferral\" oscarOPEN=\"FAKE Referral\" value=\"Referral\" />"
                + "<input type=\"text\" name=\"after\" value=\"kept\" />");

        form.setOscarOPEN(ADD, session, "999998");

        assertThat(button(form).attr("onclick")).isEqualTo(NEW_COPY);
        assertThat(button(form).attr("value")).isEqualTo("Referral");
        assertThat(Jsoup.parse(form.getFormHtml()).selectFirst("input[name=after]").attr("value")).isEqualTo("kept");
        assertThat(EFormOpenerLinks.wasIssued(session, "999998_101_13_openReferral", "999998", "101", "12")).isTrue();
    }

    @Test
    @DisplayName("should add the link after the script a button already runs")
    void shouldAppendToTheOnclick_whenTheButtonHasItsOwn() {
        EForm form = formOf("<input type=\"button\" name=\"openReferral\" oscarOPEN=\"FAKE Referral\""
                + " onclick=\"markOpened(this)\" value=\"Referral\" />");

        form.setOscarOPEN(ADD, session, "999998");

        assertThat(button(form).attr("onclick")).isEqualTo("markOpened(this) ;" + NEW_COPY);
    }

    @Test
    @DisplayName("should say so in the button when the eForm it names does not exist")
    void shouldAlert_whenTheNamedFormDoesNotExist() {
        EForm form = formOf("<input type=\"button\" name=\"openReferral\" oscarOPEN=\"FAKE Retired form\" />");

        form.setOscarOPEN(ADD, session, "999998");

        assertThat(button(form).attr("onclick")).isEqualTo("alert('Eform does not exist [FAKE Retired form]');");
    }

    @Test
    @DisplayName("should record the copy a button opened, and open that copy when the saved form is shown")
    void shouldRecordAndReopenTheLinkedCopy_whenTheFormIsSaved() {
        EForm form = formOf("<input type=\"button\" name=\"openReferral\" oscarOPEN=\"FAKE Referral\" value=\"Referral\" />"
                + "<input type=\"button\" name=\"openOther\" oscarOPEN=\"FAKE Referral\" />"
                + "<input type=\"text\" name=\"notAButton\" />");

        form.setOpenerValues(list("openReferral", "openOther", "notAButton"), list("77", "", "88"));

        assertThat(button(form).attr("link$eform")).isEqualTo("77");
        Element untouched = Jsoup.parse(form.getFormHtml()).selectFirst("input[name=openOther]");
        assertThat(untouched.hasAttr("link$eform")).as("a button that opened nothing").isFalse();
        assertThat(Jsoup.parse(form.getFormHtml()).selectFirst("input[name=notAButton]").hasAttr("link$eform")).isFalse();

        form.setOscarOPEN(SHOW, session, "999998");

        assertThat(button(form).attr("onclick")).isEqualTo("window.open('" + SHOW
                + "?fdid=77&appointment=0&eform_link=999998_101_13_openReferral');");
    }

    @Test
    @DisplayName("should replace the copy a button linked to before")
    void shouldReplaceTheLinkedCopy_whenTheButtonOpenedAnother() {
        EForm form = formOf("<input type=\"button\" name=\"openReferral\" oscarOPEN=\"FAKE Referral\" link$eform=\"55\" />");

        form.setOpenerValues(list("openReferral"), list("77"));

        assertThat(button(form).attr("link$eform")).isEqualTo("77");
        assertThat(form.getFormHtml()).doesNotContain("55");
    }

    /**
     * A save writes the submitted values and then the copies its buttons opened. The values go
     * into the parsed form and the link into the form's text, so the parsed form has to be text
     * again before the link is written: otherwise the next read of the form writes the parsed
     * form over the link, or the link is written into text that has no values yet.
     */
    @Test
    @DisplayName("should keep the submitted values and the linked copy when a save writes one after the other")
    void shouldKeepSubmittedValuesAndTheLinkedCopy_whenBothAreWrittenInOneSave() {
        EForm form = formOf("<input type=\"button\" name=\"openReferral\" oscarOPEN=\"FAKE Referral\" value=\"Referral\" />"
                + "<input type=\"text\" name=\"reason\" value=\"\" />"
                + "<textarea name=\"plan\"></textarea>");

        form.setValues(list("reason", "plan"), list("FAKE follow-up", "FAKE plan text"));
        form.setOpenerValues(list("openReferral"), list("77"));

        var saved = Jsoup.parse(form.getFormHtml());
        assertThat(saved.selectFirst("input[name=reason]").attr("value")).isEqualTo("FAKE follow-up");
        assertThat(saved.selectFirst("textarea[name=plan]").text()).isEqualTo("FAKE plan text");
        assertThat(saved.selectFirst("input[name=openReferral]").attr("link$eform")).isEqualTo("77");
        // And the saved form still opens that copy.
        form.setOscarOPEN(SHOW, session, "999998");
        assertThat(button(form).attr("onclick")).isEqualTo("window.open('" + SHOW
                + "?fdid=77&appointment=0&eform_link=999998_101_13_openReferral');");
        assertThat(Jsoup.parse(form.getFormHtml()).selectFirst("input[name=reason]").attr("value")).isEqualTo("FAKE follow-up");
    }

    private static Element button(EForm form) {
        return Jsoup.parse(form.getFormHtml()).selectFirst("input[name=openReferral]");
    }

    private static EForm formOf(String controls) {
        EForm form = new EForm();
        form.setFid("13");
        form.setDemographicNo("101");
        form.setAppointmentNo("0");
        form.setFormHtml("<html><head><title>FAKE form</title></head><body><form method=\"post\">"
                + controls + "</form></body></html>");
        return form;
    }

    private static ArrayList<String> list(String... values) {
        return new ArrayList<>(List.of(values));
    }
}
