/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.provider.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.test.web.FieldNames;
import java.nio.file.Path;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Renders the default diagnostic code of the Preferences page, which only an Ontario bill reads. */
@Tag("integration")
@Tag("provider")
@DisplayName("Default diagnostic code on the Preferences page")
class ProviderPreferenceDxCodeJspIntegrationTest {
    private static final String SINGLE_SETTING_ROUTE = "/provider/ViewProviderDefaultDxCode";
    private static final String BILL_REGION = "billregion";

    @TempDir
    static Path directory;
    private static ProviderPreferencePages pages;
    /** The raw billregion value before this class, null when the key was absent. */
    private static Object billRegionBefore;

    @BeforeAll
    static void openPages() throws Exception {
        billRegionBefore = CarlosProperties.getInstance().get(BILL_REGION);
        pages = new ProviderPreferencePages(directory);
        pages.preference.setDefaultDxCode("401");
    }

    @AfterAll
    static void closePages() throws Exception {
        try {
            if (pages != null) {
                pages.close();
            }
        } finally {
            if (billRegionBefore == null) {
                CarlosProperties.getInstance().remove(BILL_REGION);
            } else {
                CarlosProperties.getInstance().put(BILL_REGION, billRegionBefore);
            }
        }
    }

    @Test
    @DisplayName("neither page takes more characters than the column holds")
    void shouldTakeNoMoreThanTheColumnHolds_inOntario() throws Exception {
        billIn("ON");
        String longest = String.valueOf(ProviderPreference.DEFAULT_DX_CODE_MAX_LENGTH);

        Document page = pages.open();

        assertThat(page.select("form[name=UPDATEPRE] input[name=dxCode]").eachAttr("maxlength"))
                .containsExactly(longest);
        assertThat(page.select("#dxCode").val()).isEqualTo("401");
        assertThat(page.select("[data-bs-target=#dxSearchModal]")).hasSize(1);
        Document singlePage = pages.open(SINGLE_SETTING_ROUTE);
        assertThat(singlePage.select("input[name=dxCode]").eachAttr("maxlength"))
                .containsExactly(longest);
        assertThat(singlePage.select("#dxCode").val()).isEqualTo("401");
    }

    @Test
    @DisplayName("BC does not offer a default that no BC bill uses")
    void shouldNotOfferTheCode_inBritishColumbia() throws Exception {
        billIn("BC");

        Document page = pages.open();

        // Not posted either, so that a save leaves a stored code alone.
        assertThat(page.select("[name=dxCode], [data-bs-target=#dxSearchModal]")).isEmpty();
        assertThat(page.select("form[name=UPDATEPRE] input[name=cpp_single_line]")).as("the next setting").hasSize(1);
        assertThat(page.select("#dxSearchModal")).as("providerPreferences.js looks it up on load").hasSize(1);
    }

    @Test
    @DisplayName("the boxes for a new quick link have a name")
    void shouldNameTheQuickLinkBoxes_forAScreenReader() throws Exception {
        assertThat(FieldNames.of(pages.open(), "input[name=quickLinkName], input[name=quickLinkUrl]"))
                .containsExactly("Name", "URL");
    }

    private static void billIn(String province) {
        CarlosProperties.getInstance().setProperty(BILL_REGION, province);
    }
}
