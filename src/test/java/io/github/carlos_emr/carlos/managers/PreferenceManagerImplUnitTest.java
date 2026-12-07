/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.managers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteExt;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Pins {@link PreferenceManagerImpl}, the decision logic behind the encounter summary's custom layout: whether
 * a summary item is shown (the enable flag, the item's own on/off value, and the fall-back to the old
 * position property of the four case-management items), which dates and fields are appended to a CPP note
 * line, which issue codes are CPP items, and the provider-preference read. The provider-property lookup is a
 * mock that answers from a map keyed by property name, the provider number is made up, and every date and
 * note text is invented.
 *
 * <p>Every property name is written out in full here, not read from the interface constants, so a changed
 * constant is a failing test rather than a silently moved one.</p>
 *
 * @since 2026-12-07
 */
@Tag("unit")
@DisplayName("PreferenceManagerImpl")
class PreferenceManagerImplUnitTest {
    private static final String PROVIDER = "999998";
    private static final String ENABLE = "cpp.pref.enable";

    private final Map<String, List<Property>> stored = new HashMap<>();
    private ProviderManager2 providerManager;
    private LoggedInInfo info;
    private PreferenceManagerImpl manager;

    @BeforeEach
    void setUp() {
        stored.clear();
        providerManager = mock(ProviderManager2.class);
        info = mock(LoggedInInfo.class);
        when(info.getLoggedInProviderNo()).thenReturn(PROVIDER);
        when(providerManager.getProviderProperties(eq(info), eq(PROVIDER), anyString()))
                .thenAnswer(call -> stored.getOrDefault(call.<String>getArgument(2), List.of()));
        manager = new PreferenceManagerImpl();
        ReflectionTestUtils.setField(manager, "providerManager", providerManager);
    }

    /** Stores the provider's rows for one property, in the order given (the manager reads the last one). */
    private void set(String name, String... values) {
        List<Property> rows = new ArrayList<>();
        for (String value : values) {
            Property row = new Property(name);
            // The field, not setValue (which trims blanks to null): a row loaded from the database keeps the stored
            // text, and the preferences page writes this table through UserProperty, which does not trim.
            ReflectionTestUtils.setField(row, "value", value);
            rows.add(row);
        }
        stored.put(name, rows);
    }

    private static Date day(int year, int month, int dayOfMonth) {
        return Date.from(LocalDate.of(year, month, dayOfMonth).atStartOfDay(ZoneId.systemDefault()).toInstant());
    }

    private static CaseManagementNoteExt ext(String key, String value, Date date) {
        CaseManagementNoteExt ext = new CaseManagementNoteExt();
        ext.setKeyVal(key);
        ext.setValue(value);
        ext.setDateValue(date);
        return ext;
    }

    /** The four extension rows a CPP note can carry, each with its own value so a mixed-up key shows. */
    private static List<CaseManagementNoteExt> noteExts() {
        return List.of(
                ext("Start Date", null, day(2020, 1, 2)),
                ext("Resolution Date", null, day(2021, 3, 4)),
                ext("Problem Status", "Fake status", null),
                ext("Treatment", "Fake treatment", null),
                ext("Procedure Date", null, day(2022, 5, 6)));
    }

    @Nested
    @DisplayName("isCustomSummaryEnabled")
    class IsCustomSummaryEnabled {
        @Test
        @DisplayName("should be off when the provider has no setting")
        void shouldBeOff_whenTheProviderHasNoSetting() {
            assertThat(manager.isCustomSummaryEnabled(info)).isFalse();
        }

        static Stream<Arguments> values() {
            return Stream.of(
                    Arguments.of("on", true),
                    Arguments.of("off", false),
                    Arguments.of("", false),
                    Arguments.of("ON", false),
                    Arguments.of("On", false),
                    Arguments.of("true", false),
                    Arguments.of("1", false),
                    Arguments.of(" on", false));
        }

        @ParameterizedTest(name = "\"{0}\" is {1}")
        @MethodSource("values")
        @DisplayName("should be on only for the exact value on")
        void shouldBeOn_onlyForTheExactValueOn(String value, boolean expected) {
            set(ENABLE, value);

            assertThat(manager.isCustomSummaryEnabled(info)).isEqualTo(expected);
        }

