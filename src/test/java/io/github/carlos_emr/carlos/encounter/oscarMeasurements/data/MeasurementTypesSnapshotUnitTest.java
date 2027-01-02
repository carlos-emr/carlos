/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Affero General Public License as published by the
 * Free Software Foundation; either version 3 of the License, or (at your
 * option) any later version.
 * This program is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE. See the GNU Affero General Public License
 * for more details. You should have received a copy of the GNU Affero General
 * Public License along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * CARLOS EMR Project, https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.data;

import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.FlowSheetItem;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementInfo;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypeBeanHandler;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.concurrent.atomic.AtomicReference;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@Tag("unit")
@Isolated
class MeasurementTypesSnapshotUnitTest {
    private Object original;
    private Object originalRetry;
    private AtomicReference<Object> catalogRef;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void preserveSingleton() {
        catalogRef = (AtomicReference<Object>) org.springframework.test.util.ReflectionTestUtils
                .getField(MeasurementTypes.getInstance(), "catalog");
        original = catalogRef.getAndSet(null);
        originalRetry = ReflectionTestUtils.getField(MeasurementTypes.getInstance(), "retryAfterNanos");
        ReflectionTestUtils.setField(MeasurementTypes.getInstance(), "retryAfterNanos", null);
    }

    @AfterEach
    void restoreSingleton() {
        catalogRef.set(original);
        ReflectionTestUtils.setField(MeasurementTypes.getInstance(), "retryAfterNanos", originalRetry);
    }

    private MeasurementType type(int id, String name) {
        MeasurementType result = new MeasurementType();
        org.springframework.test.util.ReflectionTestUtils.setField(result, "id", id);
        result.setType(name); result.setValidation("1");
        return result;
    }

    private MockedStatic<SpringUtils> beans(MeasurementTypeDao types) {
        MockedStatic<SpringUtils> spring = mockStatic(SpringUtils.class);
        spring.when(() -> SpringUtils.getBean(MeasurementTypeDao.class)).thenReturn(types);
        spring.when(() -> SpringUtils.getBean(ValidationsDao.class)).thenReturn(mock(ValidationsDao.class));
        return spring;
    }

    private MeasurementTypes initial() {
        MeasurementTypeDao dao = mock(MeasurementTypeDao.class);
        when(dao.findAll()).thenReturn(List.of(type(101, "OLD")));
        try (var _ = beans(dao)) {
            MeasurementTypes registry = MeasurementTypes.getInstance();
            assertThat(registry.getByType("OLD")).isNotNull();
            return registry;
        }
    }

    @Test
    void shouldNotFailAnImport_whenTheFirstPostWriteRefreshFails() {
        MeasurementTypeDao types = mock(MeasurementTypeDao.class);
        when(types.findAll()).thenThrow(new IllegalStateException("FAKE database unavailable"))
                .thenReturn(List.of(type(101, "WT")));
        try (var _ = beans(types)) {
            MeasurementTypes.getInstance().reInit();
            assertThat(MeasurementTypes.getInstance().getByType("WT")).isNotNull();
        }
        verify(types, times(2)).findAll();
    }

    @Test
    void shouldKeepMeasurementsAndPreventions_whenOnlyBulkValidationLookupFails() {
        MeasurementTypeDao types = mock(MeasurementTypeDao.class);
        var weight = type(101, "WT");
        when(types.findAll()).thenReturn(List.of(weight));
        when(types.findByType("WT")).thenReturn(List.of(weight));
        ValidationsDao validations = mock(ValidationsDao.class);
        var numeric = new Validations();
        numeric.setName("numeric");
        when(validations.findAll()).thenThrow(new IllegalStateException("FAKE bulk query unavailable"));
        when(validations.find(Integer.valueOf(1))).thenReturn(numeric);
        try (var spring = mockStatic(SpringUtils.class)) {
            spring.when(() -> SpringUtils.getBean(MeasurementTypeDao.class)).thenReturn(types);
            spring.when(() -> SpringUtils.getBean(ValidationsDao.class)).thenReturn(validations);
            var sheet = new MeasurementFlowSheet();
            sheet.addListItem(new FlowSheetItem(Map.of("measurement_type", "WT")));
            sheet.addListItem(new FlowSheetItem(Map.of("prevention_type", "Flu")));
            var handler = new EctMeasurementTypeBeanHandler(types, validations);
            assertThat(sheet.getDisplayedMeasurementList(new MeasurementInfo(), handler)).containsExactly("WT", "Flu");
            assertThat(handler.getMeasurementType("WT").getValidationName()).isEqualTo("numeric");
            assertThat(handler.getMeasurementType("UNKNOWN")).isNull();
            verify(validations).findAll();
            assertThat(catalogRef.get()).isNull();

            // Simulate expiry without sleeping, then allow the next chart lookup to recover.
            ReflectionTestUtils.setField(MeasurementTypes.getInstance(), "retryAfterNanos", System.nanoTime() - 1);
            doReturn(List.of()).when(validations).findAll();
            assertThat(handler.getMeasurementType("WT")).isSameAs(MeasurementTypes.getInstance().getById("101"));
            verify(validations, times(2)).findAll();
        }
    }

