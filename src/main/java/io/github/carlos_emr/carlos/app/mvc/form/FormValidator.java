/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.form;

import java.lang.annotation.Annotation;
import java.lang.annotation.ElementType;
import java.lang.reflect.AnnotatedParameterizedType;
import java.lang.reflect.AnnotatedType;
import java.lang.reflect.Field;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ElementKind;
import jakarta.validation.MessageInterpolator;
import jakarta.validation.Path;
import jakarta.validation.TraversableResolver;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import jakarta.validation.metadata.CascadableDescriptor;
import jakarta.validation.metadata.ContainerDescriptor;

import org.hibernate.validator.HibernateValidator;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.context.support.DefaultMessageSourceResolvable;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.util.ReflectionUtils;
import org.springframework.validation.BindingResult;
import org.springframework.validation.Errors;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.validation.beanvalidation.SpringValidatorAdapter;

/**
 * Checks the rules that are declared on a form object, such as {@code @NotBlank}, and reports a broken one as Spring
 * reports a value that it cannot read.
 *
 * <p>The {@code message} of a rule is a key of the {@code oscarResources} files. It is looked up in the language of the
 * user, with the {@link Label} of the field for {@code {0}} and the attributes of the rule in alphabetical order from
 * {@code {1}} on. Neither the key nor the text is ever evaluated, and what the user typed is not part of the error.</p>
 *
 * <p>A field gets one error at a time: that it cannot be read, or else the first broken rule in the order in which
 * they are written. The fields come in the order of the form. All rules of a field are asked, though, also behind a
 * broken one, so that each has to stand any text.</p>
 *
 * <p>The methods of a form object are asked only when the values that they calculate with are in order: first the
 * fields are checked, then the fields of the parts that a getter makes of them, and then the rest, which are the rules
 * between fields. A step with an error is the last one. A method can still meet {@code null}, unless a rule forbids it.
 * </p>
 *
 * @since 2026-12-31
 */
public final class FormValidator extends SpringValidatorAdapter implements AutoCloseable {

    /** The names of the fields that a request fills in. They are asked for at every broken rule. */
    private static final ClassValue<Set<String>> FIELDS = new ClassValue<>() {
        @Override
        protected Set<String> computeValue(Class<?> form) {
            return FormClass.fields(form).keySet();
        }
    };

    private final ValidatorFactory factory;
    private final List<Validator> firstSteps;

    public FormValidator() {
        this(Validation.byProvider(HibernateValidator.class).configure().ignoreXmlConfiguration()
                .messageInterpolator(new KeyOnly()).traversableResolver(new Everything()).buildValidatorFactory());
    }

    private FormValidator(ValidatorFactory factory) {
        super(factory.getValidator());
        this.factory = factory;
        firstSteps = Stream.of(new Fields(), new Parts(factory.getValidator()))
                .map(step -> factory.usingContext().traversableResolver(step).getValidator()).toList();
    }

    @Override
    public void close() {
        factory.close();
    }

    @Override
    public void validate(Object form, Errors errors) {
        for (Validator step : firstSteps) {
            processConstraintViolations(step.validate(form), errors);
            if (errors.hasErrors()) {
                return;
            }
        }
        super.validate(form, errors);
    }

    @Override
    protected void processConstraintViolations(Set<ConstraintViolation<Object>> broken, Errors errors) {
        BindingResult problems = (BindingResult) errors;
        Set<String> told = new HashSet<>();
        broken.stream().sorted(Comparator
                .<ConstraintViolation<Object>>comparingInt(rule -> placeOfField(rule.getRootBeanClass(), firstField(rule)))
                .thenComparingInt(rule -> placeOfField(classOf(rule), lastField(rule)))
                .thenComparingInt(FormValidator::placeOfRule)
                .thenComparing(rule -> rule.getPropertyPath().toString()))
                .filter(rule -> told.add(rule.getPropertyPath().toString())).forEach(rule -> report(rule, problems));
    }

    private void report(ConstraintViolation<Object> broken, BindingResult problems) {
        String form = problems.getObjectName();
        String field = determineField(broken);
        String[] key = {broken.getMessageTemplate()};
        Object[] values = getArgumentsForConstraint(form, field, broken.getConstraintDescriptor());
        MessageSourceResolvable label = label(classOf(broken), lastField(broken));
        values[0] = label == null ? field : label;
        if (field.isEmpty()) {
            // Several rows of a list can break the same rule.
            if (problems.getGlobalErrors().stream().noneMatch(told -> key[0].equals(told.getCode())
                    && values[0].equals(Objects.requireNonNull(told.getArguments())[0]))) {
                problems.addError(new ObjectError(form, key, values, null));
            }
        } else if (!problems.hasFieldErrors(field)) {
            problems.addError(new FieldError(form, field, null, false, key, values, null));
        }
    }

