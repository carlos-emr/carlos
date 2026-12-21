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
    @DisplayName("the saved view is read while the session lock is held")
    void shouldReadSavedGroup_whileHoldingSessionMutex() {
        Object mutex = WebUtils.getSessionMutex(request.getSession());
        AtomicReference<Boolean> held = new AtomicReference<>();
        when(settingsLoader.savedGroup(SELF)).thenAnswer(read -> {
            held.set(Thread.holdsLock(mutex));
            return "FAKE Saved";
        });

        loader.load(request, SELF);

        assertThat(held.get()).isTrue();
    }

    @Test
    @DisplayName("a context change that saves a group and a site waits for a read in progress, so the read keeps one pair")
    void shouldKeepOnePair_whenContextChangeSavesGroupConcurrently() throws Exception {
        HttpSession session = request.getSession();
        session.setAttribute("site_selected", "FAKE Clinic");
        Object mutex = WebUtils.getSessionMutex(session);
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
        // What ScheduleWorkspaceContextAction does under the same lock: save the group, then the site.
        Thread change = new Thread(() -> {
            synchronized (mutex) {
                savedGroup.set("FAKE New");
                session.setAttribute("site_selected", "FAKE Annex");
            }
        });
        change.start();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (change.getState() != Thread.State.BLOCKED && System.nanoTime() < deadline) {
            Thread.onSpinWait();
        }
        assertThat(change.getState()).as("the change waits for the read").isEqualTo(Thread.State.BLOCKED);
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
