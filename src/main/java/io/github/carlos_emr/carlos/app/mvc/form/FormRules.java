/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.form;

import java.beans.Introspector;
import java.lang.annotation.Annotation;
import java.lang.reflect.AnnotatedArrayType;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.AnnotatedParameterizedType;
import java.lang.reflect.AnnotatedType;
import java.lang.reflect.AnnotatedWildcardType;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.lang.reflect.ParameterizedType;
import java.time.temporal.Temporal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import jakarta.validation.Constraint;
import jakarta.validation.Valid;
import jakarta.validation.ValidationException;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Negative;
import jakarta.validation.constraints.NegativeOrZero;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.groups.Default;
import jakarta.validation.metadata.BeanDescriptor;
import jakarta.validation.metadata.ConstraintDescriptor;
import jakarta.validation.metadata.ElementDescriptor;
import jakarta.validation.metadata.PropertyDescriptor;

import org.apache.commons.lang3.ClassUtils;
import org.springframework.context.MessageSource;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.multipart.MultipartFile;

/**
 * Finds the mistakes in the form objects and their rules when the application starts. The library is silent about a rule
 * that it never checks, and tells of one that does not fit its field only when somebody sends the form.
 *
 * <p>What a form can have is a closed list, and so are the places of its rules. Everything else is refused, so that no rule
 * is overlooked, and no method of a form is asked before the values that it calculates with are in order.</p>
 *
 * @since 2026-12-31
 */
public final class FormRules {

    /** All that a form can have beside enums and its parts. */
    private static final List<Class<?>> PLAIN = List.of(CharSequence.class, Number.class, Boolean.class, Date.class,
            Temporal.class, MultipartFile.class);
    private static final String SHAPES = ", but a form has only text, numbers, booleans, enums, dates and uploaded files,"
            + " alone, in an array or in a List, and other classes made for a form, with rules, as @Valid Row or"
            + " List<@Valid Row>; a method that is no getter can give anything else";
    private static final String PLACES = " is in the wrong place: a rule is on a field, a rule between fields on a boolean"
            + " isX(), and @Valid on a field or on a getX() of the form itself; no field is called x then";

    /** With a text they calculate with as many digits as somebody sends, and twice as many take four times as long. */
    private static final Set<Class<? extends Annotation>> RULES_FOR_NUMBERS = Set.of(Min.class, Max.class,
            DecimalMin.class, DecimalMax.class, Digits.class, Positive.class, PositiveOrZero.class, Negative.class,
            NegativeOrZero.class);

    private final FormValidator validator;
    private final MessageSource texts;

    /** @param texts have the messages of the rules and the labels of the fields */
    public FormRules(FormValidator validator, MessageSource texts) {
        this.validator = validator;
        this.texts = texts;
    }

    /**
     * Checks a form object that a handler takes.
     *
     * @param shown whether the handler can show the messages, so that each rule needs one
     * @return what is wrong, for the developer
     */
    public List<String> mistakes(Parameter form, boolean shown) {
        List<String> mistakes = new ArrayList<>(ofArgument(form, true));
        mistakes.addAll(new Check(form.getType(), shown).mistakes(form.isAnnotationPresent(Valid.class)));
        return mistakes;
    }

    /** The rules on an argument that is no form object. Nothing would check them. */
    public static List<String> mistakes(Parameter argument) {
        return ofArgument(argument, false);
    }

    /** The rules behind the {@link FormField} marks of a controller. Nothing would check them. */
    public static List<String> mistakes(Class<?> controller) {
        String advice = ": rules are for a form object that a handler takes with @Valid";
        Stream<String> ofFields = places(controller).filter(place -> place.isAnnotationPresent(FormField.class))
                .flatMap(place -> rules(place).map(rule ->
                        "nothing checks " + nameOf(rule) + " on " + nameOf(controller, place) + advice));
        Stream<String> ofForms = FormShape.of(controller).formClasses().stream()
                .flatMap(FormRules::places).flatMap(FormRules::classes).distinct()
                .filter(form -> places(form).flatMap(FormRules::rules).findAny().isPresent())
                .map(form -> "nothing checks the rules of " + form.getSimpleName() + " behind @FormField" + advice);
        return Stream.concat(ofFields, ofForms).distinct().toList();
    }

