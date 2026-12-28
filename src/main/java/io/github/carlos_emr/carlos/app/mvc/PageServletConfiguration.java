/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.context.annotation.Bean;
import org.springframework.web.servlet.FlashMap;
import org.springframework.web.servlet.FlashMapManager;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.RequestToViewNameTranslator;
import org.springframework.web.servlet.ViewResolver;
import org.springframework.web.servlet.i18n.AcceptHeaderLocaleResolver;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter;

/**
 * Every part of the page servlet. Spring finds most of them by name.
 *
 * <p>Deliberately not a {@code @Configuration}: the root context scans this package and must not
 * pick it up. {@link PageApplication} registers it.</p>
 *
 * @since 2026-12-28
 */
class PageServletConfiguration {

    @Bean
    PageHandlerMapping handlerMapping() {
        PageHandlerMapping mapping = new PageHandlerMapping();
        // In this order before the controller runs, and in the opposite order after it.
        mapping.setInterceptors(
                new LanguageInterceptor(mapping),
                new BrowserPolicyInterceptor(mapping),
                new FormInterceptor(mapping));
        return mapping;
    }

    /**
     * Calls the controllers. The two lists are complete: a handler takes the request and the
     * response, and returns the name of a declared outcome. Spring's own lists would also fill any
     * other argument from the request, and take the returned text for the address of a view.
     */
    @Bean
    RequestMappingHandlerAdapter handlerAdapter(PageHandlerMapping handlerMapping) {
        RequestMappingHandlerAdapter adapter = new RequestMappingHandlerAdapter();
        adapter.setArgumentResolvers(List.of(new ServletArgumentResolver()));
        adapter.setReturnValueHandlers(List.of(new OutcomeReturnValueHandler(handlerMapping)));
        return adapter;
    }

    @Bean
    PageExceptionResolver handlerExceptionResolver(PageHandlerMapping handlerMapping) {
        return new PageExceptionResolver(handlerMapping, Map.of());
    }

    @Bean
    LocaleResolver localeResolver() {
        return new AcceptHeaderLocaleResolver();
    }

    @Bean
    ViewResolver viewResolver() {
        return (name, locale) -> {
            throw new IllegalStateException("A page is chosen by a declared outcome, not by a view name");
        };
    }

    @Bean
    RequestToViewNameTranslator viewNameTranslator() {
        return request -> {
            throw new IllegalStateException("A handler ended without an outcome");
        };
    }

    @Bean
    FlashMapManager flashMapManager() {
        return new FlashMapManager() {
            @Override
            public FlashMap retrieveAndUpdate(HttpServletRequest request, HttpServletResponse response) {
                return null;
            }

            @Override
            public void saveOutputFlashMap(FlashMap values, HttpServletRequest request, HttpServletResponse response) {
                throw new IllegalStateException("Flash attributes are not used");
            }
        };
    }
}
