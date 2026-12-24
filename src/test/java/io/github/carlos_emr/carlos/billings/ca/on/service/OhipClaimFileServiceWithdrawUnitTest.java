/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.io.IOException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Unit tests for {@link OhipClaimFileService#deleteOhipFileQuietly()} and
 * {@link OhipClaimFileService#deleteHtmlFileQuietly()} publication withdrawal paths.
 *
 * @since 2026-12-03
 */
@DisplayName("OhipClaimFileService publication withdrawal")
@Tag("unit")
@Tag("billing")
class OhipClaimFileServiceWithdrawUnitTest {

    private static OhipClaimFileService newService() {
        return new OhipClaimFileService(
                mock(io.github.carlos_emr.carlos.managers.DemographicManager.class),
                mock(io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao.class),
                mock(io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingONHeaderDao.class),
                mock(io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingONFilenameDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.SiteDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.BillingONItemDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.BillingServiceDao.class),
                mock(io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingONDiskNameDao.class),
                mock(BillingOnLookupService.class));
    }

    @Test
    void shouldDoNothing_whenNoPublicationIsActive() {
        OhipClaimFileService service = newService();

        assertThatCode(() -> {
            service.deleteOhipFileQuietly();
            service.deleteHtmlFileQuietly();
        }).doesNotThrowAnyException();
    }

    @Test
    void shouldWithdrawActivePublications_forBothClaimAndHtmlFiles() throws Exception {
        OhipClaimFileService service = newService();
        BillingOutputFiles.Publication claimPub = mock(BillingOutputFiles.Publication.class);
        BillingOutputFiles.Publication htmlPub = mock(BillingOutputFiles.Publication.class);
        ReflectionTestUtils.setField(service, "newClaim", claimPub);
        ReflectionTestUtils.setField(service, "newHtml", htmlPub);

        service.deleteOhipFileQuietly();
        service.deleteHtmlFileQuietly();

        verify(claimPub).withdraw();
        verify(htmlPub).withdraw();
    }

    @Test
    void shouldSuppressIoAndRuntimeExceptions_whenWithdrawalFails() throws Exception {
        OhipClaimFileService service = newService();
        BillingOutputFiles.Publication claimPub = mock(BillingOutputFiles.Publication.class);
        BillingOutputFiles.Publication htmlPub = mock(BillingOutputFiles.Publication.class);
        doThrow(new IOException("disk full")).when(claimPub).withdraw();
        doThrow(new IllegalStateException("locked")).when(htmlPub).withdraw();
        ReflectionTestUtils.setField(service, "newClaim", claimPub);
        ReflectionTestUtils.setField(service, "newHtml", htmlPub);

        assertThatCode(() -> {
            service.deleteOhipFileQuietly();
            service.deleteHtmlFileQuietly();
        }).doesNotThrowAnyException();
        verify(claimPub).withdraw();
        verify(htmlPub).withdraw();
    }
}
