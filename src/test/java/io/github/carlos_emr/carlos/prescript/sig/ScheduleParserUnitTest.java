/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.sig;

import io.github.carlos_emr.carlos.prescript.sig.ScheduleParser.DurationResult;
import io.github.carlos_emr.carlos.prescript.sig.ScheduleParser.ScheduleResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for the spans {@link ScheduleParser} reports: each is taken from the match that decided
 * the field it belongs to, as offsets in the dosing text the parser was given.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("ScheduleParser spans")
class ScheduleParserUnitTest {

    private final ScheduleParser schedules = ScheduleParser.DEFAULT;

    /** A step whose dosing clause is the whole text, with no eye dose or sentence break. */
    private static SigStep step(String text) {
        return new SigStep(1, text, text, new EyeSiteResolver.EyeDoseClause(text, null, null), false, -1, -1,
                List.of());
    }

    private static String written(String text, TextSpan span) {
        return text.substring(span.start(), span.end());
    }

    @Test
    void shouldReportTheFrequencySpan_whereTheRateIsMatched() {
        String text = "Take 1 tab BID x 7 days";

        ScheduleResult schedule = schedules.readSchedule(step(text), false);

        assertThat(schedule.frequencyCode()).isEqualTo("BID");
        assertThat(schedule.frequencySpan()).isEqualTo(new TextSpan(10, 14));
        assertThat(schedule.frequencyRangeSpan()).isNull();
    }

    @Test
    void shouldReportTheRangeSpan_whenARangeOfFrequenciesWithholdsTheRate() {
        String text = "Take 1 tab 1-2 times daily x 7 days";

        ScheduleResult schedule = schedules.readSchedule(step(text), false);

        assertThat(schedule.frequencyCode()).isEmpty();
        assertThat(schedule.frequencySpan()).isNull();
        assertThat(schedule.frequencyRangeSpan()).isEqualTo(new TextSpan(11, 26));
        assertThat(written(text, schedule.frequencyRangeSpan())).isEqualTo("1-2 times daily");
    }

    @Test
    void shouldReadTheDoseAgainstTheFirstSentence_whenALaterSentenceAddsADose() {
        String text = "1 cap TID. Take 2 caps at bedtime";
        SigClauseSplitter splitter = SigClauseSplitter.DEFAULT;
        List<SigToken> tokens = SigLexer.DEFAULT.tokenize(text);
        String dosing = splitter.dosingClause(text);
        int sentenceBreak = splitter.laterDoseSentenceBreak(dosing, tokens);
        SigStep step = new SigStep(1, text, dosing, new EyeSiteResolver.EyeDoseClause(dosing, null, null), false,
                sentenceBreak, -1, List.of());

        ScheduleResult schedule = schedules.readSchedule(step, false);

        assertThat(step.scheduleHasLaterSentenceDose(false)).isTrue();
        assertThat(schedule.frequencySpan()).isNull();
        assertThat(schedule.frequencyCode()).isEmpty();
        assertThat(schedule.clarification()).isNull();
        assertThat(schedule.doseFrequencyCode()).isEqualTo("TID");
        assertThat(schedule.doseFrequencySpan()).isEqualTo(new TextSpan(5, 9));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
        "Take 1 tab BID x 7 days      | 17 | 23 | 7 days",
        "Take 1 tab daily x 5/7       | 19 | 22 | 5/7",
        "Take 1 tab BID for 5-7 days  | 19 | 27 | 5-7 days"
    })
    void shouldReportTheCourseSpan_whereTheCourseIsMatched(String text, int start, int end, String course) {
        ScheduleResult schedule = schedules.readSchedule(step(text), false);
        TextSpan rate = schedule.frequencySpan();

        DurationResult duration = schedules.readDuration(text, schedule.frequencyCode(), rate.start(), rate.end(),
                schedule.intermittent());

        assertThat(duration.span()).isEqualTo(new TextSpan(start, end));
        assertThat(written(text, duration.span())).isEqualTo(course);
    }

    @Test
    void shouldReportNoCourseSpan_whenNoCourseIsWritten() {
        String text = "Take 1 tab BID";
        ScheduleResult schedule = schedules.readSchedule(step(text), false);

        DurationResult duration = schedules.readDuration(text, schedule.frequencyCode(),
                schedule.frequencySpan().start(), schedule.frequencySpan().end(), schedule.intermittent());

        assertThat(duration.duration()).isEqualTo("0");
        assertThat(duration.span()).isNull();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
        "Take 1 tab daily 5 days a week x 4 weeks         | 16 | 40",
        "Take 1 tab daily 5 days on 2 days off x 4 weeks  | 16 | 47",
        "Take 1 tab BID every other week x 4 weeks        | 14 | 41"
    })
    void shouldReportTheCycleSpan_whereTheIntermittentCourseIsMatched(String text, int start, int end) {
        ScheduleResult schedule = schedules.readSchedule(step(text), false);
        TextSpan rate = schedule.frequencySpan();

        DurationResult duration = schedules.readDuration(text, schedule.frequencyCode(), rate.start(), rate.end(),
                schedule.intermittent());

        assertThat(schedule.intermittent().span()).isEqualTo(new TextSpan(start, end));
        assertThat(schedule.intermittent().span().start()).isEqualTo(rate.end());
        assertThat(duration.span()).isEqualTo(schedule.intermittent().span());
    }
}
