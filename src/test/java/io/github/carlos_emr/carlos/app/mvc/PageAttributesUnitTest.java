/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.util.List;
import java.util.Map;

import jakarta.servlet.DispatcherType;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.test.logging.LogCapture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Which values of a controller a page can read, and which of two values wins. */
@Tag("unit")
@DisplayName("Values for a page")
class PageAttributesUnitTest {

    private final MockHttpServletRequest request = new MockHttpServletRequest();

    /** Offers some values. */
    static class Outer {
        Object title = "outer title";
        Object number = 1;

        @PageAttribute
        public Object getTitle() {
            return title;
        }

        @PageAttribute
        public Object getNumber() {
            return number;
        }

        @PageAttribute
        public boolean isURLShown() {
            return true;
        }

        public String getSecret() {
            return "not for the page";
        }
    }

    /** Overrides one value and offers messages. */
    static class Inner extends PageSupport {
        Object title = "inner title";

        @PageAttribute
        public Object getTitle() {
            return title;
        }
    }

    /** Changes an inherited value. */
    static class Special extends Outer {
        @Override
        public Object getTitle() {
            return "special title";
        }
    }

    /** The compiler repeats its getter in a public subclass, because nobody else could call it. */
    abstract static class Hidden {
        @PageAttribute
        public Object getTitle() {
            return "hidden title";
        }
    }

    /** Looks like the controllers that share a base class of their package. */
    public static class Shown extends Hidden {
    }

    /** Cannot provide its value. */
    static class Broken {
        @PageAttribute
        public String getTitle() {
            throw new IllegalStateException("FAKE detail");
        }
    }

    /** Marks something that is not a getter. */
    static class Mistake {
        @PageAttribute
        public String title() {
            return "";
        }
    }

    @Test
    @DisplayName("should publish the marked getters by their property names")
    void shouldPublishValues_ofMarkedGetters() {
        PageAttributes.publish(new Outer(), request);

        assertThat(request.getAttribute("title")).isEqualTo("outer title");
        assertThat(request.getAttribute("number")).isEqualTo(1);
        assertThat(request.getAttribute("URLShown")).isEqualTo(true);
        assertThat(request.getAttribute("secret")).isNull();
        assertThat(PageAttributes.names(Outer.class)).containsExactlyInAnyOrder("title", "number", "URLShown");
    }

    @Test
    @DisplayName("should publish what a subclass returns")
    void shouldPublishValue_ofOverridingGetter() {
        PageAttributes.publish(new Special(), request);

        assertThat(request.getAttribute("title")).isEqualTo("special title");
    }

    @Test
    @DisplayName("should not replace an attribute the application set")
    void shouldKeepAttribute_setByApplication() {
        Outer controller = new Outer();
        request.setAttribute("title", "set by hand");
        PageAttributes.publish(controller, request);
        assertThat(request.getAttribute("title")).isEqualTo("set by hand");

        request.setAttribute("number", 7);
        controller.number = 8;
        PageAttributes.publish(controller, request);
        assertThat(request.getAttribute("number")).isEqualTo(7);
    }

    @Test
    @DisplayName("should publish the newest value each time")
    void shouldReplaceOwnValue_whenPublishedAgain() {
        Outer controller = new Outer();
        PageAttributes.publish(controller, request);
        controller.title = "changed";
        controller.number = null;
        PageAttributes.publish(controller, request);

        assertThat(request.getAttribute("title")).isEqualTo("changed");
        assertThat(request.getAttribute("number")).isNull();
    }

    @Test
    @DisplayName("should let the second controller of a request win, also with nothing")
    void shouldReplaceValue_ofEarlierController() {
        Inner second = new Inner();
        second.addActionError("wrong");
        PageAttributes.publish(new Outer(), request);
        PageAttributes.publish(second, request);

        assertThat(request.getAttribute("title")).isEqualTo("inner title");
        assertThat(request.getAttribute("number")).as("only the first one has it").isEqualTo(1);
        assertThat(request.getAttribute("actionErrors")).isEqualTo(List.of("wrong"));
        assertThat(request.getAttribute("actionMessages")).isEqualTo(List.of());
        assertThat(request.getAttribute("fieldErrors")).isEqualTo(Map.of());

        second.title = null;
        PageAttributes.publish(second, request);
        assertThat(request.getAttribute("title")).isNull();
    }

