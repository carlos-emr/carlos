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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.service;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.stubbing.Answer;

import io.github.carlos_emr.carlos.prescript.service.DrugRefUpdateService.Version;
import io.github.carlos_emr.carlos.prescript.util.RxDrugRef;
import io.github.carlos_emr.carlos.test.logging.LogCapture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Named.named;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("The version of the drug database and its update")
@Tag("unit")
@Tag("rx")
class DrugRefUpdateServiceUnitTest {

    private static final Map<String, String> CURRENT = version("2026-12-25 00:00:00");
    private static final Map<String, String> NEWER = version("2026-12-26 00:00:00");
    private static final Map<String, String> UPDATING = version("updating");
    private static final Map<String, String> NEVER_UPDATED = version(null);

    /** What an administrator can ask while a prescribing page is asking, too. */
    private static final List<Named<Consumer<DrugRefUpdateService>>> REFRESHES = List.of(
            named("start of an update", DrugRefUpdateService::startUpdate),
            named("status", DrugRefUpdateService::updateStatus),
            named("fresh version", service -> service.version(true)));

    /** Each question goes to the next of these clients, so a test also shows how often DrugRef is asked. */
    private final Deque<RxDrugRef> clients = new ArrayDeque<>();
    private final AtomicLong now = new AtomicLong();
    private final DrugRefUpdateService service = new DrugRefUpdateService(clients::removeFirst, now::get);

    @Test
    void shouldKeepAnAnswer_forOneMinute() throws Exception {
        clients.add(answering(CURRENT));
        clients.add(answering(NEWER));

        assertThat(service.version(false)).isEqualTo(new Version(CURRENT, false));
        now.set(TimeUnit.SECONDS.toNanos(60) - 1);
        assertThat(service.version(false)).isEqualTo(new Version(CURRENT, true));
        now.incrementAndGet();
        assertThat(service.version(false)).isEqualTo(new Version(NEWER, false));
    }

    @Test
    void shouldKeepAnAnswer_fromADatabaseThatWasNeverUpdated() throws Exception {
        clients.add(answering(NEVER_UPDATED));

        service.version(false);

        assertThat(service.version(false)).isEqualTo(new Version(NEVER_UPDATED, true));
    }

    @Test
    void shouldAskDrugRef_whenAFreshVersionIsWanted() throws Exception {
        clients.add(answering(CURRENT));
        clients.add(answering(NEWER));
        service.version(false);

        assertThat(service.version(true)).isEqualTo(new Version(NEWER, false));
    }

    @Test
    void shouldAskAgain_whenDrugRefWasUpdating() throws Exception {
        clients.add(answering(UPDATING));
        clients.add(answering(NEWER));

        assertThat(service.version(false).values()).isEqualTo(UPDATING);
        assertThat(service.version(false).values()).isEqualTo(NEWER);
    }

    @Test
    void shouldAskAgain_whenDrugRefDidNotAnswer() throws Exception {
        clients.add(failing());
        clients.add(answering(CURRENT));

        assertThat(service.version(false).values()).containsOnlyKeys("lastUpdate", "drugDatabase", "version")
                .allSatisfy((name, value) -> assertThat(value).isNull());
        assertThat(service.version(false).values()).isEqualTo(CURRENT);
    }

    @ParameterizedTest
    @FieldSource("REFRESHES")
    void shouldForgetTheAnswer_whenAnAdministratorAsks(Consumer<DrugRefUpdateService> refresh) throws Exception {
        clients.add(answering(CURRENT));
        clients.add(answering(UPDATING));
        clients.add(answering(NEWER));
        service.version(false);

        refresh.accept(service);

        assertThat(service.version(false)).isEqualTo(new Version(NEWER, false));
    }

    @ParameterizedTest
    @FieldSource("REFRESHES")
    void shouldNotKeepAnOldAnswer_whenAnAdministratorAskedMeanwhile(Consumer<DrugRefUpdateService> refresh) throws Exception {
        clients.add(answering(_ -> {
            refresh.accept(service);
            return CURRENT;
        }));
        clients.add(answering(UPDATING));
        clients.add(answering(NEWER));

        assertThat(service.version(false).values()).isEqualTo(CURRENT);
        assertThat(service.version(false)).isEqualTo(new Version(NEWER, false));
    }

    @ParameterizedTest
    @FieldSource("REFRESHES")
    void shouldNotKeepAnOldAnswer_whileAnAdministratorWaits(Consumer<DrugRefUpdateService> refresh) throws Exception {
        clients.add(answering(_ -> {
            assertThat(service.version(false).values()).isEqualTo(CURRENT);
            return UPDATING;
        }));
        clients.add(answering(CURRENT));
        clients.add(answering(NEWER));

        refresh.accept(service);

        assertThat(service.version(false)).isEqualTo(new Version(NEWER, false));
    }

