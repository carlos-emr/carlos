/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.webserv;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.apache.cxf.Bus;
import org.apache.cxf.BusFactory;
import org.apache.cxf.interceptor.Interceptor;
import org.apache.cxf.message.Message;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Pins the removal of the classpath-root {@code cxf.xml} (F-14).
 *
 * <p>CXF's {@code SpringBusFactory}, the default {@link BusFactory}, loads a classpath-root {@code cxf.xml}
 * into every bus it creates outside the {@code /ws} application context. CARLOS's copy attached
 * {@code LoggingInInterceptor}/{@code LoggingOutInterceptor} to the in, out and fault chains of every such bus,
 * which would write whole SOAP and REST payloads, PHI included, to the application log. The {@code /ws} bus is
 * configured in {@code spring_ws.xml} and the outbound MCEDT clients use that bus, so nothing needed the file.
 */
@DisplayName("Default CXF bus configuration (no classpath cxf.xml)")
@Tag("unit")
@Tag("security")
class CxfDefaultBusConfigurationUnitTest {

    private static final String CXF_LOGGING_PACKAGE = "org.apache.cxf.ext.logging.";

    @Test
    @DisplayName("should ship no classpath-root cxf.xml for SpringBusFactory to pick up")
    void shouldShipNoRootCxfXml_onClasspath() {
        assertThat(CxfDefaultBusConfigurationUnitTest.class.getClassLoader().getResource("cxf.xml")).isNull();
    }

    @Test
    @DisplayName("should create default buses without payload-logging interceptors or features")
    void shouldCreateBusWithoutPayloadLogging_byDefaultFactory() {
        Bus previous = BusFactory.getThreadDefaultBus(false);
        Bus bus = BusFactory.newInstance().createBus();
        try {
            List<Interceptor<? extends Message>> interceptors = new ArrayList<>();
            interceptors.addAll(bus.getInInterceptors());
            interceptors.addAll(bus.getInFaultInterceptors());
            interceptors.addAll(bus.getOutInterceptors());
            interceptors.addAll(bus.getOutFaultInterceptors());

            assertThat(interceptors)
                    .noneMatch(interceptor -> interceptor.getClass().getName().startsWith(CXF_LOGGING_PACKAGE));
            assertThat(bus.getFeatures())
                    .noneMatch(feature -> feature.getClass().getName().startsWith(CXF_LOGGING_PACKAGE));
        } finally {
            bus.shutdown(true);
            BusFactory.setThreadDefaultBus(previous);
        }
    }
}
