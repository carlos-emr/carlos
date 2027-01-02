/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Phaser;
import java.util.stream.Stream;

import io.github.carlos_emr.carlos.integration.smart.dao.SmartClientDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.support.ApplicationBeans;

import jakarta.servlet.Filter;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Asks the start-up configuration of CARLOS whether Spring can build every page controller and every service. A controller
 * is built when somebody opens its page: without this check, an argument that no bean or more than one bean fits fails that
 * request and not the start of the server. The same mistake in a service stops the start.
 *
 * @since 2026-12-29
 */
@Tag("unit")
@DisplayName("Page controller wiring")
class PageControllerWiringUnitTest {

    /** Fewer than there are. A check that found nothing to look at would pass as well. */
    private static final int ARGUMENTS = 1000;
    private static final int BEANS = 600;
    private static final int SERVICES = 400;

    /** These take every bean of a kind through their provider ({@code orderedStream}), so they may find several. */
    private static final Set<String> ASK_FOR_ALL = Set.of("ChartSpaceLayoutValidator", "CdsExportCategoryOccurrenceRegistry",
            "CdsExportDataSummaryOccurrenceService", "CdsExportNativeCaptureService");

    private static ApplicationBeans application;

    @BeforeAll
    static void readTheConfiguration() throws Exception {
        application = ApplicationBeans.read(PageControllerWiringUnitTest.class);
    }

    @AfterAll
    static void clearConfiguration() {
        application = null;
    }

    @Test
    void shouldFindOneBean_forEverythingAControllerIsGiven() {
        List<Class<?>> controllers = PageControllers.all();

        assertThat(controllers.stream().flatMap(controller -> ApplicationBeans.given(controller).stream())).hasSizeGreaterThan(ARGUMENTS);
        assertThat(Stream.concat(controllers.stream(), PageControllers.advice().stream())
                .flatMap(built -> application.problems(built).stream())).isEmpty();
    }

    /** The services and DAOs that Spring finds by their annotation are built while the server starts: one mistake, and it does not start. */
    @Test
    void shouldFindOneBean_forEverythingAServiceIsGiven() {
        List<Class<?>> services = application.found();

        assertThat(services).hasSizeGreaterThan(SERVICES);
        assertThat(services.stream().filter(service -> !ASK_FOR_ALL.contains(service.getSimpleName()))
                .flatMap(service -> application.problems(service).stream())).isEmpty();
    }

    /**
     * The beans of integrations that a clinic may not use, such as OLIS or ONE ID, are created on first use. As a plain
     * argument such a bean would be created with the controller, before the handler checks whether the clinic uses the
     * integration, and a mistake in its settings would close the page instead of being answered by the handler.
     */
    @Test
    void shouldTakeAProvider_forEveryBeanThatIsCreatedOnFirstUse() {
        assertThat(PageControllers.all().stream().flatMap(controller -> tooEarly(controller).stream())).isEmpty();
        assertThat(tooEarly(TooEarly.class)).containsExactly("TooEarly creates smartClientDao: take an ObjectProvider<SmartClientDao>");
    }

    @Test
    void shouldNameTheArgument_thatNoBeanOrSeveralBeansFit() {
        assertThat(application.problems(Broken.class)).satisfiesExactly(
                nothing -> assertThat(nothing).isEqualTo("Broken needs one Phaser \"unknown\" but finds []"),
                several -> assertThat(several).startsWith("Broken needs one Filter \"anyFilter\" but finds [").contains(", "),
                provided -> assertThat(provided).isEqualTo("Broken needs one Phaser \"provided\" but finds []"),
                later -> assertThat(later).isEqualTo("Broken needs one Phaser \"later\" but finds []"),
                field -> assertThat(field).isEqualTo("Broken needs one Phaser \"field\" but finds []"));
        assertThat(application.problems(Unclear.class)).containsExactly("Unclear has no constructor that Spring would choose");
    }

    @Test
    void shouldLeaveControllersOut_ofTheBeansThatStartWithTheServer() {
        DefaultListableBeanFactory definitions = application.definitions();
        List<Class<?>> advice = PageControllers.advice();
        List<String> pages = Stream.concat(PageControllers.all().stream(), advice.stream()).map(Class::getName).toList();

        assertThat(Stream.of(definitions.getBeanDefinitionNames())
                .map(name -> definitions.getBeanDefinition(name).getBeanClassName()))
                .hasSizeGreaterThan(BEANS).doesNotContainAnyElementsOf(pages);
        assertThat(advice).isNotEmpty();
    }

    /** The arguments whose beans would be created with the controller although Spring puts off their creation. */
    private static List<String> tooEarly(Class<?> controller) {
        return ApplicationBeans.given(controller).stream().filter(application::isCreatedOnFirstUse).map(wanted -> controller.getSimpleName()
                + " creates " + wanted.getDependencyName() + ": take an ObjectProvider<" + wanted.getDependencyType().getSimpleName() + ">").toList();
    }

    /** Asks for what no bean or more than one bean can be. */
    private static final class Broken {

        @Autowired
        private Phaser field;

        Broken(Phaser unknown, Filter anyFilter, SecurityInfoManager known, ObjectProvider<Phaser> provided) {
        }

        @Autowired
        void setLater(Phaser later) {
        }
    }

    /** The first argument is the mistake; with the second one, the bean is created when the controller asks for it. */
    private static final class TooEarly {

        TooEarly(SmartClientDao smartClientDao, ObjectProvider<SmartClientDao> whenNeeded) {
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
