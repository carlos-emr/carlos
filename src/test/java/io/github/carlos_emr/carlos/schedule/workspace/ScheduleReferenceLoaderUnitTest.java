/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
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

import io.github.carlos_emr.carlos.commn.dao.LookupListDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao;
import io.github.carlos_emr.carlos.commn.model.LookupList;
import io.github.carlos_emr.carlos.commn.model.LookupListItem;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplateCode;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleReferenceLoader.TemplateCode;

/**
 * The clinic's schedule reference data (#7452): template codes keyed by letter with the legacy
 * default colour and a whole-minute duration, reason labels keyed by lookup item id, both held
 * until {@link ScheduleReferenceLoader#invalidate()}, and a failed load never held.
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
    @DisplayName("holding")
    class Holding {

        @Test
        @DisplayName("should read the clinic's reference data once while it is held")
        void shouldReadOnce_whileHeld() {
            when(templateCodeDao.findAll()).thenReturn(List.of(code('A', "FAKE", "15", "#123456", "")));
            when(lookupListDao.findByName("reasonCode")).thenReturn(reasons(item(1, "FAKE")));

            loader.templateCodes();
            loader.templateCodes();
            loader.reasonLabels();
            loader.reasonLabels();

            verify(templateCodeDao, times(1)).findAll();
            verify(lookupListDao, times(1)).findByName("reasonCode");
        }

        @Test
        @DisplayName("should read again after invalidate, as a template code edit asks")
        void shouldReadAgain_afterInvalidate() {
            when(templateCodeDao.findAll())
                    .thenReturn(List.of(code('A', "FAKE old", "15", "#123456", "")))
                    .thenReturn(List.of(code('A', "FAKE new", "15", "#123456", "")));
            when(lookupListDao.findByName("reasonCode"))
                    .thenReturn(reasons(item(1, "FAKE old")))
                    .thenReturn(reasons(item(1, "FAKE new")));
            loader.templateCodes();
            loader.reasonLabels();

            loader.invalidate();

            assertThat(loader.templateCodes().get('A').description()).isEqualTo("FAKE new");
            assertThat(loader.reasonLabels()).containsEntry(1, "FAKE new");
            verify(templateCodeDao, times(2)).findAll();
            verify(lookupListDao, times(2)).findByName("reasonCode");
        }

        @Test
        @DisplayName("should not hold a failed load, so the next request reads again")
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
