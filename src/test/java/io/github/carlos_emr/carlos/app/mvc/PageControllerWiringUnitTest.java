/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.time.Clock;
import java.util.List;
import java.util.concurrent.Phaser;
import java.util.stream.Stream;

import io.github.carlos_emr.carlos.billings.ca.on.web.OntarioBillingFailures;
import io.github.carlos_emr.carlos.integration.mcedt.McedtFailures;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.support.ApplicationBeans;

import jakarta.servlet.Filter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Asks the start-up configuration of CARLOS whether Spring can build every page controller. A controller is built when
 * somebody opens its page: without this check, an argument that no bean or more than one bean fits fails that request
 * and not the start of the server.
 *
 * @since 2026-12-29
 */
@Tag("unit")
@DisplayName("Page controller wiring")
class PageControllerWiringUnitTest {

    /** Fewer than there are. A check that found nothing to look at would pass as well. */
    private static final int AT_LEAST = 600;

    private static ApplicationBeans application;

    @BeforeAll
    static void readTheConfiguration() throws Exception {
        application = ApplicationBeans.read(PageControllerWiringUnitTest.class);
    }

    @Test
    void shouldFindOneBean_forEverythingAControllerIsGiven() {
        List<Class<?>> controllers = PageControllers.all();

        assertThat(controllers.stream().flatMap(controller -> ApplicationBeans.given(controller).stream())).hasSizeGreaterThan(AT_LEAST);
        assertThat(controllers.stream().flatMap(controller -> application.problems(controller).stream())).isEmpty();
    }

    @Test
    void shouldNameTheArgument_thatNoBeanOrSeveralBeansFit() {
        assertThat(application.problems(Broken.class)).satisfiesExactly(
                nothing -> assertThat(nothing).isEqualTo("Broken needs one Phaser \"unknown\" but finds []"),
                several -> assertThat(several).startsWith("Broken needs one Filter \"anyFilter\" but finds [").contains(", "),
                later -> assertThat(later).isEqualTo("Broken needs one Phaser \"later\" but finds []"),
                field -> assertThat(field).isEqualTo("Broken needs one Phaser \"field\" but finds []"));
        assertThat(application.problems(Unclear.class)).containsExactly("Unclear has no constructor that Spring would choose");
    }

    @Test
    void shouldLeaveControllersOut_ofTheBeansThatStartWithTheServer() {
        DefaultListableBeanFactory definitions = application.definitions();
        List<String> controllers = PageControllers.all().stream().map(Class::getName).toList();

        assertThat(Stream.of(definitions.getBeanDefinitionNames())
                .map(name -> definitions.getBeanDefinition(name).getBeanClassName()))
                .hasSizeGreaterThan(AT_LEAST).doesNotContainAnyElementsOf(controllers)
                .doesNotContain(OntarioBillingFailures.class.getName(), McedtFailures.class.getName());
    }

    /** Asks for what no bean or more than one bean can be. */
    private static final class Broken {

        @Autowired
        private Phaser field;

        Broken(Phaser unknown, Filter anyFilter, SecurityInfoManager known) {
        }

        @Autowired
        void setLater(Phaser later) {
        }
    }

    /** Two constructors, and nothing says which one is for Spring. */
    private static final class Unclear {

        Unclear(Phaser first) {
        }

        Unclear(Clock second) {
        }
    }
}
