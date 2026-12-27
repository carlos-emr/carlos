/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv.rest.util;

import io.github.carlos_emr.carlos.webserv.rest.RestRequestContext;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.UriInfo;
import jakarta.ws.rs.ext.ReaderInterceptor;
import jakarta.ws.rs.ext.ReaderInterceptorContext;
import java.io.IOException;
import java.util.List;

/**
 * LoginFilter can trigger Tomcat's form parsing before dispatch. Jersey recovers
 * {@code @FormParam} values, but OscarJobService needs the whole form as a map.
 */
final class SessionFormMapReader implements ReaderInterceptor {
    @Context private UriInfo uri;

    @Override
    public Object aroundReadFrom(ReaderInterceptorContext context) throws IOException {
        Object entity = context.proceed();
        if (!(entity instanceof MultivaluedMap<?, ?> fields) || !fields.isEmpty()
                || !MediaType.APPLICATION_FORM_URLENCODED_TYPE.isCompatible(context.getMediaType())) {
            return entity;
        }

        // Servlet 6.1 §3.1 puts query values before POST values for each parameter name.
        var query = uri.getQueryParameters();
        var body = new MultivaluedHashMap<String, String>();
        RestRequestContext.current().getParameterMap().forEach((name, values) -> {
            int first = query.getOrDefault(name, List.of()).size();
            for (int i = first; i < values.length; i++) body.add(name, values[i]);
        });
        return body;
    }
}
