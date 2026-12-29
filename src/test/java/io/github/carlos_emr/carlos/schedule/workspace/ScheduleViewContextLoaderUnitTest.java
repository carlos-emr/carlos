/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.SELF;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.loggedIn;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.util.WebUtils;

import jakarta.servlet.http.HttpSession;

/**
 * {@link ScheduleViewContextLoader} reads the session's site, mobile flag and schedule view, the
 * saved view included, as one snapshot under the lock the context action changes them under
 * (#7452).
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("schedule")
@DisplayName("ScheduleViewContextLoader")
class ScheduleViewContextLoaderUnitTest {

    private ScheduleWorkspaceSettingsLoader settingsLoader;
    private ScheduleViewContextLoader loader;
    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        settingsLoader = mock(ScheduleWorkspaceSettingsLoader.class);
        loader = new ScheduleViewContextLoader(settingsLoader);
        request = ScheduleWorkspaceFixtures.request("GET", loggedIn(SELF));
    }

    @Test
    @DisplayName("without a session-only view, the saved view is the group in effect")
    void shouldSnapshotSavedGroup_whenSessionHasNoGroup() {
        request.getSession().setAttribute("site_selected", "FAKE Clinic");
        request.getSession().setAttribute("mobileOptimized", Boolean.TRUE);
        when(settingsLoader.savedGroup(SELF)).thenReturn("FAKE Saved");

        assertThat(loader.load(request, SELF))
                .isEqualTo(new ScheduleRangeComposer.ViewContext("/carlos", "FAKE Clinic", true, null, "FAKE Saved"));
    }

    @Test
    @DisplayName("a session-only view is the group in effect, and the saved one is not read")
    void shouldUseSessionGroup_whenChosenForSession() {
        request.getSession().setAttribute(ScheduleRangeComposer.ViewContext.SESSION_GROUP, "FAKE Group");

        assertThat(loader.load(request, SELF))
                .isEqualTo(new ScheduleRangeComposer.ViewContext("/carlos", null, false, "FAKE Group", "FAKE Group"));
        verifyNoInteractions(settingsLoader);
    }

    @Test
    @DisplayName("session values of the wrong type are ignored, and no session gives an empty context")
    void shouldIgnoreForeignSessionValues_forViewContext() {
        request.getSession().setAttribute("site_selected", 7);
        request.getSession().setAttribute(ScheduleRangeComposer.ViewContext.SESSION_GROUP, List.of("FAKE Group"));
        when(settingsLoader.savedGroup(SELF)).thenReturn(".default");
        MockHttpServletRequest anonymous = ScheduleWorkspaceFixtures.request("GET", null);

        assertThat(loader.load(request, SELF))
                .isEqualTo(new ScheduleRangeComposer.ViewContext("/carlos", null, false, null, ".default"));
        assertThat(loader.load(anonymous, SELF))
                .isEqualTo(new ScheduleRangeComposer.ViewContext("/carlos", null, false, null, null));
        assertThat(anonymous.getSession(false)).isNull();
    }

    @Test
    @DisplayName("the saved view is read outside the session mutex so concurrent reads run in parallel")
    void shouldReadSavedGroup_outsideSessionMutexAndInParallel() throws Exception {
        Object mutex = WebUtils.getSessionMutex(request.getSession());
        AtomicReference<Boolean> held = new AtomicReference<>();
        CountDownLatch bothReading = new CountDownLatch(2);
        when(settingsLoader.savedGroup(SELF)).thenAnswer(read -> {
            held.set(Thread.holdsLock(mutex));
            bothReading.countDown();
            assertThat(bothReading.await(10, TimeUnit.SECONDS))
                    .as("two concurrent reads share the read lock without serializing on DB I/O").isTrue();
            return "FAKE Saved";
        });

        CompletableFuture<ScheduleRangeComposer.ViewContext> first =
                CompletableFuture.supplyAsync(() -> loader.load(request, SELF));
        CompletableFuture<ScheduleRangeComposer.ViewContext> second =
                CompletableFuture.supplyAsync(() -> loader.load(request, SELF));

        assertThat(first.get(10, TimeUnit.SECONDS).group()).isEqualTo("FAKE Saved");
        assertThat(second.get(10, TimeUnit.SECONDS).group()).isEqualTo("FAKE Saved");
        assertThat(held.get()).isFalse();
    }

    @Test
    @DisplayName("a context change that saves a group and a site waits for a read in progress, so the read keeps one pair")
    void shouldKeepOnePair_whenContextChangeSavesGroupConcurrently() throws Exception {
        HttpSession session = request.getSession();
        session.setAttribute("site_selected", "FAKE Clinic");
        java.util.concurrent.locks.Lock writeLock = ScheduleViewContextLoader.contextLock(session).writeLock();
        AtomicReference<String> savedGroup = new AtomicReference<>("FAKE Old");
        CountDownLatch reading = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        when(settingsLoader.savedGroup(SELF)).thenAnswer(read -> {
            reading.countDown();
            assertThat(release.await(10, TimeUnit.SECONDS)).isTrue();
            return savedGroup.get();
        });

        CompletableFuture<ScheduleRangeComposer.ViewContext> read =
                CompletableFuture.supplyAsync(() -> loader.load(request, SELF));
        assertThat(reading.await(10, TimeUnit.SECONDS)).isTrue();
        // What ScheduleWorkspaceContextController does under the same context write lock: save the group,
        // then update the session site under the memory-only session mutex.
        Thread change = new Thread(() -> {
            writeLock.lock();
            try {
                savedGroup.set("FAKE New");
                synchronized (WebUtils.getSessionMutex(session)) {
                    session.setAttribute("site_selected", "FAKE Annex");
                }
            } finally {
                writeLock.unlock();
            }
        });
        change.start();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (change.getState() != Thread.State.WAITING && System.nanoTime() < deadline) {
            Thread.onSpinWait();
        }
        assertThat(change.getState()).as("the change waits on the write lock for the read").isEqualTo(Thread.State.WAITING);
        release.countDown();
        change.join(TimeUnit.SECONDS.toMillis(10));

        assertThat(read.get(10, TimeUnit.SECONDS))
                .isEqualTo(new ScheduleRangeComposer.ViewContext("/carlos", "FAKE Clinic", false, null, "FAKE Old"));
        when(settingsLoader.savedGroup(SELF)).thenAnswer(again -> savedGroup.get());
        assertThat(loader.load(request, SELF))
                .isEqualTo(new ScheduleRangeComposer.ViewContext("/carlos", "FAKE Annex", false, null, "FAKE New"));
    }

    @Test
    @DisplayName("a context built without a snapshot reads the saved view when used, and a site override keeps the snapshot")
    void shouldKeepGroupSnapshot_whenSiteReplaced() {
        assertThat(new ScheduleRangeComposer.ViewContext("/carlos", null, false, "FAKE Group").group())
                .isEqualTo("FAKE Group");
        assertThat(new ScheduleRangeComposer.ViewContext("/carlos", null, false, null).group()).isNull();

        ScheduleRangeComposer.ViewContext snapshot =
                new ScheduleRangeComposer.ViewContext("/carlos", "FAKE Clinic", true, null, "FAKE Saved");
        assertThat(snapshot.withRememberedSite("FAKE Annex"))
                .isEqualTo(new ScheduleRangeComposer.ViewContext("/carlos", "FAKE Annex", true, null, "FAKE Saved"));
    }
}
