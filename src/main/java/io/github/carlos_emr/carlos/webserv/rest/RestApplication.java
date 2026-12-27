/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv.rest;

import io.github.carlos_emr.carlos.utility.xml.CompatibilityJaxbProvider;
import jakarta.ws.rs.core.MediaType;
import java.util.List;
import java.util.Map;
import org.glassfish.jersey.server.ResourceConfig;
import org.glassfish.jersey.server.ServerProperties;
import org.glassfish.jersey.server.model.Resource;
import org.springframework.aop.support.AopUtils;

/** A single, explicitly configured REST surface. Spring owns all resources, advice and providers. */
public record RestApplication(List<?> resources, List<?> providers, List<RestRequestFilter> filters) {
    public static final Map<String, MediaType> MEDIA_TYPES = Map.of(
            "xml", MediaType.APPLICATION_XML_TYPE, "json", MediaType.APPLICATION_JSON_TYPE);

    public RestApplication {
        resources = List.copyOf(resources);
        providers = List.copyOf(providers);
        filters = List.copyOf(filters);
        if (resources.isEmpty()) throw new IllegalArgumentException("Missing REST resources");
    }

    ResourceConfig configuration() {
        ResourceConfig config = new ResourceConfig()
                .property(ServerProperties.WADL_FEATURE_DISABLE, true)
                .property(ServerProperties.RESPONSE_SET_STATUS_OVER_SEND_ERROR, true)
                .property(ServerProperties.MEDIA_TYPE_MAPPINGS, MEDIA_TYPES);
        var types = resources.stream().map(AopUtils::getTargetClass).toList();
        for (Object provider : providers) {
            if (provider instanceof CompatibilityJaxbProvider jaxb) jaxb.initialize(types);
            config.register(provider);
        }
        for (Object bean : resources) {
            Class<?> type = AopUtils.getTargetClass(bean);
            Resource.Builder resource = Resource.builder(type);
            // The three OAuth handshake resources declare paths on methods only.
            if (Resource.getPath(type) == null) resource.path("/");
            config.registerResources(bind(resource.build(), bean));
        }
        return config;
    }

    /** Read annotations from the application class, then dispatch through the original Spring proxy. */
    private static Resource bind(Resource resource, Object bean) {
        var builder = Resource.builder(resource);
        for (var method : resource.getAllMethods()) {
            builder.updateMethod(method).handledBy(bean, method.getInvocable().getHandlingMethod()).build();
        }
        for (var child : resource.getChildResources()) {
            builder.replaceChildResource(child, bind(child, bean));
        }
        return builder.build();
    }
}