    private static List<String> ofArgument(Parameter argument, boolean form) {
        return rules(argument).filter(rule -> !(form && rule instanceof Valid))
                .map(rule -> "nothing checks " + nameOf(rule) + " on the argument " + argument.getName()
                        + ": rules are on the fields of a form object, which has @Valid").distinct().toList();
    }

    /** The class with what it declares, and the same for every class of CARLOS that it takes over from. */
    private static Stream<AnnotatedElement> places(Class<?> type) {
        return StreamSupport.stream(ClassUtils.hierarchy(type, ClassUtils.Interfaces.INCLUDE).spliterator(), false)
                .filter(FormClass::isOwn)
                .flatMap(own -> Stream.of(new AnnotatedElement[] {own}, own.getDeclaredFields(), own.getDeclaredMethods(),
                        own.getDeclaredConstructors()))
                .flatMap(Arrays::stream).filter(place -> !(place instanceof Member member && member.isSynthetic()))
                .flatMap(place -> place instanceof Executable method
                        ? Stream.concat(Stream.of(place), Arrays.stream(method.getParameters())) : Stream.of(place));
    }

    /** All rules that are written at this place, also where the library does not look for them. */
    private static Stream<Annotation> rules(AnnotatedElement place) {
        return rules(withInner(place));
    }

    private static Stream<Annotation> rules(Stream<AnnotatedElement> places) {
        return places.flatMap(place -> Arrays.stream(place.getAnnotations())).flatMap(FormValidator::single)
                .filter(annotation -> annotation instanceof Valid || annotation instanceof Validated
                        || annotation.annotationType().isAnnotationPresent(Constraint.class)).distinct();
    }

    /** The place with its type, and with everything that this is made of. */
    private static Stream<AnnotatedElement> withInner(AnnotatedElement place) {
        Stream<AnnotatedType> inner = switch (place) {
            case Field field -> Stream.of(field.getAnnotatedType());
            case Executable method -> Stream.of(method.getAnnotatedReturnType());
            case Parameter value -> Stream.of(value.getAnnotatedType());
            case AnnotatedArrayType array -> Stream.of(array.getAnnotatedGenericComponentType());
            case AnnotatedParameterizedType container -> Arrays.stream(container.getAnnotatedActualTypeArguments());
            case AnnotatedWildcardType any -> Arrays.stream(any.getAnnotatedUpperBounds());
            default -> Stream.empty();
        };
        return Stream.concat(Stream.of(place), inner.flatMap(FormRules::withInner));
    }

    /** The classes of CARLOS at this place: the class itself, or what a member gives or takes. */
    private static Stream<Class<?>> classes(AnnotatedElement place) {
        return withInner(place).map(inner -> inner instanceof AnnotatedType type ? type.getType() : inner)
                .filter(type -> type instanceof Class<?> found && FormClass.isOwn(found)).map(type -> (Class<?>) type);
    }

    /** What is in a {@link List}; nothing for every other type. */
    private static Optional<AnnotatedType> valueOfList(AnnotatedType type) {
        return type instanceof AnnotatedParameterizedType list
                && ((ParameterizedType) list.getType()).getRawType() == List.class
                ? Optional.of(list.getAnnotatedActualTypeArguments()[0]) : Optional.empty();
    }

    private static String nameOf(Annotation rule) {
        return "@" + rule.annotationType().getSimpleName();
    }

    private static String nameOf(Class<?> type, AnnotatedElement place) {
        return switch (place) {
            case Field field -> type.getSimpleName() + "." + field.getName();
            case Method method -> type.getSimpleName() + "." + method.getName() + "()";
            case Constructor<?> maker -> "a constructor of " + maker.getDeclaringClass().getSimpleName();
            case Parameter value -> nameOf(type, value.getDeclaringExecutable());
            default -> ((Class<?>) place).getSimpleName();
        };
    }