        @Test
        @DisplayName("should use the last row when the provider has several")
        void shouldUseTheLastRow_whenSeveralExist() {
            set(ENABLE, "off", "on");
            assertThat(manager.isCustomSummaryEnabled(info)).isTrue();

            set(ENABLE, "on", "off");
            assertThat(manager.isCustomSummaryEnabled(info)).isFalse();
        }

        @Test
        @DisplayName("should ask for the logged-in provider's enable flag")
        void shouldAskForTheEnableFlag_ofTheLoggedInProvider() {
            manager.isCustomSummaryEnabled(info);

            verify(providerManager).getProviderProperties(info, PROVIDER, "cpp.pref.enable");
            verify(providerManager, times(1)).getProviderProperties(any(), anyString(), anyString());
        }
    }

    @Nested
    @DisplayName("displaySummaryItem")
    class DisplaySummaryItem {
        private static final String ITEM = "summary.item.meds.position";

        @Test
        @DisplayName("should show every item when the custom summary is not enabled, without asking for the item")
        void shouldShowTheItem_whenCustomSummaryIsNotEnabled() {
            set(ITEM, "off");

            assertThat(manager.displaySummaryItem(info, ITEM)).isTrue();

            verify(providerManager, never()).getProviderProperties(info, PROVIDER, ITEM);
        }

        @Test
        @DisplayName("should show every item when the enable flag says off")
        void shouldShowTheItem_whenTheEnableFlagIsOff() {
            set(ENABLE, "off");
            set(ITEM, "off");

            assertThat(manager.displaySummaryItem(info, ITEM)).isTrue();
        }

        static Stream<Arguments> itemValues() {
            return Stream.of(
                    Arguments.of("", false),
                    Arguments.of("off", false),
                    Arguments.of("on", true),
                    Arguments.of("R1I1", true),
                    Arguments.of("OFF", true),
                    Arguments.of(" ", true),
                    Arguments.of("2", true));
        }

        @ParameterizedTest(name = "item value \"{0}\" shows: {1}")
        @MethodSource("itemValues")
        @DisplayName("should hide an item only when its value is empty or off")
        void shouldHideTheItem_onlyWhenItsValueIsEmptyOrOff(String value, boolean shown) {
            set(ENABLE, "on");
            set(ITEM, value);

            assertThat(manager.displaySummaryItem(info, ITEM)).isEqualTo(shown);
        }

        @Test
        @DisplayName("should use the item's last row when it has several")
        void shouldUseTheItemsLastRow_whenSeveralExist() {
            set(ENABLE, "on");
            set(ITEM, "on", "off");
            assertThat(manager.displaySummaryItem(info, ITEM)).isFalse();

            set(ITEM, "off", "on");
            assertThat(manager.displaySummaryItem(info, ITEM)).isTrue();

            set(ITEM, "", "R1I1");
            assertThat(manager.displaySummaryItem(info, ITEM)).isTrue();
        }

        @Test
        @DisplayName("should show an item that has no row and no old position, asking for nothing else")
        void shouldShowTheItem_whenItHasNoRowAndNoOldPosition() {
            set(ENABLE, "on");

            assertThat(manager.displaySummaryItem(info, ITEM)).isTrue();

            verify(providerManager).getProviderProperties(info, PROVIDER, ITEM);
            verify(providerManager, times(2)).getProviderProperties(any(), anyString(), anyString());
        }

        /** New position property, the old one it falls back to. */
        static Stream<Arguments> oldPositions() {
            return Stream.of(
                    Arguments.of("summary.item.social_hx.position", "cpp.social_hx.position"),
                    Arguments.of("summary.item.med_hx.position", "cpp.medical_hx.position"),
                    Arguments.of("summary.item.ongoing_concerns.position", "cpp.ongoing_concerns.position"),
                    Arguments.of("summary.item.reminders.position", "cpp.reminders.position"));
        }

        @ParameterizedTest(name = "{0} falls back to {1}")
        @MethodSource("oldPositions")
        @DisplayName("should hide a case-management item whose old position is off or empty")
        void shouldHideTheItem_whenItsOldPositionIsOffOrEmpty(String item, String old) {
            set(ENABLE, "on");

            set(old, "off");
            assertThat(manager.displaySummaryItem(info, item)).isFalse();

            set(old, "");
            assertThat(manager.displaySummaryItem(info, item)).isFalse();
        }

