/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.context.ApplicationContext;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Bean;
import org.springframework.core.MethodParameter;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.annotation.ErrorsMethodArgumentResolver;
import org.springframework.web.method.annotation.InitBinderDataBinderFactory;
import org.springframework.web.method.annotation.ModelMethodProcessor;
import org.springframework.web.method.annotation.RequestParamMethodArgumentResolver;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.HandlerMethodReturnValueHandler;
import org.springframework.web.method.support.InvocableHandlerMethod;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.servlet.FlashMap;
import org.springframework.web.servlet.FlashMapManager;
import org.springframework.web.servlet.RequestToViewNameTranslator;
import org.springframework.web.servlet.ViewResolver;
import org.springframework.web.servlet.mvc.method.annotation.PathVariableMethodArgumentResolver;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter;
import org.springframework.web.servlet.mvc.method.annotation.ServletModelAttributeMethodProcessor;
import org.springframework.web.servlet.mvc.method.annotation.ServletRequestMethodArgumentResolver;
import org.springframework.web.servlet.mvc.method.annotation.ServletResponseMethodArgumentResolver;
import org.springframework.web.servlet.mvc.method.annotation.ViewNameMethodReturnValueHandler;

import io.github.carlos_emr.carlos.admin.web.OneIdProviderChangeInterceptor;
import io.github.carlos_emr.carlos.app.mvc.access.AccessInterceptor;
import io.github.carlos_emr.carlos.app.mvc.form.FormDataBinderFactory;
import io.github.carlos_emr.carlos.app.mvc.form.FormRules;
import io.github.carlos_emr.carlos.app.mvc.form.FormValidator;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BcBillingProvinceInterceptor;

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
    PageHandlerMapping handlerMapping(PageLocaleResolver localeResolver, ApplicationContext pages,
                                      FormValidator formValidator, MessageSource messageSource) {
        PageHandlerMapping mapping = new PageHandlerMapping(new FormRules(formValidator, messageSource));
        // In this order before the controller runs, and in the opposite order after it. Whether the
        // request may be made at all is decided before anybody looks at what it brings.
        mapping.setInterceptors(
                new BcBillingProvinceInterceptor(),
                new BrowserPolicyInterceptor(mapping),
                new AccessInterceptor(pages),
                new RetiredParameterInterceptor(),
                new LanguageInterceptor(mapping, localeResolver),
                new FormInterceptor(mapping),
                new OneIdProviderChangeInterceptor());
        return mapping;
    }

    @Bean
    RequestMappingHandlerAdapter handlerAdapter(PageHandlerMapping handlerMapping, MessageSource messageSource,
                                                FormValidator formValidator) {
        RequestMappingHandlerAdapter adapter = new RequestMappingHandlerAdapter() {
            @Override
            protected InitBinderDataBinderFactory createDataBinderFactory(List<InvocableHandlerMethod> binderMethods) {
                return new FormDataBinderFactory(binderMethods, formValidator);
            }
        };
        adapter.setArgumentResolvers(arguments(messageSource));
        adapter.setReturnValueHandlers(answers(handlerMapping));
        return adapter;
    }

    /**
     * What a handler can have as an argument. The list is complete, and {@link PageDeclaration} refuses
     * a handler that asks for anything else. Spring's own list ends with a resolver that fills any
     * object at all from the request.
     */
    private static List<HandlerMethodArgumentResolver> arguments(MessageSource texts) {
        return List.of(
                new ServletRequestMethodArgumentResolver(),
                new ServletResponseMethodArgumentResolver(),
                new SignedInUserArgumentResolver(),
                new PageMessagesArgumentResolver(texts),
                new ModelMethodProcessor(),
                new RequestParamMethodArgumentResolver(false),
                new PathVariableMethodArgumentResolver(),
                new ServletModelAttributeMethodProcessor(false) {
                    /** Spring would take a parameter with the name of the form object for the object itself. */
                    @Override
                    protected String getRequestValueForAttribute(String form, NativeWebRequest request) {
                        return null;
                    }
                },
                new ErrorsMethodArgumentResolver());
    }

    /** What a handler can answer with: the name of a page or address, for {@link PageViewResolver}. */
    private static List<HandlerMethodReturnValueHandler> answers(PageHandlerMapping mapping) {
        return List.of(new OutcomeReturnValueHandler(mapping), new ViewNameMethodReturnValueHandler() {
            /** Spring would take an exception for answered when its handler names no page. */
            @Override
            public void handleReturnValue(Object name, MethodParameter returnType, ModelAndViewContainer answer,
                                          NativeWebRequest request) throws Exception {
                if (name == null) {
                    throw new IllegalStateException("A handler ended without an answer");
                }
                super.handleReturnValue(name, returnType, answer, request);
            }
        });
    }

    @Bean
    PageExceptionResolver handlerExceptionResolver(PageHandlerMapping handlerMapping, MessageSource messageSource,
                                                   ApplicationContext pages) {
        for (String bean : pages.getBeanDefinitionNames()) {
            PageDeclaration.checkExceptionHandlers(pages.getType(bean));
        }
        // Finds the @ExceptionHandler methods of the controller itself and of each @ControllerAdvice.
        DeclaredFailureResolver declared = new DeclaredFailureResolver();
        declared.setApplicationContext(pages);
        declared.setArgumentResolvers(arguments(messageSource));
        declared.setReturnValueHandlers(answers(handlerMapping));
        declared.afterPropertiesSet();
        return new PageExceptionResolver(handlerMapping, declared, messageSource);
    }

    /** Checks the rules on the form objects. It belongs to the pages: nothing else in CARLOS uses the library. */
    @Bean
    FormValidator formValidator() {
        return new FormValidator();
    }

    /** The translated texts, for {@link PageMessages} and for controllers that take them. */
    @Bean
    MessageSource messageSource() {
        return PageTexts.load();
    }

    @Bean
    PageLocaleResolver localeResolver() {
        return new PageLocaleResolver();
    }

    @Bean
    ViewResolver viewResolver() {
        return new PageViewResolver();
    }

    /** Spring insists on one. No page is ever chosen by the address, because every handler names its own. */
    @Bean
    RequestToViewNameTranslator viewNameTranslator() {
        return request -> null;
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
