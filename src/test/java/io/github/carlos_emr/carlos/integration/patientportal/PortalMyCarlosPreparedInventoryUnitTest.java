/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.integration.patientportal;

import static io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosKeyTestFixtures.CLINIC;
import static io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosKeyTestFixtures.FIRST;
import static io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosKeyTestFixtures.SECOND;
import static io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosKeyTestFixtures.catalogue;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalClinicKeysPublishRequest.Key;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The operation-local cache of one prepared clinic key inventory: the first call prepares, later calls of the same
 * operation return that exact list, and a call whose clinic or previous inventory differs is refused rather than
 * answered from the saved list. Only the cache is under test; the keys are the shared fake fixtures, and nothing
 * here is inside a transaction (the failure hook it calls is a no-op without an owning operation).
 */
@DisplayName("PortalMyCarlosPreparedInventory")
class PortalMyCarlosPreparedInventoryUnitTest extends CarlosUnitTestBase {

    private static final String CONTEXT_CHANGED = "prepared inventory context changed";

    private final PortalMyCarlosPreparedInventory cache = new PortalMyCarlosPreparedInventory();

    /** A preparation that counts its calls and returns the given keys. */
    private static Supplier<List<Key>> counting(AtomicInteger calls, List<Key> keys) {
        return () -> {
            calls.incrementAndGet();
            return keys;
        };
    }

    /** A preparation that must not run: reaching it fails the test. */
    private static Supplier<List<Key>> unreachable() {
        return () -> {
            throw new AssertionError("the preparation ran although the list was already saved");
        };
    }

    @Test
    @DisplayName("should run the preparation once and return its keys on the first call")
    void shouldPrepareOnce_onTheFirstCall() {
        AtomicInteger calls = new AtomicInteger();

        List<Key> result = cache.get(CLINIC, null, counting(calls, List.of(FIRST)));

        assertThat(result).containsExactly(FIRST);
        assertThat(calls).hasValue(1);
    }

    @Test
    @DisplayName("should return the saved list without preparing again when the context is the same")
    void shouldReturnTheSavedList_whenTheContextIsTheSame() {
        List<Key> first = cache.get(CLINIC, null, counting(new AtomicInteger(), List.of(FIRST)));

        List<Key> second = cache.get(CLINIC, null, unreachable());

        assertThat(second).isSameAs(first);
    }

    @Test
    @DisplayName("should keep answering with the first list even if a later preparation would differ")
    void shouldKeepTheFirstList_whenALaterPreparationWouldDiffer() {
        cache.get(CLINIC, null, counting(new AtomicInteger(), List.of(FIRST)));
        AtomicInteger later = new AtomicInteger();

        List<Key> second = cache.get(CLINIC, null, counting(later, List.of(SECOND)));

        assertThat(second).containsExactly(FIRST);
        assertThat(later).hasValue(0);
    }

    @Test
    @DisplayName("should accept the very same previous inventory object on every call")
    void shouldAcceptTheSamePreviousObject_onEveryCall() {
        PortalMyCarlosKeyInventory previous = catalogue();
        List<Key> first = cache.get(CLINIC, previous, counting(new AtomicInteger(), List.of(FIRST)));

        List<Key> second = cache.get(CLINIC, previous, unreachable());

        assertThat(second).isSameAs(first);
    }

    @Test
    @DisplayName("should accept a different object holding the same stored inventory")
    void shouldAcceptAnEqualPreviousInventory_builtSeparately() {
        PortalMyCarlosKeyInventory one = catalogue();
        PortalMyCarlosKeyInventory other = catalogue();
        assertThat(other).isNotSameAs(one);
        assertThat(other.toStoredJson()).isEqualTo(one.toStoredJson());
        List<Key> first = cache.get(CLINIC, one, counting(new AtomicInteger(), List.of(FIRST)));

        List<Key> second = cache.get(CLINIC, other, unreachable());

        assertThat(second).isSameAs(first);
    }

    @Test
    @DisplayName("should refuse a call for another clinic once a list is saved")
    void shouldRefuse_whenTheClinicChanges() {
        cache.get(CLINIC, null, counting(new AtomicInteger(), List.of(FIRST)));

        assertThatThrownBy(() -> cache.get(CLINIC + "-other", null, unreachable()))
                .isInstanceOf(IllegalStateException.class).hasMessage(CONTEXT_CHANGED);
    }

    @Test
    @DisplayName("should refuse a call that now has a previous inventory after a first-time preparation")
    void shouldRefuse_whenAPreviousInventoryAppearsAfterAFirstPreparation() {
        cache.get(CLINIC, null, counting(new AtomicInteger(), List.of(FIRST)));

        assertThatThrownBy(() -> cache.get(CLINIC, catalogue(), unreachable()))
                .isInstanceOf(IllegalStateException.class).hasMessage(CONTEXT_CHANGED);
    }