    @Test
    void shouldRejectDeletedTypesAndRecheckChangedInstructions_whenABulkRefreshFails() {
        MeasurementTypes registry = initial();
        MeasurementTypeDao types = mock(MeasurementTypeDao.class);
        var rules = mock(ValidationsDao.class);
        when(rules.findAll()).thenThrow(new org.springframework.dao.QueryTimeoutException("FAKE bulk validation timeout"));
        try (var spring = beans(types)) {
            spring.when(() -> SpringUtils.getBean(ValidationsDao.class)).thenReturn(rules);
            registry.reInit();
            var handler = new EctMeasurementTypeBeanHandler(types, rules);
            assertThat(handler.getEntryType("OLD").type()).isNull();
            assertThat(handler.getMeasurementType("OLD")).isNull();
            assertThat(registry.getById("101")).isNotNull();

            var replacement = type(202, "OLD");
            replacement.setMeasuringInstruction("Updated instruction");
            when(types.findByType("OLD")).thenReturn(List.of(replacement));
            assertThat(handler.getMeasurementType("OLD").getMeasuringInstrc()).isEqualTo("Updated instruction");
            var timeout = new org.springframework.dao.QueryTimeoutException("FAKE single validation timeout");
            when(rules.find(Integer.valueOf(1))).thenThrow(timeout);
            assertThat(handler.getEntryType("OLD").unavailable()).isTrue();
            assertThatThrownBy(() -> handler.getMeasurementType("OLD")).isSameAs(timeout);
        }
    }

    @Test
    void shouldResumeCachedEntryLookups_whenARefreshRecoversWithoutAnotherWrite() {
        var registry = initial();
        var types = mock(MeasurementTypeDao.class);
        var replacement = type(202, "OLD");
        when(types.findAll()).thenThrow(new org.springframework.dao.QueryTimeoutException("FAKE bulk timeout"))
                .thenReturn(List.of(replacement));
        when(types.findByType("OLD")).thenReturn(List.of(replacement));
        try (var _ = beans(types)) {
            registry.reInit();
            var handler = new EctMeasurementTypeBeanHandler(types, mock(ValidationsDao.class));
            assertThat(handler.getMeasurementType("OLD").getId()).isEqualTo(202);
            assertThat(registry.isStale()).isTrue();
            verify(types).findAll();

            ReflectionTestUtils.setField(registry, "retryAfterNanos", System.nanoTime() - 1);
            var recovered = handler.getEntryType("OLD").type();
            assertThat(registry.isStale()).isFalse();
            assertThat(recovered).isSameAs(registry.getById("202")).isSameAs(handler.getMeasurementType("OLD"));
            assertThat(registry.getById("101")).isNull();
            verify(types, times(2)).findAll();
            verify(types).findByType("OLD");
        }
    }

    @Test
    void shouldResolveANewTypeDuringAnOutage_withoutReplacingTheLastCompleteCatalog() {
        MeasurementTypes registry = initial();
        MeasurementTypeDao types = mock(MeasurementTypeDao.class);
        var added = type(202, "NEW");
        when(types.findAll()).thenReturn(List.of(type(101, "OLD"), added));
        when(types.findByType("NEW")).thenReturn(List.of(added));
        ValidationsDao validations = mock(ValidationsDao.class);
        when(validations.findAll()).thenThrow(new IllegalStateException("FAKE bulk query unavailable"))
                .thenReturn(List.of());
        try (var spring = mockStatic(SpringUtils.class)) {
            spring.when(() -> SpringUtils.getBean(MeasurementTypeDao.class)).thenReturn(types);
            spring.when(() -> SpringUtils.getBean(ValidationsDao.class)).thenReturn(validations);
            var handler = new EctMeasurementTypeBeanHandler(types, validations);
            registry.reInit();
            assertThat(handler.getMeasurementType("NEW")).isNotNull();
            assertThat(registry.getById("202")).isNull();
            assertThat(handler.getMeasurementDisplayName("OLD")).isEqualTo("OLD");
            verify(types, never()).findByType("OLD");
            registry.reInit();
            assertThat(handler.getMeasurementType("NEW")).isSameAs(registry.getById("202"));
            assertThat(handler.getMeasurementType("MISSING")).isNull();
            verify(types).findByType("NEW");
            verify(types, never()).findByType("MISSING");
        }
    }

