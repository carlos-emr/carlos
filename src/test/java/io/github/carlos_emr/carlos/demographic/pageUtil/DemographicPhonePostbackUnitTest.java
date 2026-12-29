/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import java.io.StringWriter;
import java.util.List;
import java.util.Map;
import jakarta.servlet.jsp.PageContext;
import org.jsoup.Jsoup;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.owasp.csrfguard.CsrfGuard;
import org.springframework.mock.web.MockBodyContent;
import org.springframework.mock.web.MockJspWriter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;
import org.springframework.mock.web.MockHttpServletRequest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
class DemographicPhonePostbackUnitTest {
    @Test
    void shouldSeedEmptyIsoLists_andRestoreExplicitClears() {
        var request = new MockHttpServletRequest();
        request.setParameter("province", "CA-BC");
        request.setParameter("residentialProvince", "");
        request.setParameter("fNationCom", "77");
        var html = """
                <form id="updatedelete">
                <select name="province"></select><select name="residentialProvince"></select>
                <select name="fNationCom"><option value="77">Test community</option></select>
                </form>""";
        var result = Jsoup.parse(DemographicPhonePostback.restore(html, request, "updatedelete", "csrf", Map.of()));
        assertThat(result.select("[name=province]").attr("data-phone-postback")).isEqualTo("CA-BC");
        assertThat(result.select("[name=residentialProvince]").hasAttr("data-phone-postback")).isTrue();
        assertThat(result.select("[name=residentialProvince]").attr("data-phone-postback")).isEmpty();
        assertThat(result.select("[name=fNationCom]").attr("data-phone-postback")).isEqualTo("77");
    }

    @ParameterizedTest
    @CsvSource({"YES, YES, false", "YES, NO, true", "NO, YES, true"})
    void shouldKeepTheOriginalArchiveProgram_whenTheChartRemainsArchived(
            String stored, String submitted, boolean recomputeProgram) {
        var request = new MockHttpServletRequest();
        request.setParameter("paper_chart_archived", submitted);
        request.setParameter("paper_chart_archived_program", "posted");
        String html = """
                <form id="updatedelete">
                  <select name="paper_chart_archived">
                    <option value="YES" %s>Yes</option><option value="NO" %s>No</option>
                  </select>
                  <input type="hidden" name="paper_chart_archived_program" value="original">
                </form>""".formatted("YES".equals(stored) ? "selected" : "", "NO".equals(stored) ? "selected" : "");
        var result = Jsoup.parse(DemographicPhonePostback.restore(html, request, "updatedelete", "csrf", Map.of()));
        assertThat(result.select("option[selected]").val()).isEqualTo(submitted);
        assertThat(result.select("select").hasAttr("data-phone-postback")).isEqualTo(recomputeProgram);
        assertThat(result.select("[name=paper_chart_archived_program]").val()).isEqualTo("original");
    }

    @Test
    void shouldKeepAStatusTheUserAdded_whenTheListDoesNotOfferIt() {
        var request = new MockHttpServletRequest();
        request.setParameter("patient_status", "FAKE \"<b>new");
        request.setParameter("province", "CA-BC");
        request.setParameter("roster_status", "RO");
        request.setParameter("sex", "");
        String html = """
                <form id="adddemographic">
                <select name="patient_status"><option value="AC" selected>Active</option></select>
                <select name="roster_status"><option value="RO">Rostered</option></select>
                <select name="sex"><option value="F" selected>F</option></select>
                <select name="province"></select>
                </form>""";
        var result = Jsoup.parse(DemographicPhonePostback.restore(html, request, "adddemographic", "csrf", Map.of()));
        assertThat(result.select("[name=patient_status] option[selected]").eachAttr("value"))
                .containsExactly("FAKE \"<b>new");
        assertThat(result.select("[name=patient_status] option[selected]").text()).isEqualTo("FAKE \"<b>new");
        assertThat(result.select("[name=patient_status] option")).hasSize(2);
        assertThat(result.select("[name=roster_status] option, [name=sex] option")).hasSize(2);
        // The page's script fills this list itself.
        assertThat(result.select("[name=province] option")).isEmpty();
    }

