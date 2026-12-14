/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary;

import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import io.github.carlos_emr.CarlosProperties;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * One generation may not hold the process-wide permit for longer than its overall deadline, whatever the agent does
 * (#3630 review F3). The "agent" here is a local HTTP server that accepts the request and never answers.
 */
@Tag("unit")
class ClinicalSummaryGenerationDeadlineUnitTest {
    private HttpServer hang;
    private final CountDownLatch finish = new CountDownLatch(1);
    private int port;

    @BeforeEach
    void startAgentThatNeverAnswers() throws Exception {
        hang = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        hang.createContext("/hang", exchange -> {
            exchange.getRequestBody().readAllBytes();
            try {
                finish.await(30, TimeUnit.SECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            exchange.close();
        });
        hang.start();
        port = hang.getAddress().getPort();
    }

    @AfterEach
    void stopAgent() {
        finish.countDown();
        hang.stop(0);
    }

    @Test
    void shouldCutAModelCallsReadTimeout_toTheTimeLeftOnTheDeadline() throws Exception {
        long started = System.nanoTime();
        try (var deadline = GenerationDeadline.begin(Duration.ofMillis(400))) {
            assertThatThrownBy(() -> ClinicalSummaryAgentProtocol.post(port, "/hang", "{}".getBytes(), 600_000))
                    .isInstanceOf(SocketTimeoutException.class);
        }
        // The call's own timeout is ten minutes here; it ended at the generation deadline instead.
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(10));
    }

    @Test
    void shouldStartNoCall_whenTheDeadlineIsAlreadySpent() throws Exception {
        try (var deadline = GenerationDeadline.begin(Duration.ZERO)) {
            assertThatThrownBy(GenerationDeadline::check).isInstanceOf(SocketTimeoutException.class);
            assertThatThrownBy(() -> GenerationDeadline.clamp(5000)).isInstanceOf(SocketTimeoutException.class);
        }
        // Outside a generation nothing is limited.
        GenerationDeadline.check();
        assertThat(GenerationDeadline.clamp(5000)).isEqualTo(5000);
    }

    @Test
    void shouldFreeThePermitAtTheDeadline_whenTheAgentNeverAnswers() throws Exception {
        ClinicalSummaryArtifact chart = new SyntheticClinicalSummaryProvider().load(null, ClinicalSummaryRequest.synthetic());
        ClinicalSummaryAgent hung = new ClinicalSummaryAgent() {
            @Override public String displayName() { return "hung test agent"; }
            @Override public JsonNode generate(JsonNode request) throws IOException {
                return ClinicalSummaryAgentProtocol.post(port, "/hang", "{}".getBytes(), 600_000);
            }
        };
        var service = new ClinicalSummaryGenerationService(hung, null, java.util.Map::of, () -> Duration.ofMillis(500));
        try (MockedStatic<SyntheticSummaryScope> scope = mockStatic(SyntheticSummaryScope.class)) {
            scope.when(() -> SyntheticSummaryScope.isEligible(chart)).thenReturn(true);
            long started = System.nanoTime();
            assertThatThrownBy(() -> service.generate(chart)).isInstanceOf(ClinicalSummaryGenerationException.class)
                    .hasMessageContaining("timed out");
            assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(15));
            // The permit was released: a second generation runs (and times out the same way) instead of being
            // refused with "An agent is already generating a draft".
            assertThatThrownBy(() -> service.generate(chart)).isInstanceOf(ClinicalSummaryGenerationException.class)
                    .hasMessageContaining("timed out");
        }
    }

    @Test
    void shouldReadTheDeadlineFromConfiguration_andRefuseAValueOutOfRange() {
        CarlosProperties properties = mock(CarlosProperties.class);
        try (MockedStatic<CarlosProperties> settings = mockStatic(CarlosProperties.class)) {
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            when(properties.getProperty(ClinicalSummaryGenerationService.DEADLINE_PROPERTY, "600")).thenReturn("600");
            assertThat(ClinicalSummaryGenerationService.configuredDeadline()).isEqualTo(Duration.ofMinutes(10));
            when(properties.getProperty(ClinicalSummaryGenerationService.DEADLINE_PROPERTY, "600")).thenReturn("29");
            assertThatThrownBy(ClinicalSummaryGenerationService::configuredDeadline).isInstanceOf(IllegalArgumentException.class);
            when(properties.getProperty(ClinicalSummaryGenerationService.DEADLINE_PROPERTY, "600")).thenReturn("3601");
            assertThatThrownBy(ClinicalSummaryGenerationService::configuredDeadline).isInstanceOf(IllegalArgumentException.class);
            when(properties.getProperty(ClinicalSummaryGenerationService.DEADLINE_PROPERTY, "600")).thenReturn("ten minutes");
            assertThatThrownBy(ClinicalSummaryGenerationService::configuredDeadline).isInstanceOf(IllegalArgumentException.class);
        }
    }
}
