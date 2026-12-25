/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.OTHER;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.SELF;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.TODAY;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.grant;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.loggedIn;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.settings;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.fasterxml.jackson.core.type.TypeReference;

import io.github.carlos_emr.carlos.commn.model.SystemMessage;
import io.github.carlos_emr.carlos.managers.ClinicMessageManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleResourceResolver.GroupOption;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleResourceResolver.ScheduleResource;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The Schedule Workspace page frame (#7452) carries only the caller's own settings, rights and
 * offered choices: never a patient. The selected group follows the legacy selector, clinic message
 * dismissal keys match the legacy page character for character, a failed clinic message load does
 * not stop the schedule, and a week or zoom provider the caller is not offered is refused.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("schedule")
@DisplayName("ScheduleWorkspaceViewModelAssembler")
class ScheduleWorkspaceViewModelAssemblerUnitTest {

    private static final String GROUP = "FAKE Group";
    private static final long SESSION_CREATED = 1_766_300_000_000L;
    private static final ScheduleWorkspaceViewModelAssembler.PageContext PAGE =
            new ScheduleWorkspaceViewModelAssembler.PageContext("/carlos",
                    "/carlos/provider/providercontrol?scheduleView=legacy", SESSION_CREATED);
    private static final ScheduleRangeComposer.ViewContext VIEW =
            new ScheduleRangeComposer.ViewContext("/carlos", null, false, null);
    private static final List<GroupOption> OPTIONS = List.of(new GroupOption("_grp_" + GROUP, GROUP, true),
            new GroupOption(OTHER, "FAKE-Nurse, FAKE-Other", false));

    private ScheduleWorkspaceSettingsLoader settingsLoader;
    private ScheduleResourceResolver resourceResolver;
    private ClinicMessageManager clinicMessages;
    private SecurityInfoManager security;
    private Properties properties;
    private ScheduleWorkspaceViewModelAssembler assembler;
    private LoggedInInfo info;

    @BeforeEach
    void setUp() {
        settingsLoader = mock(ScheduleWorkspaceSettingsLoader.class);
        resourceResolver = mock(ScheduleResourceResolver.class);
        clinicMessages = mock(ClinicMessageManager.class);
        security = mock(SecurityInfoManager.class);
        properties = new Properties();
        assembler = new ScheduleWorkspaceViewModelAssembler(settingsLoader, resourceResolver,
                new ScheduleClinicMessageLoader(clinicMessages), security, properties, ScheduleWorkspaceFixtures.clock());
        info = loggedIn(SELF);
        when(settingsLoader.load(SELF)).thenReturn(settings().build());
        when(resourceResolver.siteScope(any(), any(), anyBoolean())).thenReturn(ScheduleSiteScope.SINGLE_SITE);
        when(resourceResolver.groupOptions(any(), any())).thenReturn(OPTIONS);
        when(resourceResolver.mayView(any(), any(), any(), anyBoolean(), any())).thenReturn(true);
        when(resourceResolver.resolve(any(), any(), any(), anyBoolean())).thenReturn(List.of(
                new ScheduleResource(OTHER, "FAKE-Other FAKE-Nurse", "FAKE-Nurse,FAKE-Other", 0, false)));
    }

    private ScheduleWorkspaceRequest day() {
        return ScheduleWorkspaceFixtures.range(info, ScheduleWorkspaceMode.DAY, TODAY, 1);
    }

    private static SystemMessage message(int id, String text, Date expiry) {
        SystemMessage message = new SystemMessage();
        message.setId(id);
        message.setMessage(text);
        message.setExpiryDate(expiry);
        return message;
    }

    private static Map<String, Object> config(ScheduleWorkspaceViewModel model) throws Exception {
        return ScheduleWorkspaceFixtures.mapper().readValue(model.configJson(), new TypeReference<>() {
        });
    }

    @ParameterizedTest(name = "[{0}] -> {1}")
    @CsvSource(nullValues = "null", value = {
            "null,.default", "'',.default", "'  ',.default", "FAKE Group,_grp_FAKE Group", "999997,999997",
            "FAKE Unknown,.default", ".default,.default"})
    @DisplayName("the selected choice is a provider of that number, else a group of that name, else the default")
    void shouldSelectLegacyChoice_forSavedGroup(String myGroupNo, String expected) {
        assertThat(ScheduleWorkspaceViewModelAssembler.selectedGroup(myGroupNo, OPTIONS)).isEqualTo(expected);
    }

    @Test
    @DisplayName("a provider of the saved number wins over a group of the same name")
    void shouldPreferProvider_overSameNamedGroup() {
        List<GroupOption> both = List.of(new GroupOption("_grp_" + OTHER, OTHER, true),
                new GroupOption(OTHER, "FAKE-Nurse, FAKE-Other", false));

        assertThat(ScheduleWorkspaceViewModelAssembler.selectedGroup(OTHER, both)).isEqualTo(OTHER);
    }

    @Test
    @DisplayName("the dismissal key is the legacy page's: provider, session start, id, expiry and text hash")
    void shouldBuildLegacyDismissKey_forClinicMessage() {
        SystemMessage message = message(7, "FAKE clinic notice", new Date(1_767_000_000_000L));

        assertThat(ScheduleClinicMessageLoader.dismissKey(SELF, SESSION_CREATED, message)).isEqualTo(
                "clinicMsgDismissed:999998:1766300000000:7:1767000000000:" + "FAKE clinic notice".hashCode());
    }

    @Test
    @DisplayName("a message without expiry or text, and no provider, give zeros and an empty provider")
    void shouldUseZeros_whenDismissKeyPartsMissing() {
        assertThat(ScheduleClinicMessageLoader.dismissKey(null, 5L, message(3, null, null)))
                .isEqualTo("clinicMsgDismissed::5:3:0:0");
    }

    @ParameterizedTest(name = "{0} -> [{1}]")
    @CsvSource({"fr,fr", "fr-CA,fr", "es,es", "es-MX,es", "pl,pl", "pt,pt-br", "pt-BR,pt-br", "en,''", "en-CA,''",
            "de,''", "zh-CN,''"})
    @DisplayName("the FullCalendar locale is a vendored one, empty for English and untranslated languages")
    void shouldMapFullCalendarLocale_forLanguage(String tag, String expected) {
        assertThat(ScheduleWorkspaceViewModelAssembler.fullCalendarLocale(Locale.forLanguageTag(tag)))
                .isEqualTo(expected);
    }

    @Test
    @DisplayName("no locale is English")
    void shouldReturnEmpty_forNullLocale() {
        assertThat(ScheduleWorkspaceViewModelAssembler.fullCalendarLocale(null)).isEmpty();
    }

    @Test
    @DisplayName("without a configured key the AGPL key is used")
    void shouldUseAgplKey_whenNoneConfigured() {
        assertThat(assembler.licenseKey()).isEqualTo("AGPL-My-Frontend-And-Backend-Are-Open-Source")
                .isEqualTo(ScheduleWorkspaceViewModelAssembler.AGPL_LICENSE_KEY);
    }

    @Test
    @DisplayName("a configured key of the licence shape replaces it, trimmed")
    void shouldUseConfiguredKey_whenWellFormed() {
        properties.setProperty(ScheduleWorkspaceViewModelAssembler.LICENSE_KEY_PROPERTY, " FAKE-0123456789-KEY ");

        assertThat(assembler.licenseKey()).isEqualTo("FAKE-0123456789-KEY");
    }

    @ParameterizedTest(name = "[{0}]")
    @CsvSource({"'FAKE key'", "'FAKE\";alert(1);//'", "''", "'   '"})
    @DisplayName("a malformed or empty configured key is ignored")
    void shouldIgnoreConfiguredKey_whenMalformed(String configured) {
        properties.setProperty(ScheduleWorkspaceViewModelAssembler.LICENSE_KEY_PROPERTY, configured);

        assertThat(assembler.licenseKey()).isEqualTo(ScheduleWorkspaceViewModelAssembler.AGPL_LICENSE_KEY);
    }

    @Test
    @DisplayName("a key longer than 100 characters is ignored")
    void shouldIgnoreConfiguredKey_whenTooLong() {
        properties.setProperty(ScheduleWorkspaceViewModelAssembler.LICENSE_KEY_PROPERTY, "A".repeat(101));

        assertThat(assembler.licenseKey()).isEqualTo(ScheduleWorkspaceViewModelAssembler.AGPL_LICENSE_KEY);
    }

    @Test
    @DisplayName("script labels are plain text in every bundle and every label has text")
    void shouldReturnPlainText_fromScriptLabels() {
        Map<String, String> english = ScheduleWorkspaceViewModelAssembler.labels(Locale.ENGLISH);
        Map<String, String> french = ScheduleWorkspaceViewModelAssembler.labels(Locale.FRENCH);
        Map<String, String> polish = ScheduleWorkspaceViewModelAssembler.labels(Locale.of("pl"));

        assertThat(english.get("week")).isEqualTo("Week");
        assertThat(french.get("week")).isEqualTo("Semaine");
        assertThat(polish.get("week")).isEqualTo("Tydzie\u0144");
        assertThat(polish.get("groupView")).isEqualTo("Zobacz wszystkich podmiot\u00f3w w grupie");
        assertThat(english).containsKeys("week", "timeline", "restricted", "warning.ticklers", "quickSearch.failed",
                "statusFailed", "groupView", "multiplierError");
        for (Locale locale : List.of(Locale.ENGLISH, Locale.FRENCH, Locale.of("es"), Locale.of("pl"),
                Locale.of("pt", "BR"))) {
            assertThat(ScheduleWorkspaceViewModelAssembler.labels(locale).values()).allSatisfy(label -> {
                assertThat(label).isNotBlank();
                assertThat(label).doesNotContain("<").doesNotContain(">").doesNotContain("&#");
            });
        }
    }

    @Test
    @DisplayName("the scripts are given every text they ask for: without it a notice would show its key")
    void shouldGiveEveryText_thatTheScriptsAskFor() throws IOException {
        Set<String> asked = new TreeSet<>();
        try (Stream<Path> scripts = Files.list(Path.of("src/main/webapp/js/schedule-workspace"))) {
            for (Path script : scripts.toList()) {
                Pattern.compile("\\b(?:label|notice|notify)\\('([\\w.]+)'[,)]").matcher(Files.readString(script)).results()
                        .forEach(use -> asked.add(use.group(1)));
            }
        }

        assertThat(asked).contains("moved", "opening");
        assertThat(ScheduleWorkspaceViewModelAssembler.labels(Locale.ENGLISH)).containsKeys(asked.toArray(String[]::new));
    }

    @Test
    @DisplayName("page labels are plain text, keyed by message key, in every bundle")
    void shouldReturnPlainText_fromPageLabels() {
        Map<String, String> english = ScheduleWorkspaceViewModelAssembler.pageLabels(Locale.ENGLISH);
        Map<String, String> french = ScheduleWorkspaceViewModelAssembler.pageLabels(Locale.FRENCH);
        Map<String, String> polish = ScheduleWorkspaceViewModelAssembler.pageLabels(Locale.of("pl"));

        assertThat(english).containsEntry("tickler.ticklerEdit.btnToday", "Today")
                .containsEntry("schedule.workspace.openLegacy", "Open legacy schedule");
        assertThat(french).containsEntry("provider.appointmentProviderAdminDay.schedView", "Voir l'horaire")
                .containsEntry("tickler.ticklerEdit.btnToday", "Aujourd'hui");
        assertThat(polish).containsEntry("provider.appointmentprovideradminmonth.btnGo", "I\u015a\u0106")
                .containsEntry("provider.providerchangepassword.title", "Zmiana has\u0142a");
        for (Locale locale : List.of(Locale.ENGLISH, Locale.FRENCH, Locale.of("es"), Locale.of("pl"),
                Locale.of("pt", "BR"))) {
            Map<String, String> labels = ScheduleWorkspaceViewModelAssembler.pageLabels(locale);
            assertThat(labels).hasSize(english.size());
            assertThat(labels.values()).allSatisfy(label -> {
                assertThat(label).isNotBlank();
                assertThat(label).doesNotContain("<").doesNotContain(">").doesNotContain("&#");
            });
        }
    }

    @Test
    @DisplayName("a clinic message failure leaves the messages empty, says so, and the page still opens")
    void shouldStillAssemble_whenClinicMessagesFail() {
        when(clinicMessages.getActiveMessagesForSchedule(any(), any()))
                .thenThrow(new IllegalStateException("FAKE database down"));

        ScheduleWorkspaceViewModel model = assembler.assemble(day(), VIEW, PAGE);

        assertThat(model.clinicMessagesFailed()).isTrue();
        assertThat(model.clinicMessages()).isEmpty();
        assertThat(model.mode()).isEqualTo("day");
        assertThat(model.configJson()).isNotBlank();
    }

    @Test
    @DisplayName("each active clinic message carries its legacy dismissal key and text")
    void shouldListClinicMessages_withDismissKeys() {
        SystemMessage notice = message(7, "FAKE clinic notice", new Date(1_767_000_000_000L));
        SystemMessage blank = message(8, null, null);
        when(clinicMessages.getActiveMessagesForSchedule(info, null)).thenReturn(List.of(notice, blank));

        ScheduleWorkspaceViewModel model = assembler.assemble(day(), VIEW, PAGE);

        assertThat(model.clinicMessagesFailed()).isFalse();
        assertThat(model.clinicMessages()).containsExactly(
                new ScheduleRangeDto.ClinicMessageDto(
                        ScheduleClinicMessageLoader.dismissKey(SELF, SESSION_CREATED, notice),
                        "FAKE clinic notice"),
                new ScheduleRangeDto.ClinicMessageDto("clinicMsgDismissed:999998:1766300000000:8:0:0", ""));
        assertThat(model.configJson()).doesNotContain("FAKE clinic notice");
    }

    @Test
    @DisplayName("a null clinic message list from the manager renders as empty without marking a failure")
    void shouldReturnEmptyClinicMessages_whenManagerReturnsNull() {
        when(clinicMessages.getActiveMessagesForSchedule(info, null)).thenReturn(null);

        ScheduleWorkspaceViewModel model = assembler.assemble(day(), VIEW, PAGE);

        assertThat(model.clinicMessagesFailed()).isFalse();
        assertThat(model.clinicMessages()).isEmpty();
    }

    @Test
    @DisplayName("a week view of a provider the caller is not offered is refused before anything else loads")
    void shouldThrow_whenWeekProviderNotOffered() {
        when(resourceResolver.mayView(any(), any(), any(), anyBoolean(), eq(OTHER))).thenReturn(false);
        ScheduleWorkspaceRequest week = new ScheduleWorkspaceRequest(info, ScheduleWorkspaceMode.WEEK, TODAY,
                TODAY.plusDays(1), null, OTHER, false, false, Locale.ENGLISH);

        assertThatThrownBy(() -> assembler.assemble(week, VIEW, PAGE)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(clinicMessages);
    }

    @Test
    @DisplayName("a zoom on a provider the caller is not offered is refused")
    void shouldThrow_whenZoomProviderNotOffered() {
        when(resourceResolver.mayView(any(), any(), any(), anyBoolean(), eq(OTHER))).thenReturn(false);
        ScheduleWorkspaceRequest zoom = new ScheduleWorkspaceRequest(info, ScheduleWorkspaceMode.DAY, TODAY,
                TODAY.plusDays(1), OTHER, null, false, false, Locale.ENGLISH);

        assertThatThrownBy(() -> assembler.assemble(zoom, VIEW, PAGE)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(clinicMessages);
    }

    @Test
    @DisplayName("a zoomed provider's name goes to the page and into the legacy link, which heads the column with it")
    void shouldNameZoomedProvider_forLegacyLink() {
        when(resourceResolver.providerName(OTHER)).thenReturn("FAKE-Other & FAKE-Nurse");
        ScheduleWorkspaceRequest zoom = new ScheduleWorkspaceRequest(info, ScheduleWorkspaceMode.DAY, TODAY,
                TODAY.plusDays(1), OTHER, null, false, false, Locale.ENGLISH);

        ScheduleWorkspaceViewModel model = assembler.assemble(zoom, VIEW, PAGE);

        assertThat(model.legacyUrl()).isEqualTo(PAGE.legacyUrl() + "&curProviderName=FAKE-Other+%26+FAKE-Nurse");
        assertThat(model.configJson()).contains("\"zoomProviderName\":\"FAKE-Other & FAKE-Nurse\"");
    }

    @Test
    @DisplayName("an offered week provider's name is shown in the toolbar")
    void shouldNameWeekProvider_whenOffered() {
        ScheduleWorkspaceRequest week = new ScheduleWorkspaceRequest(info, ScheduleWorkspaceMode.WEEK, TODAY,
                TODAY.plusDays(1), null, OTHER, false, false, Locale.ENGLISH);

        ScheduleWorkspaceViewModel model = assembler.assemble(week, VIEW, PAGE);

        assertThat(model.weekProviderName()).isEqualTo("FAKE-Other FAKE-Nurse");
        assertThat(model.mode()).isEqualTo("week");
    }

    @Test
    @DisplayName("the page settings are JSON of the caller's own settings and rights, with no patient field")
    void shouldWriteConfigJson_withoutPatientData() throws Exception {
        grant(security, "_appointment", "w");
        grant(security, "_day", "r");

        ScheduleWorkspaceViewModel model = assembler.assemble(day(), VIEW, PAGE);
        Map<String, Object> config = config(model);

        List<String> components = Arrays.stream(ScheduleWorkspaceViewModelAssembler.Config.class.getRecordComponents())
                .map(java.lang.reflect.RecordComponent::getName).toList();
        assertThat(config.keySet()).containsExactlyInAnyOrderElementsOf(components);
        assertThat(config.keySet().stream().map(key -> key.toLowerCase(Locale.ROOT)).collect(Collectors.toList()))
                .noneMatch(key -> key.contains("patient") || key.contains("demographic") || key.contains("appointment")
                        || key.contains("hin") || key.contains("name") && !key.equals("zoomprovidername"));
        assertThat(config).containsEntry("contextPath", "/carlos").containsEntry("mode", "day")
                .containsEntry("date", "2026-12-21").containsEntry("today", "2026-12-21")
                .containsEntry("now", "2026-12-21T12:00:00")
                .containsEntry("providerNo", SELF).containsEntry("canEdit", true).containsEntry("canDay", true)
                .containsEntry("canMonth", false).containsEntry("canSavePreference", false)
                .containsEntry("startHour", 8).containsEntry("endHour", 18).containsEntry("everyMin", 15)
                .containsEntry("locale", "en").containsEntry("group", ".default")
                .containsEntry("groupSessionOnly", false).containsEntry("site", "none")
                .containsEntry("licenseKey", ScheduleWorkspaceViewModelAssembler.AGPL_LICENSE_KEY)
                .containsEntry("legacyUrl", PAGE.legacyUrl());
        assertThat(model.canDay()).isTrue();
        assertThat(model.canMonth()).isFalse();
        assertThat(model.fullCalendarLocale()).isEmpty();
        assertThat(model.assetVersion()).matches("[0-9a-f]{10}");
        assertThat(model.legacyUrl()).isEqualTo(PAGE.legacyUrl());
    }

    @Test
    @DisplayName("the config carries the saved navigation mode and the legacy shortcuts for this provider")
    void shouldCarryNavigationModeAndShortcuts_inConfig() throws Exception {
        when(settingsLoader.load(SELF)).thenReturn(settings().navigationMode("tab")
                .resourceBaseUrl("https://FAKE-help.example/").build());

        Map<String, Object> config = config(assembler.assemble(day(), VIEW, PAGE));

        assertThat(config).containsEntry("navigationMode", "tab");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> shortcuts = (List<Map<String, Object>>) config.get("shortcuts");
        assertThat(shortcuts).extracting(shortcut -> shortcut.get("kind")).startsWith("admin", "calendar", "edoc",
                "resources", "help").endsWith("logout");
        assertThat(shortcuts).filteredOn(shortcut -> "msg".equals(shortcut.get("kind"))).singleElement()
                .satisfies(msg -> assertThat(msg).containsEntry("keyCode", 77).containsEntry("url",
                        "/carlos/messenger/DisplayMessages?providerNo=" + SELF + "&userName=FAKE-First+FAKE-Doctor")
                        .containsEntry("height", 800).containsEntry("width", 1200)
                        .containsEntry("monthOnly", false));
    }

    @Test
    @DisplayName("the page labels reach the view model")
    void shouldCarryPageLabels_inViewModel() {
        ScheduleWorkspaceViewModel model = assembler.assemble(day(), VIEW, PAGE);

        assertThat(model.labels()).isEqualTo(ScheduleWorkspaceViewModelAssembler.pageLabels(Locale.ENGLISH))
                .containsEntry("schedule.workspace.title", "Schedule");
    }

    @Test
    @DisplayName("the user name is the logged-in provider's first and last name, and blank without one")
    void shouldComposeUserName_fromLoggedInProvider() {
        assertThat(ScheduleWorkspaceViewModelAssembler.userName(info)).isEqualTo("FAKE-First FAKE-Doctor");
        assertThat(ScheduleWorkspaceViewModelAssembler.userName(new LoggedInInfo())).isEmpty();
        assertThat(ScheduleWorkspaceViewModelAssembler.userName(null)).isEmpty();
    }

    @Test
    @DisplayName("a view chosen for this session only is selected and marked session-only")
    void shouldMarkSessionOnly_whenSessionGroupChosen() throws Exception {
        ScheduleRangeComposer.ViewContext sessionOnly = new ScheduleRangeComposer.ViewContext("/carlos", null, false,
                GROUP);

        ScheduleWorkspaceViewModel model = assembler.assemble(day(), sessionOnly, PAGE);

        assertThat(model.groupSessionOnly()).isTrue();
        assertThat(model.selectedGroup()).isEqualTo("_grp_" + GROUP);
        assertThat(model.groupOptions()).isEqualTo(OPTIONS);
        assertThat(config(model)).containsEntry("group", "_grp_" + GROUP).containsEntry("groupSessionOnly", true);
    }

    @Test
    @DisplayName("a saved group read with the site is selected and not marked session-only")
    void shouldSelectGroupSnapshot_whenSavedGroupReadWithSite() throws Exception {
        ScheduleRangeComposer.ViewContext snapshot = new ScheduleRangeComposer.ViewContext("/carlos", null, false,
                null, GROUP);

        ScheduleWorkspaceViewModel model = assembler.assemble(day(), snapshot, PAGE);

        assertThat(model.groupSessionOnly()).isFalse();
        assertThat(model.selectedGroup()).isEqualTo("_grp_" + GROUP);
    }

    @Test
    @DisplayName("a French request loads the French calendar locale")
    void shouldUseFrenchLocale_forFrenchRequest() throws Exception {
        ScheduleWorkspaceRequest french = new ScheduleWorkspaceRequest(info, ScheduleWorkspaceMode.DAY, TODAY,
                TODAY.plusDays(1), null, null, false, false, Locale.CANADA_FRENCH);

        ScheduleWorkspaceViewModel model = assembler.assemble(french, VIEW, PAGE);

        assertThat(model.fullCalendarLocale()).isEqualTo("fr");
        assertThat(config(model)).containsEntry("locale", "fr");
    }

    @Test
    @DisplayName("in a multisite clinic the scope's offered sites, the selected site and its colour are listed")
    void shouldListSites_whenMultisite() {
        when(settingsLoader.load(SELF)).thenReturn(settings().multisites().build());
        // The scope holds only colours a style attribute may take; FAKE Annex's unsafe one was dropped.
        when(resourceResolver.siteScope(any(), any(), anyBoolean())).thenReturn(new ScheduleSiteScope(true,
                List.of("FAKE Clinic", "FAKE Annex"), "FAKE Clinic", Map.of("FAKE Clinic", "#00ff00"), Map.of(),
                List.of(), List.of()));

        ScheduleWorkspaceViewModel model = assembler.assemble(day(), VIEW, PAGE);

        assertThat(model.multisites()).isTrue();
        assertThat(model.sites()).containsExactly(new ScheduleWorkspaceViewModel.SiteOption("FAKE Clinic", "#00ff00"),
                new ScheduleWorkspaceViewModel.SiteOption("FAKE Annex", ""));
        assertThat(model.selectedSite()).isEqualTo("FAKE Clinic");
        assertThat(model.selectedSiteColour()).isEqualTo("#00ff00");
    }
}