    @org.junit.jupiter.api.Test
    void shouldRestoreOnlySingleClearFlagsForRenderedConsentGroups() {
        var request = new MockHttpServletRequest();
        request.setParameter("deleteConsent_alpha", "1");
        request.setParameter("deleteConsent_beta", "1", "1");
        request.setParameter("deleteConsent_gamma", "1");
        request.setParameter("deleteConsent_disabled", "1");
        request.setParameter("deleteConsent_bad", "2");
        request.setParameter("deleteConsent_unrelated", "1");
        request.setParameter("deleteConsent_", "1");
        String html = """
                <form id="updatedelete">
                  <input type="radio" name="alpha" checked>
                  <input type="hidden" name="deleteConsent_alpha" id="deleteConsent_alpha" value="0">
                  <input type="radio" name="beta">
                  <input type="hidden" name="deleteConsent_beta" id="deleteConsent_beta" value="0">
                  <input type="hidden" name="deleteConsent_gamma" id="deleteConsent_gamma" value="0">
                  <input type="radio" name="disabled" disabled>
                  <input type="hidden" name="deleteConsent_disabled" id="deleteConsent_disabled" value="0">
                  <input type="radio" name="bad">
                  <input type="hidden" name="deleteConsent_bad" id="deleteConsent_bad" value="0">
                  <input type="radio" name="unrelated">
                  <input type="hidden" name="deleteConsent_unrelated" id="wrong" value="0">
                  <input type="hidden" name="deleteConsent_" id="deleteConsent_" value="0">
                </form>
                """;
        var result = org.jsoup.Jsoup.parse(DemographicPhonePostback.restore(html, request, "updatedelete", "csrf", Map.of()));
        assertThat(result.select("#deleteConsent_alpha").val()).isEqualTo("1");
        assertThat(result.select("#deleteConsent_beta").val()).isEqualTo("0");
        assertThat(result.select("#deleteConsent_gamma").val()).isEqualTo("0");
        assertThat(result.select("input[type=hidden][value=1]")).hasSize(1);
    }

    @Test
    void shouldRenderTheOriginalEditors_whenTheBrowserCannotKeepAutocompleteOffFields() {
        // Forwards, not redirects: the editor finds the refused entries in the same request.
        assertThat(PageRoutes.of("/demographic/DemographicUpdate").outcomes())
                .containsEntry("phoneError", "forward:/demographic/DemographicEdit");
        assertThat(PageRoutes.of("/demographic/DemographicAddRecord").outcomes())
                .containsEntry("phoneError", "forward:/demographic/DemographicAdd")
                .containsEntry("duplicate", "forward:/demographic/DemographicAdd")
                .containsEntry("validationError", "forward:/demographic/DemographicAdd");
        for (String editor : List.of("/demographic/DemographicEdit", "/demographic/DemographicAdd")) {
            assertThat(PageRoutes.of(editor).page("phonePostback")).isEqualTo("/WEB-INF/jsp/demographic/phonePostback.jsp");
        }
    }
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRenderOnlyTheServerSelectedEditorAndEscapeItsRestoredControls(boolean edit) throws Exception {
        String id = edit ? "updatedelete" : "adddemographic";
        String editor = edit ? "edit" : "add";
        String markup = "<html><body><form id='" + id + "'><input name='phone'>"
                + "<input type='hidden' name='csrf' value='fresh'></form></body></html>";
        String submitted = "\"><img src=x>";
        var request = new MockHttpServletRequest();
        request.setAttribute("patientPhoneEdit", edit);
        request.setAttribute("phoneMessagesByInput", Map.of("phone", "<script>message</script>"));
        request.setParameter("patientPhoneEdit", Boolean.toString(!edit));
        request.setParameter("renderedEditor", "<script>submitted page</script>");
        request.setParameter("phone", submitted);
        request.setParameter("csrf", "submitted-token");

        var output = new StringWriter();
        var page = mock(PageContext.class);
        when(page.getRequest()).thenReturn(request);
        when(page.pushBody()).thenReturn(new MockBodyContent(markup, output));
        when(page.getOut()).thenReturn(new MockJspWriter(output));
        var tag = new DemographicPhonePostback();
        tag.setJspContext(page);
        try (var csrf = mockStatic(CsrfGuard.class)) {
            var guard = mock(CsrfGuard.class);
            csrf.when(CsrfGuard::getInstance).thenReturn(guard);
            when(guard.getTokenName()).thenReturn("csrf");
            tag.doTag();
        }

        verify(page).include("/WEB-INF/jsp/demographic/" + editor + ".jsp", false);
        verify(page).popBody();
        var doc = Jsoup.parse(output.toString());
        assertThat(doc.selectFirst("form").id()).isEqualTo(id);
        assertThat(doc.selectFirst("[name=phone]").val()).isEqualTo(submitted);
        assertThat(doc.selectFirst("[name=csrf]").val()).isEqualTo("fresh");
        assertThat(doc.selectFirst("[role=alert]").text()).isEqualTo("<script>message</script>");
        assertThat(doc.select("img,script")).isEmpty();
    }

