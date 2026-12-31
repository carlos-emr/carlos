/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.form;

import java.util.List;
import java.util.Locale;
import java.util.Set;

import jakarta.servlet.ServletRequest;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.util.Assert;
import org.springframework.validation.DefaultBindingErrorProcessor;
import org.springframework.web.bind.ServletRequestDataBinder;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.InvocableHandlerMethod;
import org.springframework.web.servlet.mvc.method.annotation.ServletRequestDataBinderFactory;
import org.springframework.web.servlet.support.RequestContextUtils;

/**
 * Makes the binders with which Spring fills in the form objects and arguments of a handler: from the
 * parameters of the request, and only the fields that the form class itself has. Spring then checks the
 * rules of a form object that has {@code @Valid}.
 *
 * @since 2026-12-29
 */
public final class FormDataBinderFactory extends ServletRequestDataBinderFactory {

    private final FormValidator validator;

    /**
     * @param binderMethods the {@code @InitBinder} methods of the controller
     * @param validator     checks a form object that the handler takes with {@code @Valid}
     */
    public FormDataBinderFactory(List<InvocableHandlerMethod> binderMethods, FormValidator validator) {
        super(binderMethods, null);
        this.validator = validator;
    }

    /** Spring's own choice would also fill in fields that are named like a request header. */
    @Override
    protected ServletRequestDataBinder createBinderInstance(Object target, String name, NativeWebRequest request) {
        return new FormDataBinder(target, name);
    }

    @Override
    public void initBinder(WebDataBinder binder, NativeWebRequest webRequest) throws Exception {
        HttpServletRequest request = webRequest.getNativeRequest(HttpServletRequest.class);
        Assert.state(request != null, "The language of the numbers is that of the user who sends them");
        Locale language = RequestContextUtils.getLocale(request);
        boolean form = binder.getTarget() != null || binder.getTargetType() != null;
        binder.setConversionService(form ? FormConversionService.forForm(language)
                : FormConversionService.forArgument(language));
        if (form) {
            binder.setValidator(validator);
        }
        super.initBinder(binder, webRequest);
    }

    private static final class FormDataBinder extends ServletRequestDataBinder {

        FormDataBinder(Object target, String name) {
            super(target, name);
            // A name leads to a field of the form and never further, as "patient.name" or "rows[3]" would.
            setAutoGrowNestedPaths(false);
            setDisallowedFields("*.*", "*[*");
            // Spring reads "_field" and "!field" as remarks about "field".
            setFieldMarkerPrefix(null);
            setFieldDefaultPrefix(null);
            setBindingErrorProcessor(new DefaultBindingErrorProcessor() {
                @Override
                protected Object[] getArgumentsForBindError(String form, String field) {
                    MessageSourceResolvable label = FormValidator.label(formClass(), field);
                    return label == null ? super.getArgumentsForBindError(form, field) : new Object[] {label};
                }
            });
        }

        /** A record does not exist yet when one of its values turns out to be unreadable. */
        private Class<?> formClass() {
            return getTarget() == null ? getTargetType().toClass() : getTarget().getClass();
        }

        /** The same limit for a record, which Spring builds by looking for such names. */
        @Override
        protected ServletRequestValueResolver createValueResolver(ServletRequest request) {
            return new ServletRequestValueResolver(request, this) {
                @Override
                public Set<String> getNames() {
                    return Set.of();
                }
            };
        }
    }
}
