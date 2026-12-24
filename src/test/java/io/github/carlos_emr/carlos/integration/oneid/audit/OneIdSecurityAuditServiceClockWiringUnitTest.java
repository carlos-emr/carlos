/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.audit;

import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdSecurityAuditDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdSecurityAudit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Wires {@link OneIdSecurityAuditService} the way the application context does: component-scanned
 * and autowired by type, beside the {@code Clock} beans that {@code applicationContextOneId.xml},
 * {@code applicationContextHrmSftp.xml} and {@code applicationContextOlis.xml} each declare.
 *
 * <p>With an unqualified {@code Clock} parameter the service could not be created once a second
 * clock existed, so Tomcat failed to start the application with
 * {@code NoUniqueBeanDefinitionException} (beans {@code oneIdSecurityAuditService} and
 * {@code oneIdCleanupScheduler}).</p>
 *
 * @since 2026-12-21
 */
@DisplayName("ONE ID security audit service clock wiring")
@Tag("unit")
@Tag("oneid")
class OneIdSecurityAuditServiceClockWiringUnitTest {

    private static final Instant ONE_ID_NOW = Instant.parse("2026-12-21T01:00:00Z");
    private static final Instant HRM_NOW = Instant.parse("2026-12-21T02:00:00Z");
    private static final Instant OLIS_NOW = Instant.parse("2026-12-21T03:00:00Z");

    @Test
    @DisplayName("should take the ONE ID clock when the HRM and OLIS clocks are also defined")
    void shouldUseOneIdClock_whenSeveralClockBeansExist() {
        OneIdSecurityAuditDao auditDao = mock(OneIdSecurityAuditDao.class);
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.registerBean("oneIdClock", Clock.class, () -> Clock.fixed(ONE_ID_NOW, ZoneOffset.UTC));
            context.registerBean("hrmClock", Clock.class, () -> Clock.fixed(HRM_NOW, ZoneOffset.UTC));
            context.registerBean("olisClock", Clock.class, () -> Clock.fixed(OLIS_NOW, ZoneOffset.UTC));
            context.registerBean(OneIdSecurityAuditDao.class, () -> auditDao);
            context.register(OneIdSecurityAuditService.class);
            context.refresh();

            OneIdSecurityAuditService service = context.getBean(OneIdSecurityAuditService.class);
            service.record("FAKE-DEPLOYMENT", "FAKE_EVENT", "SUCCESS", null, null, null, null, null, null, null);
        }

        ArgumentCaptor<OneIdSecurityAudit> row = ArgumentCaptor.forClass(OneIdSecurityAudit.class);
        verify(auditDao).persist(row.capture());
        assertThat(row.getValue().getEventTime()).isEqualTo(ONE_ID_NOW);
    }
}
