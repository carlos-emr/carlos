/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyChar;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.carlos.commn.dao.LookupListDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao;
import io.github.carlos_emr.carlos.commn.model.LookupList;
import io.github.carlos_emr.carlos.commn.model.LookupListItem;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplateCode;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleReferenceLoader.TemplateCode;

/**
 * The clinic's schedule reference data (#7452): template codes keyed by letter with the legacy
 * default colour and a whole-minute duration, and reason labels keyed by lookup item id, read
 * through the DAOs' own evicting caches on every request so an edit from any screen shows at once.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("schedule")
@DisplayName("ScheduleReferenceLoader")
class ScheduleReferenceLoaderUnitTest {

    private ScheduleTemplateCodeDao templateCodeDao;
    private LookupListDao lookupListDao;
    private ScheduleReferenceLoader loader;

    @BeforeEach
    void setUp() {
        templateCodeDao = mock(ScheduleTemplateCodeDao.class);
        lookupListDao = mock(LookupListDao.class);
        loader = new ScheduleReferenceLoader(templateCodeDao, lookupListDao);
    }

    private static ScheduleTemplateCode code(Character letter, String description, String duration,
            String colour, String confirm) {
        ScheduleTemplateCode code = new ScheduleTemplateCode();
        code.setCode(letter);
        code.setDescription(description);
        code.setDuration(duration);
        code.setColor(colour);
        code.setConfirm(confirm);
        return code;
    }

    private static LookupListItem item(Integer id, String label) {
        LookupListItem item = new LookupListItem();
        item.setId(id);
        item.setLabel(label);
        return item;
    }

    private static LookupList reasons(LookupListItem... items) {
        LookupList list = new LookupList();
        list.setName("reasonCode");
        list.setItems(new ArrayList<>(Arrays.asList(items)));
        return list;
    }

    @Nested
    @DisplayName("template codes")
    class TemplateCodes {

        @Test
        @DisplayName("should key each code by its letter with its description, duration, colour and rule")
        void shouldKeyEachCode_byLetter() {
            when(templateCodeDao.findAll()).thenReturn(List.of(
                    code('A', "FAKE Annual", "30", " #ff0000 ", "Yes"),
                    code('B', "FAKE Brief", "15", "#00ff00", "Day")));

            Map<Character, TemplateCode> codes = loader.templateCodes();

            assertThat(codes).containsOnlyKeys('A', 'B');
            assertThat(codes.get('A')).isEqualTo(new TemplateCode('A', "FAKE Annual", 30, "#ff0000", "Yes"));
            assertThat(codes.get('B')).isEqualTo(new TemplateCode('B', "FAKE Brief", 15, "#00ff00", "Day"));
        }

        @Test
        @DisplayName("should add the # to a hex colour stored without it, as the legacy bgcolor reads it")
        void shouldAddHash_forBareHexColour() {
            when(templateCodeDao.findAll()).thenReturn(List.of(
                    code('A', "FAKE", "15", "1b2c3d", null), code('B', "FAKE", "15", " FA0 ", null),
                    code('C', "FAKE", "15", "#abc", null), code('D', "FAKE", "15", "beige", null),
                    code('E', "FAKE", "15", "1b2c3", null)));

            Map<Character, TemplateCode> codes = loader.templateCodes();

            assertThat(codes.get('A').colour()).isEqualTo("#1b2c3d");
            assertThat(codes.get('B').colour()).isEqualTo("#FA0");
            assertThat(codes.get('C').colour()).isEqualTo("#abc");
            assertThat(codes.get('D').colour()).isEqualTo("beige");
            assertThat(codes.get('E').colour()).isEqualTo("1b2c3");
        }

        @Test
        @DisplayName("should paint a code without a colour in the legacy default colour")
        void shouldUseDefaultColour_forMissingOrBlankColour() {
            when(templateCodeDao.findAll()).thenReturn(List.of(
                    code('A', "FAKE", "15", null, null), code('B', "FAKE", "15", "  ", null)));

            Map<Character, TemplateCode> codes = loader.templateCodes();

            assertThat(codes.get('A').colour()).isEqualTo(ScheduleReferenceLoader.DEFAULT_TEMPLATE_COLOUR);
            assertThat(codes.get('B').colour()).isEqualTo(ScheduleReferenceLoader.DEFAULT_TEMPLATE_COLOUR);
        }

        @Test
        @DisplayName("should give an empty description and rule when none is stored")
        void shouldGiveEmptyText_forMissingDescriptionAndRule() {
            when(templateCodeDao.findAll()).thenReturn(List.of(code('A', null, "15", "#123456", null)));

            TemplateCode code = loader.templateCodes().get('A');

            assertThat(code.description()).isEmpty();
            assertThat(code.confirm()).isEmpty();
        }

        @ParameterizedTest(name = "duration \"{0}\" books {1} minutes")
        @CsvSource(value = {"' 20 '|20", "abc|0", "-5|0", "''|0", "NULL|0"}, delimiter = '|', nullValues = "NULL")
        @DisplayName("should read the duration as whole non-negative minutes")
        void shouldReadDuration_asWholeNonNegativeMinutes(String stored, int minutes) {
            when(templateCodeDao.findAll()).thenReturn(List.of(code('A', "FAKE", stored, "#123456", "")));

            assertThat(loader.templateCodes().get('A').duration()).isEqualTo(minutes);
        }

        @Test
        @DisplayName("should skip a missing row and a row without a code letter")
        void shouldSkipRows_withoutCodeLetter() {
            List<ScheduleTemplateCode> rows = new ArrayList<>();
            rows.add(null);
            rows.add(code(null, "FAKE no letter", "15", "#123456", ""));
            rows.add(code('C', "FAKE", "15", "#123456", ""));
            when(templateCodeDao.findAll()).thenReturn(rows);

            assertThat(loader.templateCodes()).containsOnlyKeys('C');
        }

        @Test
        @DisplayName("should keep a letter's last row by id, whatever order the rows arrive in")
        void shouldKeepLastRowById_whenLetterHasTwoRows() {
            // The ON and BC reference data give C twice; the legacy day sheet keeps the later one.
            ScheduleTemplateCode onCall = code('C', "FAKE On Call Clinic", "15", "green", "Onc");
            ReflectionTestUtils.setField(onCall, "id", 23);
            ScheduleTemplateCode audit = code('C', "FAKE Chart Audit Rounds", "15", "", "N");
            ReflectionTestUtils.setField(audit, "id", 8);
            when(templateCodeDao.findAll()).thenReturn(List.of(onCall, audit), List.of(audit, onCall));

            assertThat(loader.templateCodes().get('C').confirm()).isEqualTo("Onc");
            assertThat(loader.templateCodes().get('C').confirm()).isEqualTo("Onc");
        }

        @Test
        @DisplayName("should hand back a map the caller cannot change")
        void shouldReturnUnmodifiableMap_forTemplateCodes() {
            when(templateCodeDao.findAll()).thenReturn(List.of(code('A', "FAKE", "15", "#123456", "")));

            Map<Character, TemplateCode> codes = loader.templateCodes();

            assertThatThrownBy(() -> codes.put('Z', null)).isInstanceOf(UnsupportedOperationException.class);
        }
    }

    @Nested
    @DisplayName("reason labels")
    class ReasonLabels {

        @Test
        @DisplayName("should key each trimmed reason label by its lookup item id")
        void shouldKeyTrimmedLabels_byItemId() {
            when(lookupListDao.findByName("reasonCode"))
                    .thenReturn(reasons(item(1, " FAKE Follow-up "), item(2, "FAKE Consult")));

            assertThat(loader.reasonLabels()).containsExactlyInAnyOrderEntriesOf(
                    Map.of(1, "FAKE Follow-up", 2, "FAKE Consult"));
        }

        @Test
        @DisplayName("should skip a missing item and an item without an id")
        void shouldSkipItems_withoutId() {
            when(lookupListDao.findByName("reasonCode"))
                    .thenReturn(reasons(null, item(null, "FAKE orphan"), item(3, "FAKE Kept")));

            assertThat(loader.reasonLabels()).containsOnlyKeys(3);
        }

        @Test
        @DisplayName("should give no labels when the clinic has no reason code list")
        void shouldGiveNoLabels_whenListMissing() {
            when(lookupListDao.findByName("reasonCode")).thenReturn(null);

            assertThat(loader.reasonLabels()).isEmpty();
        }

        @Test
        @DisplayName("should give no labels when the reason code list has no items")
        void shouldGiveNoLabels_whenListHasNoItems() {
            LookupList list = new LookupList();
            list.setItems(null);
            when(lookupListDao.findByName("reasonCode")).thenReturn(list);

            assertThat(loader.reasonLabels()).isEmpty();
        }
    }

    @Nested
    @DisplayName("the template code in force")
    class TemplateCodeInForce {

        @Test
        @DisplayName("should read the one code from the database, past the cache, as templateCodes shapes it")
        void shouldReadCodePastCache_forTemplateCodeInForce() {
            when(templateCodeDao.findByCodeUncached('A')).thenReturn(code('A', "FAKE Annual", " 30 ", "ff0000", "Yes"));

            assertThat(loader.templateCodeInForce('A'))
                    .contains(new TemplateCode('A', "FAKE Annual", 30, "#ff0000", "Yes"));
            verify(templateCodeDao).findByCodeUncached('A');
            verify(templateCodeDao, never()).findAll();
            verify(templateCodeDao, never()).getByCode(anyChar());
        }

        @Test
        @DisplayName("should give the legacy default colour and empty text to a code stored without them")
        void shouldUseDefaults_forTemplateCodeInForceWithoutColourOrText() {
            when(templateCodeDao.findByCodeUncached('B')).thenReturn(code('B', null, "15", " ", null));

            assertThat(loader.templateCodeInForce('B')).contains(
                    new TemplateCode('B', "", 15, ScheduleReferenceLoader.DEFAULT_TEMPLATE_COLOUR, ""));
        }

        @Test
        @DisplayName("should find no code for a letter no code has, or a row without its letter")
        void shouldReturnEmpty_forUndefinedLetter() {
            when(templateCodeDao.findByCodeUncached('Z')).thenReturn(null);
            when(templateCodeDao.findByCodeUncached('Y')).thenReturn(code(null, "FAKE", "15", "#123456", ""));

            assertThat(loader.templateCodeInForce('Z')).isEmpty();
            assertThat(loader.templateCodeInForce('Y')).isEmpty();
        }
    }

    @Nested
    @DisplayName("freshness")
    class Freshness {

        @Test
        @DisplayName("should show an edit at once, from whichever screen made it")
        void shouldShowEdit_onNextRead() {
            when(templateCodeDao.findAll())
                    .thenReturn(List.of(code('A', "FAKE old", "15", "#123456", "")))
                    .thenReturn(List.of(code('A', "FAKE new", "15", "#123456", "")));
            when(lookupListDao.findByName("reasonCode"))
                    .thenReturn(reasons(item(1, "FAKE old")))
                    .thenReturn(reasons(item(1, "FAKE new")));
            loader.templateCodes();
            loader.reasonLabels();

            assertThat(loader.templateCodes().get('A').description()).isEqualTo("FAKE new");
            assertThat(loader.reasonLabels()).containsEntry(1, "FAKE new");
            verify(templateCodeDao, times(2)).findAll();
            verify(lookupListDao, times(2)).findByName("reasonCode");
        }

        @Test
        @DisplayName("should let a failed read fail, and read again on the next request")
        void shouldReadAgain_afterFailedLoad() {
            when(templateCodeDao.findAll())
                    .thenThrow(new IllegalStateException("FAKE database unavailable"))
                    .thenReturn(List.of(code('A', "FAKE", "15", "#123456", "")));

            assertThatThrownBy(loader::templateCodes).isInstanceOf(IllegalStateException.class);
            assertThat(loader.templateCodes()).containsOnlyKeys('A');
            verify(templateCodeDao, times(2)).findAll();
        }
    }
}