    @Test
    void shouldKeepServerOwnedAndSensitiveControlsAsRendered_onARefusal() {
        String html = """
                <form id="adddemographic"><input name="displayId" readonly value="rendered">
                <input name="demographic_no" value="31"><input type="hidden" name="demographicVersion" value="original">
                <input type="hidden" name="carlosFormSubmission" value="claim">
                <input type="hidden" name="homePhoneBinding" value="lab">
                <input type="password" name="credential"><input type="file" name="upload">
                <input type="hidden" name="tokenName" value="fresh-token"></form>
                """;
        var request = new MockHttpServletRequest();
        for (String name : new String[]{"displayId", "demographic_no", "demographicVersion", "carlosFormSubmission",
                "homePhoneBinding", "credential", "upload", "tokenName"}) request.setParameter(name, "alternate");
        String restored = DemographicPhonePostback.restore(html, request, "adddemographic", "tokenName", Map.of());
        assertThat(restored).isEqualTo(html);
    }

    @Test
    void shouldRestoreOnlyTheRenderedPatientControls_whenTheRequestCarriesMarkupAndOtherFormParameters() {
        String html = """
                <html><body><script>const unchanged = '</html>';</script><form id="elsewhere">
                <input name="city" value="elsewhere"></form><form id="updatedelete" autocomplete="off">
                <input name="city" value="stored"><input name="phone"><textarea name="phoneComment">stored</textarea>
                <input type="hidden" name="CSRF-TOKEN" value="fresh"><input name="phone2" value="kept" disabled>
                <input type="hidden" name="foreignVersion" value="rendered"><select name="province"><option selected>BC</option><option>ON</option></select>
                <input type="checkbox" name="newsletter" checked><div id="editDemographic" style="display:none"></div>
                </form></body></html>
                """;
        var request = new MockHttpServletRequest();
        request.setParameter("city", "new city");
        request.setParameter("province", "ON");
        request.setParameter("phone", "\"><img src=x>");
        request.setParameter("phone2", "changed");
        request.setParameter("phoneComment", "</textarea><script>bad()</script>");
        request.setParameter("CSRF-TOKEN", "posted");
        request.setParameter("foreignName", "foreign");
        request.setParameter("foreignVersion", "posted");
        String restored = DemographicPhonePostback.restore(html, request, "updatedelete", "CSRF-TOKEN",
                Map.of("phone", "Please correct this <number>"));
        var page = Jsoup.parse(restored);
        assertThat(page.selectFirst("#updatedelete [name=city]").val()).isEqualTo("new city");
        assertThat(page.selectFirst("#elsewhere [name=city]").val()).isEqualTo("elsewhere");
        assertThat(page.selectFirst("[name=phone]").val()).isEqualTo(request.getParameter("phone"));
        assertThat(page.selectFirst("[name=phoneComment]").val()).isEqualTo(request.getParameter("phoneComment"));
        assertThat(page.selectFirst("[name=phone2]").val()).isEqualTo("kept");
        assertThat(page.selectFirst("[name=foreignVersion]").val()).isEqualTo("rendered");
        assertThat(page.selectFirst("[name=CSRF-TOKEN]").val()).isEqualTo("fresh");
        assertThat(page.selectFirst("[role=alert]").text()).isEqualTo("Please correct this <number>");
        assertThat(page.select("[name=province] option[selected]").eachText()).containsExactly("ON");
        assertThat(page.selectFirst("[name=newsletter]").hasAttr("checked")).isFalse();
        assertThat(page.selectFirst("#editDemographic").attr("style")).contains("display:table");
        assertThat(page.select("img,[name=foreignName]")).isEmpty();
        assertThat(page.select("script")).hasSize(1);
        assertThat(restored).contains("<script>const unchanged = '</html>';</script>");
    }
    @Test
    void shouldShowPreferenceConflict_nextToTheSubmittedChoice() {
        String html = "<form id='updatedelete'><input type='checkbox' name='workPreferred'></form>";
        var request = new MockHttpServletRequest();
        request.setParameter("workPreferred", "on");
        var restored = Jsoup.parse(DemographicPhonePostback.restore(html, request, "updatedelete",
                "CSRF-TOKEN", Map.of("phone_preference", "Conflicting chart field")));
        assertThat(restored.selectFirst("input[name=workPreferred]").attr("aria-invalid")).isEqualTo("true");
        assertThat(restored.selectFirst("[role=alert]").text()).isEqualTo("Conflicting chart field");
    }

