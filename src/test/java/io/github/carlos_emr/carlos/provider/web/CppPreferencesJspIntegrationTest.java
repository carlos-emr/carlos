/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.provider.service.ProviderSettingsPersister;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Opens the page, changes it and sends it, with the real page and its controller. */
@Tag("integration")
@Tag("provider")
@DisplayName("Preferences for the summary of the chart")
class CppPreferencesJspIntegrationTest {
    private static final StoredPreferences STORED = new StoredPreferences();

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/provider/cpp_preferences.jsp", "/WEB-INF/jsp/encounter/close.jsp")
                .bean(SecurityInfoManager.class, rights)
                .bean(OscarLogDao.class, mock(OscarLogDao.class))
                .controller(CppPreferencesController.class, 
                        () -> new CppPreferencesController(STORED.dao, new ProviderSettingsPersister(STORED.dao)))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void forgetPreferences() {
        STORED.values.clear();
    }

    private static Document open() throws Exception {
        return server.open("/provider/CppPreferences").render(_ -> { }).assertOk().document();
    }

    private static void save(Document page) throws Exception {
        assertThat(server.press(page.expectFirst("input[type=submit]")).render(_ -> { }).assertOk().document()
                .getElementById("closeEncounterPopup")).isNotNull();
    }

    /** What the page would send: the choice of every list, and the boxes that are ticked. */
    private static Map<String, String> shown(Document page) {
        Map<String, String> values = new HashMap<>();
        page.select("select").forEach(list -> values.put(list.attr("name"), list.expectFirst("option[selected]").val()));
        page.select("input[type=checkbox][checked]").forEach(box -> values.put(box.attr("name"), "on"));
        return values;
    }

    @Test
    void shouldShowEveryPartInItsPlace_beforeAnythingIsStored() throws Exception {
        Map<String, String> shown = shown(open());

        assertThat(shown).containsEntry("cpp.social_hx.position", "R1I1").containsEntry("cpp.medical_hx.position", "R1I2")
                .containsEntry("cpp.ongoing_concerns.position", "R2I1").containsEntry("cpp.reminders.position", "R2I2");
        assertThat(shown.entrySet().stream().filter(entry -> entry.getKey().endsWith(".display")))
                .hasSize(17).extracting(Map.Entry::getValue).containsOnly("SHOW");
        assertThat(shown).hasSize(4 + 17);
    }

    @Test
    void shouldKeepEveryChoice_whenThePageIsSavedAsItOpened() throws Exception {
        Document page = open();
        page.select("select").eachAttr("name").forEach(name -> STORED.values.put(name, ""));
        page.select("input[type=checkbox]").eachAttr("name").forEach(name -> STORED.values.put(name, "on"));
        STORED.values.put("cpp.reminders.position", "R1I1");
        Map<String, String> chosen = Map.copyOf(STORED.values);

        Document reopened = open();
        assertThat(shown(reopened)).isEqualTo(chosen);

        save(reopened);
        assertThat(STORED.values).containsAllEntriesOf(chosen);
    }

    @Test
    void shouldSwitchOff_whatIsNoLongerTicked() throws Exception {
        STORED.values.putAll(Map.of("cpp.pref.enable", "on", "cpp.allergy.severity", "on"));
        Document page = open();

        page.select("[name=cpp.allergy.severity]").removeAttr("checked");
        page.select("[name=cpp.allergies.display] option").removeAttr("selected").first().attr("selected", "selected");
        save(page);

        assertThat(STORED.values).containsEntry("cpp.pref.enable", "on").containsEntry("cpp.allergy.severity", "")
                .containsEntry("cpp.allergies.display", "").containsEntry("cpp.medications.display", "SHOW");
    }

    @Test
    void shouldLabelTheBoxes_inTheLanguageOfTheBrowser() throws Exception {
        Document page = server.open("/provider/CppPreferences").header("Accept-Language", "fr").render(_ -> { })
                .assertOk().document();

        assertThat(page.expectFirst("td:has(> [name=cpp.pref.enable])").ownText()).isEqualTo("Activer CPP eChart personnalis\u00e9");
    }
}
