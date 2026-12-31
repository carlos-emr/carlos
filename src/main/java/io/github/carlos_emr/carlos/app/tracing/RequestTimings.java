/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app.tracing;

import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import jakarta.annotation.PreDestroy;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.server.observation.ServerHttpObservationDocumentation.LowCardinalityKeyNames;
import org.springframework.http.server.observation.ServerRequestObservationContext;
import org.springframework.stereotype.Component;

/**
 * Adds up how often each address was asked for, how that ended and how long it took.
 *
 * <p>Every hour ({@code applicationContext.xml}) and when the server stops, it writes a line for each address,
 * HTTP method and class of answers, and starts again. {@code log4j2.xml} sends the lines to
 * {@code logs/requests.log}:</p>
 *
 * <pre>GET /demographic/Search 2xx count=120 mean=35ms max=812ms</pre>
 *
 * @since 2026-12-31
 */
@Component("requestTimings")
class RequestTimings implements ObservationHandler<ServerRequestObservationContext> {

    private static final Logger LOGGER = LogManager.getLogger(RequestTimings.class);

    private final LongSupplier clock;
    private final ConcurrentMap<Kind, Times> times = new ConcurrentHashMap<>();

    @Autowired
    RequestTimings() {
        this(System::nanoTime);
    }

    /** @param clock nanoseconds since any fixed moment */
    RequestTimings(LongSupplier clock) {
        this.clock = clock;
    }

    /** What has a line of its own. There are only as many as the code has addresses. */
    private record Kind(String address, String method, String answers) {
        private static final Comparator<Kind> ORDER =
                Comparator.comparing(Kind::address).thenComparing(Kind::method).thenComparing(Kind::answers);
    }

    /** In nanoseconds. */
    private record Times(long count, long total, long longest) {
        private Times plus(Times other) {
            return new Times(count + other.count, total + other.total, Math.max(longest, other.longest));
        }
    }

    @Override
    public boolean supportsContext(Observation.Context context) {
        return context instanceof ServerRequestObservationContext;
    }

    @Override
    public void onStart(ServerRequestObservationContext request) {
        request.put(RequestTimings.class, clock.getAsLong());
    }

    @Override
    public void onStop(ServerRequestObservationContext request) {
        long took = clock.getAsLong() - request.<Long>getRequired(RequestTimings.class);
        Kind kind = new Kind(value(request, LowCardinalityKeyNames.URI), value(request, LowCardinalityKeyNames.METHOD),
                value(request, LowCardinalityKeyNames.STATUS).charAt(0) + "xx");
        times.merge(kind, new Times(1, took, took), Times::plus);
    }

    private static String value(ServerRequestObservationContext request, LowCardinalityKeyNames name) {
        return request.getLowCardinalityKeyValue(name.asString()).getValue();
    }

    /** Writes the lines. A request that ends meanwhile is in one of these lines or in the next ones, never in both. */
    @PreDestroy
    public void publish() {
        List<Kind> kinds = times.keySet().stream().sorted(Kind.ORDER).toList();
        for (Kind kind : kinds) {
            Times spent = times.remove(kind);
            if (spent != null) {
                LOGGER.info("{} {} {} count={} mean={}ms max={}ms", kind.method, kind.address, kind.answers, spent.count,
                        TimeUnit.NANOSECONDS.toMillis(spent.total / spent.count),
                        TimeUnit.NANOSECONDS.toMillis(spent.longest));
            }
        }
    }
}
