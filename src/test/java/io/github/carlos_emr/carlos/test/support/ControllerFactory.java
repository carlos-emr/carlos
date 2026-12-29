/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.test.support;

import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.lang.reflect.ParameterizedType;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.persistence.PersistenceContext;
import org.mockito.Mockito;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Repository;

/**
 * Builds a controller with many collaborators of which a test needs a few, or with the mocks that the test has
 * registered for {@link SpringUtils} anyway, because older code asks for them there.
 *
 * <p>In a new test of a small controller, write {@code new AddTicklerController(security, ticklers)} instead. For each
 * argument of the constructor this class takes</p>
 * <ol>
 *   <li>the object of its type that the test names in the call;</li>
 *   <li>otherwise what the test has registered for its type, for example with {@code registerMock} of
 *       {@code CarlosUnitTestBase} or {@code replaceSpringUtilsBean} of {@code CarlosWebTestBase};</li>
 *   <li>otherwise, if the type is a service class of CARLOS that gets everything through its constructor, a real
 *       one, built in the same way: the test then checks the controller together with it;</li>
 *   <li>otherwise a stand-in. It fails the test as soon as the controller uses it, and names what is missing. A mock
 *       that the test registers after the controller was built still takes its place.</li>
 * </ol>
 *
 * @since 2026-12-29
 */
public final class ControllerFactory {

    private static final String APPLICATION = "io.github.carlos_emr.carlos.";

    private ControllerFactory() {
    }

    /**
     * A new object of a class that Spring builds: a controller, or a service on its own.
     *
     * @param collaborators objects of the test, in any order; each goes where the constructor, or that of a service
     *                      built along with it, asks for its type
     */
    public static <T> T newController(Class<T> type, Object... collaborators) {
        Set<Object> used = Collections.newSetFromMap(new IdentityHashMap<>());
        T controller = build(type, collaborators, used);
        for (Object collaborator : collaborators) {
            if (!used.contains(collaborator)) {
                throw new AssertionError(type.getSimpleName() + " does not take " + collaborator);
            }
        }
        return controller;
    }

    /** One argument by its type, for a call of the constructor that names the other arguments. */
    public static <T> T registered(Class<T> type) {
        return registered(type, new Object[0], new HashSet<>());
    }

    /** Like {@link #registered(Class)} for something that the controller asks for only when it needs it. */
    public static <T> ObjectProvider<T> registeredProvider(Class<T> type) {
        return registeredProvider(type, new Object[0], new HashSet<>());
    }

    /**
     * What the controller asks for only when it needs it.
     *
     * @param bean {@code null} if Spring has no such bean
     */
    public static <T> ObjectProvider<T> providerOf(T bean) {
        return new Available<>(null) {
            @Override
            T bean() {
                return bean;
            }
        };
    }

    private static <T> T build(Class<T> type, Object[] collaborators, Set<Object> used) {
        Constructor<T> constructor = constructorForSpring(type);
        Object[] arguments = Arrays.stream(constructor.getParameters())
                .map(parameter -> argument(parameter, collaborators, used)).toArray();
        try {
            constructor.setAccessible(true);
            return constructor.newInstance(arguments);
        } catch (InvocationTargetException failure) {
            throw unchecked(failure.getCause());
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("Cannot build " + type.getName(), failure);
        }
    }

    private static Object argument(Parameter parameter, Object[] collaborators, Set<Object> used) {
        boolean onlyWhenNeeded = parameter.getType() == ObjectProvider.class;
        Class<?> type = onlyWhenNeeded
                ? (Class<?>) ((ParameterizedType) parameter.getParameterizedType()).getActualTypeArguments()[0] : parameter.getType();
        List<Object> named = Arrays.stream(collaborators).filter(type::isInstance).toList();
        if (named.size() > 1) {
            throw new AssertionError("The test names " + named.size() + " objects for " + parameter);
        }
        if (named.size() == 1) {
            used.add(named.getFirst());
            return onlyWhenNeeded ? providerOf(named.getFirst()) : named.getFirst();
        }
        return onlyWhenNeeded ? registeredProvider(type, collaborators, used) : registered(type, collaborators, used);
    }

