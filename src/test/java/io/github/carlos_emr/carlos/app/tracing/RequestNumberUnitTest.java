/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app.tracing;

import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

import org.apache.logging.log4j.ThreadContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The number of a request, in its own thread and in the work it hands to others. */
@Tag("unit")
@DisplayName("Request number")
class RequestNumberUnitTest {

    @AfterEach
    void leaveNoNumber() {
        ThreadContext.remove(RequestNumber.KEY);
    }

    @Test
    @DisplayName("should be the same from the beginning to the end of a request")
    void shouldStayTheSame_duringARequest() {
        RequestNumber.begin();
        String number = RequestNumber.current();

        assertThat(UUID.fromString(number)).hasToString(number);
        assertThat(RequestNumber.current()).isEqualTo(number);
        assertThat(ThreadContext.get(RequestNumber.KEY)).isEqualTo(number);
    }

    @Test
    @DisplayName("should be another one for the next request of the same thread")
    void shouldChange_forTheNextRequest() {
        RequestNumber.begin();
        String first = RequestNumber.current();
        RequestNumber.end();
        assertThat(ThreadContext.get(RequestNumber.KEY)).isNull();

        RequestNumber.begin();
        assertThat(ThreadContext.get(RequestNumber.KEY)).isNotNull().isNotEqualTo(first);
    }

    @Test
    @DisplayName("should be a fresh one for each failure outside a request")
    void shouldBeFresh_outsideARequest() {
        String first = RequestNumber.current();

        assertThat(UUID.fromString(first)).hasToString(first);
        assertThat(RequestNumber.current()).isNotEqualTo(first);
        assertThat(ThreadContext.get(RequestNumber.KEY)).isNull();
    }

    @Test
    @DisplayName("should go with a task to the thread that runs it, and not stay there")
    void shouldGoWithATask_toAnotherThread() throws Exception {
        RequestNumber.begin();
        String number = RequestNumber.current();
        AtomicReference<String> during = new AtomicReference<>();
        AtomicReference<String> afterwards = new AtomicReference<>("not looked at");

        try (ExecutorService other = Executors.newSingleThreadExecutor()) {
            other.submit(RequestNumber.carry(() -> during.set(ThreadContext.get(RequestNumber.KEY)))).get();
            other.submit(() -> afterwards.set(ThreadContext.get(RequestNumber.KEY))).get();
        }

        assertThat(during.get()).isEqualTo(number);
        assertThat(afterwards.get()).isNull();
    }

    @Test
    @DisplayName("should belong to the request again after a task of another one, even if the task failed")
    void shouldComeBack_afterATaskInTheSameThread() {
        RequestNumber.begin();
        String first = RequestNumber.current();
        AtomicReference<String> during = new AtomicReference<>();
        Runnable task = new RequestNumberTaskDecorator().decorate(() -> {
            during.set(ThreadContext.get(RequestNumber.KEY));
            throw new IllegalStateException("FAKE");
        });
        RequestNumber.begin();
        String second = RequestNumber.current();

        assertThatThrownBy(task::run).isInstanceOf(IllegalStateException.class);

        assertThat(during.get()).isEqualTo(first);
        assertThat(ThreadContext.get(RequestNumber.KEY)).isEqualTo(second);
    }

    @Test
    @DisplayName("should not be made up for a task that no request started")
    void shouldLeaveATaskAlone_outsideARequest() {
        Runnable task = () -> { };

        assertThat(RequestNumber.carry(task)).isSameAs(task);
    }
}