        @ParameterizedTest(name = "{0} falls back to {1}")
        @MethodSource("oldPositions")
        @DisplayName("should show a case-management item whose old position is set, or that has none")
        void shouldShowTheItem_whenItsOldPositionIsSetOrMissing(String item, String old) {
            set(ENABLE, "on");
            assertThat(manager.displaySummaryItem(info, item)).isTrue();

            set(old, "R1I1");
            assertThat(manager.displaySummaryItem(info, item)).isTrue();

            set(old, "on");
            assertThat(manager.displaySummaryItem(info, item)).isTrue();
        }

        @ParameterizedTest(name = "{0} ignores the other three old positions")
        @MethodSource("oldPositions")
        @DisplayName("should look only at its own old position, not at another item's")
        void shouldLookOnlyAtItsOwnOldPosition_notAnotherItems(String item, String own) {
            set(ENABLE, "on");
            oldPositions().map(pair -> (String) pair.get()[1]).filter(old -> !old.equals(own))
                    .forEach(other -> set(other, "off"));

            assertThat(manager.displaySummaryItem(info, item)).isTrue();
        }

        @ParameterizedTest(name = "{0} prefers its own row over {1}")
        @MethodSource("oldPositions")
        @DisplayName("should prefer the item's own row over its old position")
        void shouldPreferTheItemsOwnRow_overItsOldPosition(String item, String old) {
            set(ENABLE, "on");
            set(old, "off");
            set(item, "on");
            assertThat(manager.displaySummaryItem(info, item)).isTrue();

            set(old, "R1I1");
            set(item, "off");
            assertThat(manager.displaySummaryItem(info, item)).isFalse();

            // The old position is read only when the item has no row of its own.
            verify(providerManager, never()).getProviderProperties(info, PROVIDER, old);
        }

        @Test
        @DisplayName("should not follow an old position for an item outside the four")
        void shouldNotFollowAnOldPosition_forAnItemOutsideTheFour() {
            set(ENABLE, "on");
            set("cpp.social_hx.position", "off");
            set("cpp.medical_hx.position", "off");
            set("cpp.ongoing_concerns.position", "off");
            set("cpp.reminders.position", "off");

            assertThat(manager.displaySummaryItem(info, "summary.item.prevention.position")).isTrue();
            assertThat(manager.displaySummaryItem(info, "summary.item.famhx.position")).isTrue();
        }

        @Test
        @DisplayName("should not follow an old position for an item name written in another case")
        void shouldNotFollowAnOldPosition_forAnItemNameInAnotherCase() {
            set(ENABLE, "on");
            set("cpp.social_hx.position", "off");
            set("cpp.medical_hx.position", "off");
            set("cpp.ongoing_concerns.position", "off");
            set("cpp.reminders.position", "off");

            for (String item : new String[] {"SUMMARY.ITEM.SOCIAL_HX.POSITION", "Summary.Item.Med_Hx.Position",
                    "summary.item.Ongoing_Concerns.position", "summary.item.reminders.POSITION"}) {
                assertThat(manager.displaySummaryItem(info, item)).as("item \"%s\"", item).isTrue();
            }
        }
    }

    @Nested
    @DisplayName("isCppItem")
    class IsCppItem {
        @ParameterizedTest(name = "\"{0}\" is a CPP item")
        @ValueSource(strings = {"SocHistory", "MedHistory", "Concerns", "Reminders"})
        @DisplayName("should accept the four CPP issue codes")
        void shouldAcceptTheIssueCode_ofACppItem(String code) {
            assertThat(manager.isCppItem(code)).isTrue();
        }

        @ParameterizedTest(name = "\"{0}\" is not a CPP item")
        @ValueSource(strings = {"", "Other", "sochistory", "MEDHISTORY", "Concerns ", "FamHistory", "RiskFactors", "OMeds"})
        @DisplayName("should refuse any other code, whatever its case or spacing")
        void shouldRefuseTheCode_ofAnyOtherItem(String code) {
            assertThat(manager.isCppItem(code)).isFalse();
        }
    }

    @Nested
    @DisplayName("getProviderPreference")
    class GetProviderPreference {
        @Test
        @DisplayName("should return null when the provider has no row")
        void shouldReturnNull_whenThereIsNoRow() {
            assertThat(manager.getProviderPreference(info, "some.preference")).isNull();
        }

        @Test
        @DisplayName("should return the value of the row")
        void shouldReturnTheValue_ofTheRow() {
            set("some.preference", "Fake value");

            assertThat(manager.getProviderPreference(info, "some.preference")).isEqualTo("Fake value");
        }

