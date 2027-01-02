/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.schedule.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateDao;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplate;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplatePrimaryKey;
import io.github.carlos_emr.carlos.schedule.service.ScheduleDayTemplateService.NameProblem;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InOrder;

@Tag("unit")
@Tag("schedule")
@DisplayName("Storing day templates")
class ScheduleDayTemplateServiceUnitTest {
    private final ScheduleTemplateDao templates = mock(ScheduleTemplateDao.class);
    private final ScheduleDayTemplateService service = new ScheduleDayTemplateService(templates);

    /** Hibernate writes new rows before it removes old ones, unless it is told to write between. */
    @Test
    void shouldRemoveTheOldRows_beforeTheNewOneIsWritten() {
        assertThat(service.save("Public", "FAKE day", "FAKE", "_".repeat(96))).isEmpty();

        InOrder order = inOrder(templates);
        order.verify(templates).remove((Object) new ScheduleTemplatePrimaryKey("Public", "FAKE day"));
        order.verify(templates).remove((Object) new ScheduleTemplatePrimaryKey("Public", "P:FAKE day"));
        order.verify(templates).flush();
        order.verify(templates).persist(argThat(row -> "P:FAKE day".equals(((ScheduleTemplate) row).getId().getName())));
        order.verifyNoMoreInteractions();
    }

    @Test
    void shouldChangeNothing_whenAPublicNameIsTooLong() {
        assertThat(service.save("Public", "FAKE day of 19 char", "FAKE", "_")).contains(NameProblem.TOO_LONG);

        verifyNoInteractions(templates);
    }

    @ParameterizedTest
    @CsvSource(value = {"Public,", "Public,''", "Public,P:", "Public,'p:  '", "990001,", "990001,' '"})
    void shouldChangeNothing_withoutAName(String owner, String name) {
        assertThat(service.save(owner, name, "FAKE", "_")).contains(NameProblem.MISSING);

        verifyNoInteractions(templates);
    }

    @Test
    void shouldKeepTheOldTemplate_whenTheNewOneCannotBeStored() {
        RecordingTransactionManager transactions = new RecordingTransactionManager();
        ScheduleDayTemplateService inTransaction = transactions.around(service);
        doThrow(new IllegalStateException("FAKE")).when(templates).persist(any());

        assertThatIllegalStateException().isThrownBy(() -> inTransaction.save("990001", "FAKE day", "FAKE", "_"));

        assertThat(transactions.begun).isEqualTo(1);
        assertThat(transactions.rollbacks).isEqualTo(1);
    }
}