    @Test
    void shouldRetainAnExistingPreference_whenAPartialOrOlderPostDidNotSubmitIt() {
        String html = """
                <form id="updatedelete"><input name="phone"><input type="checkbox" name="homePreferred" checked>
                <input name="phone2"><input type="checkbox" name="workPreferred">
                <input type="hidden" name="phonePreferenceControls" value="true"></form>
                """;
        var request = new MockHttpServletRequest();
        request.setParameter("phone2", "oops");
        for (boolean currentForm : java.util.List.of(false, true)) {
            request.removeParameter("phone");
            if (currentForm) request.setParameter("phonePreferenceControls", "true");
            else request.setParameter("phone", "604-555-0123");
            var doc = Jsoup.parse(DemographicPhonePostback.restore(html, request, "updatedelete",
                    "csrf", Map.of("phone2", "Invalid number")));
            assertThat(doc.selectFirst("[name=homePreferred]").hasAttr("checked")).isTrue();
        }
        request.setParameter("phone", "604-555-0123");
        var cleared = Jsoup.parse(DemographicPhonePostback.restore(html, request, "updatedelete",
                "csrf", Map.of("phone2", "Invalid number")));
        assertThat(cleared.selectFirst("[name=homePreferred]").hasAttr("checked")).isFalse();
    }

    @Test
    void shouldShowThePreferenceConflict_whenAStarWasSubmittedWithoutATick() {
        String html = """
                <form id="updatedelete"><input name="phone"><input type="checkbox" name="homePreferred">
                <input name="phone2"><input type="checkbox" name="workPreferred"></form>
                """;
        var request = new MockHttpServletRequest();
        request.setParameter("phone2", "604-555-0123*");
        var doc = Jsoup.parse(DemographicPhonePostback.restore(html, request, "updatedelete",
                "csrf", Map.of("phone_preference", "Conflicting chart field")));
        assertThat(doc.select("[role=alert]").eachText()).containsExactly("Conflicting chart field");
        assertThat(doc.selectFirst("[name=phone2]").val()).isEqualTo("604-555-0123*");
    }
}
