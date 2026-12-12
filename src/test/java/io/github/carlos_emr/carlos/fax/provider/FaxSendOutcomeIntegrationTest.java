/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Published under the GNU General Public License, version 2 or later.
 */
package io.github.carlos_emr.carlos.fax.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.util.Date;
import java.util.List;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.FaxClientLogDao;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.dao.FaxJobDao;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.fax.core.FaxSender;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Tag("integration")
@Tag("fax")
class FaxSendOutcomeIntegrationTest extends CarlosTestBase {

    @Autowired private FaxJobDao jobs;

    @ParameterizedTest
    @ValueSource(strings = {"WAITING", "SENT"})
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldDispatchOnlyOnceAcrossTwoPolls_whenMiddlewareOmitsProviderId(
            String status, @TempDir Path directory) throws Exception {
        var accounts = mock(FaxConfigDao.class);
        var config = mock(FaxConfig.class);
        String line = "4165550177";
        when(config.isActive()).thenReturn(true);
        when(config.getFaxNumber()).thenReturn(line);
        when(config.getProviderType()).thenReturn(FaxConfig.ProviderType.MIDDLEWARE);
        when(config.getFaxPasswd()).thenReturn("fixture");
        when(config.getPasswd()).thenReturn("fixture");
        when(accounts.findAll(null, null)).thenReturn(List.of(config));
        var factory = mock(FaxProviderClientFactory.class);
        var client = mock(FaxProviderClient.class);
        when(factory.getClient(config)).thenReturn(client);
        when(client.sendFax(eq(config), any(FaxJob.class), any(Path.class),
                eq(FaxDestination.fromQueue("9055550122")))).thenAnswer(call ->
                MiddlewareFaxProviderClient.readSendResponse(
                        new StringEntity("<FaxJob><status>" + status + "</status></FaxJob>")));
        var sender = new FaxSender(accounts, jobs, mock(FaxClientLogDao.class), factory);

        FaxJob job = new FaxJob();
        job.setStatus(FaxJob.STATUS.WAITING);
        job.setDirection(FaxJob.Direction.OUT);
        job.setFax_line(line);
        job.setUser("-1");
        job.setDestination("9055550122");
        job.setFile_name("test-fax.pdf");
        job.setStamp(new Date());
        jobs.persist(job);
        try (var properties = mockStatic(CarlosProperties.class)) {
            var settings = mock(CarlosProperties.class);
            properties.when(CarlosProperties::getInstance).thenReturn(settings);
            when(settings.getDocumentDirectory()).thenReturn(directory.toString());
            sender.send();
            FaxJob stored = jobs.find(job.getId());
            assertThat(stored.getStatus()).isEqualTo(FaxJob.STATUS.UNKNOWN);
            assertThat(stored.getStatusString()).contains("check before resending");
            assertThat(jobs.getReadyToSendFaxes(line)).isEmpty();

            sender.send();

            verify(client).sendFax(eq(config), any(FaxJob.class), any(Path.class),
                    eq(FaxDestination.fromQueue(job.getDestination())));
            assertThat(jobs.find(job.getId()).getStatus()).isEqualTo(FaxJob.STATUS.UNKNOWN);
        } finally {
            jobs.remove(job);
        }
    }
}
