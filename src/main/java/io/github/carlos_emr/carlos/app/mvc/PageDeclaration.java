/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.ResolvableType;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.annotation.MergedAnnotations;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.ReflectionUtils;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.ValueConstants;
import org.springframework.web.method.HandlerMethod;

import io.github.carlos_emr.carlos.app.mvc.access.AccessInterceptor;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.app.mvc.form.FormClass;
import io.github.carlos_emr.carlos.app.mvc.form.FormRules;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The rules for a handler method, checked when the application starts.
 *
 * <p>Spring accepts far more. What it accepts and then ignores, or does differently from what a
 * reader expects, is refused here: a mistake then stops the start and names the method, instead of
 * showing up as a wrong answer to somebody's request.</p>
 *
 * @since 2026-12-29
 */
final class PageDeclaration {

    /** Spring's own words for a page controller and what goes with them. */
    private static final Set<Class<?>> ON_CONTROLLER = Set.of(Controller.class, ChangesProvider.class, OnlyInProvince.class,
            RequiresPrivilege.class, RequiresSignIn.class, PublicPage.class, Deprecated.class);
    private static final Set<Class<?>> ON_HANDLER = Set.of(BarePage.class, ChangesProvider.class, NoHead.class,
            RequiresPrivilege.class, RequiresSignIn.class, PublicPage.class, Deprecated.class);
    /** The older form, with declared outcomes; the rest may be written as in the standard one already. */
    private static final Set<Class<?>> ON_OUTCOME_CONTROLLER = Set.of(PageController.class, ChangesProvider.class,
            OnlyInProvince.class, RequiresPrivilege.class, RequiresSignIn.class, PublicPage.class, Deprecated.class);
    private static final Set<Class<?>> ON_OUTCOME_HANDLER = Set.of(BarePage.class, ChangesProvider.class,
            Outcome.class, Outcomes.class,
            RequiresPrivilege.class, RequiresSignIn.class, PublicPage.class, Deprecated.class);

    /** Each of them says whether the handler writes; a plain {@code @RequestMapping} would leave it open. */
    private static final Set<Class<?>> ADDRESSES = Set.of(GetMapping.class, PostMapping.class, GetOrPostMapping.class);

    /** What {@link PageExceptionResolver} answers with the refusal page. */
    private static final Set<Class<?>> REFUSALS = Set.of(SecurityException.class, AccessDeniedException.class);

    private static final Set<Class<?>> PLAIN_ARGUMENTS = Set.of(HttpServletRequest.class, HttpServletResponse.class,
            LoggedInInfo.class, Locale.class, Model.class, BindingResult.class, PageMessages.class);

    /**
     * {@code "!name"} refuses a parameter altogether; {@code "name!=value"} refuses one value, where the address
     * goes on taking others. Both only say no: which handler answers is never chosen by a parameter.
     */
    private static final Pattern RETIRED_PARAMETER = Pattern.compile("![A-Za-z_]+|[A-Za-z_]+!=.+");

    private final Method method;
    private final Class<?> controller;
    private final boolean standard;
    private final List<String> mistakes = new ArrayList<>();

    private PageDeclaration(Method method, Class<?> controller, boolean standard) {
        this.method = method;
        this.controller = controller;
        this.standard = standard;
    }

    /**
     * @param rules looks at the form objects
     * @throws InvalidPageException with every mistake that was found
     */
    static void check(Method method, Class<?> controller, RequestMapping declared, FormRules rules) {
        PageDeclaration declaration =
                new PageDeclaration(method, controller, controller.isAnnotationPresent(Controller.class));
        declaration.checkAddress(declared);
        declaration.checkMethod();
        declaration.checkAnnotations();
        declaration.checkAnnotationsOfController();
        declaration.checkArguments(rules);
        declaration.checkAccess();
        declaration.report();
    }

    /**
     * Checks that every {@code @ExceptionHandler} of a class answers and can be called, because an exception would end
     * as an empty page or as another exception otherwise, and that none of them takes a refusal.
     *
     * @throws InvalidPageException for the first one that does not
     */
    static void checkExceptionHandlers(Class<?> owner) {
        for (Method method : ReflectionUtils.getUniqueDeclaredMethods(owner,
                candidate -> AnnotatedElementUtils.hasAnnotation(candidate, ExceptionHandler.class))) {
            PageDeclaration declaration = new PageDeclaration(method, owner, true);
            declaration.checkMethod();
            declaration.checkHandledExceptions();
            declaration.checkArgumentsAfterFailure();
            declaration.report();
        }
    }