    private String text(String key) {
        return texts.getMessage(key, null, "", Locale.ENGLISH);
    }

    /** Looks through one form and the parts that it leads to. */
    private final class Check {

        private final Class<?> form;
        private final boolean shown;
        private final Set<String> mistakes = new LinkedHashSet<>();
        private final Set<Class<?>> seen = new LinkedHashSet<>();

        Check(Class<?> form, boolean shown) {
            this.form = form;
            this.shown = shown;
        }

        /** @param checked whether {@code @Valid} says that the form has rules */
        Set<String> mistakes(boolean checked) {
            look(form);
            // With another shape the library could fail.
            if (mistakes.isEmpty()) {
                seen.forEach(type -> ofRules(type, type != form || checked));
            }
            return mistakes;
        }

        private void look(Class<?> type) {
            if (seen.add(type)) {
                places(type).forEach(place -> look(type, place));
            }
        }

        private void look(Class<?> type, AnnotatedElement place) {
            if (place instanceof Field field && !Modifier.isStatic(field.getModifiers())) {
                ofField(type, field);
            } else if (place instanceof Method method && isGetter(method)) {
                ofGetter(type, method);
            } else {
                refuseRules(type, place, Stream.empty());
            }
        }

        private static boolean isGetter(Method method) {
            return method.getName().matches(method.getReturnType() == boolean.class ? "(get|is).+" : "get.+")
                    && method.getParameterCount() == 0 && !Modifier.isStatic(method.getModifiers());
        }

        private void ofField(Class<?> type, Field field) {
            Label label = field.getAnnotation(Label.class);
            if (label != null && text(label.value()).isEmpty()) {
                mistakes.add("no text file has the label " + label.value() + " of " + nameOf(type, field));
            }
            if (hasShape(type, field, field.getAnnotatedType())) {
                refuseRules(type, field, checked(field, field.getAnnotatedType()));
            }
        }

        /** For the library a getter and the field of that name are one property, which it asks for in one step. */
        private void ofGetter(Class<?> type, Method getter) {
            boolean betweenFields = getter.getName().startsWith("is");
            Field field = FormValidator.field(type,
                    Introspector.decapitalize(getter.getName().substring(betweenFields ? 2 : 3)));
            boolean givesField = field != null && field.getGenericType().equals(getter.getGenericReturnType());
            if (givesField || hasShape(type, getter, getter.getAnnotatedReturnType())) {
                boolean askedInTime = field == null
                        && (betweenFields || type == form && rules(getter).anyMatch(Valid.class::isInstance));
                refuseRules(type, getter, askedInTime ? checked(getter, getter.getAnnotatedReturnType()) : Stream.empty());
            }
        }

        /** The rules at which the library looks when it comes to this place. */
        private static Stream<Annotation> checked(AnnotatedElement place, AnnotatedType type) {
            return rules(Stream.concat(Stream.of(place), valueOfList(type).stream()));
        }

        /** Whether a form can have this. A part is looked through as well. */
        private boolean hasShape(Class<?> type, AnnotatedElement place, AnnotatedType declared) {
            boolean marked = place.isAnnotationPresent(Valid.class);
            AnnotatedType value = marked ? declared : valueOfList(declared).orElse(declared);
            boolean part = marked || value != declared && value.isAnnotationPresent(Valid.class);
            Class<?> kind = value.getType() instanceof Class<?> known ? known : Object.class;
            if (part && isPart(kind)) {
                look(kind);
                return true;
            }
            if (!part && (isPlain(kind) || value == declared && kind.isArray() && isPlain(kind.getComponentType()))) {
                return true;
            }
            mistakes.add(nameOf(type, place) + " has the type " + declared.getType().getTypeName().replaceAll("\\w++[.$]", "")
                    + (part ? " with @Valid" : "") + SHAPES);
            return false;
        }

