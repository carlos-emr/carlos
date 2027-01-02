/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app.tracing;

import io.micrometer.common.KeyValue;
import io.micrometer.common.KeyValues;
import jakarta.servlet.http.HttpServletMapping;
import jakarta.servlet.http.MappingMatch;

import org.apache.commons.lang3.Strings;
import org.springframework.http.server.observation.DefaultServerRequestObservationConvention;
import org.springframework.http.server.observation.ServerHttpObservationDocumentation.LowCardinalityKeyNames;
import org.springframework.http.server.observation.ServerRequestObservationContext;

/**
 * Names a request by the address that its handler declares, for example {@code /ws/services/demographics/{id}}.
 * Where no handler was found the pattern of the servlet takes its place, for example {@code /} or {@code *.js}.
 * The address that was asked for is not in the observation at all.
 */
final class AddressPatternConvention extends DefaultServerRequestObservationConvention {

    @Override
    protected KeyValue uri(ServerRequestObservationContext context) {
        return KeyValue.of(LowCardinalityKeyNames.URI, pattern(context));
    }

    private static String pattern(ServerRequestObservationContext context) {
        HttpServletMapping servlet = context.getCarrier().getHttpServletMapping();
        String declared = context.getPathPattern();
        if (declared == null) {
            return servlet.getPattern();
        }
        // The handlers of the web services declare their addresses without the part that leads to the servlet.
        return servlet.getMappingMatch() == MappingMatch.PATH
                ? Strings.CS.removeEnd(servlet.getPattern(), "/*") + declared : declared;
    }

    /** By default this would be the address with its values. */
    @Override
    public KeyValues getHighCardinalityKeyValues(ServerRequestObservationContext context) {
        return KeyValues.empty();
    }
}
