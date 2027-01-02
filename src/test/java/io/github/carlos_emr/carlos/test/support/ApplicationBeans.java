/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.test.support;

import java.io.IOException;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import org.springframework.beans.factory.ObjectFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.BeanDefinitionVisitor;
import org.springframework.beans.factory.config.DependencyDescriptor;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.context.annotation.ConfigurationClassPostProcessor;
import org.springframework.context.annotation.ScannedGenericBeanDefinition;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.MethodParameter;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.util.ClassUtils;

/**
 * The beans that the start-up configuration of CARLOS declares, which web.xml names. It is read as at a real start,
 * with its component scans, but no bean is created and no database is needed.
 *
 * @since 2026-12-29
 */
public final class ApplicationBeans {

    /** What {@code OscarSpringContextLoader} loads. All other files are imported by these, or the server has none of their beans. */
    private static final List<String> STARTED_WITH = List.of("applicationContext.xml", "applicationContextREST.xml");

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
        for (String file : STARTED_WITH) {
            reader.loadBeanDefinitions("file:src/main/resources/" + file);
        }
        var annotations = new ConfigurationClassPostProcessor();
        annotations.setResourceLoader(application);
        annotations.postProcessBeanDefinitionRegistry(beans.definitions);
        return beans;
    }

    public DefaultListableBeanFactory definitions() {
        return definitions;
    }

    /** The classes of all beans, also of those that stand inside another bean, as the REST services do. */
    public Set<Class<?>> types() {
        Set<Class<?>> types = new LinkedHashSet<>();
        var inside = new BeanDefinitionVisitor(text -> text) {
            @Override
            protected void visitBeanClassName(BeanDefinition definition) {
                if (definition.getBeanClassName() != null) {
                    types.add(ClassUtils.resolveClassName(definition.getBeanClassName(), null));
                }
            }
        };
        for (String name : definitions.getBeanDefinitionNames()) {
            Class<?> type = definitions.getType(name, false);
            if (type != null) {
                types.add(type);
            }
            inside.visitBeanDefinition(definitions.getBeanDefinition(name));
        }
        return types;
    }

    /** The classes that Spring finds by their annotation. Those in the XML files are given what stands there. */
    public List<Class<?>> found() {
        List<Class<?>> found = new ArrayList<>();
        for (String name : definitions.getBeanDefinitionNames()) {
            if (definitions.getBeanDefinition(name) instanceof ScannedGenericBeanDefinition scanned) {
                found.add(ClassUtils.resolveClassName(Objects.requireNonNull(scanned.getBeanClassName()), null));
            }
        }
        return found;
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
                    given.add(new DependencyDescriptor(field, isRequired(field)));
                }
            }
        }
        return given;
    }

    private static List<DependencyDescriptor> arguments(Executable called) {
        List<DependencyDescriptor> arguments = new ArrayList<>();
        boolean required = isRequired(called);
        for (int index = 0; index < called.getParameterCount(); index++) {
            arguments.add(new DependencyDescriptor(MethodParameter.forExecutable(called, index), required));
        }
        return arguments;
    }

    private static boolean isRequired(AnnotatedElement marked) {
        Autowired mark = marked.getAnnotation(Autowired.class);
        return mark == null || mark.required();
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
     * Says why Spring cannot choose the bean for an argument or a field; empty if it can. An {@link ObjectProvider} and an
     * {@link ObjectFactory} need their bean as well: they only put off the creation.
     *
     * @param user what the argument belongs to, for the message
     */
    private Optional<String> problem(String user, DependencyDescriptor wanted) {
        DependencyDescriptor bean = wanted;
        if (wanted.getDependencyType() == ObjectProvider.class || wanted.getDependencyType() == ObjectFactory.class) {
            bean = new DependencyDescriptor(wanted);
            bean.increaseNestingLevel();
        }
        bean.initParameterNameDiscovery(new DefaultParameterNameDiscoverer());
        if (!isOneBean(bean) || chosen(bean).isPresent() || !wanted.isRequired() && candidates(bean).isEmpty()) return Optional.empty();
        return Optional.of(user + " needs one " + bean.getDependencyType().getSimpleName() + " \"" + bean.getDependencyName()
                + "\" but finds " + candidates(bean));
    }

    /** Whether an argument or a field gets a bean that Spring creates only when something asks for it. */
    public boolean isCreatedOnFirstUse(DependencyDescriptor wanted) {
        wanted.initParameterNameDiscovery(new DefaultParameterNameDiscoverer());
        return isOneBean(wanted) && chosen(wanted).filter(name -> definitions.getMergedBeanDefinition(name).isLazyInit()).isPresent();
    }

    private boolean isOneBean(DependencyDescriptor wanted) {
        if (definitions.getAutowireCandidateResolver().getSuggestedValue(wanted) != null) return false;
        Class<?> type = wanted.getDependencyType();
        // These take any number of beans, also none.
        if (type.isArray() || Collection.class.isAssignableFrom(type) || Map.class.isAssignableFrom(type) || type == ObjectProvider.class || type == Optional.class) {
            return false;
        }
        // CARLOS and Spring add these to the factory itself.
        return !type.getName().startsWith("org.springframework.context.") && type != ResourceLoader.class && !type.isInstance(definitions);
    }

    private List<String> candidates(DependencyDescriptor wanted) {
        return Arrays.stream(definitions.getBeanNamesForType(wanted.getResolvableType(), true, true))
                .filter(candidate -> definitions.isAutowireCandidate(candidate, wanted)).toList();
    }

    /** Spring takes the only bean, or the only primary one, and without one the bean that is called like the argument. */
    private Optional<String> chosen(DependencyDescriptor wanted) {
        List<String> found = candidates(wanted);
        if (found.size() == 1) return Optional.of(found.getFirst());
        List<String> primary = found.stream()
                .filter(candidate -> definitions.containsBeanDefinition(candidate) && definitions.getBeanDefinition(candidate).isPrimary()).toList();
        if (primary.size() == 1) return Optional.of(primary.getFirst());
        return primary.isEmpty() && found.contains(wanted.getDependencyName()) ? Optional.of(wanted.getDependencyName()) : Optional.empty();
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
