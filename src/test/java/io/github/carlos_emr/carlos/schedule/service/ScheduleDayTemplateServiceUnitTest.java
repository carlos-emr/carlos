/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.schedule.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateDao;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplate;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplatePrimaryKey;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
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
        assertThat(service.save("Public", "FAKE day", "FAKE", "_".repeat(96))).isTrue();

        InOrder order = inOrder(templates);
        order.verify(templates).remove((Object) new ScheduleTemplatePrimaryKey("Public", "FAKE day"));
        order.verify(templates).remove((Object) new ScheduleTemplatePrimaryKey("Public", "P:FAKE day"));
        order.verify(templates).flush();
        order.verify(templates).persist(argThat(row -> "P:FAKE day".equals(((ScheduleTemplate) row).getId().getName())));
        order.verifyNoMoreInteractions();
    }

    @Test
    void shouldChangeNothing_whenAPublicNameIsTooLong() {
        assertThat(service.save("Public", "FAKE day of 19 char", "FAKE", "_")).isFalse();

        verifyNoInteractions(templates);
    }
}
