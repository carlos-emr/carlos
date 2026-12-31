/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app.tracing;

import io.micrometer.observation.ObservationRegistry;

import org.springframework.stereotype.Component;
import org.springframework.web.filter.ServerHttpObservationFilter;

/**
 * Spring's own filter for timing requests, reporting to {@link RequestTimings}.
 *
 * <p>Its registry is not a bean. Spring Security would find it and time every check of a right as well, which
 * nobody reads.</p>
 *
 * @since 2026-12-31
 */
@Component("requestTimingFilter")
class RequestTimingFilter extends ServerHttpObservationFilter {

    RequestTimingFilter(RequestTimings timings) {
        super(reportingTo(timings), new AddressPatternConvention());
    }

    private static ObservationRegistry reportingTo(RequestTimings timings) {
        ObservationRegistry registry = ObservationRegistry.create();
        registry.observationConfig().observationHandler(timings);
        return registry;
    }
}
