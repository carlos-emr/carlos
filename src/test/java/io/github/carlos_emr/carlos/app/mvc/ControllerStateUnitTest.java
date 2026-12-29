/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.text.Format;
import java.text.SimpleDateFormat;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.billings.ca.on.web.OntarioBillingFailures;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.integration.mcedt.McedtFailures;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.persistence.Entity;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.Part;
import org.apache.logging.log4j.Logger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.BeanUtils;
import org.springframework.context.annotation.Scope;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.ui.Model;
import org.springframework.validation.Errors;
import org.springframework.web.context.annotation.RequestScope;
import org.springframework.web.multipart.MultipartFile;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * One object of a controller answers every request, often several at the same moment. What it keeps of one request can
 * appear in the answer to another user, with the data of another patient. No other test finds that, because each of
 * them sends one request at a time.
 *
 * @since 2026-12-29
 */
@Tag("unit")
@DisplayName("Controllers keep nothing of a request")
class ControllerStateUnitTest {

    /** Objects that belong to one request or that two requests cannot use at the same moment. */
    private static final List<Class<?>> OF_ONE_REQUEST = List.of(ServletRequest.class, ServletResponse.class, HttpSession.class,
            Part.class, MultipartFile.class, Model.class, Errors.class, PageMessages.class, LoggedInInfo.class,
            File.class, InputStream.class, OutputStream.class, Reader.class, Writer.class, Date.class, Calendar.class,
            Format.class, Matcher.class, StringBuilder.class, StringBuffer.class, ThreadLocal.class, java.sql.Connection.class,
            java.sql.Statement.class, java.sql.ResultSet.class, java.security.MessageDigest.class, javax.crypto.Cipher.class);

    /** What a controller may make itself, because it never changes and any number of requests can use it at once. */
    private static final List<Class<?>> UNCHANGING = List.of(Pattern.class, Clock.class, Logger.class, ObjectMapper.class,
            TransactionOperations.class);

    /** Fields that several requests share on purpose, each with the reason why nobody sees the data of somebody else. */
    private static final Map<String, String> SHARED_ON_PURPOSE = Map.of();

    @Test
    void shouldKeepNothingOfARequest_inAnyController() {
        Stream<Class<?>> controllers = PageControllers.all().stream().filter(type -> type.isAnnotationPresent(Controller.class));

        assertThat(Stream.concat(controllers, Stream.of(OntarioBillingFailures.class, McedtFailures.class))
                .flatMap(controller -> state(controller).stream()).distinct()).isEmpty();
    }

    @Test
    void shouldNameEveryField_thatCouldReachAnotherUser() {
        assertThat(state(Careless.class)).containsExactlyInAnyOrder(
                "Careless.patient can change",
                "Careless.count can change",
                "Careless.request is an object of one request",
                "Careless.shown is an object of one request",
                "Careless.STAMP is an object of one request",
                "Careless.rows can be filled",
                "Careless.picture can be filled",
                "Careless.LAST can be filled",
                "Careless.LATEST can be filled",
                "Careless.report is made by the controller itself",
                "Base.message can change");
        assertThat(state(OnePerRequest.class)).containsExactly("OnePerRequest has a scope of its own");
        assertThat(state(Careful.class)).isEmpty();
    }

