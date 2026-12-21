/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.SELF;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.settings;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.carlos.schedule.workspace.ScheduleShortcutComposer.Context;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleShortcutComposer.Shortcut;

/**
 * The legacy schedule's keyboard shortcuts as the Schedule Workspace carries them (#7452): the keys
 * come from the message bundles, the addresses and window sizes from the legacy day and month pages.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("schedule")
@DisplayName("ScheduleShortcutComposer")
class ScheduleShortcutComposerUnitTest {

    private static final String HELP = "https://FAKE-help.example/";

    private static List<Shortcut> compose(ScheduleWorkspaceSettings workspace, String resources) {
        return ScheduleShortcutComposer.compose(ScheduleMessages.of(Locale.ENGLISH),
                new Context("/carlos", SELF, "FAKE-First FAKE-Doctor", workspace, resources));
    }

    private static Map<String, Shortcut> byKind(List<Shortcut> shortcuts) {
        return shortcuts.stream().collect(Collectors.toMap(Shortcut::kind, Function.identity()));
    }

    @Test
    @DisplayName("every legacy shortcut is there, in the legacy handler's order, with the bundle's keys")
    void shouldComposeEveryLegacyShortcut_inLegacyOrder() {
        List<Shortcut> shortcuts = compose(settings().build(), HELP);

        assertThat(shortcuts).extracting(Shortcut::kind).containsExactly("admin", "calendar", "edoc", "resources",
                "help", "tickler", "lab", "msg", "month", "con", "report", "pref", "search", "today", "viewall",
                "workflow", "billing", "logout");
        assertThat(shortcuts).extracting(Shortcut::keyCode).containsExactly(65, 67, 68, 69, 72, 73, 76, 77, 78, 79,
                82, 80, 83, 84, 86, 87, 66, 81);
    }

    @Test
    @DisplayName("the addresses and window sizes are the legacy pages' own")
    void shouldUseLegacyAddressesAndSizes_forEachShortcut() {
        Map<String, Shortcut> shortcuts = byKind(compose(settings().hours(7, 19).everyMin(10).group("FAKE Group")
                .build(), HELP));

        assertThat(shortcuts.get("admin")).isEqualTo(new Shortcut("admin", 65, "/carlos/administration", null, null,
                false));
        assertThat(shortcuts.get("edoc")).isEqualTo(new Shortcut("edoc", 68,
                "/carlos/documentManager/ViewDocumentReport?function=providers&functionid=" + SELF, 800, 1200,
                false));
        assertThat(shortcuts.get("resources")).isEqualTo(new Shortcut("resources", 69, HELP, 550, 687, false));
        assertThat(shortcuts.get("help")).isEqualTo(new Shortcut("help", 72, HELP, 600, 750, false));
        assertThat(shortcuts.get("tickler")).isEqualTo(new Shortcut("tickler", 73, "/carlos/tickler/ViewTicklerMain",
                800, 1200, false));
        assertThat(shortcuts.get("lab").url()).isEqualTo("/carlos/web/inboxhub/Inboxhub?method=displayInboxForm");
        assertThat(shortcuts.get("msg").url()).isEqualTo("/carlos/messenger/DisplayMessages?providerNo=" + SELF
                + "&userName=FAKE-First+FAKE-Doctor");
        assertThat(shortcuts.get("con").url()).isEqualTo("/carlos/encounter/IncomingConsultation?providerNo=" + SELF
                + "&userName=FAKE-First+FAKE-Doctor");
        assertThat(shortcuts.get("report").url()).isEqualTo("/carlos/report/ViewReportindex");
        assertThat(shortcuts.get("pref")).isEqualTo(new Shortcut("pref", 80,
                "/carlos/provider/ViewProviderPreference?provider_no=" + SELF
                        + "&start_hour=7&end_hour=19&every_min=10&mygroup_no=FAKE+Group", 715, 680, false));
        assertThat(shortcuts.get("search")).isEqualTo(new Shortcut("search", 83, "/carlos/demographic/ViewSearch",
                550, 687, false));
        assertThat(shortcuts.get("workflow").url()).isEqualTo("/carlos/oscarWorkflow/WorkFlowList");
        assertThat(shortcuts.get("billing")).isEqualTo(new Shortcut("billing", 66,
                "/carlos/billing/CA/ON/ViewBillingReportCenter?displaymode=billreport&providerview=" + SELF, 600,
                1024, true));
        assertThat(List.of("calendar", "month", "today", "viewall", "logout")).allSatisfy(kind -> {
            assertThat(shortcuts.get(kind).url()).isNull();
            assertThat(shortcuts.get(kind).height()).isNull();
            assertThat(shortcuts.get(kind).monthOnly()).isFalse();
        });
    }

    @Test
    @DisplayName("Resources and Help are left out when the clinic has no resource address")
    void shouldLeaveOutResourcesAndHelp_whenNoResourceAddress() {
        assertThat(compose(settings().build(), "")).extracting(Shortcut::kind).doesNotContain("resources", "help");
        assertThat(compose(settings().build(), "   ")).extracting(Shortcut::kind)
                .doesNotContain("resources", "help");
        assertThat(compose(settings().build(), null)).extracting(Shortcut::kind)
                .doesNotContain("resources", "help");
    }

    @ParameterizedTest(name = "bill region [{0}]")
    @CsvSource(nullValues = "null", value = {"null", "''", "O", "ONT", "O/", "../x"})
    @DisplayName("Billing is left out when the bill region is not two letters")
    void shouldLeaveOutBilling_whenBillRegionIsNotTwoLetters(String region) {
        assertThat(compose(settings().billRegion(region).build(), HELP)).extracting(Shortcut::kind)
                .doesNotContain("billing");
    }

    @Test
    @DisplayName("a lower-case bill region is read as upper case, as the legacy month page does")
    void shouldUpperCaseBillRegion_forBillingAddress() {
        assertThat(byKind(compose(settings().billRegion(" bc ").build(), HELP)).get("billing").url())
                .startsWith("/carlos/billing/CA/BC/ViewBillingReportCenter?");
    }

    @Test
    @DisplayName("without settings there is no Preferences shortcut and no Billing shortcut")
    void shouldLeaveOutPreferencesAndBilling_whenNoSettings() {
        assertThat(compose(null, HELP)).extracting(Shortcut::kind).doesNotContain("pref", "billing")
                .contains("admin", "logout");
    }

    @Test
    @DisplayName("a missing provider, name or context path gives empty values rather than the word null")
    void shouldUseEmptyValues_whenContextValuesAreMissing() {
        List<Shortcut> shortcuts = ScheduleShortcutComposer.compose(ScheduleMessages.of(Locale.ENGLISH),
                new Context(null, null, null, settings().build(), HELP));

        assertThat(byKind(shortcuts).get("msg").url()).isEqualTo("/messenger/DisplayMessages?providerNo=&userName=");
        assertThat(shortcuts).extracting(Shortcut::url).noneMatch(url -> url != null && url.contains("null"));
    }

    @Test
    @DisplayName("every bundle names the same keys")
    void shouldUseSameKeys_inEveryBundle() {
        List<Integer> english = compose(settings().build(), HELP).stream().map(Shortcut::keyCode).toList();
        for (Locale locale : List.of(Locale.FRENCH, Locale.of("es"), Locale.of("pl"), Locale.of("pt", "BR"))) {
            assertThat(ScheduleShortcutComposer.compose(ScheduleMessages.of(locale),
                    new Context("/carlos", SELF, "", settings().build(), HELP))).extracting(Shortcut::keyCode)
                    .as(locale.toString()).containsExactlyElementsOf(english);
        }
    }

    @ParameterizedTest(name = "[{0}] -> {1}")
    @CsvSource(nullValues = "null", value = {"65,65", "+84,84", " 72 ,72", "1,1", "255,255", "0,0", "256,0",
            "1000,0", "-65,0", "A,0", "6 5,0", "'',0", "null,0", "65.0,0"})
    @DisplayName("a shortcut message names a key code from 1 to 255 or none")
    void shouldParseKeyCode_fromShortcutMessage(String value, int expected) {
        assertThat(ScheduleShortcutComposer.keyCode(value)).isEqualTo(expected);
    }
}
