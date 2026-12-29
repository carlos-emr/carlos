/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.carlos.commn.dao.CasemgmtNoteLockDao;
import io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock;
import io.github.carlos_emr.carlos.lab.ca.all.upload.HandlerClassFactory;
import io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.DefaultHandler;
import io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.ExcellerisOntarioHandler;
import io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.MessageHandler;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests verifying per-patient lock striping in {@link NoteLockLease} and cached XML
 * configuration lookup in {@link HandlerClassFactory}.
 *
 * @since 2026-12-24
 */
@DisplayName("NoteLockLease striping and HandlerClassFactory caching")
@Tag("unit")
@Tag("fast")
class NoteLockAndHandlerFactoryUnitTest {

    @Test
    @DisplayName("should allow concurrent NoteLockLease acquisitions for unrelated patients on distinct stripes")
    void shouldAllowConcurrentAcquisitions_forUnrelatedPatients() throws Exception {
        CasemgmtNoteLockDao dao = mock(CasemgmtNoteLockDao.class);
        CountDownLatch patientOneInsideDao = new CountDownLatch(1);
        CountDownLatch releasePatientOne = new CountDownLatch(1);

        // demographicNo 1 and 2 hash to distinct stripes (1 % 64 != 2 % 64).
        when(dao.findByNoteDemo(eq(1), eq(100L))).thenAnswer(inv -> {
            patientOneInsideDao.countDown();
            assertThat(releasePatientOne.await(5, TimeUnit.SECONDS)).isTrue();
            return null;
        });
        when(dao.findByNoteDemo(eq(2), eq(200L))).thenReturn(null);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<CasemgmtNoteLock> first = pool.submit(() ->
                    NoteLockLease.acquire(dao, 100L, 1, "999001", "127.0.0.1", "sess-1", 10_000L, 300_000L));

            assertThat(patientOneInsideDao.await(5, TimeUnit.SECONDS)).isTrue();

            // While patient 1 is blocked in the DAO, patient 2 must acquire without blocking on patient 1's lock.
            Future<CasemgmtNoteLock> second = pool.submit(() ->
                    NoteLockLease.acquire(dao, 200L, 2, "999002", "127.0.0.1", "sess-2", 10_000L, 300_000L));

            CasemgmtNoteLock secondLock = second.get(3, TimeUnit.SECONDS);
            assertThat(secondLock).isNotNull();
            assertThat(secondLock.getDemographicNo()).isEqualTo(2);

            releasePatientOne.countDown();
            CasemgmtNoteLock firstLock = first.get(3, TimeUnit.SECONDS);
            assertThat(firstLock).isNotNull();
            assertThat(firstLock.getDemographicNo()).isEqualTo(1);
        } finally {
            releasePatientOne.countDown();
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("should resolve configured, built-in, and fallback handlers from cached message_config.xml")
    void shouldResolveHandlersFromCachedConfig_forKnownAndUnknownTypes() {
        MessageHandler defaultForNull = HandlerClassFactory.getHandler(null);
        assertThat(defaultForNull).isInstanceOf(DefaultHandler.class);
        assertThat(HandlerClassFactory.getHandler("")).isInstanceOf(DefaultHandler.class);
        assertThat(HandlerClassFactory.getDefaultHandler()).isInstanceOf(DefaultHandler.class);

        MessageHandler excelleris = HandlerClassFactory.getHandler("ExcellerisON");
        assertThat(excelleris).isInstanceOf(ExcellerisOntarioHandler.class);

        MessageHandler unknown = HandlerClassFactory.getHandler("NON_EXISTENT_TYPE");
        assertThat(unknown).isInstanceOf(DefaultHandler.class);

        // Configured handler in message_config.xml returns distinct fresh instances per call.
        MessageHandler first = HandlerClassFactory.getHandler("ALPHA");
        MessageHandler second = HandlerClassFactory.getHandler("ALPHA");
        assertThat(first).isInstanceOf(io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.AlphaHandler.class);
        assertThat(second).isNotNull();
        assertThat(first.getClass()).isEqualTo(second.getClass());
        assertThat(first).isNotSameAs(second);

        // HL7 upload handler package entry (PHS -> PhsStarHandler) also resolves cleanly.
        MessageHandler phs = HandlerClassFactory.getHandler("PHS");
        assertThat(phs).isNotNull();
        assertThat(phs.getClass().getName())
                .isEqualTo("io.github.carlos_emr.carlos.integration.hl7.handlers.upload.PhsStarHandler");
    }
}
