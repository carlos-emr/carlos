/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.multipart.MultipartResolver;
import org.springframework.web.servlet.FlashMapManager;
import org.springframework.web.servlet.HandlerAdapter;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.HandlerExecutionChain;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.RequestToViewNameTranslator;
import org.springframework.web.servlet.ViewResolver;

import io.github.carlos_emr.carlos.app.mvc.access.AccessInterceptor;
import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BcBillingProvinceInterceptor;
import io.github.carlos_emr.carlos.admin.web.OneIdProviderChangeInterceptor;

import static org.assertj.core.api.Assertions.assertThat;

/** What the page servlet consists of. Spring adds its own parts for whatever is missing. */
@Tag("unit")
@Tag("fast")
@DisplayName("Parts of the page servlet")
class PageServletConfigurationUnitTest {

    /** The order is part of the behaviour: who may ask comes before anything that reads the request. */
    private static final List<Class<? extends HandlerInterceptor>> INTERCEPTORS = List.of(
            BcBillingProvinceInterceptor.class, BrowserPolicyInterceptor.class, AccessInterceptor.class,
            LanguageInterceptor.class, RetiredParameterInterceptor.class, FormInterceptor.class,
            OneIdProviderChangeInterceptor.class);

    /** Does nothing. */
    @PageController
    @PublicPage
    public static class Page {

        @RequestMapping(path = "/page", method = RequestMethod.GET)
        public void show() {
        }
    }

    @Test
    @DisplayName("should run the interceptors in this order, whatever the address")
    void shouldRunInterceptors_forEveryAddress() throws Exception {
        try (PageServletFixture pages = new PageServletFixture(Page.class)) {
            HandlerExecutionChain chain = pages.pages().getBean(HandlerMapping.class)
                    .getHandler(pages.request("GET", "/page"));

            assertThat(chain).isNotNull();
            assertThat(chain.getInterceptorList()).extracting(Object::getClass)
                    .as("a MappedInterceptor would leave addresses out").containsExactlyElementsOf(INTERCEPTORS);
        }
    }

    @Test
    @DisplayName("should have one part for each task and no default of Spring beside it")
    void shouldHoldOnlyItsOwnParts_forEachTask() {
        try (PageServletFixture pages = new PageServletFixture(Page.class)) {
            Map<Class<?>, String> parts = new LinkedHashMap<>();
            for (Class<?> task : List.of(HandlerMapping.class, HandlerAdapter.class, HandlerExceptionResolver.class,
                    LocaleResolver.class, ViewResolver.class, RequestToViewNameTranslator.class,
                    FlashMapManager.class, MultipartResolver.class)) {
                parts.put(task, String.join(" ", pages.pages().getBeanNamesForType(task)));
            }
            assertThat(parts).containsExactlyInAnyOrderEntriesOf(Map.of(
                    HandlerMapping.class, "handlerMapping",
                    HandlerAdapter.class, "handlerAdapter",
                    HandlerExceptionResolver.class, "handlerExceptionResolver",
                    LocaleResolver.class, "localeResolver",
                    ViewResolver.class, "viewResolver",
                    RequestToViewNameTranslator.class, "viewNameTranslator",
                    FlashMapManager.class, "flashMapManager",
                    MultipartResolver.class, ""));
        }
    }
}