    @Test
    void shouldKeepMeasurementsAndPreventionsButRejectWrites_whenTheIndividualRuleIsAlsoUnavailable() {
        MeasurementTypeDao types = mock(MeasurementTypeDao.class);
        var weight = type(101, "WT");
        when(types.findAll()).thenReturn(List.of(weight));
        when(types.findByType("WT")).thenReturn(List.of(weight));
        ValidationsDao rules = mock(ValidationsDao.class);
        weight.setTypeDisplayName("Weight");
        var timeout = new org.springframework.dao.QueryTimeoutException("FAKE validation lookup failed");
        when(rules.findAll()).thenThrow(timeout);
        when(rules.find(Integer.valueOf(1))).thenThrow(timeout);
        try (var spring = beans(types)) {
            spring.when(() -> SpringUtils.getBean(ValidationsDao.class)).thenReturn(rules);
            var sheet = new MeasurementFlowSheet();
            sheet.addListItem(new FlowSheetItem(Map.of("measurement_type", "WT")));
            sheet.addListItem(new FlowSheetItem(Map.of("prevention_type", "Flu")));
            var handler = new EctMeasurementTypeBeanHandler(types, rules);
            assertThat(sheet.getDisplayedItems(new MeasurementInfo(), handler)).containsExactly(
                    new MeasurementFlowSheet.DisplayedItem("WT", "Weight"),
                    new MeasurementFlowSheet.DisplayedItem("Flu", "Flu"));
            verify(rules, never()).find(Integer.valueOf(1));
            assertThat(handler.getEntryType("WT")).isEqualTo(new EctMeasurementTypeBeanHandler.EntryType(null, true));
            assertThat(handler.getEntryType("UNKNOWN")).isEqualTo(new EctMeasurementTypeBeanHandler.EntryType(null, false));
            assertThatThrownBy(() -> handler.getMeasurementType("WT")).isSameAs(timeout);

            weight.setTypeDisplayName(" ");
            assertThat(handler.getMeasurementDisplayName("WT")).isEqualTo("WT");
            when(types.findByType("WT")).thenThrow(timeout);
            assertThat(handler.getMeasurementDisplayName("WT")).isEqualTo("WT");
            assertThat(handler.getMeasurementDisplayName("UNKNOWN")).isNull();
        }
    }

    @Test
    void shouldUseTheSameInstructionAcrossRecovery_whenATypeHasMultipleDefinitions() {
        MeasurementTypeDao types = mock(MeasurementTypeDao.class);
        var older = type(125, "FEET");
        older.setMeasuringInstruction("sensation");
        var newer = type(129, "FEET");
        newer.setMeasuringInstruction("infection");
        when(types.findByType("FEET")).thenReturn(List.of(older, newer));
        when(types.findAll()).thenReturn(List.of(newer, older));
        ValidationsDao rules = mock(ValidationsDao.class);
        when(rules.findAll()).thenThrow(new IllegalStateException("FAKE bulk query failed")).thenReturn(List.of());
        try (var spring = beans(types)) {
            spring.when(() -> SpringUtils.getBean(ValidationsDao.class)).thenReturn(rules);
            var handler = new EctMeasurementTypeBeanHandler(types, rules);
            assertThat(handler.getMeasurementType("FEET").getMeasuringInstrc()).isEqualTo("infection");

            MeasurementTypes.getInstance().reInit();
            assertThat(handler.getMeasurementType("FEET").getMeasuringInstrc()).isEqualTo("infection");
            assertThat(MeasurementTypes.getInstance().getById("125").getMeasuringInstrc()).isEqualTo("sensation");
            verify(types).findByType("FEET");
        }
    }

