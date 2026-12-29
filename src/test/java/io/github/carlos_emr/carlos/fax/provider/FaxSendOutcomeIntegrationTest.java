/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Published under the GNU Affero General Public License, version 3 or later.
 */
package io.github.carlos_emr.carlos.fax.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Date;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import com.sun.net.httpserver.HttpServer;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.FaxClientLogDao;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.dao.FaxJobDao;
import io.github.carlos_emr.carlos.commn.model.FaxClientLog;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.fax.core.FaxSender;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Tag("integration")
@Tag("fax")
class FaxSendOutcomeIntegrationTest extends CarlosTestBase {

    @Autowired private FaxJobDao jobs;

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "200 |", // Connection closed after upload, before the response headers.
            "200 | {",
            "200 | {\"Status\":\"Success\"}",
            "202 | Accepted",
            "502 | Bad Gateway",
            "504 | Gateway Timeout"
    })
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldDispatchOnlyOnceAcrossTwoPolls_whenSRFaxDoesNotConfirmTheUpload(
            int status, String reply, @TempDir Path directory) throws Exception {
        var accounts = mock(FaxConfigDao.class);
        var config = mock(FaxConfig.class);
        String line = "4165550177";
        when(config.isActive()).thenReturn(true);
        when(config.getFaxNumber()).thenReturn(line);
        when(config.getProviderType()).thenReturn(FaxConfig.ProviderType.SRFAX);
        when(config.getFaxPasswd()).thenReturn("fixture");
        when(config.getFaxUser()).thenReturn("fixture");
        when(config.getSenderEmail()).thenReturn("fax@example.invalid");
        when(accounts.findAll(null, null)).thenReturn(List.of(config));
        var factory = mock(FaxProviderClientFactory.class);
        var uploads = new CopyOnWriteArrayList<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            try (exchange) {
                uploads.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                if (reply != null) {
                    byte[] body = reply.getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(status, body.length);
                    exchange.getResponseBody().write(body);
                }
            }
        });
        var client = new SRFaxProviderClient("http://127.0.0.1:" + server.getAddress().getPort() + "/");
        when(factory.getClient(config)).thenReturn(client);
        var logs = mock(FaxClientLogDao.class);
        var sender = new FaxSender(accounts, jobs, logs, factory);

        FaxJob job = new FaxJob();
        job.setStatus(FaxJob.STATUS.WAITING);
        job.setDirection(FaxJob.Direction.OUT);
        job.setFax_line(line);
        job.setUser(config.getFaxUser());
        job.setDestination("9055550122");
        job.setFile_name("test-fax.pdf");
        job.setStamp(new Date());
        Files.writeString(directory.resolve(job.getFile_name()), "abc");
        jobs.persist(job);
        var audit = new FaxClientLog();
        when(logs.findClientLogbyFaxId(job.getId())).thenReturn(audit);
        try (var properties = mockStatic(CarlosProperties.class)) {
            server.start();
            var settings = mock(CarlosProperties.class);
            properties.when(CarlosProperties::getInstance).thenReturn(settings);
            when(settings.getDocumentDirectory()).thenReturn(directory.toString());
            sender.send();
            FaxJob stored = jobs.find(job.getId());
            assertThat(stored.getStatus()).isEqualTo(FaxJob.STATUS.UNKNOWN);
            assertThat(stored.getStatusString()).contains("check whether it was received before resending");
            assertThat(jobs.getReadyToSendFaxes(line)).isEmpty();

            sender.send();

            assertThat(uploads).singleElement().asString().endsWith("&sFileContent_1=YWJj");
            assertThat(jobs.find(job.getId()).getStatus()).isEqualTo(FaxJob.STATUS.UNKNOWN);
            verify(logs).merge(audit);
            assertThat(audit.getResult()).isEqualTo("UNKNOWN");
        } finally {
            server.stop(0);
            jobs.remove(job);
        }
    }
}