        @Test
        @DisplayName("should return the last row's value when there are several")
        void shouldReturnTheLastValue_whenThereAreSeveralRows() {
            set("some.preference", "first", "second", "third");

            assertThat(manager.getProviderPreference(info, "some.preference")).isEqualTo("third");
        }

        @Test
        @DisplayName("should return the value as stored, not trimmed or case-folded, even when empty")
        void shouldReturnTheValue_asStored() {
            set("some.preference", " Mixed Case ");
            assertThat(manager.getProviderPreference(info, "some.preference")).isEqualTo(" Mixed Case ");

            set("some.preference", "");
            assertThat(manager.getProviderPreference(info, "some.preference")).isEmpty();
        }

        @Test
        @DisplayName("should return null when the last row has no value")
        void shouldReturnNull_whenTheLastRowHasNoValue() {
            set("some.preference", "first", null);

            assertThat(manager.getProviderPreference(info, "some.preference")).isNull();
        }

        @Test
        @DisplayName("should ask for the logged-in provider's row of the name given")
        void shouldAskForTheRow_ofTheLoggedInProvider() {
            manager.getProviderPreference(info, "some.preference");

            verify(providerManager).getProviderProperties(info, PROVIDER, "some.preference");
            verify(providerManager, times(1)).getProviderProperties(any(), anyString(), anyString());
        }
    }

    @Nested
    @DisplayName("getNoteExt")
    class GetNoteExt {
        @Test
        @DisplayName("should return an empty string when the list is empty or holds no such key")
        void shouldReturnEmpty_whenNoSuchKey() {
            assertThat(PreferenceManagerImpl.getNoteExt("Start Date", List.of())).isEmpty();
            assertThat(PreferenceManagerImpl.getNoteExt("Treatment", noteExts().subList(0, 3))).isEmpty();
        }

        @Test
        @DisplayName("should match the key exactly, case included")
        void shouldMatchTheKey_exactly() {
            assertThat(PreferenceManagerImpl.getNoteExt("start date", noteExts())).isEmpty();
            assertThat(PreferenceManagerImpl.getNoteExt("Start Date ", noteExts())).isEmpty();
            assertThat(PreferenceManagerImpl.getNoteExt("Start", noteExts())).isEmpty();
        }

        @ParameterizedTest(name = "{0} is read as a date: {1}")
        @MethodSource("dateKeys")
        @DisplayName("should format the date value as yyyy-MM-dd for a key ending in Date")
        void shouldFormatTheDate_forADateKey(String key, String expected) {
            assertThat(PreferenceManagerImpl.getNoteExt(key, noteExts())).isEqualTo(expected);
        }

        static Stream<Arguments> dateKeys() {
            return Stream.of(
                    Arguments.of("Start Date", "2020-01-02"),
                    Arguments.of("Resolution Date", "2021-03-04"),
                    Arguments.of("Procedure Date", "2022-05-06"));
        }

        @ParameterizedTest(name = "{0} is read as text: {1}")
        @MethodSource("textKeys")
        @DisplayName("should return the text value for a key that is not a date")
        void shouldReturnTheValue_forATextKey(String key, String expected) {
            assertThat(PreferenceManagerImpl.getNoteExt(key, noteExts())).isEqualTo(expected);
        }

        static Stream<Arguments> textKeys() {
            return Stream.of(
                    Arguments.of("Problem Status", "Fake status"),
                    Arguments.of("Treatment", "Fake treatment"));
        }

        @Test
        @DisplayName("should return a text value as stored, spaces included")
        void shouldReturnTheText_asStored() {
            List<CaseManagementNoteExt> rows = List.of(ext("Treatment", "  Fake treatment ", null));

            assertThat(PreferenceManagerImpl.getNoteExt("Treatment", rows)).isEqualTo("  Fake treatment ");
        }

        @Test
        @DisplayName("should use the first row with the key when several carry it")
        void shouldUseTheFirstRow_whenSeveralCarryTheKey() {
            List<CaseManagementNoteExt> rows = List.of(
                    ext("Start Date", null, day(2019, 7, 8)),
                    ext("Start Date", null, day(2020, 1, 2)));

            assertThat(PreferenceManagerImpl.getNoteExt("Start Date", rows)).isEqualTo("2019-07-08");
        }

