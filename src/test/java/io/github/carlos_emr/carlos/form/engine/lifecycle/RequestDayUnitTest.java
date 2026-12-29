/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.lifecycle;

import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.edit;
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.one;
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.port;
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.values;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Issue;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.AnswerPatch;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** A form that stays open past midnight. The page keeps its day, and what a request does has the day of the request. */
@Tag("unit")
class RequestDayUnitTest {
    private static final String FORM = "fake-day";
    private static final LocalDate OPENED = LocalDate.parse("2026-03-10");
    private static final LocalDate NEXT = OPENED.plusDays(1);
    private final FakeClinic site = new FakeClinic();
    private String token;

    @BeforeEach
    void open() throws FormRefusal {
        site.reads("fake.look@1", (_, _) -> one("value", new BigDecimal("2")), Map.of("day", port(ValueType.DATE, true))).gives(Map.of("value", ValueType.DECIMAL));
        site.writes("fake.tell@1", Map.of("day", port(ValueType.DATE, true)));
        site.install("""
                {"id": "fake-day", "pages": [{"items": [{"id": "seen", "type": "date", "text": "FAKE seen"}, {"id": "days", "type": "decimal", "text": "FAKE days"},
                   {"id": "due", "type": "date", "text": "FAKE due"}]}],
                 "behaviour": {
                   "prefill": [{"item": "seen", "value": {"fact": "today"}}],
                   "derived": {"openedOn": {"value": {"fact": "today"}}},
                   "calculations": [{"item": "due", "value": {"addDays": [{"fact": "today"}, {"item": "days"}]}}],
                   "checks": [{"id": "not-later", "items": ["seen"], "valid": {"le": [{"item": "seen"}, {"fact": "today"}]}, "message": "FAKE seen later than today"},
                              {"id": "new-day", "items": ["days"], "valid": {"eq": [{"derived": "openedOn"}, {"fact": "today"}]}, "severity": "warning",
                               "message": "FAKE opened on another day"}],
                   "operations": {"look": {"operation": "fake.look@1", "load": "demand", "input": {"day": {"fact": "today"}}}},
                   "effects": [{"id": "tell", "operation": "fake.tell@1", "on": ["saveExit"], "input": {"day": {"fact": "today"}}}]},
                 "storage": {"backend": "mapped", "source": "fakeDays", "record": {"id": "ID", "patient": "demographic_no"},
                   "fields": {"seen": {"column": "seen"}, "days": {"column": "days"}, "due": {"column": "due"}},
                   "columns": {"entered": {"set": "create", "value": {"fact": "today"}}}},
                 "reports": {"reports": {"print": {"shows": "current"}}}}
                """);
        token = site.open(FORM, "new").token();
    }

    @Test
    void shouldKeepTheDayOfTheOpening_forWhatThePageShows() throws FormRefusal {
        site.day(NEXT.toString());

        SaveOutcome saved = site.save(edit(token).set("days", "2"));

        assertThat(saved.record().answers().values()).containsEntry("seen", Answer.of("2026-03-10")).containsEntry("due", Answer.of("2026-03-12"));
        assertThat(saved.notices()).containsExactly(new OpenedForm.Notice("warning", "FAKE opened on another day"));
        // Also after a save.
        assertThat(site.save(edit(saved.token()).set("days", "3")).record().answers().values()).containsEntry("due", Answer.of("2026-03-13"));
    }

    @Test
    void shouldCheckAndWrite_withTheDayOfTheRequest() throws FormRefusal {
        assertThat(site.refused(edit(token).set("seen", "2026-03-11")).issues()).extracting(Issue::check).containsExactly("not-later");
        site.day(NEXT.toString());
        assertThat(site.refused(edit(token).set("seen", "2026-03-12")).issues()).extracting(Issue::check).containsExactly("not-later");

        site.save(edit(token).set("seen", "2026-03-11").complete());

        assertThat(site.chart()).singleElement().satisfies(entry -> assertThat(entry).containsEntry("day", NEXT));
        assertThat(site.operations.get("fake.tell@1").calls).singleElement().satisfies(call -> assertThat(call.today()).isEqualTo(NEXT));
        assertThat(site.revisions).singleElement().satisfies(revision -> assertThat(revision.values()).containsEntry("entered", "2026-03-11"));
    }