    private void report() {
        if (!mistakes.isEmpty()) {
            throw new InvalidPageException(controller.getName() + "." + method.getName(),
                    String.join("; ", mistakes));
        }
    }

    private void checkAddress(RequestMapping declared) {
        if (MergedAnnotations.from(controller).isPresent(RequestMapping.class)) {
            mistakes.add("write the whole address on the method, not a part of it on the class");
        }
        if (declared.path().length == 0) {
            mistakes.add("no address");
        }
        for (String address : declared.path()) {
            if (!address.startsWith("/") || address.startsWith("//")) {
                mistakes.add("the address \"" + address + "\" must start with one slash");
            }
        }
        // Spring puts every parameter of the request into the log when it finds no match by one of these.
        if (declared.headers().length + declared.consumes().length + declared.produces().length > 0
                || !declared.version().isEmpty()) {
            mistakes.add("a page is chosen by address and HTTP method only");
        }
        for (String parameter : declared.params()) {
            if (!standard || !RETIRED_PARAMETER.matcher(parameter).matches()) {
                mistakes.add("params can only refuse a parameter the address no longer takes, "
                        + "as in \"!method\" or \"method!=save\"");
            }
        }
        Set<RequestMethod> methods = Set.of(declared.method());
        if (methods.isEmpty()) {
            mistakes.add("say which HTTP methods it answers");
        }
        if (methods.contains(RequestMethod.OPTIONS) || methods.contains(RequestMethod.TRACE)) {
            mistakes.add("OPTIONS is answered for every address by the page servlet, and TRACE for none");
        }
    }

    private void checkMethod() {
        if (!Modifier.isPublic(method.getModifiers()) || Modifier.isStatic(method.getModifiers())) {
            mistakes.add("a handler is a public instance method");
        }
        if (method.isAnnotationPresent(ResponseBody.class)
                || method.getReturnType() != String.class && method.getReturnType() != void.class) {
            mistakes.add("a handler returns the name of its answer, or nothing if it writes the answer itself:"
                    + " JSON with JsonResponseWriter, a PDF with ReportPdfResponse");
        }
        if (standard && method.getReturnType() == void.class && !takes(HttpServletResponse.class::equals)) {
            mistakes.add("a handler that returns nothing needs the response to write its answer to");
        }
    }

    /**
     * A refusal gets the same answer everywhere, with status 403 and an entry in the log. {@link PageExceptionResolver}
     * asks these methods first, so one for {@code Exception} would answer it as well.
     */
    private void checkHandledExceptions() {
        List<Class<?>> handled = new ArrayList<>(List.of(
                AnnotatedElementUtils.findMergedAnnotation(method, ExceptionHandler.class).value()));
        if (handled.isEmpty()) {
            // Spring takes them from the arguments then.
            Stream.of(method.getParameterTypes()).filter(Throwable.class::isAssignableFrom).forEach(handled::add);
        }
        for (Class<?> type : handled) {
            if (REFUSALS.stream().anyMatch(refusal -> type.isAssignableFrom(refusal) || refusal.isAssignableFrom(type))) {
                mistakes.add("it would answer a refusal as well, because it takes " + type.getSimpleName()
                        + ": name the exceptions of the module");
            }
        }
    }

    /**
     * An annotation nobody reads is worse than none: {@code @Transactional} would promise something
     * here that does not happen.
     */
    private void checkAnnotations() {
        Set<Class<?>> onHandler = standard ? ON_HANDLER : ON_OUTCOME_HANDLER;
        int addresses = 0;
        for (Annotation annotation : method.getAnnotations()) {
            Class<? extends Annotation> type = annotation.annotationType();
            if (type == RequestMapping.class || type.isAnnotationPresent(RequestMapping.class)) {
                addresses++;
                if (standard && !ADDRESSES.contains(type)) {
                    mistakes.add("use @GetMapping, @PostMapping or @GetOrPostMapping");
                }
            } else if (!onHandler.contains(type)) {
                mistakes.add("nothing acts on @" + type.getSimpleName() + " on a page handler");
            }
        }
        if (method.isAnnotationPresent(NoHead.class) && !method.isAnnotationPresent(GetMapping.class)) {
            mistakes.add("@NoHead belongs only on a @GetMapping");
        }
        if (addresses > 1) {
            mistakes.add("only the first of its " + addresses + " mappings would count");
        }
    }