    @Test
    void shouldKeepAnAnswerAgain_whenTheLastOfTwoAdministratorsHasHisAnswer() throws Exception {
        clients.add(answering(_ -> {
            service.updateStatus();
            assertThat(service.version(false).values()).isEqualTo(CURRENT);
            return UPDATING;
        }));
        clients.add(answering(UPDATING));
        clients.add(answering(CURRENT));
        clients.add(answering(NEWER));

        service.updateStatus();

        assertThat(service.version(false)).isEqualTo(new Version(NEWER, false));
        assertThat(service.version(false)).isEqualTo(new Version(NEWER, true));
    }

    @Test
    void shouldKeepAFreshAnswer_whenAnOlderQuestionFailsLater() throws Exception {
        clients.add(answering(_ -> {
            service.version(true);
            throw new IOException("DrugRef down");
        }));
        clients.add(answering(NEWER));

        service.version(false);

        assertThat(service.version(false)).isEqualTo(new Version(NEWER, true));
    }

    /** The first question is answered while the second one is open, and then the second one fails. */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldForgetTheAnswer_whenALaterQuestionFails(boolean firstIsFresh) throws Exception {
        var firstIsOpen = new CountDownLatch(1);
        var secondIsOpen = new CountDownLatch(1);
        var firstIsAnswered = new CountDownLatch(1);
        clients.add(answering(_ -> {
            firstIsOpen.countDown();
            assertThat(secondIsOpen.await(5, TimeUnit.SECONDS)).isTrue();
            return CURRENT;
        }));
        clients.add(answering(_ -> {
            secondIsOpen.countDown();
            assertThat(firstIsAnswered.await(5, TimeUnit.SECONDS)).isTrue();
            throw new IOException("DrugRef down");
        }));
        clients.add(answering(NEWER));

        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> service.version(firstIsFresh));
            assertThat(firstIsOpen.await(5, TimeUnit.SECONDS)).isTrue();
            var second = pool.submit(() -> service.version(false));
            assertThat(first.get(10, TimeUnit.SECONDS).values()).isEqualTo(CURRENT);
            firstIsAnswered.countDown();
            assertThat(second.get(10, TimeUnit.SECONDS).values()).containsEntry("lastUpdate", null);
        }

        assertThat(service.version(false)).isEqualTo(new Version(NEWER, false));
    }

    @Test
    void shouldAnswerNothing_whenTheStartIsNotConfirmed() throws Exception {
        clients.add(answering(NEWER));
        clients.add(failing());

        assertThat(service.startUpdate()).isEqualTo("running");
        assertThat(service.startUpdate()).isNull();
    }

    @Test
    void shouldAnswerUnavailable_whenDrugRefKnowsNoStatus() throws Exception {
        clients.add(failing());

        assertThat(service.updateStatus()).isEqualTo(RxDrugRef.unavailableStatus());
    }

    @Test
    void shouldLogNoAddressAndNoPassword_whenDrugRefFails() throws Exception {
        RxDrugRef broken = mock(RxDrugRef.class);
        when(broken.verify()).thenThrow(new IllegalStateException("FAKE_ADDRESS", new IOException("FAKE_PASSWORD")));
        clients.add(broken);

        try (LogCapture logs = LogCapture.forLogger(DrugRefUpdateService.class)) {
            service.version(false);

            assertThat(logs.messages()).singleElement().asString().contains("verify", "IllegalStateException").doesNotContain("FAKE");
            assertThat(logs.events()).allSatisfy(event -> assertThat(event.getThrown()).isNull());
        }
    }

    private static RxDrugRef answering(Map<String, String> version) throws Exception {
        return answering(_ -> version);
    }

    /** A client that does the same for each of its questions before it answers. */
    private static RxDrugRef answering(Answer<Map<String, String>> version) throws Exception {
        RxDrugRef client = mock(RxDrugRef.class);
        when(client.verify()).thenAnswer(version);
        when(client.getUpdateStatus()).thenAnswer(version);
        when(client.updateDB()).thenAnswer(call -> {
            version.answer(call);
            return "running";
        });
        return client;
    }

    private static RxDrugRef failing() throws Exception {
        return answering(_ -> {
            throw new IOException("DrugRef down");
        });
    }

    private static Map<String, String> version(String lastUpdate) {
        Map<String, String> values = new HashMap<>(Map.of("drugDatabase", "DPD", "version", "2026.1"));
        values.put("lastUpdate", lastUpdate);
        return values;
    }
}
