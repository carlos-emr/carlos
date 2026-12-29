/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.annotation.Annotation;
import java.lang.classfile.ClassFile;
import java.lang.classfile.constantpool.ClassEntry;
import java.lang.classfile.constantpool.MethodRefEntry;
import java.lang.classfile.constantpool.PoolEntry;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import jakarta.annotation.Resource;
import jakarta.inject.Inject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.web.context.support.WebApplicationContextUtils;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A page controller gets everything that it works with through its one constructor. It never looks a bean up:
 * {@link PageControllerWiringUnitTest} would not see that look-up, and a test could not name the collaborator. The rule
 * covers the classes that a controller extends and the classes inside it, and there are no exceptions. Code that has to
 * look a bean up, for example for a JSP, belongs in a class of its own.
 *
 * @since 2026-12-29
 */
@Tag("unit")
@DisplayName("Page controller construction")
class PageControllerConstructionUnitTest {

    /** Everything that hands out beans by type or name. */
    private static final Pattern LOOK_UP = Pattern.compile(Pattern.quote(SpringUtils.class.getName())
            + "|org\\.springframework\\..*(BeanFactory|ApplicationContext|ApplicationContextUtils|ContextLoader)");

    private static final List<Class<? extends Annotation>> MARKS = List.of(Autowired.class, Inject.class, Resource.class);

    @Test
    void shouldLookUpNoBean_inAnyController() {
        assertThat(inEveryController(PageControllerConstructionUnitTest::lookUps)).isEmpty();
    }

    @Test
    void shouldHaveOneConstructor_andNoMemberMarkedForSpring() {
        assertThat(inEveryController(type -> Stream.of(type.getDeclaredConstructors()).skip(1).map(Object::toString))).isEmpty();
        assertThat(inEveryController(PageControllerConstructionUnitTest::markedMembers)).isEmpty();
    }

    @Test
    void shouldKeepWhatItIsGiven_inFinalFields() {
        assertThat(inEveryController(PageControllerConstructionUnitTest::replaceableCollaborators)).isEmpty();
    }

    /** Two controllers that need the same code share a service. */
    @Test
    void shouldCreateNoOtherController_inAnyController() {
        Set<String> controllers = controllers().map(Class::getName).collect(Collectors.toSet());

        assertThat(inEveryController(type -> created(type).filter(controllers::contains))).isEmpty();
    }

    @Test
    void shouldFindEachMistake_whereverItIsWritten() {
        assertThat(lookUps(InMethod.class)).containsExactly(SpringUtils.class.getName());
        assertThat(lookUps(InClassInside.class)).containsExactly(WebApplicationContextUtils.class.getName());
        assertThat(lookUps(InLambda.class)).containsExactly(ApplicationContext.class.getName());
        assertThat(markedMembers(Marked.class)).containsExactly("security", "setSecurity");
        assertThat(replaceableCollaborators(Marked.class)).containsExactly("security");
        assertThat(created(InLambda.class)).contains(InMethod.class.getName());
    }

    private static List<String> inEveryController(Function<Class<?>, Stream<String>> mistakes) {
        return controllers().flatMap(type -> mistakes.apply(type).map(mistake -> type.getName() + ": " + mistake)).toList();
    }

    /** The controllers and the classes that they extend. */
    private static Stream<Class<?>> controllers() {
        return PageControllers.all().stream().<Class<?>>mapMulti((controller, types) -> {
            for (Class<?> type = controller; type != Object.class; type = type.getSuperclass()) {
                types.accept(type);
            }
        }).distinct();
    }

    private static Stream<String> lookUps(Class<?> type) {
        return references(type).filter(ClassEntry.class::isInstance).map(entry -> javaName((ClassEntry) entry))
                .filter(LOOK_UP.asMatchPredicate()).distinct();
    }

    /** The classes whose constructors are called, except for the one that every constructor calls first. */
    private static Stream<String> created(Class<?> type) {
        return references(type).filter(MethodRefEntry.class::isInstance).map(MethodRefEntry.class::cast)
                .filter(called -> called.name().equalsString("<init>")).map(called -> javaName(called.owner()))
                .filter(name -> !name.equals(type.getSuperclass().getName())).distinct();
    }

    private static Stream<String> markedMembers(Class<?> type) {
        return Stream.concat(
                Stream.of(type.getDeclaredFields()).filter(field -> MARKS.stream().anyMatch(field::isAnnotationPresent)).map(Field::getName),
                Stream.of(type.getDeclaredMethods()).filter(method -> MARKS.stream().anyMatch(method::isAnnotationPresent)).map(Method::getName));
    }

    private static Stream<String> replaceableCollaborators(Class<?> type) {
        List<Class<?>> given = List.of(type.getDeclaredConstructors()[0].getParameterTypes());
        return Stream.of(type.getDeclaredFields()).filter(field -> given.contains(field.getType()))
                .filter(field -> !Modifier.isFinal(field.getModifiers())).map(Field::getName);
    }

    /** What the compiled class and the classes inside it refer to. A lambda is part of the class that contains it. */
    private static Stream<PoolEntry> references(Class<?> type) {
        return Stream.of(type.getNestMembers()).filter(member -> member == type || member.getName().startsWith(type.getName() + "$"))
                .flatMap(member -> StreamSupport.stream(ClassFile.of().parse(compiled(member)).constantPool().spliterator(), false));
    }

    private static byte[] compiled(Class<?> type) {
        try (InputStream file = type.getResourceAsStream(type.getName().substring(type.getPackageName().length() + 1) + ".class")) {
            return file.readAllBytes();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private static String javaName(ClassEntry type) {
        return type.asInternalName().replace('/', '.');
    }

    private static final class InMethod {

        SecurityInfoManager security() {
            return SpringUtils.getBean(SecurityInfoManager.class);
        }
    }

    private static final class InClassInside {

        private static final class Inside {

            Object beans() {
                return WebApplicationContextUtils.getWebApplicationContext(null);
            }
        }
    }

    private static final class InLambda {

        private final Function<ApplicationContext, Object> bean = beans -> beans.getBean("securityInfoManager");
        private final Supplier<InMethod> other = InMethod::new;
    }

    private static final class Marked {

        @Autowired
        private SecurityInfoManager security;

        Marked(SecurityInfoManager security) {
            this.security = security;
        }

        @Autowired
        void setSecurity(SecurityInfoManager security) {
            this.security = security;
        }
    }
}
