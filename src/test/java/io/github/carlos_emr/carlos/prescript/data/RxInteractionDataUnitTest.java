/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.data;

import java.util.List;
import java.util.Vector;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.when;

@Tag("unit")
class RxInteractionDataUnitTest {
    @Test
    void shouldLeaveRequestContextBehind_whenSubmittingAPreload() throws Exception {
        var context = new InheritableThreadLocal<String>();
        var observed = new CompletableFuture<String>();
        context.set("synthetic request");
        try {
            assertThat(RxPreloads.submit(() -> observed.complete(context.get()))).isTrue();
            assertThat(observed.get(10, TimeUnit.SECONDS)).isNull();
        } finally {
            context.remove();
        }
    }

    @Test
    void shouldIsolateResults_whenDifferentCodeListsHaveTheSameHash() {
        var cache = new RxInteractionData();
        var first = new Vector<>(List.of("Aa", "Z"));
        var second = new Vector<>(List.of("BB", "Z"));
        assertThat(first.hashCode()).isEqualTo(second.hashCode());
        var match = new RxDrugData().new Interaction();
        match.effect = "warning";
        try (var calls = mockConstruction(RxDrugData.class, (data, context) -> {
            when(data.getInteractions(first)).thenReturn(new RxDrugData.Interaction[]{match});
            when(data.getInteractions(second)).thenReturn(new RxDrugData.Interaction[0]);
        })) {
            cache.getInteractions(first)[0].effect = "mutated";
            assertThat(cache.getInteractions(second)).isEmpty();
            assertThat(cache.getInteractions(new Vector<>(List.of("Z", " Aa ", "Aa")))[0].effect)
                    .isEqualTo("warning");
            assertThat(calls.constructed()).hasSize(2);
        }
    }

    @Test
    void shouldRunOutsideTheRequestThread_whenPreloadingDrugWarnings() throws Exception {
        var task = new FutureTask<>(Thread::currentThread);
        assertThat(RxPreloads.submit(task)).isTrue();
        Thread worker = task.get(10, TimeUnit.SECONDS);
        assertThat(worker).isNotSameAs(Thread.currentThread());
        assertThat(worker.isDaemon()).isTrue();
    }

    @Test
    void shouldRetry_whenDrugRefWasUnavailable() {
        var cache = new RxInteractionData();
        var codes = new Vector<>(List.of("A", "B"));
        try (var calls = mockConstruction(RxDrugData.class, (data, context) -> {
            if (context.getCount() == 1) when(data.getInteractions(any())).thenThrow(new IllegalStateException());
            else when(data.getInteractions(any())).thenReturn(new RxDrugData.Interaction[0]);
        })) {
            assertThat(cache.getInteractions(codes)).isNull();
            assertThat(cache.getInteractions(codes)).isEmpty();
            assertThat(calls.constructed()).hasSize(2);
        }
    }
}