        @Test
        @DisplayName("should write the calendar year, not the week year, for a date at the turn of the year")
        void shouldWriteTheCalendarYear_atTheTurnOfTheYear() {
            // 30 Dec 2019 and 1 Jan 2021 fall in the first week of the following and the last week of the
            // previous week-year in most locales, so a week-year pattern would print 2020 for both.
            List<CaseManagementNoteExt> rows = List.of(
                    ext("Start Date", null, day(2019, 12, 30)),
                    ext("Resolution Date", null, day(2021, 1, 1)));

            assertThat(PreferenceManagerImpl.getNoteExt("Start Date", rows)).isEqualTo("2019-12-30");
            assertThat(PreferenceManagerImpl.getNoteExt("Resolution Date", rows)).isEqualTo("2021-01-01");
        }

        @Test
        @DisplayName("should write the date in the server's own day, zero-padded")
        void shouldWriteTheDate_zeroPadded() {
            List<CaseManagementNoteExt> rows = List.of(ext("Start Date", null, day(2021, 2, 3)));

            assertThat(PreferenceManagerImpl.getNoteExt("Start Date", rows)).isEqualTo("2021-02-03");
        }
    }

    @Nested
    @DisplayName("getCppExtsItem")
    class GetCppExtsItem {
        /** Issue code, property that switches one field on, the text the line then carries. */
        static Stream<Arguments> oneFieldOn() {
            return Stream.of(
                    Arguments.of("Concerns", "cpp.ongoing_concerns.start_date", " (Start Date:2020-01-02)"),
                    Arguments.of("Concerns", "cpp.ongoing_concerns.res_date", " ( Resolution Date:2021-03-04)"),
                    Arguments.of("Concerns", "cpp.ongoing_concerns.problem_status", " ( Problem Status:Fake status)"),
                    Arguments.of("MedHistory", "cpp.med_hx.start_date", " (Start Date:2020-01-02)"),
                    Arguments.of("MedHistory", "cpp.med_hx.res_date", " ( Resolution Date:2021-03-04)"),
                    Arguments.of("MedHistory", "cpp.med_hx.treatment", " ( Treatment:Fake treatment)"),
                    Arguments.of("MedHistory", "cpp.med_hx.procedure_date", " ( Procedure Date:2022-05-06)"),
                    Arguments.of("SocHistory", "cpp.social_hx.start_date", " (Start Date:2020-01-02)"),
                    Arguments.of("SocHistory", "cpp.social_hx.res_date", " ( Resolution Date:2021-03-04)"),
                    Arguments.of("Reminders", "cpp.reminders.start_date", " (Start Date:2020-01-02)"),
                    Arguments.of("Reminders", "cpp.reminders.res_date", " ( Resolution Date:2021-03-04)"));
        }

        @ParameterizedTest(name = "{0} with only {1} on")
        @MethodSource("oneFieldOn")
        @DisplayName("should append only the one field that is switched on, in parentheses")
        void shouldAppendOnlyTheField_switchedOn(String issueCode, String property, String expected) {
            set(property, "on");

            assertThat(manager.getCppExtsItem(info, noteExts(), issueCode)).isEqualTo(expected);
        }

        /** Every property of each issue code, in the order the line lists them. */
        private final Map<String, List<String>> groups = Map.of(
                "Concerns", List.of("cpp.ongoing_concerns.start_date", "cpp.ongoing_concerns.res_date",
                        "cpp.ongoing_concerns.problem_status"),
                "MedHistory", List.of("cpp.med_hx.start_date", "cpp.med_hx.res_date", "cpp.med_hx.treatment",
                        "cpp.med_hx.procedure_date"),
                "SocHistory", List.of("cpp.social_hx.start_date", "cpp.social_hx.res_date"),
                "Reminders", List.of("cpp.reminders.start_date", "cpp.reminders.res_date"));

        private void switchOn(String issueCode) {
            groups.get(issueCode).forEach(property -> set(property, "on"));
        }

        @Test
        @DisplayName("should list every field of an ongoing concern in order, with a space before the second and third")
        void shouldListEveryField_ofAnOngoingConcern() {
            switchOn("Concerns");

            assertThat(manager.getCppExtsItem(info, noteExts(), "Concerns"))
                    .isEqualTo(" (Start Date:2020-01-02 Resolution Date:2021-03-04 Problem Status:Fake status)");
        }

