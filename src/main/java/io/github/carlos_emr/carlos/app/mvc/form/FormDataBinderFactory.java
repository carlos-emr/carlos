/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.form;

import java.util.List;
import java.util.Set;

import jakarta.servlet.ServletRequest;
import org.springframework.web.bind.ServletRequestDataBinder;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.InvocableHandlerMethod;
import org.springframework.web.servlet.mvc.method.annotation.ServletRequestDataBinderFactory;

/**
 * Makes the binders with which Spring fills in the form objects and arguments of a handler: from the
 * parameters of the request, and only the fields that the form class itself has.
 *
 * @since 2026-12-29
 */
public final class FormDataBinderFactory extends ServletRequestDataBinderFactory {

    /** @param binderMethods the {@code @InitBinder} methods of the controller */
    public FormDataBinderFactory(List<InvocableHandlerMethod> binderMethods) {
        super(binderMethods, null);
    }

    /** Spring's own choice would also fill in fields that are named like a request header. */
    @Override
    protected ServletRequestDataBinder createBinderInstance(Object target, String name, NativeWebRequest request) {
        return new FormDataBinder(target, name);
    }

    @Override
    public void initBinder(WebDataBinder binder, NativeWebRequest request) throws Exception {
        boolean form = binder.getTarget() != null || binder.getTargetType() != null;
        binder.setConversionService(form ? FormConversionService.FORM : FormConversionService.ARGUMENT);
        super.initBinder(binder, request);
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
