/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import jakarta.servlet.ServletContext;

import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.AnnotatedBeanDefinitionReader;
import org.springframework.context.annotation.ClassPathBeanDefinitionScanner;
import org.springframework.context.annotation.FullyQualifiedAnnotationBeanNameGenerator;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.web.context.support.GenericWebApplicationContext;

/**
 * Builds the application context of the page servlet: its parts and the page controllers, below the
 * root context that holds the services.
 *
 * @since 2026-12-28
 */
final class PageApplication {

    private static final String APPLICATION_PACKAGE = "io.github.carlos_emr";

    private PageApplication() {
    }

    /** All page controllers of the application. */
    static GenericWebApplicationContext create(ServletContext servletContext, ApplicationContext root) {
        GenericWebApplicationContext pages = prepare(servletContext, root);
        ClassPathBeanDefinitionScanner scanner = new ClassPathBeanDefinitionScanner(pages, false);
        // Some controllers in different packages have the same class name.
        scanner.setBeanNameGenerator(FullyQualifiedAnnotationBeanNameGenerator.INSTANCE);
        scanner.addIncludeFilter(new AnnotationTypeFilter(PageController.class));
        scanner.scan(APPLICATION_PACKAGE);
        pages.refresh();
        return pages;
    }

    /** Only the given controllers, for tests. */
    static GenericWebApplicationContext create(ServletContext servletContext, ApplicationContext root,
                                               Class<?>... controllers) {
        GenericWebApplicationContext pages = prepare(servletContext, root);
        AnnotatedBeanDefinitionReader reader = new AnnotatedBeanDefinitionReader(pages);
        reader.setBeanNameGenerator(FullyQualifiedAnnotationBeanNameGenerator.INSTANCE);
        reader.register(controllers);
        pages.refresh();
        return pages;
    }

    private static GenericWebApplicationContext prepare(ServletContext servletContext, ApplicationContext root) {
        GenericWebApplicationContext pages = new GenericWebApplicationContext(servletContext);
        pages.setDisplayName("CARLOS pages");
        pages.setParent(root);
        // Also registers the processors for @Autowired, @Qualifier, @Lazy and @PostConstruct.
        new AnnotatedBeanDefinitionReader(pages).register(PageServletConfiguration.class);
        return pages;
    }
}
