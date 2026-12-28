/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.webserv.rest;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.objenesis.ObjenesisStd;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;

/**
 * Guards every published REST and OAuth route across {@code jaxrServer}, {@code oauthEndpoints},
 * and {@code restServices} against drift in HTTP verb, path, consumes, produces, or handler binding.
 *
 * @since 2026-12-27
 */
@DisplayName("Published REST route table snapshot")
@Tag("unit")
@Tag("rest")
class RestPublishedRouteSnapshotUnitTest {

    private static final List<String> SURFACES = List.of("jaxrServer", "oauthEndpoints", "restServices");
    private static final String GOLDEN_RESOURCE = "/rest/published-routes-golden.txt";

    @Test
    @DisplayName("should match the golden published route table for every surface and endpoint")
    void shouldMatchGoldenRouteTable_forAllPublishedSurfaces() throws Exception {
        ObjenesisStd objenesis = new ObjenesisStd();
        List<String> actual = new ArrayList<>();
        for (String surface : SURFACES) {
            List<Object> resources = new ArrayList<>();
            for (String className : RestConfiguration.classes(surface, "resources")) {
                Class<?> type = Class.forName(className, false, getClass().getClassLoader());
                resources.add(objenesis.newInstance(type));
            }
            RestApplication.Surface built = new RestApplication(resources, List.of(), List.of()).createSurface();
            try {
                for (Map.Entry<RequestMappingInfo, HandlerMethod> entry
                        : built.handlerMapping().getHandlerMethods().entrySet()) {
                    RequestMappingInfo info = entry.getKey();
                    HandlerMethod handlerMethod = entry.getValue();
                    Method handling = handlerMethod.getMethod();
                    String consumes = formatMediaTypes(info.getConsumesCondition().getConsumableMediaTypes(), true);
                    List<MediaType> declaredProduces =
                            RestApplication.declaredProducesFor(handling, handlerMethod.getBeanType());
                    Collection<MediaType> producesTypes = declaredProduces.isEmpty()
                            ? info.getProducesCondition().getProducibleMediaTypes()
                            : declaredProduces;
                    String produces = formatMediaTypes(producesTypes, false);
                    String handler = handling.getDeclaringClass().getSimpleName() + "." + handling.getName();
                    String voidFlag = handling.getReturnType() == void.class ? "void" : "value";
                    for (RequestMethod httpMethod : info.getMethodsCondition().getMethods()) {
                        for (String rawPattern : info.getPatternValues()) {
                            String path = normalizePath(rawPattern);
                            actual.add(String.join(" | ", surface, httpMethod.name(), path,
                                    "consumes=" + consumes, "produces=" + produces, handler, voidFlag));
                        }
                    }
                }
            } finally {
                built.context().close();
            }
        }
        Collections.sort(actual);

        if (Boolean.getBoolean("carlos.updateRouteSnapshot")) {
            Path target = Path.of("src/test/resources/rest/published-routes-golden.txt");
            Files.createDirectories(target.getParent());
            Files.writeString(target, String.join("\n", actual) + "\n", StandardCharsets.UTF_8);
        }

        try (InputStream stream = getClass().getResourceAsStream(GOLDEN_RESOURCE)) {
            assertThat(stream).as("Missing golden route snapshot %s", GOLDEN_RESOURCE).isNotNull();
            List<String> expected = new String(stream.readAllBytes(), StandardCharsets.UTF_8)
                    .lines()
                    .filter(line -> !line.isBlank())
                    .toList();
            assertThat(actual).containsExactlyElementsOf(expected);
        }
    }

    private static String normalizePath(String raw) {
        String collapsed = ("/" + (raw == null ? "" : raw)).replaceAll("/+", "/");
        if (collapsed.length() > 1 && collapsed.endsWith("/")) {
            collapsed = collapsed.substring(0, collapsed.length() - 1);
        }
        return collapsed.isEmpty() ? "/" : collapsed;
    }

    private static String formatMediaTypes(Collection<MediaType> types, boolean sort) {
        if (types == null || types.isEmpty()) {
            return "*/*";
        }
        List<String> formatted = types.stream()
                .map(mt -> mt.getType() + "/" + mt.getSubtype())
                .distinct()
                .collect(Collectors.toCollection(ArrayList::new));
        if (sort) {
            Collections.sort(formatted);
        }
        return String.join(",", formatted);
    }
}