        private static boolean isPlain(Class<?> kind) {
            return kind.isEnum() || !FormClass.isOwn(kind)
                    && PLAIN.stream().anyMatch(plain -> plain.isAssignableFrom(ClassUtils.primitiveToWrapper(kind)));
        }

        /** With a form in itself its methods would be asked about values that nobody has checked. */
        private boolean isPart(Class<?> kind) {
            return kind != form && FormClass.isMadeForForms(kind) && !Iterable.class.isAssignableFrom(kind)
                    && !Map.class.isAssignableFrom(kind);
        }

        /** A record repeats the rules of a field on its accessor and on its constructor. */
        private void refuseRules(Class<?> type, AnnotatedElement place, Stream<Annotation> checked) {
            Field field = switch (place) {
                case Method method -> FormValidator.field(type, method.getName());
                case Parameter value -> FormValidator.field(type, value.getName());
                default -> null;
            };
            List<Annotation> known = Stream.concat(checked, field == null ? Stream.empty() : rules(field)).toList();
            rules(place).filter(rule -> !known.contains(rule))
                    .forEach(rule -> mistakes.add(nameOf(rule) + " on " + nameOf(type, place) + PLACES));
        }

        /** What the library knows of a class. */
        private void ofRules(Class<?> type, boolean checked) {
            String name = type.getSimpleName();
            try {
                BeanDescriptor rules = validator.getConstraintsForClass(type);
                if (checked != rules.isBeanConstrained()) {
                    mistakes.add(checked ? "@Valid has nothing to check: " + name + " has no rules"
                            : "nothing checks the rules of " + name + " without @Valid");
                }
                rules.getConstrainedProperties().forEach(property -> ofProperty(type, property));
            } catch (ValidationException mistake) {
                mistakes.add("the rules of " + name + " cannot be used: " + mistake.getMessage());
            }
        }

        private void ofProperty(Class<?> type, PropertyDescriptor property) {
            String name = property.getPropertyName();
            String place = type.getSimpleName() + "." + name;
            boolean labelled = FormValidator.label(type, name) != null;
            Stream.<ElementDescriptor>concat(Stream.of(property), property.getConstrainedContainerElementTypes().stream())
                    .forEach(value -> value.getConstraintDescriptors()
                            .forEach(rule -> ofRule(place, labelled, value.getElementClass(), rule)));
            // Only an attempt shows whether there is a rule of this name for this type.
            try {
                validator.validateValue(type, name,
                        property.getElementClass() == List.class ? Collections.singletonList(null) : null);
            } catch (ValidationException mistake) {
                mistakes.add("a rule does not fit " + place + ": " + mistake.getMessage());
            }
        }

        private void ofRule(String place, boolean labelled, Class<?> type, ConstraintDescriptor<?> rule) {
            String name = nameOf(rule.getAnnotation()) + " on " + place;
            if (!rule.getGroups().equals(Set.of(Default.class))) {
                mistakes.add("nothing checks " + name + ": it is for a group, and pages have none");
            }
            if (CharSequence.class.isAssignableFrom(type) && isForNumbers(rule)) {
                mistakes.add(name + " calculates with a text of any length: a whole number in a text has @WholeNumber");
            }
            if (!shown) {
                return;
            }
            String text = text(rule.getMessageTemplate());
            if (text.isEmpty()) {
                mistakes.add(name + " needs a text for the user: message = \"a key of the oscarResources files\"");
            } else if (!labelled && text.contains("{0}")) {
                mistakes.add("the text of " + name + " names the field, which needs a @Label for that");
            }
        }

        private static boolean isForNumbers(ConstraintDescriptor<?> rule) {
            return RULES_FOR_NUMBERS.contains(rule.getAnnotation().annotationType())
                    || rule.getComposingConstraints().stream().anyMatch(Check::isForNumbers);
        }
    }
}
