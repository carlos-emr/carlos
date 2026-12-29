/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.stereotype.Controller;

/**
 * The page controllers of the application itself, without the ones that tests declare for their own use.
 *
 * @since 2026-12-29
 */
public final class PageControllers {

    /** Far fewer than the application has; a scan that finds nothing must not let a test pass. */
    private static final int AT_LEAST = 900;

    private PageControllers() {
    }

    /** Every page controller, ordered by class name. The classes are not initialised. */
    public static List<Class<?>> all() {
        String application = PageController.class.getProtectionDomain().getCodeSource().getLocation().toString();
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Controller.class));
        scanner.addIncludeFilter(new AnnotationTypeFilter(PageController.class));
        List<Class<?>> controllers = new ArrayList<>();
        for (BeanDefinition found : scanner.findCandidateComponents("io.github.carlos_emr")) {
            Class<?> type = load(found.getBeanClassName());
            if (type.getProtectionDomain().getCodeSource().getLocation().toString().equals(application)) {
                controllers.add(type);
            }
        }
        if (controllers.size() < AT_LEAST) {
            throw new IllegalStateException("Only " + controllers.size() + " page controllers found in " + application);
        }
        controllers.sort(Comparator.comparing(Class::getName));
        return controllers;
    }

    private static Class<?> load(String name) {
        try {
            return Class.forName(name, false, PageControllers.class.getClassLoader());
        } catch (ClassNotFoundException missing) {
            throw new IllegalStateException(missing);
        }
    }
}
