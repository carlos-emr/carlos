/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.lab.ca.all.util;

import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.ExcellerisOntarioHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.test.util.ReflectionTestUtils;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@Tag("unit")
@Tag("lab")
@Isolated
class LabVersionComparatorUnitTest extends CarlosUnitTestBase {
    @Test
    void shouldCompareBodyDigestsAndKeepFirstVersion_whenOnlyHeadersDiffer() {
        var dao = createAndRegisterMock(Hl7TextMessageDao.class);
        Object previous = ReflectionTestUtils.getField(LabVersionComparator.class, "hl7TextMessageDao");
        ReflectionTestUtils.setField(LabVersionComparator.class, "hl7TextMessageDao", dao);
        try (var factory = mockStatic(Factory.class)) {
            var first = mock(Hl7TextMessage.class); when(first.getId()).thenReturn(10);
            var second = mock(Hl7TextMessage.class); when(second.getId()).thenReturn(20);
            var third = mock(Hl7TextMessage.class); when(third.getId()).thenReturn(30);
            var a = mock(ExcellerisOntarioHandler.class); when(a.getHl7Body()).thenReturn("FAKE-header-A\nOBX|café|1.2");
            var b = mock(ExcellerisOntarioHandler.class); when(b.getHl7Body()).thenReturn("FAKE-header-B\nOBX|café|1.2");
            var c = mock(ExcellerisOntarioHandler.class); when(c.getHl7Body()).thenReturn("FAKE-header-C\nOBX|café|9.9");
            when(dao.findByIds(List.of(10, 20, 30))).thenReturn(List.of(first, second, third));
            factory.when(() -> Factory.getHandler(first)).thenReturn(a);
            factory.when(() -> Factory.getHandler(second)).thenReturn(b);
            factory.when(() -> Factory.getHandler(third)).thenReturn(c);
            var comparator = new LabVersionComparator(List.of("10", "20", "30"));
            assertThat(comparator.isLabDuplicate("10")).isNull();
            assertThat(comparator.isLabDuplicate("20")).isEqualTo("1");
            assertThat(comparator.isLabDuplicate("30")).isNull();
        } finally {
            ReflectionTestUtils.setField(LabVersionComparator.class, "hl7TextMessageDao", previous);
        }
    }

    @Test
    void shouldListMissingTests_whenAVersionHasABlankOrderStatus() {
        var dao = createAndRegisterMock(Hl7TextMessageDao.class);
        Object previous = ReflectionTestUtils.getField(LabVersionComparator.class, "hl7TextMessageDao");
        ReflectionTestUtils.setField(LabVersionComparator.class, "hl7TextMessageDao", dao);
        try (var factory = mockStatic(Factory.class)) {
            var first = mock(Hl7TextMessage.class); when(first.getId()).thenReturn(10);
            var second = mock(Hl7TextMessage.class); when(second.getId()).thenReturn(20);
            // Version 1: three tests; FAKE-B has a blank OBR-25 and FAKE-C an unknown one.
            var older = mock(ExcellerisOntarioHandler.class);
            when(older.getOBRCount()).thenReturn(3);
            obr(older, 0, "FAKE-A", "A1", Optional.of(ExcellerisOntarioHandler.OrderStatus.COMPLETED));
            obr(older, 1, "FAKE-B", "B1", Optional.empty());
            obr(older, 2, "FAKE-C", "C1", Optional.empty());
            // Version 2 keeps FAKE-A, with a blank status, and cancels FAKE-D.
            var newer = mock(ExcellerisOntarioHandler.class);
            when(newer.getOBRCount()).thenReturn(2);
            obr(newer, 0, "FAKE-A", "A1", Optional.empty());
            obr(newer, 1, "FAKE-D", "D1", Optional.of(ExcellerisOntarioHandler.OrderStatus.DELETED));
            when(dao.findByIds(List.of(10, 20))).thenReturn(List.of(first, second));
            factory.when(() -> Factory.getHandler(first)).thenReturn(older);
            factory.when(() -> Factory.getHandler(second)).thenReturn(newer);

            var missing = new LabVersionComparator(List.of("10", "20")).findMissingTests("20", true);

            assertThat(missing).containsOnlyKeys("FAKE-B (B1)", "FAKE-C (C1)", "FAKE-D (D1)");
            assertThat(missing.get("FAKE-B (B1)")).isNull();
            assertThat(missing.get("FAKE-C (C1)")).isNull();
            assertThat(missing).containsEntry("FAKE-D (D1)", ExcellerisOntarioHandler.OrderStatus.DELETED);
        } finally {
            ReflectionTestUtils.setField(LabVersionComparator.class, "hl7TextMessageDao", previous);
        }
    }

    private static void obr(ExcellerisOntarioHandler handler, int index, String name, String identifier,
            Optional<ExcellerisOntarioHandler.OrderStatus> status) {
        when(handler.getOBRName(index)).thenReturn(name);
        when(handler.getOBRIdentifier(index)).thenReturn(identifier);
        when(handler.getOrderStatusEnum(index)).thenReturn(status);
    }
}