    @Test
    void shouldShareOneFailedColdRead_whenTwoChartsArriveTogether() throws Exception {
        var types = mock(MeasurementTypeDao.class);
        var weight = type(101, "WT");
        weight.setTypeDisplayName("Weight");
        when(types.findAll()).thenReturn(List.of(weight));
        when(types.findByType("WT")).thenReturn(List.of(weight));
        var rules = mock(ValidationsDao.class);
        var loading = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        when(rules.findAll()).thenAnswer(call -> {
            loading.countDown();
            assertThat(release.await(10, TimeUnit.SECONDS)).isTrue();
            throw new org.springframework.dao.QueryTimeoutException("FAKE validation timeout");
        });

        try (var pool = Executors.newFixedThreadPool(2)) {
            var second = new AtomicReference<Thread>();
            java.util.concurrent.Callable<String> lookup = () -> {
                try (var spring = beans(types)) {
                    spring.when(() -> SpringUtils.getBean(ValidationsDao.class)).thenReturn(rules);
                    second.set(Thread.currentThread());
                    return new EctMeasurementTypeBeanHandler(types, rules).getMeasurementDisplayName("WT");
                }
            };
            var first = pool.submit(lookup);
            try {
                assertThat(loading.await(5, TimeUnit.SECONDS)).isTrue();
                second.set(null);
                var queued = pool.submit(lookup);
                // Hold the first query until the second lookup is waiting on the registry lock.
                var lock = (java.util.concurrent.locks.ReentrantLock)
                        ReflectionTestUtils.getField(MeasurementTypes.getInstance(), "reloadLock");
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                while ((second.get() == null || !lock.hasQueuedThread(second.get()))
                        && System.nanoTime() - deadline < 0) {
                    java.util.concurrent.locks.LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(1));
                }
                assertThat(second.get()).isNotNull();
                assertThat(lock.hasQueuedThread(second.get())).isTrue();
                release.countDown();
                assertThat(queued.get(5, TimeUnit.SECONDS)).isEqualTo("Weight");
            } finally {
                release.countDown();
            }
            assertThat(first.get(5, TimeUnit.SECONDS)).isEqualTo("Weight");
        }
        verify(rules).findAll();
        verify(types, times(2)).findByType("WT");
    }

    @Test
    void shouldRetryFirstLoad_whenValidationLookupRecovers() {
        MeasurementTypeDao types = mock(MeasurementTypeDao.class);
        when(types.findAll()).thenReturn(List.of(type(101, "WT")));
        ValidationsDao validations = mock(ValidationsDao.class);
        Validations numeric = new Validations();
        org.springframework.test.util.ReflectionTestUtils.setField(numeric, "id", 1);
        numeric.setName("numeric");
        when(validations.findAll()).thenThrow(new IllegalStateException("FAKE database unavailable"))
                .thenReturn(java.util.Arrays.asList(null, new Validations(), numeric));
        try (var spring = mockStatic(SpringUtils.class)) {
            spring.when(() -> SpringUtils.getBean(MeasurementTypeDao.class)).thenReturn(types);
            spring.when(() -> SpringUtils.getBean(ValidationsDao.class)).thenReturn(validations);
            assertThatThrownBy(() -> MeasurementTypes.getInstance().getByType("WT")).isInstanceOf(IllegalStateException.class);
            assertThat(catalogRef.get()).isNull();
            MeasurementTypes recovered = MeasurementTypes.getInstance();
            assertThat(recovered.getById("101")).isNotNull().isSameAs(recovered.getByType("WT"));
            assertThat(recovered.getByType("WT").getValidationName()).isEqualTo("numeric");
            assertThat(MeasurementTypes.getInstance()).isSameAs(recovered);
        }
        verify(validations, times(2)).findAll();
    }

    @Test
    void shouldKeepTheCompletePreviousCatalogReadable_untilReloadCanPublishItsReplacement() throws Exception {
        MeasurementTypes catalog = initial();
        var old = catalog.getByType("OLD");
        assertThat(catalog.getByType(null)).isNull();
        assertThat(catalog.getById(null)).isNull();
        CountDownLatch loading = new CountDownLatch(1);
        CountDownLatch resume = new CountDownLatch(1);
        MeasurementTypeDao replacement = mock(MeasurementTypeDao.class);
        when(replacement.findAll()).thenAnswer(call -> {
            loading.countDown();
            if (!resume.await(5, TimeUnit.SECONDS)) throw new AssertionError("Reload was not resumed");
            return List.of(type(202, "NEW"));
        });
        try (var worker = Executors.newSingleThreadExecutor()) {
            var reloaded = worker.submit(() -> { try (var _ = beans(replacement)) { catalog.reInit(); } });
            try {
                assertThat(loading.await(5, TimeUnit.SECONDS)).isTrue();
                assertThat(catalog.getByType("OLD")).isSameAs(old);
                assertThat(catalog.getById("101")).isSameAs(old);
                assertThat(catalog.getByType("NEW")).isNull();
            } finally { resume.countDown(); }
            reloaded.get(5, TimeUnit.SECONDS);
        }
        assertThat(catalog.getByType("OLD")).isNull();
        assertThat(catalog.getByType("NEW")).isNotNull().isSameAs(catalog.getById("202"));
    }

    @Test
    void shouldReturnStaleCatalogWithoutWaiting_whileAnotherReaderRetries() throws Exception {
        MeasurementTypes catalog = initial();
        var old = catalog.getByType("OLD");
        var failed = mock(MeasurementTypeDao.class);
        when(failed.findAll()).thenThrow(new org.springframework.dao.QueryTimeoutException("FAKE bulk timeout"));
        try (var _ = beans(failed)) { catalog.reInit(); }
        ReflectionTestUtils.setField(catalog, "retryAfterNanos", System.nanoTime() - 1);
        CountDownLatch loading = new CountDownLatch(1);
        CountDownLatch resume = new CountDownLatch(1);
        MeasurementTypeDao replacement = mock(MeasurementTypeDao.class);
        when(replacement.findAll()).thenAnswer(call -> {
            loading.countDown();
            if (!resume.await(10, TimeUnit.SECONDS)) throw new AssertionError("Reload was not resumed");
            return List.of(type(202, "NEW"));
        });
        try (var reloader = Executors.newSingleThreadExecutor(); var reader = Executors.newSingleThreadExecutor()) {
            var reloaded = reloader.submit(() -> {
                try (var _ = beans(replacement)) { return catalog.getByType("NEW"); }
            });
            try {
                assertThat(loading.await(5, TimeUnit.SECONDS)).isTrue();
                // A reader must not queue behind the paused database read.
                var acquired = reader.submit(() -> MeasurementTypes.getInstance().getByType("OLD"));
                assertThat(acquired.get(5, TimeUnit.SECONDS)).isSameAs(old);
            } finally { resume.countDown(); }
            assertThat(reloaded.get(5, TimeUnit.SECONDS)).isNotNull().isSameAs(catalog.getById("202"));
        }
        verify(replacement).findAll();
    }

    @Test
    void shouldRetainLastKnownCatalog_whenReloadFails() {
        MeasurementTypes catalog = initial();
        var old = catalog.getByType("OLD");
        MeasurementTypeDao failed = mock(MeasurementTypeDao.class);
        when(failed.findAll()).thenThrow(new IllegalStateException("FAKE database unavailable"));
        try (var _ = beans(failed)) { catalog.reInit(); }
        assertThat(catalog.getByType("OLD")).isSameAs(old);
        assertThat(catalog.getById("101")).isSameAs(old);
    }

    @Test
    void shouldRetainBothPreviousIndexes_whenValidationFailsAfterBuildingPartOfTheReplacement() {
        MeasurementTypes catalog = initial();
        var old = catalog.getByType("OLD");
        MeasurementTypeDao replacement = mock(MeasurementTypeDao.class);
        when(replacement.findAll()).thenReturn(List.of(type(202, "NEW"), type(303, "LATER")));
        ValidationsDao validations = mock(ValidationsDao.class);
        when(validations.findAll()).thenThrow(new IllegalStateException("FAKE validation unavailable"));
        try (var spring = mockStatic(SpringUtils.class)) {
            spring.when(() -> SpringUtils.getBean(MeasurementTypeDao.class)).thenReturn(replacement);
            spring.when(() -> SpringUtils.getBean(ValidationsDao.class)).thenReturn(validations);
            catalog.reInit();
        }
        verify(validations, times(1)).findAll();
        assertThat(catalog.getByType("OLD")).isSameAs(old);
        assertThat(catalog.getById("101")).isSameAs(old);
        assertThat(catalog.getByType("NEW")).isNull();
        assertThat(catalog.getById("202")).isNull();
        assertThat(catalog.getByType("LATER")).isNull();
        assertThat(catalog.getById("303")).isNull();
    }
}