    private void checkAnnotationsOfController() {
        for (Annotation annotation : controller.getAnnotations()) {
            Class<? extends Annotation> type = annotation.annotationType();
            if (!(standard ? ON_CONTROLLER : ON_OUTCOME_CONTROLLER).contains(type)) {
                mistakes.add("nothing acts on @" + type.getSimpleName() + " on a page controller");
            }
        }
    }

    private void checkArguments(FormRules rules) {
        // Without both of them the user gets the general page for a 400, which has no place for a message.
        boolean showsMessages = takes(BindingResult.class::equals) && takes(PageMessages.class::equals);
        boolean afterForm = false;
        for (Parameter argument : method.getParameters()) {
            Class<?> type = argument.getType();
            if (type == BindingResult.class && !afterForm) {
                // Spring gives the handler what stands last in the model, and tells it of a mistake only there.
                mistakes.add("a BindingResult belongs directly after the form object it is about");
            }
            afterForm = argument.isAnnotationPresent(ModelAttribute.class);
            if (afterForm) {
                try {
                    FormClass.fields(type);
                    mistakes.addAll(rules.mistakes(argument, showsMessages));
                } catch (IllegalArgumentException noForm) {
                    mistakes.add(noForm.getMessage());
                }
            } else {
                mistakes.addAll(FormRules.mistakes(argument));
                checkSingleArgument(argument, type);
            }
        }
    }

    /** Nothing of the request is converted for an {@code @ExceptionHandler}, and the request may be what has failed. */
    private void checkArgumentsAfterFailure() {
        for (Parameter argument : method.getParameters()) {
            Class<?> type = argument.getType();
            RequestParam text = argument.getAnnotation(RequestParam.class);
            boolean possible;
            if (text != null) {
                possible = type == String.class
                        && !(text.required() && text.defaultValue().equals(ValueConstants.DEFAULT_NONE));
            } else if (argument.isAnnotationPresent(PathVariable.class)) {
                possible = type == String.class;
            } else {
                possible = Throwable.class.isAssignableFrom(type) || type == HandlerMethod.class
                        || type != BindingResult.class && PLAIN_ARGUMENTS.contains(type);
            }
            if (!possible) {
                mistakes.add("a method for exceptions cannot take " + type.getSimpleName() + " " + argument.getName()
                        + ": from the request it gets only a String that may be missing");
            }
            mistakes.addAll(FormRules.mistakes(argument));
        }
    }

    private void checkSingleArgument(Parameter argument, Class<?> type) {
        if (argument.isAnnotationPresent(PathVariable.class)) {
            checkPlaceInAddress(argument);
        } else if (argument.isAnnotationPresent(RequestParam.class)) {
            checkParameter(argument, type);
        } else if (!PLAIN_ARGUMENTS.contains(type)) {
            mistakes.add("nothing says where the argument " + type.getSimpleName() + " " + argument.getName()
                    + " comes from");
        }
    }

    private void checkPlaceInAddress(Parameter argument) {
        if (!FormClass.isSingleValue(argument.getType())) {
            refuse(argument, "cannot be read from an address as "
                    + FormClass.nameOf(ResolvableType.forType(argument.getParameterizedType())));
        }
    }

    private void refuse(Parameter argument, String reason) {
        mistakes.add("the argument " + argument.getName() + " " + reason);
    }

    private void checkParameter(Parameter argument, Class<?> type) {
        ResolvableType declaredType = ResolvableType.forType(argument.getParameterizedType());
        if (!FormClass.isReadable(declaredType)) {
            refuse(argument, "cannot be read from a request as "
                    + FormClass.nameOf(declaredType));
        }
        RequestParam parameter = argument.getAnnotation(RequestParam.class);
        if (!parameter.required() && type.isPrimitive() && type != boolean.class
                && parameter.defaultValue().equals(ValueConstants.DEFAULT_NONE)) {
            refuse(argument, "can be missing, and there is no "
                    + type.getSimpleName() + " for that");
        }
    }

    private boolean takes(Predicate<Class<?>> type) {
        return List.of(method.getParameterTypes()).stream().anyMatch(type);
    }

    private void checkAccess() {
        try {
            if (AccessInterceptor.checkedMark(method, controller).isEmpty()) {
                mistakes.add("nothing says who may use it: @RequiresPrivilege, @RequiresSignIn or @PublicPage");
            }
        } catch (IllegalArgumentException mistake) {
            mistakes.add(mistake.getMessage());
        }
    }
}