    private static <T> ObjectProvider<T> registeredProvider(Class<T> type, Object[] collaborators, Set<Object> used) {
        // Built now if the test names objects, so that newController(..) knows whether the service takes one of them.
        T service = collaborators.length > 0 && find(type) == null && isServiceOfItsOwn(type)
                ? build(type, collaborators, used) : null;
        return new Available<>(type) {
            @Override
            T bean() {
                T registered = find(type);
                if (registered != null || service != null) {
                    return registered != null ? registered : service;
                }
                return isServiceOfItsOwn(type) ? newController(type) : null;
            }
        };
    }

    private static <T> T registered(Class<T> type, Object[] collaborators, Set<Object> used) {
        T registered = find(type);
        if (registered != null) {
            return registered;
        }
        return isServiceOfItsOwn(type) ? build(type, collaborators, used) : standIn(type);
    }

    /** The only one, or the one that is marked for Spring, or the one without arguments. */
    @SuppressWarnings("unchecked") // getDeclaredConstructors() returns only constructors of T.
    private static <T> Constructor<T> constructorForSpring(Class<T> type) {
        List<Constructor<?>> all = List.of(type.getDeclaredConstructors());
        return (Constructor<T>) Stream.of(
                        all.stream().filter(constructor -> all.size() == 1),
                        all.stream().filter(constructor -> constructor.isAnnotationPresent(Autowired.class)),
                        all.stream().filter(constructor -> constructor.getParameterCount() == 0))
                .flatMap(choice -> choice).findFirst()
                .orElseThrow(() -> new AssertionError(type.getName() + " has no constructor that Spring would choose"));
    }

    private static <T> T find(Class<T> type) {
        try {
            Object bean = SpringUtils.getBean(type);
            // SpringUtils looks for the simple name of the class first, and two classes can share it.
            return type.isInstance(bean) ? type.cast(bean) : null;
        } catch (RuntimeException missing) {
            // No mock of this type in CarlosUnitTestBase, no such bean in the context of the test, or no context at all.
            return null;
        }
    }

    private static boolean isServiceOfItsOwn(Class<?> type) {
        return type.getName().startsWith(APPLICATION) && !type.isInterface() && !Modifier.isAbstract(type.getModifiers())
                && AnnotatedElementUtils.hasAnnotation(type, Component.class)
                && !AnnotatedElementUtils.hasAnnotation(type, Repository.class) && !hasMembersThatSpringFills(type);
    }

    private static boolean hasMembersThatSpringFills(Class<?> type) {
        return type != Object.class && (Stream.<AccessibleObject[]>of(type.getDeclaredFields(), type.getDeclaredMethods()).flatMap(Arrays::stream)
                .anyMatch(member -> member.isAnnotationPresent(Autowired.class) || member.isAnnotationPresent(PersistenceContext.class))
                || hasMembersThatSpringFills(type.getSuperclass()));
    }

    private static <T> T standIn(Class<T> type) {
        return Mockito.mock(type, Mockito.withSettings().stubOnly().defaultAnswer(call -> {
            Method called = call.getMethod();
            T registeredLater = find(type);
            if (registeredLater == null) {
                throw new AssertionError("The test has registered no mock for " + type.getSimpleName() + "; the controller calls its "
                        + called.getName() + "()");
            }
            try {
                called.setAccessible(true);
                return called.invoke(registeredLater, call.getRawArguments());
            } catch (InvocationTargetException failure) {
                throw failure.getCause();
            }
        }));
    }

    /** Lets a constructor fail with what it threw, checked or not. */
    @SuppressWarnings("unchecked") // The compiler takes E for a RuntimeException; at run time nothing is cast.
    private static <E extends Throwable> RuntimeException unchecked(Throwable failure) throws E {
        throw (E) failure;
    }

    /** One bean or none. {@link ObjectProvider} does the rest with {@link #stream()}. */
    private abstract static class Available<T> implements ObjectProvider<T> {

        private final Class<T> type;

        Available(Class<T> type) {
            this.type = type;
        }

        abstract T bean();

        @Override
        public Stream<T> stream() {
            return Stream.ofNullable(bean());
        }

        @Override
        public T getObject() {
            T bean = bean();
            if (bean == null) {
                throw type == null ? new NoSuchBeanDefinitionException("unknown") : new NoSuchBeanDefinitionException(type);
            }
            return bean;
        }
    }
}