    @Test
    @DisplayName("should refuse a call with no previous inventory after one prepared against an inventory")
    void shouldRefuse_whenThePreviousInventoryDisappears() {
        cache.get(CLINIC, catalogue(), counting(new AtomicInteger(), List.of(FIRST)));

        assertThatThrownBy(() -> cache.get(CLINIC, null, unreachable()))
                .isInstanceOf(IllegalStateException.class).hasMessage(CONTEXT_CHANGED);
    }

    @Test
    @DisplayName("should refuse a call whose previous inventory has other content")
    void shouldRefuse_whenThePreviousInventoryHasOtherContent() {
        PortalMyCarlosKeyInventory previous = catalogue();
        PortalMyCarlosKeyInventory other = PortalMyCarlosKeyInventory.create(CLINIC, List.of(FIRST, SECOND));
        assertThat(other.toStoredJson()).isNotEqualTo(previous.toStoredJson());
        cache.get(CLINIC, previous, counting(new AtomicInteger(), List.of(FIRST)));

        assertThatThrownBy(() -> cache.get(CLINIC, other, unreachable()))
                .isInstanceOf(IllegalStateException.class).hasMessage(CONTEXT_CHANGED);
    }

    @Test
    @DisplayName("should keep each operation's cache to itself")
    void shouldNotShareTheList_betweenTwoOperations() {
        PortalMyCarlosPreparedInventory otherOperation = new PortalMyCarlosPreparedInventory();
        cache.get(CLINIC, null, counting(new AtomicInteger(), List.of(FIRST)));
        AtomicInteger calls = new AtomicInteger();

        List<Key> result = otherOperation.get(CLINIC + "-other", catalogue(), counting(calls, List.of(SECOND)));

        assertThat(result).containsExactly(SECOND);
        assertThat(calls).hasValue(1);
        assertThat(cache.get(CLINIC, null, unreachable())).containsExactly(FIRST);
    }

    @Test
    @DisplayName("should return a copy that rejects an added or a removed key")
    void shouldReturnAnImmutableList_thatRejectsAddAndRemove() {
        // A mutable source: a list that was already immutable would reject changes even without the copy.
        List<Key> result = cache.get(CLINIC, null, counting(new AtomicInteger(), new ArrayList<>(List.of(FIRST))));

        assertThatThrownBy(() -> result.add(SECOND)).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> result.remove(0)).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(result::clear).isInstanceOf(UnsupportedOperationException.class);
        assertThat(result).containsExactly(FIRST);
    }

    @Test
    @DisplayName("should not follow later changes to the list the preparation handed over")
    void shouldCopyTheList_soLaterChangesToTheSourceAreNotSeen() {
        List<Key> source = new ArrayList<>(List.of(FIRST));
        List<Key> result = cache.get(CLINIC, null, () -> source);

        source.add(SECOND);

        assertThat(result).containsExactly(FIRST);
        assertThat(cache.get(CLINIC, null, unreachable())).containsExactly(FIRST);
    }

    @Test
    @DisplayName("should rethrow a failed preparation unchanged, and prepare on the next call")
    void shouldRethrowTheSameFailure_andPrepareOnTheNextCall() {
        IllegalArgumentException failure = new IllegalArgumentException("preparation failed");

        assertThatThrownBy(() -> cache.get(CLINIC, null, () -> {
            throw failure;
        })).isSameAs(failure);

        AtomicInteger calls = new AtomicInteger();
        assertThat(cache.get(CLINIC, null, counting(calls, List.of(FIRST)))).containsExactly(FIRST);
        assertThat(calls).hasValue(1);
    }

    @Test
    @DisplayName("should rethrow an error from the preparation unchanged, and prepare on the next call")
    void shouldRethrowTheSameError_andPrepareOnTheNextCall() {
        AssertionError error = new AssertionError("preparation error");

        assertThatThrownBy(() -> cache.get(CLINIC, null, () -> {
            throw error;
        })).isSameAs(error);

        assertThat(cache.get(CLINIC, null, counting(new AtomicInteger(), List.of(SECOND)))).containsExactly(SECOND);
    }

    @Test
    @DisplayName("should refuse a preparation that returns no list, and prepare on the next call")
    void shouldRefuse_whenThePreparationReturnsNothing() {
        assertThatThrownBy(() -> cache.get(CLINIC, null, () -> null)).isInstanceOf(NullPointerException.class);

        assertThat(cache.get(CLINIC, null, counting(new AtomicInteger(), List.of(FIRST)))).containsExactly(FIRST);
    }
}