    @Test
    @DisplayName("should let a controller win over the model of the one before it")
    void shouldReplaceValue_ofEarlierModel() {
        renderWithModel(Map.of("title", "model title", "actionErrors", List.of(), "count", 3));
        Inner second = new Inner();
        second.addActionError("wrong");

        PageAttributes.publish(second, request);

        assertThat(request.getAttribute("title")).isEqualTo("inner title");
        assertThat(request.getAttribute("actionErrors")).isEqualTo(List.of("wrong"));
        assertThat(request.getAttribute("count")).as("only the model has it").isEqualTo(3);
    }

    @Test
    @DisplayName("should not replace an attribute the application set instead of the value of a model")
    void shouldKeepAttribute_setAfterModel() {
        renderWithModel(Map.of("title", "model title"));
        request.setAttribute("title", "set by hand");

        PageAttributes.publish(new Outer(), request);

        assertThat(request.getAttribute("title")).isEqualTo("set by hand");
    }

    /** What the servlet and the view do with the model of a standard controller. */
    private void renderWithModel(Map<String, Object> model) {
        PageAttributes.expose(model, request);
        model.forEach(request::setAttribute);
    }

    @Test
    @DisplayName("should keep the messages of a controller that forwards to a silent one")
    void shouldKeepMessages_whenForwardedToSilentController() {
        Inner first = new Inner();
        first.addActionMessage("sent");
        first.addFieldError("file", "empty");
        Inner second = new Inner();
        PageAttributes.publish(first, request);
        request.setDispatcherType(DispatcherType.FORWARD);

        PageAttributes.publish(second, request);
        assertThat(request.getAttribute("actionMessages")).isEqualTo(List.of("sent"));
        assertThat(request.getAttribute("fieldErrors")).isEqualTo(Map.of("file", List.of("empty")));
        assertThat(request.getAttribute("actionErrors")).isEqualTo(List.of());

        second.addActionMessage("loaded");
        PageAttributes.publish(second, request);
        assertThat(request.getAttribute("actionMessages")).isEqualTo(List.of("loaded"));
    }

    @Test
    @DisplayName("should publish a value whose getter stands in a base class that is not public")
    void shouldPublishValue_ofHiddenBaseClass() {
        PageAttributes.publish(new Shown(), request);

        assertThat(request.getAttribute("title")).isEqualTo("hidden title");
    }

    @Test
    @DisplayName("should put the values of the outer page back after an include")
    void shouldRestoreValues_afterInclude() {
        Outer outer = new Outer();
        outer.number = null;
        PageAttributes.publish(outer, request);
        Map<String, Object> before = PageAttributes.remember(request);
        PageAttributes.publish(new Inner(), request);
        request.setAttribute("status", "set inside");

        PageAttributes.restore(request, before);

        assertThat(request.getAttribute("title")).isEqualTo("outer title");
        assertThat(request.getAttribute("actionErrors")).as("the outer controller has no messages").isNull();
        assertThat(request.getAttribute("status")).as("left for the outer page").isEqualTo("set inside");
    }

    @Test
    @DisplayName("should put the values of the outer page back after each of several includes")
    void shouldRestoreValues_afterEachInclude() {
        Outer outer = new Outer();
        PageAttributes.publish(outer, request);
        Map<String, Object> before = PageAttributes.remember(request);
        renderWithModel(Map.of("title", "model title"));
        request.setAttribute("title", "outer title"); // The servlet puts back what the model has replaced.
        PageAttributes.restore(request, before);

        PageAttributes.publish(new Inner(), request);

        assertThat(request.getAttribute("title")).isEqualTo("inner title");
        PageAttributes.restore(request, before);
        assertThat(request.getAttribute("title")).isEqualTo("outer title");
    }

    @Test
    @DisplayName("should go on without a value whose getter fails")
    void shouldPublishNothing_whenGetterFails() {
        try (LogCapture log = LogCapture.forLogger(PageAttributes.class)) {
            PageAttributes.publish(new Broken(), request);

            assertThat(request.getAttribute("title")).isNull();
            assertThat(log.messages()).singleElement().asString().contains("getTitle", "IllegalStateException")
                    .doesNotContain("FAKE detail");
        }
    }

    @Test
    @DisplayName("should refuse the mark on anything but a public getter")
    void shouldRefuseMark_onOtherMethod() {
        assertThatThrownBy(() -> PageAttributes.names(Mistake.class)).isInstanceOf(InvalidPageException.class)
                .hasMessageContaining("Mistake.title");
    }

    @Test
    @DisplayName("should not reveal the values to a form printer")
    void shouldHaveEmptyText_forFormPrinter() {
        PageAttributes.publish(new Outer(), request);

        assertThat(request.getAttribute(PageAttributes.class.getName())).hasToString("");
    }
}
