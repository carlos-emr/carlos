/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.test.support;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.DependencyDescriptor;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.context.annotation.ConfigurationClassPostProcessor;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.MethodParameter;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

/**
 * The beans that the start-up configuration of CARLOS declares, which web.xml names. It is read as at a real start,
 * with its component scans, but no bean is created and no database is needed.
 *
 * @since 2026-12-29
 */
public final class ApplicationBeans {

    private final DefaultListableBeanFactory definitions = new DefaultListableBeanFactory();

    private ApplicationBeans() {
    }

    /** @param test the test that asks; classes beside it are no part of the application */
    public static ApplicationBeans read(Class<?> test) throws IOException {
        var beans = new ApplicationBeans();
        // The files of the application, not the ones of the test classpath. They declare annotation support themselves, so qualifiers and @Value are understood as at a real start.
        var application = new ApplicationResources(test);
        var reader = new XmlBeanDefinitionReader(beans.definitions);
        reader.setResourceLoader(application);
        reader.loadBeanDefinitions(application.getResources("file:src/main/resources/applicationContext*.xml"));
        var annotations = new ConfigurationClassPostProcessor();
        annotations.setResourceLoader(application);
        annotations.postProcessBeanDefinitionRegistry(beans.definitions);
        return beans;
    }

    public DefaultListableBeanFactory definitions() {
        return definitions;
    }

    /** Says why Spring cannot build an object of this class; empty if it can. */
    public List<String> problems(Class<?> built) {
        String name = built.getSimpleName();
        if (constructor(built).isEmpty()) {
            return List.of(name + " has no constructor that Spring would choose");
        }
        return given(built).stream().flatMap(wanted -> problem(name, wanted).stream()).toList();
    }

    /** What Spring gives to a new object: the arguments of its constructor and of the marked methods, the marked fields. */
    public static List<DependencyDescriptor> given(Class<?> built) {
        List<DependencyDescriptor> given = new ArrayList<>();
        constructor(built).ifPresent(chosen -> given.addAll(arguments(chosen)));
        for (Class<?> type = built; type != Object.class; type = type.getSuperclass()) {
            for (Method method : type.getDeclaredMethods()) {
                if (method.isAnnotationPresent(Autowired.class)) {
                    given.addAll(arguments(method));
                }
            }
            for (Field field : type.getDeclaredFields()) {
                if (field.isAnnotationPresent(Autowired.class)) {
                    given.add(new DependencyDescriptor(field, true));
                }
            }
        }
        return given;
    }

    private static List<DependencyDescriptor> arguments(Executable called) {
        List<DependencyDescriptor> arguments = new ArrayList<>();
        for (int index = 0; index < called.getParameterCount(); index++) {
            arguments.add(new DependencyDescriptor(MethodParameter.forExecutable(called, index), true));
        }
        return arguments;
    }

    /** The one that Spring takes: the marked one, else the only one, else the one without arguments. */
    private static Optional<Constructor<?>> constructor(Class<?> built) {
        List<Constructor<?>> all = List.of(built.getDeclaredConstructors());
        List<Constructor<?>> marked = all.stream().filter(one -> one.isAnnotationPresent(Autowired.class)).toList();
        if (!marked.isEmpty() || all.size() == 1) {
            return Stream.concat(marked.stream(), all.stream()).findFirst().filter(_ -> marked.size() < 2);
        }
        return all.stream().filter(one -> one.getParameterCount() == 0).findFirst();
    }

    /**
     * Says why Spring cannot choose the bean for an argument or a field; empty if it can.
     *
     * @param user what the argument belongs to, for the message
     */
    private Optional<String> problem(String user, DependencyDescriptor wanted) {
        wanted.initParameterNameDiscovery(new DefaultParameterNameDiscoverer());
        if (definitions.getAutowireCandidateResolver().getSuggestedValue(wanted) != null) return Optional.empty();
        Class<?> type = wanted.getDependencyType();
        // These take any number of beans, also none.
        if (Collection.class.isAssignableFrom(type) || Map.class.isAssignableFrom(type) || ObjectProvider.class.isAssignableFrom(type) || type == Optional.class) {
            return Optional.empty();
        }
        // CARLOS and Spring add these to the factory itself.
        if (type.getName().startsWith("org.springframework.context.") || type.isInstance(definitions)) return Optional.empty();
        List<String> found = Arrays.stream(definitions.getBeanNamesForType(wanted.getResolvableType(), true, true))
                .filter(candidate -> definitions.isAutowireCandidate(candidate, wanted)).toList();
        if (found.size() == 1) return Optional.empty();
        long primary = found.stream().filter(candidate -> definitions.containsBeanDefinition(candidate) && definitions.getBeanDefinition(candidate).isPrimary()).count();
        // Spring takes the only primary bean, and without one the bean that is called like the argument.
        if (primary == 1 || primary == 0 && found.contains(wanted.getDependencyName())) return Optional.empty();
        return Optional.of(user + " needs one " + type.getSimpleName() + " \"" + wanted.getDependencyName() + "\" but finds " + found);
    }

    /** The application scans its whole package, which contains the {@code @Configuration} classes of other tests when tests run. */
    private static final class ApplicationResources extends PathMatchingResourcePatternResolver {
        /** Where compiled tests are. A test can be compiled to a place of its own. */
        private final List<String> tests = new ArrayList<>();

        ApplicationResources(Class<?> asking) throws IOException {
            for (Class<?> test : List.of(asking, ApplicationBeans.class)) {
                String file = test.getName().replace('.', '/') + ".class";
                for (var found : super.getResources("classpath*:" + file)) tests.add(found.getURL().toString().replace(file, ""));
            }
        }

        @Override
        public Resource[] getResources(String pattern) throws IOException {
            var result = new ArrayList<Resource>();
            for (var resource : super.getResources(pattern)) {
                String place = resource.getURL().toString();
                if (tests.stream().noneMatch(place::startsWith)) result.add(resource);
            }
            return result.toArray(Resource[]::new);
        }
    }
}
