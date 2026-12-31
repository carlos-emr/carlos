/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * This file is part of CARLOS EMR. See LICENSE for terms.
 */

package io.github.carlos_emr.carlos.tickler.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Date;
import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import io.github.carlos_emr.carlos.commn.exception.AccessDeniedException;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The same tickler for several patients. Every tickler is stored in a real table; the number 13 is refused there.
 *
 * @since 2026-12-31
 */
@DisplayName("Creating ticklers")
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = TicklerCreationServiceIntegrationTest.Config.class)
@Tag("integration")
@Tag("tickler")
@Tag("create")
class TicklerCreationServiceIntegrationTest {

    private static final int REFUSED = 13;
    private static final Date DAY = new Date(1_800_000_000_000L);
    private static final TicklerCreationCommand WANTED = new TicklerCreationCommand("FAKE call back", Tickler.STATUS.A,
            Tickler.PRIORITY.High, "999997", DAY);

    @Autowired private TicklerCreationService service;
    @Autowired private TicklerManager ticklers;
    @Autowired private SecurityInfoManager rights;
    @Autowired private JdbcTemplate jdbc;

    private final LoggedInInfo user = mock(LoggedInInfo.class);

    @BeforeEach
    void store() {
        reset(ticklers, rights);
        jdbc.update("DELETE FROM stored");
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        when(rights.hasPrivilege(any(), eq("_tickler"), eq("w"), anyString())).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        when(ticklers.addTickler(any(), any())).thenAnswer(call -> {
            Tickler tickler = call.getArgument(1);
            if (tickler.getDemographicNo() == REFUSED) return false;
            jdbc.update("INSERT INTO stored VALUES (?)", tickler.getDemographicNo());
            return true;
        });
    }

    private List<Integer> stored() {
        return jdbc.queryForList("SELECT patient FROM stored ORDER BY patient", Integer.class);
    }

    @Test
    void shouldStoreATickler_forEachPatient() {
        List<Tickler> created = service.create(user, List.of(11, 12), WANTED);

        assertThat(stored()).containsExactly(11, 12);
        assertThat(created).extracting(Tickler::getDemographicNo).containsExactly(11, 12);
        assertThat(created).allSatisfy(tickler -> {
            assertThat(tickler.getMessage()).isEqualTo("FAKE call back");
            assertThat(tickler.getStatus()).isEqualTo(Tickler.STATUS.A);
            assertThat(tickler.getPriority()).isEqualTo(Tickler.PRIORITY.High);
            assertThat(tickler.getTaskAssignedTo()).isEqualTo("999997");
            assertThat(tickler.getServiceDate()).isEqualTo(DAY);
            assertThat(tickler.getCreator()).isEqualTo("999998");
            assertThat(tickler.getCreateDate()).isEqualTo(tickler.getUpdateDate());
        });
    }

    @Test
    void shouldStoreNone_whenOneOfThemIsRefused() {
        assertThatIllegalArgumentException().isThrownBy(() -> service.create(user, List.of(11, REFUSED), WANTED));

        assertThat(stored()).isEmpty();
    }

    @Test
    void shouldStoreNone_whenTheRightIsGoneAtTheSecond() {
        doAnswer(call -> {
            jdbc.update("INSERT INTO stored VALUES (?)", ((Tickler) call.getArgument(1)).getDemographicNo());
            return true;
        }).doThrow(new AccessDeniedException("_tickler", "w", "12")).when(ticklers).addTickler(any(), any());

        assertThatThrownBy(() -> service.create(user, List.of(11, 12), WANTED)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_tickler)");

        assertThat(stored()).isEmpty();
    }

    /** No entry of the audit log may tell of a tickler that was then taken back. */
    @Test
    void shouldAskForAllPatients_beforeItStoresTheFirst() {
        when(rights.isAllowedAccessToPatientRecord(any(), eq(12))).thenReturn(false);

        assertThatThrownBy(() -> service.create(user, List.of(11, 12), WANTED)).isInstanceOf(SecurityException.class);

        verifyNoInteractions(ticklers);
    }

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Config {

        @Bean(destroyMethod = "shutdown")
        EmbeddedDatabase dataSource() {
            return new EmbeddedDatabaseBuilder().generateUniqueName(true)
                    .setType(EmbeddedDatabaseType.H2).build();
        }

        @Bean
        JdbcTemplate jdbc(DataSource dataSource) {
            JdbcTemplate jdbc = new JdbcTemplate(dataSource);
            jdbc.execute("CREATE TABLE stored (patient INT)");
            return jdbc;
        }

        @Bean
        PlatformTransactionManager transactionManager(DataSource dataSource) {
            return new DataSourceTransactionManager(dataSource);
        }

        @Bean
        TicklerManager ticklers() {
            return mock(TicklerManager.class);
        }

        @Bean
        SecurityInfoManager rights() {
            return mock(SecurityInfoManager.class);
        }

        @Bean
        TicklerCreationService service(SecurityInfoManager rights, TicklerManager ticklers) {
            return new TicklerCreationService(rights, ticklers);
        }
    }
}
