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
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;
import org.springframework.mock.web.MockHttpServletRequest;
import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
class DemographicPhonePostbackUnitTest {
    @Test
    void shouldRenderTheOriginalEditors_whenTheBrowserCannotKeepAutocompleteOffFields() throws Exception {
        String mappings = Files.readString(Path.of("src/main/webapp/WEB-INF/classes/struts-demographic.xml"));
        assertThat(mappings).contains("name=\"phoneError\" type=\"chain\">demographic/DemographicEdit",
                "name=\"phoneError\" type=\"chain\">demographic/DemographicAdd");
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
        assertThat(restored).contains("<script>const unchanged = '</html>';</script>");
    }
}