    /** What of a controller and its base classes could carry something from one request to another. */
    private static List<String> state(Class<?> controller) {
        List<String> found = new ArrayList<>();
        if (AnnotatedElementUtils.hasAnnotation(controller, Scope.class)) {
            found.add(controller.getSimpleName() + " has a scope of its own");
        }
        for (Class<?> type = controller; type.getName().startsWith("io.github.carlos_emr"); type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                String name = type.getSimpleName() + "." + field.getName();
                if (!field.isSynthetic() && !SHARED_ON_PURPOSE.containsKey(name)) {
                    problem(field).ifPresent(problem -> found.add(name + problem));
                }
            }
        }
        return found;
    }

    private static Optional<String> problem(Field field) {
        Class<?> type = field.getType();
        if (!Modifier.isFinal(field.getModifiers())) {
            return Optional.of(" can change");
        }
        if (type.isAnnotationPresent(Entity.class) || type.getSimpleName().endsWith("SessionBean") || isOneOf(OF_ONE_REQUEST, type)) {
            return Optional.of(" is an object of one request");
        }
        if (Modifier.isStatic(field.getModifiers())) {
            return canBeFilled(type) && !isFixed(field) ? Optional.of(" can be filled") : Optional.empty();
        }
        if (type.isArray() || canBeFilled(type)) {
            return Optional.of(" can be filled");
        }
        return isGiven(field) || isUnchanging(type) ? Optional.empty() : Optional.of(" is made by the controller itself");
    }

    private static boolean canBeFilled(Class<?> type) {
        return Collection.class.isAssignableFrom(type) || Map.class.isAssignableFrom(type) || type.getName().startsWith("java.util.concurrent.atomic.");
    }

    /** Whether the content of a constant cannot change. */
    private static boolean isFixed(Field constant) {
        try {
            constant.setAccessible(true);
            String kind = constant.get(null).getClass().getName();
            return kind.matches("java\\.util\\.(ImmutableCollections|Collections\\$(Unmodifiable|Empty|Singleton)).*");
        } catch (IllegalAccessException impossible) {
            throw new AssertionError(impossible);
        }
    }

    /** Whether an object comes in through a constructor. Spring gives a controller its beans there and nothing else. */
    private static boolean isGiven(Field field) {
        return Stream.of(field.getDeclaringClass().getDeclaredConstructors()).flatMap(constructor -> Stream.of(constructor.getParameterTypes()))
                .anyMatch(given -> field.getType().isAssignableFrom(given));
    }

    private static boolean isUnchanging(Class<?> type) {
        return BeanUtils.isSimpleValueType(type) || type.isAnnotationPresent(FunctionalInterface.class) || isOneOf(UNCHANGING, type);
    }

    private static boolean isOneOf(List<Class<?>> known, Class<?> type) {
        return known.stream().anyMatch(one -> one.isAssignableFrom(type));
    }

    private abstract static class Base {

        private String message;

        String message() {
            return message;
        }
    }

    /** Every mistake that has to be found. */
    private static final class Careless extends Base {

        private static final SimpleDateFormat STAMP = new SimpleDateFormat("yyyy-MM-dd");
        private static final Map<String, String> LAST = new HashMap<>();
        private static final AtomicReference<String> LATEST = new AtomicReference<>();

        private String patient;
        private int count;
        private final HttpServletRequest request;
        private final Demographic shown;
        private final List<String> rows = new ArrayList<>();
        private final byte[] picture = new byte[10];
        private final Report report = new Report();

        Careless(HttpServletRequest request, Demographic shown) {
            this.request = request;
            this.shown = shown;
        }
    }

    private static final class Report {
    }

    @Controller
    @RequestScope
    private static final class OnePerRequest {
    }

    /** What a controller may have. */
    private static final class Careful {

        private static final Pattern NUMBER = Pattern.compile("\\d+");
        private static final byte[] PDF = {'%', 'P', 'D', 'F'};
        private static final Set<String> TYPES = Set.of("lab", "doc");
        private static final Map<String, Integer> ORDER = Collections.unmodifiableMap(new LinkedHashMap<>(Map.of("lab", 1)));
        private static final int LIMIT = 50;
        private static final Object ONE_AT_A_TIME = new Object();

        private final SecurityInfoManager securityInfoManager;
        private final ServletContext application;
        private final Supplier<Report> reports = Report::new;
        private final ObjectMapper json = new ObjectMapper();
        private final boolean writes = true;

        Careful(SecurityInfoManager securityInfoManager, ServletContext application) {
            this.securityInfoManager = securityInfoManager;
            this.application = application;
        }
    }
}
