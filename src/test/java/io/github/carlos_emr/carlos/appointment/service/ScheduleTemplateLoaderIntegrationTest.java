/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.appointment.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.model.ScheduleDate;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplate;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplatePrimaryKey;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@Tag("integration")
@Tag("dao")
@Tag("appointment")
class ScheduleTemplateLoaderIntegrationTest extends CarlosTestBase {
    @Autowired private ScheduleDateDao dates;
    @PersistenceContext private EntityManager entityManager;

    @Test
    void shouldQueryOncePerColumn_whenPublicAndProviderTemplatesShareAName() {
        String first = "t68A01";
        String second = "t68B02";
        String monday = "2026-8-3";
        String tuesday = "2026-8-4";
        for (String owner : new String[]{"Public", first, second}) {
            ScheduleTemplate template = new ScheduleTemplate();
            template.setId(new ScheduleTemplatePrimaryKey(owner, "Q6668-shared"));
            template.setTimecode(owner.equals("Public") ? "AA" : "BB");
            entityManager.persist(template);
        }
        for (String provider : new String[]{first, second}) {
            ScheduleDate day = new ScheduleDate();
            day.setProviderNo(provider);
            day.setDate(ConversionUtils.fromDateString(monday));
            day.setHour("Q6668-shared");
            day.setAvailable('1');
            day.setPriority('1');
            day.setStatus('A');
            entityManager.persist(day);
        }
        entityManager.flush();
        entityManager.clear();

        var statistics = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        boolean enabled = statistics.isStatisticsEnabled();
        statistics.setStatisticsEnabled(true);
        try {
            long initialStatements = statistics.getPrepareStatementCount();
            ScheduleTemplateLoader render = new ScheduleTemplateLoader(dates);
            for (String provider : new String[]{first, second}) {
                var rows = render.forColumn(provider, monday);
                assertThat(rows).allSatisfy(row ->
                        assertThat(((ScheduleDate) row[1]).getProviderNo()).isEqualTo(provider));
                assertThat(rows).extracting(row -> ((ScheduleTemplate) row[0]).getId().getProviderNo())
                        .containsExactlyInAnyOrder("Public", provider);
                assertThat(render.forColumn(provider, monday)).isSameAs(rows);
            }
            assertThat(render.forColumn(first, tuesday)).isEmpty();
            assertThat(render.forColumn(first, tuesday)).isEmpty();
            assertThat(statistics.getPrepareStatementCount() - initialStatements).isEqualTo(3);

            assertThat(new ScheduleTemplateLoader(dates).forColumn(first, monday)).hasSize(2);
            assertThat(statistics.getPrepareStatementCount() - initialStatements).isEqualTo(4);
        } finally {
            statistics.setStatisticsEnabled(enabled);
        }
    }
}