    /** In Vancouver it is still the evening of the 10th, and at noon in Greenwich already the 11th in Auckland. */
    @ParameterizedTest
    @CsvSource({"2026-03-11T05:30:00Z, America/Vancouver, 2026-03-10, 2026-03-11", "2026-03-11T06:59:59Z, America/Vancouver, 2026-03-10, 2026-03-11",
            "2026-03-11T07:00:00Z, America/Vancouver, 2026-03-11, 2026-03-12", "2026-03-10T12:00:00Z, Pacific/Auckland, 2026-03-11, 2026-03-12"})
    @DisplayName("COR-193: should count the future from the day of the clinic, and never refuse today")
    void shouldCountTheFuture_fromTheDayOfTheClinic(String moment, String zone, String today, String tomorrow) throws FormRefusal {
        site.moment(moment, zone);
        token = site.open(FORM, "new").token();

        assertThat(site.refused(edit(token).set("seen", tomorrow)).issues()).extracting(Issue::check).containsExactly("not-later");
        site.save(edit(token).set("seen", today).complete());

        assertThat(site.operations.get("fake.tell@1").calls).singleElement().satisfies(call -> assertThat(call.today()).isEqualTo(today));
    }

    @Test
    void shouldAskTheChart_withTheDayOfTheRequest() throws FormRefusal {
        site.day(NEXT.toString());

        site.lifecycle.invoke(site.user, site.session, token, "look", Map.of(), null);

        assertThat(site.operations.get("fake.look@1").inputs).singleElement().satisfies(input -> assertThat(input).containsEntry("day", NEXT));
        assertThat(site.operations.get("fake.look@1").calls).singleElement().satisfies(call -> assertThat(call.today()).isEqualTo(NEXT));
    }

    @Test
    void shouldPrint_withTheDayOfPrinting() throws FormRefusal {
        site.day(NEXT.toString());

        site.lifecycle.report(site.user, site.session, new ReportCommand(FORM, FakeClinic.PATIENT, null, null, token,
                new AnswerPatch(values("seen", "2026-03-11", "days", "2"), Map.of()), "print", null));

        var printed = site.printed.getLast();
        assertThat(printed.context().fact("today")).isEqualTo(NEXT);
        assertThat(printed.answers().values()).containsEntry("due", Answer.of("2026-03-12"));
    }

    @Test
    void shouldGiveTheSameAnswer_whenTheSaveIsRepeatedAfterMidnight() throws FormRefusal {
        var edit = edit(token).set("days", "2").complete();
        SaveOutcome first = site.save(edit);
        site.day(NEXT.toString());

        SaveOutcome again = site.save(edit);

        assertThat(again.replayed()).isTrue();
        assertThat(again.effects()).isEqualTo(first.effects()).hasSize(1);
        assertThat(site.chart()).hasSize(1);
    }

    @Test
    void shouldNotGoBackBeforeTheOpening_whenTheClockIsSetBack() throws FormRefusal {
        site.day("2026-03-09");

        site.save(edit(token).set("days", "2").complete());

        assertThat(site.chart()).singleElement().satisfies(entry -> assertThat(entry).containsEntry("day", OPENED));
    }

    @Test
    void shouldComputeTodayInOpeningZone_whenServerClockHasDifferentZone() throws FormRefusal {
        site.moment("2026-03-10T20:00:00Z", "America/Vancouver");
        token = site.open(FORM, "new").token();

        // At 05:30Z on March 11 it is already March 11 in UTC, but still March 10 in America/Vancouver (UTC-7).
        site.moment("2026-03-11T05:30:00Z", "UTC");
        assertThat(site.refused(edit(token).set("seen", "2026-03-11")).issues()).extracting(Issue::check).containsExactly("not-later");

        // At 07:00Z on March 11 it reaches midnight in America/Vancouver, advancing today to 2026-03-11.
        site.moment("2026-03-11T07:00:00Z", "UTC");
        site.save(edit(token).set("seen", "2026-03-11").complete());
        assertThat(site.operations.get("fake.tell@1").calls).singleElement().satisfies(call -> assertThat(call.today()).isEqualTo(NEXT));
    }
}