        @Test
        @DisplayName("should list every field of a medical history item in order")
        void shouldListEveryField_ofAMedicalHistoryItem() {
            switchOn("MedHistory");

            assertThat(manager.getCppExtsItem(info, noteExts(), "MedHistory"))
                    .isEqualTo(" (Start Date:2020-01-02 Resolution Date:2021-03-04 Treatment:Fake treatment"
                            + " Procedure Date:2022-05-06)");
        }

        @Test
        @DisplayName("should list both fields of a social history item")
        void shouldListBothFields_ofASocialHistoryItem() {
            switchOn("SocHistory");

            assertThat(manager.getCppExtsItem(info, noteExts(), "SocHistory"))
                    .isEqualTo(" (Start Date:2020-01-02 Resolution Date:2021-03-04)");
        }

        @Test
        @DisplayName("should list both fields of a reminder")
        void shouldListBothFields_ofAReminder() {
            switchOn("Reminders");

            assertThat(manager.getCppExtsItem(info, noteExts(), "Reminders"))
                    .isEqualTo(" (Start Date:2020-01-02 Resolution Date:2021-03-04)");
        }

        @Test
        @DisplayName("should return an empty string, with no parentheses, when no field is switched on")
        void shouldReturnEmpty_whenNoFieldIsSwitchedOn() {
            for (String issueCode : groups.keySet()) {
                assertThat(manager.getCppExtsItem(info, noteExts(), issueCode)).isEmpty();
            }
        }

        @Test
        @DisplayName("should show a field only for the exact value on, and from the last row")
        void shouldShowAField_onlyForTheExactValueOn() {
            for (String notOn : new String[] {"off", "", "ON", "true", "1"}) {
                set("cpp.social_hx.start_date", notOn);
                assertThat(manager.getCppExtsItem(info, noteExts(), "SocHistory")).as("value \"%s\"", notOn).isEmpty();
            }

            set("cpp.social_hx.start_date", "off", "on");
            assertThat(manager.getCppExtsItem(info, noteExts(), "SocHistory")).isEqualTo(" (Start Date:2020-01-02)");

            set("cpp.social_hx.start_date", "on", "off");
            assertThat(manager.getCppExtsItem(info, noteExts(), "SocHistory")).isEmpty();
        }

        @ParameterizedTest(name = "{0} ignores the other three groups")
        @ValueSource(strings = {"Concerns", "MedHistory", "SocHistory", "Reminders"})
        @DisplayName("should ignore the fields of the other issue codes")
        void shouldIgnoreTheFields_ofTheOtherIssueCodes(String issueCode) {
            groups.forEach((other, properties) -> {
                if (!other.equals(issueCode)) {
                    properties.forEach(property -> set(property, "on"));
                }
            });

            assertThat(manager.getCppExtsItem(info, noteExts(), issueCode)).isEmpty();
        }

        @Test
        @DisplayName("should return an empty string and ask for nothing when the issue code is not a CPP item")
        void shouldReturnEmpty_whenTheIssueCodeIsNotACppItem() {
            groups.keySet().forEach(this::switchOn);

            for (String issueCode : new String[] {"", "Other", "sochistory", "MEDHISTORY", "concerns", "REMINDERS",
                    "Concerns "}) {
                assertThat(manager.getCppExtsItem(info, noteExts(), issueCode)).as("code \"%s\"", issueCode).isEmpty();
            }

            verifyNoInteractions(providerManager);
        }

        @Test
        @DisplayName("should leave the value empty after the label when the note carries no such extension")
        void shouldLeaveTheValueEmpty_whenTheNoteCarriesNoSuchExtension() {
            switchOn("Concerns");

            assertThat(manager.getCppExtsItem(info, List.of(), "Concerns"))
                    .isEqualTo(" (Start Date: Resolution Date: Problem Status:)");
        }

        @Test
        @DisplayName("should ask for the logged-in provider's row of each field of the issue code, and no other")
        void shouldAskForTheLoggedInProvidersRows_ofTheIssueCodesFieldsOnly() {
            manager.getCppExtsItem(info, noteExts(), "SocHistory");

            verify(providerManager).getProviderProperties(info, PROVIDER, "cpp.social_hx.start_date");
            verify(providerManager).getProviderProperties(info, PROVIDER, "cpp.social_hx.res_date");
            verify(providerManager, times(2)).getProviderProperties(any(), anyString(), anyString());
        }
    }
}