    /**
     * The field that a request filled in, also for a rule about one value of a list. A rule about several fields, or
     * about something the form makes of them, belongs to the form as a whole.
     */
    @Override
    protected String determineField(ConstraintViolation<Object> broken) {
        String name = firstField(broken);
        return name != null && FIELDS.get(broken.getRootBeanClass()).contains(name) ? name : "";
    }

    private static String firstField(ConstraintViolation<Object> broken) {
        return broken.getPropertyPath().iterator().next().getName();
    }

    /** The field with the rule. For a rule on a part it is not a field of the form itself. */
    private static String lastField(ConstraintViolation<Object> broken) {
        return StreamSupport.stream(broken.getPropertyPath().spliterator(), false)
                .filter(node -> node.getKind() == ElementKind.PROPERTY).map(Path.Node::getName)
                .reduce((_, last) -> last).orElse(null);
    }

    /** The class with that field. There is no object yet when a record has a value that cannot be read. */
    private static Class<?> classOf(ConstraintViolation<Object> broken) {
        return broken.getLeafBean() == null ? broken.getRootBeanClass() : broken.getLeafBean().getClass();
    }

    private static int placeOfField(Class<?> form, String name) {
        List<String> fields = form.isRecord()
                ? Arrays.stream(form.getRecordComponents()).map(RecordComponent::getName).toList()
                : Stream.<Class<?>>iterate(form, Objects::nonNull, Class::getSuperclass)
                        .flatMap(type -> Arrays.stream(type.getDeclaredFields())).map(Field::getName).toList();
        return place(fields.indexOf(name));
    }

    /** The rules of a list come before those of its values. */
    private static int placeOfRule(ConstraintViolation<Object> broken) {
        Field field = field(classOf(broken), lastField(broken));
        if (field == null) {
            return place(-1);
        }
        AnnotatedType[] values = field.getAnnotatedType() instanceof AnnotatedParameterizedType list
                ? list.getAnnotatedActualTypeArguments() : new AnnotatedType[0];
        List<Annotation> written = Stream.concat(Arrays.stream(field.getAnnotations()),
                Arrays.stream(values).flatMap(value -> Arrays.stream(value.getAnnotations())))
                .flatMap(FormValidator::single).toList();
        return place(written.indexOf(broken.getConstraintDescriptor().getAnnotation()));
    }

    private static int place(int index) {
        return index < 0 ? Integer.MAX_VALUE : index;
    }

    /** Java puts a repeated annotation into another one, which has them all as its value. */
    static Stream<Annotation> single(Annotation annotation) {
        return AnnotationUtils.getValue(annotation) instanceof Annotation[] repeated
                ? Arrays.stream(repeated) : Stream.of(annotation);
    }

    /** What the page calls this field; {@code null} if the form does not say. */
    static MessageSourceResolvable label(Class<?> form, String field) {
        Field declared = field(form, field);
        Label label = declared == null ? null : declared.getAnnotation(Label.class);
        return label == null ? null : new DefaultMessageSourceResolvable(label.value());
    }

    /** The field with this name in the class or one that it extends; {@code null} if there is none. */
    static Field field(Class<?> form, String name) {
        return name == null ? null : ReflectionUtils.findField(form, name);
    }

    /**
     * Leaves the key of a message as it is. The interpolator of the library would evaluate {@code ${...}} as an
     * expression.
     */
    private static final class KeyOnly implements MessageInterpolator {

        @Override
        public String interpolate(String key, Context rule) {
            return key;
        }

        @Override
        public String interpolate(String key, Context rule, Locale language) {
            return key;
        }
    }

    /**
     * A form has no parts that are loaded later. The resolver of the library asks Jakarta Persistence for them, and it
     * writes the whole form with what the user typed into a detailed log.
     */
    private static class Everything implements TraversableResolver {

        @Override
        public boolean isReachable(Object part, Path.Node field, Class<?> form, Path place, ElementType kind) {
            return true;
        }

        @Override
        public boolean isCascadable(Object part, Path.Node field, Class<?> form, Path place, ElementType kind) {
            return true;
        }
    }

    /** The first step: only the fields of the form itself. */
    private static final class Fields extends Everything {

        @Override
        public boolean isReachable(Object part, Path.Node field, Class<?> form, Path place, ElementType kind) {
            return place.toString().isEmpty() && field(form, field.getName()) != null;
        }
    }

    /** The second step: asks the form for its parts, and these for their fields. */
    private static final class Parts extends Everything {

        private final Validator all;

        Parts(Validator all) {
            this.all = all;
        }

        @Override
        public boolean isReachable(Object part, Path.Node field, Class<?> form, Path place, ElementType kind) {
            return field(part.getClass(), field.getName()) != null || place.toString().isEmpty()
                    && leadsToPart(all.getConstraintsForClass(form).getConstraintsForProperty(field.getName()));
        }

        private static <E extends CascadableDescriptor & ContainerDescriptor> boolean leadsToPart(E element) {
            return element != null && (element.isCascaded()
                    || element.getConstrainedContainerElementTypes().stream().anyMatch(Parts::leadsToPart));
        }
    }
}
