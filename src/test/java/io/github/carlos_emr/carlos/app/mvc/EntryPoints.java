/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.lang.annotation.Annotation;
import java.util.EventListener;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Stream;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.jws.WebService;
import jakarta.servlet.Filter;
import jakarta.servlet.Servlet;
import jakarta.servlet.jsp.tagext.JspTag;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.MethodNode;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.BeanReference;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.context.Lifecycle;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.ScheduledMethodRunnable;
import org.springframework.util.ClassUtils;
import org.springframework.util.ReflectionUtils;
import org.springframework.web.HttpRequestHandler;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * The methods through which work comes into the application: the handlers of pages, REST and SOAP services, and what the
 * server, Spring, a timer or a new thread calls. What a JSP calls itself is not among them, nor is a {@code main} method.
 *
 * @since 2026-12-31
 */
final class EntryPoints {

    /** What marks a method that is called from outside, alone or as a part of another mark such as {@code @PostMapping}. */
    private static final List<Class<? extends Annotation>> MARKS = List.of(RequestMapping.class, ModelAttribute.class, InitBinder.class,
            ExceptionHandler.class, org.springframework.context.event.EventListener.class, Scheduled.class, PostConstruct.class, PreDestroy.class);

    /** The types through which the server, Spring and threads call an object, for example with {@code doFilter} or {@code run}. */
    private static final List<Class<?>> CALLED = List.of(Servlet.class, Filter.class, JspTag.class, EventListener.class, HttpRequestHandler.class,
            HandlerInterceptor.class, HandlerExceptionResolver.class, InitializingBean.class, SmartInitializingSingleton.class, DisposableBean.class,
            Lifecycle.class, Runnable.class);

    private final StoredWrites calls;
    private final Map<String, Boolean> known = new HashMap<>();
    private final Set<StoredWrites.Node> found = new LinkedHashSet<>();

    private EntryPoints(StoredWrites calls) {
        this.calls = calls;
    }

    static Set<StoredWrites.Node> of(CompiledClasses classes, StoredWrites calls, DefaultListableBeanFactory configuration) {
        EntryPoints entries = new EntryPoints(calls);
        for (String type : classes.names()) {
            if (classes.objectsOf(type).contains(type)) {
                boolean soap = marks(classes.node(type).visibleAnnotations).anyMatch(Type.getDescriptor(WebService.class)::equals);
                Set<String> called = entries.calledOn(type);
                entries.add(type, method -> soap && (method.access & Opcodes.ACC_PUBLIC) != 0 || called.contains(method.name)
                        || marks(method.visibleAnnotations).anyMatch(entries::isCalled));
            }
        }
        entries.addNamed(configuration);
        return entries.found;
    }

    private void add(String type, Predicate<MethodNode> wanted) {
        found.addAll(calls.methodsOf(type, method -> !method.name.startsWith("<") && wanted.test(method)));
    }

    private static Stream<String> marks(List<AnnotationNode> annotations) {
        return annotations == null ? Stream.empty() : annotations.stream().map(annotation -> annotation.desc);
    }

    private boolean isCalled(String mark) {
        return known.computeIfAbsent(mark, _ -> {
            Class<?> annotation = ClassUtils.resolveClassName(Type.getType(mark).getClassName(), null);
            return MARKS.stream().anyMatch(one -> one == annotation || AnnotatedElementUtils.hasAnnotation(annotation, one));
        });
    }

    private Set<String> calledOn(String type) {
        Set<String> called = new HashSet<>();
        calls.librariesAbove(type).stream().filter(library -> CALLED.stream().anyMatch(one -> one.isAssignableFrom(library)))
                .forEach(library -> ReflectionUtils.doWithMethods(library, method -> called.add(method.getName()), ReflectionUtils.USER_DECLARED_METHODS));
        return called;
    }

    /** The methods that the XML files name with {@code init-method} and {@code task:scheduled}. */
    private void addNamed(DefaultListableBeanFactory configuration) {
        for (String name : configuration.getBeanDefinitionNames()) {
            BeanDefinition bean = configuration.getBeanDefinition(name);
            if (bean.getInitMethodName() != null) {
                add(CompiledClasses.name(configuration.getType(name, false)), method -> method.name.equals(bean.getInitMethodName()));
            }
            if (ScheduledMethodRunnable.class.getName().equals(bean.getBeanClassName())) {
                var given = bean.getConstructorArgumentValues().getIndexedArgumentValues();
                Class<?> type = configuration.getType(((BeanReference) given.get(0).getValue()).getBeanName(), false);
                add(CompiledClasses.name(type), method -> method.name.equals(given.get(1).getValue()));
            }
        }
    }
}
