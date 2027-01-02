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
package io.github.carlos_emr.carlos.demographic;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@DisplayName("First Nations demographic JSP regression tests")
@Tag("unit")
@Tag("demographic")
class ManageFirstNationsModuleAssetRegressionTest {

    private static final Path MANAGE_FIRST_NATIONS_MODULE_JSP =
            Path.of("src/main/webapp/WEB-INF/jsp/demographic/manageFirstNationsModule.jsp");

    @Test
    @DisplayName("should HTML-attribute encode stored demographic extension values")
    void shouldEncodeStoredValuesForHtmlAttributes_whenRenderingManageFirstNationsModule() throws IOException {
        String jsp = Files.readString(MANAGE_FIRST_NATIONS_MODULE_JSP, StandardCharsets.UTF_8);

        // statusNum reaches the page twice -- the visible input and the hidden
        // statusNumOrig -- and AssertJ's contains() is satisfied by either one.
        // Pin the count so the hidden sink cannot quietly regress to raw EL
        // while the visible one keeps this assertion green.
        assertThat(countOccurrences(jsp, "value=\"${carlos:forHtmlAttribute(firstNations.demoExt['statusNum'])}\""))
                .as("both full and band-only layouts must attribute-encode statusNum and statusNumOrig")
                .isEqualTo(4);
        assertThat(countOccurrences(jsp, "value=\"${carlos:forHtmlAttribute(firstNations.demoExt['ethnicity'])}\""))
                .as("both full and band-only layouts must attribute-encode hidden ethnicityOrig")
                .isEqualTo(2);

        assertThat(jsp)
                .contains("value=\"${carlos:forHtmlAttribute(firstNations.demoExt['statusNum'])}\"")
                .contains("value=\"${carlos:forHtmlAttribute(firstNationCommunity.value)}\"")
                .contains("<carlos:encode value=\"${firstNationCommunity.label}\"/>")
                .contains("value=\"${carlos:forHtmlAttribute(firstNations.demoExt['fNationFamilyNumber'])}\"")
                .contains("value=\"${carlos:forHtmlAttribute(firstNations.demoExt['fNationFamilyPosition'])}\"")
                .contains("value=\"${carlos:forHtmlAttribute(firstNations.demoExt['ethnicity'])}\"")
                .doesNotContain("value=\"${ demoExt[\"statusNum\"] }\"")
                .doesNotContain("value=\"${demoExt[\"statusNum\"]}\"")
                .doesNotContain("value=\"${firstNationCommunity.value}\"")
                .doesNotContain("value=\"${ demoExt[\"fNationFamilyNumber\"] }\"")
                .doesNotContain("value=\"${demoExt[\"fNationFamilyNumber\"]}\"")
                .doesNotContain("value=\"${ demoExt[\"fNationFamilyPosition\"] }\"")
                .doesNotContain("value=\"${demoExt[\"fNationFamilyPosition\"]}\"")
                .doesNotContain("value=\"${ demoExt[\"ethnicity\"] }\"")
                .doesNotContain("value=\"${demoExt[\"ethnicity\"]}\"")
                .doesNotMatch("(?s).*<%(?![-@]).*");
    }

    /**
     * The selected-option comparisons must never read the raw stored value.
     *
     * <p>EL coerces both sides of {@code eq 12} to {@code Long}, so a
     * demographicExt ethnicity that is not a number threw {@code ELException}
     * and returned 500 for the whole master record — reachable through the same
     * untrusted field the encoding above protects. {@link
     * io.github.carlos_emr.carlos.demographic.pageUtil.FirstNationsModuleViewModelAssembler}
     * normalizes the value once into {@code firstNations.ethnicityCode} instead.
     */
    @Test
    @DisplayName("should compare the normalized ethnicity code rather than the raw stored value")
    void shouldCompareNormalizedEthnicityCode_whenSelectingFirstNationStatus() throws IOException {
        String jsp = Files.readString(MANAGE_FIRST_NATIONS_MODULE_JSP, StandardCharsets.UTF_8);

        assertThat(jsp)
                .contains("${firstNations.ethnicityCode eq 12 ? ' selected' : ''}")
                .doesNotContain("${ demoExt['ethnicity'] eq")
                .doesNotContain("${demoExt['ethnicity'] eq")
                .doesNotContain("firstNations.demoExt['ethnicity'] eq");
    }

    /**
     * The community control is optional markup, so its script must treat it as such.
     *
     * <p>{@code #fNationCom} is rendered only when {@code showBandNumberOnly} is
     * off. An unguarded {@code addEventListener} on the resulting null threw a
     * TypeError out of the page's DOMContentLoaded handler in exactly the
     * configuration the element is absent in, taking every listener registered
     * after it down with it.
     */
    @Test
    @DisplayName("should guard the optional community control before using it")
    void shouldGuardOptionalCommunityControl_whenShowBandNumberOnlyHidesIt() throws IOException {
        String jsp = Files.readString(MANAGE_FIRST_NATIONS_MODULE_JSP, StandardCharsets.UTF_8);
        assertThat(jsp).contains("/js/demographic/first-nations.js");
        jsp += Files.readString(Path.of("src/main/webapp/js/demographic/first-nations.js"));

        assertThat(jsp)
                .contains("if (communitySelect) {")
                .contains("if (communityField && !communityField.value) {")
                .doesNotContain("document.getElementById('fNationCom').addEventListener(")
                .doesNotContain("if (!document.getElementById('fNationCom').value) {");
    }

    /**
     * The blank {@code --} community option makes an empty community a deliberate choice.
     *
     * <p>Before that option existed the select could never be empty, so the status-number
     * auto-fill's empty-community guard was dead code. With it, choosing {@code --} and then
     * entering or editing a 10-digit status number would silently write the band prefix back
     * into the community. The auto-fill must still fill a never-set community, but must honour
     * an explicit clear made through the select.
     */
    @Test
    @DisplayName("should not auto-fill a community the user deliberately cleared")
    void shouldPreserveDeliberateCommunityClear_whenStatusNumberAutoFills() throws IOException {
        String jsp = Files.readString(MANAGE_FIRST_NATIONS_MODULE_JSP, StandardCharsets.UTF_8);
        assertThat(jsp).contains("/js/demographic/first-nations.js");
        jsp += Files.readString(Path.of("src/main/webapp/js/demographic/first-nations.js"));

        assertThat(jsp)
                .contains("<option value=\"\">--</option>")
                .contains("var communityClearedByUser = !!(savedCommunity && !savedCommunity.value")
                .contains("savedStatusNumber.value.length == 10")
                .contains("communityClearedByUser = !communitySelect.value;");

        int guard = jsp.indexOf("if (communityField && !communityField.value) {");
        int clearCheck = jsp.indexOf("if (!communityClearedByUser) {", guard);
        int fill = jsp.indexOf("communityField.value = band;", guard);
        assertThat(guard).as("empty-community guard").isGreaterThanOrEqualTo(0);
        assertThat(clearCheck).as("deliberate-clear check inside the auto-fill guard").isGreaterThan(guard);
        assertThat(fill).as("band auto-fill only after the deliberate-clear check").isGreaterThan(clearCheck);
        assertThat(countOccurrences(jsp, "communityField.value = band;"))
                .as("no second, unguarded band auto-fill").isEqualTo(1);
    }

    private static int countOccurrences(String haystack, String needle) {
        int count = 0;
        for (int at = haystack.indexOf(needle); at >= 0; at = haystack.indexOf(needle, at + needle.length())) {
            count++;
        }
        return count;
    }
}
