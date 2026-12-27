/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.webserv;

import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.mock.web.MockServletConfig;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Deploy the production servlets. The WAR gate additionally compares every HTTP body to the release. */
@Tag("integration")
@Tag("xml")
class PublishedSoapWireIntegrationTest {
    @Test
    void shouldServeAllContracts(@TempDir Path work) throws Exception {
        long started = System.nanoTime();
        try (var server = new MetroServer();
             var probe = new WireProbe(server.start(work), server.calls, work.resolve("responses"))) {
            probe.run(started, server.operations, server.samples);
            server.samples.checkInvalidInputs();
        }
    }

    @Test
    void shouldFailStartupWhenSpringServiceIsMissing() {
        var servlet = new MetroSoapServlet(new DefaultListableBeanFactory(), new FixtureTokenValidator());
        assertThatThrownBy(() -> servlet.init(new MockServletConfig()))
                .isInstanceOf(jakarta.servlet.ServletException.class)
                .hasRootCauseInstanceOf(org.springframework.beans.factory.NoSuchBeanDefinitionException.class);
    }

    @Test
    void shouldRejectInvalidRequestsBeforeDispatch() throws Exception {
        new MetroIngressChecks().verify();
    }

    @Test
    void shouldPreserveProfileConversionsAndPagingHeaders() throws Exception {
        MetroProfileChecks.verify();
    }
}
