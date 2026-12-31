/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.form;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.io.File;
import java.io.InputStream;
import java.math.BigDecimal;
import java.net.URL;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.TypeMismatchException;
import org.springframework.core.ResolvableType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.stereotype.Controller;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.multipart.MultipartFile;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;

/** What Spring makes of a request for a form object, with the rules of CARLOS for values. */
@DisplayName("Form objects and arguments")
@Tag("unit")
class FormBindingUnitTest {

    private static Object seen;
    private static List<String> unreadable;

    private PageServletFixture pages;

    enum Colour { RED, GREEN }

    /** The usual shape: one component for each field of the form. */
    public record PlainForm(String name, Integer count, BigDecimal amount, boolean active, Boolean known,
                            String[] codes, List<String> tags, Colour colour) {
    }

    /** Fields that are sent once for each row or ticked box. */
    public record ListsForm(List<Integer> numbers, List<Colour> colours) {
    }

    /** The other shape, for a form whose fields the handler still changes. */
    public static class ChangeableForm {
        private String name = "unchanged";
        private Long number = 7L;
        private String host;

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public Long getNumber() {
            return number;
        }

        public void setNumber(Long number) {
            this.number = number;
        }

        public void setHost(String host) {
            this.host = host;
        }

        /** No request may reach what is behind this. */
        @Valid
        public Inner getInner() {
            return INNER;
        }
    }

    /** Something the form can lead to. */
    public static class Inner {
        @Size(max = 9)
        private String secret;

        public void setSecret(String secret) {
            this.secret = secret;
        }
    }

    private static final Inner INNER = new Inner();

    /** Passes on what it is given. */
    @Controller
    @PublicPage
    public static class Forms {

        @PostMapping("/plain")
        public void plain(@ModelAttribute PlainForm form, HttpServletResponse response) {
            seen = form;
        }

        @PostMapping("/decides")
        public String decides(@ModelAttribute PlainForm form, BindingResult problems, PageMessages messages) {
            seen = form;
            unreadable = problems.getFieldErrors().stream().map(problem -> problem.getField()).toList();
            messages.addErrors(problems);
            return "page";
        }

        @PostMapping("/changeable")
        public void changeable(@Valid @ModelAttribute ChangeableForm form, HttpServletResponse response) {
            seen = form;
        }

        @PostMapping("/single")
        public void single(@RequestParam("id") int id, @RequestParam(name = "name", required = false) String name,
                           @RequestParam(name = "size", defaultValue = "20") Integer size, HttpServletResponse response) {
            seen = id + " " + name + " " + size;
        }

        @PostMapping("/optional")
        public void optional(@RequestParam(required = false) String name, @RequestParam(required = false) Long number,
                             @RequestParam(defaultValue = "false") boolean active,
                             @RequestParam(required = false) String[] codes, HttpServletResponse response) {
            seen = name + " " + number + " " + active + " " + Arrays.toString(codes);
        }

        @PostMapping("/lists")
        public void lists(@ModelAttribute ListsForm form, HttpServletResponse response) {
            seen = form;
        }

        @PostMapping("/colour")
        public void colour(@RequestParam("colour") Colour colour,
                           @RequestParam(name = "other", required = false) Colour other, HttpServletResponse response) {
            seen = colour + " " + other;
        }

        @PostMapping("/colour/{colour}")
        public void colourInAddress(@PathVariable("colour") Colour colour, HttpServletResponse response) {
            seen = colour;
        }

        @PostMapping("/colours")
        public void colours(@RequestParam("colour") List<Colour> colours,
                            @RequestParam(name = "number", required = false) List<Integer> numbers,
                            HttpServletResponse response) {
            seen = colours + " " + numbers;
        }
    }

    @BeforeEach
    void start() {
        seen = null;
        unreadable = null;
        INNER.secret = null;
        pages = new PageServletFixture(Forms.class);
    }

    @AfterEach
    void stop() {
        pages.close();
    }

    /** Sends name and value pairs. */
    private MockHttpServletResponse post(String address, String... parameters) throws Exception {
        MockHttpServletRequest request = pages.request("POST", address);
        request.addPreferredLocale(Locale.CANADA);
        for (int i = 0; i < parameters.length; i += 2) {
            request.addParameter(parameters[i], parameters[i + 1]);
        }
        return pages.send(request);
    }

    @Test
    @DisplayName("should fill a record from the fields of the form")
    void shouldFillRecord_fromRequest() throws Exception {
        post("/plain", "name", " FAKE \u00e9, x ", "count", "1,200", "amount", "3.50", "active", "true", "known", "false",
                "codes", "a,b", "codes", "c", "tags", "x,y", "tags", "z", "colour", "GREEN");

        PlainForm form = (PlainForm) seen;
        assertThat(form.name()).isEqualTo(" FAKE \u00e9, x ");
        assertThat(form.count()).isEqualTo(1200);
        assertThat(form.amount()).isEqualByComparingTo("3.50");
        assertThat(form.active()).isTrue();
        assertThat(form.known()).isFalse();
        assertThat(form.codes()).containsExactly("a,b", "c");
        assertThat(form.tags()).containsExactly("x,y", "z");
        assertThat(form.colour()).isEqualTo(Colour.GREEN);
    }

    @Test
    @DisplayName("should have nothing for a field that was not sent, and for a number without digits")
    void shouldLeaveEmpty_whenNothingWasSent() throws Exception {
        post("/plain");
        assertThat(seen).usingRecursiveComparison().isEqualTo(new PlainForm(null, null, null, false, null, null, null, null));

        post("/plain", "name", "", "count", "", "amount", "", "known", "", "colour", "");
        assertThat(seen).usingRecursiveComparison().isEqualTo(new PlainForm("", null, null, false, null, null, null, null));
    }

    @Test
    @DisplayName("should keep all texts of a field that was sent more than once")
    void shouldJoinTexts_ofRepeatedField() throws Exception {
        post("/plain", "name", "a", "name", "b");
        assertThat(((PlainForm) seen).name()).isEqualTo("a, b");
    }

    @ParameterizedTest
    @CsvSource({"count, 1 2", "count, 0x10", "count, 1.5", "count, 12abc", "count, 99999999999", "count, '1,2'",
            "amount, abc", "amount, 1E999999999", "colour, BLUE"})
    @DisplayName("should refuse a value it cannot read, and guess nothing")
    void shouldRefuse_unreadableValue(String field, String text) throws Exception {
        assertThat(post("/plain", "name", "FAKE", field, text).getStatus()).isEqualTo(400);
        assertThat(seen).isNull();

        assertThat(post("/decides", "name", "FAKE", field, text).getStatus()).isEqualTo(200);
        assertThat(unreadable).containsExactly(field);
        assertThat(((PlainForm) seen).name()).isEqualTo("FAKE");
        assertThat(((PlainForm) seen).count()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"/plain, count", "/plain, amount", "/single, size"})
    @DisplayName("should refuse millions of digits at once, in a form and as an argument")
    void shouldRefuseNumber_withVeryManyDigits(String address, String field) {
        assertTimeoutPreemptively(Duration.ofSeconds(20), () ->
                assertThat(post(address, "id", "5", field, "7".repeat(5_000_000)).getStatus()).isEqualTo(400));
    }

    @Test
    @DisplayName("should tell the user which value was not readable, without repeating it")
    void shouldDescribeProblem_inLanguageOfUser() throws Exception {
        MockHttpServletRequest request = pages.request("POST", "/decides");
        request.addParameter("count", "FAKE-Patient");
        request.addPreferredLocale(Locale.CANADA);

        pages.send(request);

        assertThat(request.getAttribute("fieldErrors").toString()).startsWith("{count=[").contains("\"count\"")
                .doesNotContain("FAKE-Patient", "typeMismatch", "java");
    }

    @Test
    @DisplayName("should change only what was sent in a form with setters")
    void shouldFillChangeableForm_byItsSetters() throws Exception {
        post("/changeable", "Name", "x");

        ChangeableForm form = (ChangeableForm) seen;
        assertThat(form.name).as("the first letter may have either case").isEqualTo("x");
        assertThat(form.number).isEqualTo(7L);
    }

    @Test
    @DisplayName("should take a field from the request's parameters only")
    void shouldIgnoreHeaders_forFields() throws Exception {
        MockHttpServletRequest request = pages.request("POST", "/changeable");
        request.addHeader("Host", "evil.example");
        request.addHeader("name", "from a header");
        pages.send(request);

        ChangeableForm form = (ChangeableForm) seen;
        assertThat(form.host).isNull();
        assertThat(form.name).isEqualTo("unchanged");
    }

    @ParameterizedTest
    @ValueSource(strings = {"inner.secret", "Inner.secret", "inner[secret]", "class.classLoader", "class.name", "codes[5]",
            "tags[2000000000]", "name.x", "name[0]", "_name", "!name", "_active", "nobody", "unknown.field", "form",
            "changeableForm", "plainForm", ".", "[", "]", "[]", "name[", "['x']"})
    @DisplayName("should ignore a name that is not a field of the form")
    void shouldIgnore_otherNames(String name) throws Exception {
        assertThat(post("/changeable", name, "evil").getStatus()).isEqualTo(200);
        assertThat(((ChangeableForm) seen).name).isEqualTo("unchanged");
        assertThat(INNER.secret).isNull();

        assertThat(post("/plain", name, "evil").getStatus()).isEqualTo(200);
        assertThat(seen).usingRecursiveComparison().isEqualTo(new PlainForm(null, null, null, false, null, null, null, null));
    }

    @Test
    @DisplayName("should give an argument the first text, and its default when there is none")
    void shouldFillArgument_byName() throws Exception {
        assertThat(post("/single", "id", "5", "id", "6", "name", "a", "name", "b", "size", "").getStatus()).isEqualTo(200);
        assertThat(seen).isEqualTo("5 a 20");

        assertThat(post("/single", "id", "5").getStatus()).isEqualTo(200);
        assertThat(seen).isEqualTo("5 null 20");
    }

    @Test
    @DisplayName("should have nothing for an optional argument that was not sent, and for a number without digits")
    void shouldLeaveArgumentEmpty_whenNothingWasSent() throws Exception {
        post("/optional");
        assertThat(seen).isEqualTo("null null false null");

        post("/optional", "name", "", "number", "", "active", "", "codes", "");
        assertThat(seen).isEqualTo(" null false []");
    }

    @Test
    @DisplayName("should give an optional argument the first text, and a list all of them")
    void shouldFillOptionalArgument_fromRepeatedField() throws Exception {
        post("/optional", "name", "a", "name", "b", "number", "1,200", "number", "x", "active", "true", "active", "false",
                "codes", "a,b", "codes", "c");
        assertThat(seen).isEqualTo("a 1200 true [a,b, c]");
    }

    @Test
    @DisplayName("should refuse an optional argument that it cannot read")
    void shouldRefuse_unreadableOptionalArgument() throws Exception {
        assertThat(post("/optional", "number", "12abc").getStatus()).isEqualTo(400);
        assertThat(seen).isNull();
    }

    @Test
    @DisplayName("should read a word from a list as an argument, the first one if there are several")
    void shouldFillArgument_withConstant() throws Exception {
        assertThat(post("/colour", "colour", " GREEN ").getStatus()).isEqualTo(200);
        assertThat(seen).isEqualTo("GREEN null");

        assertThat(post("/colour", "colour", "RED", "colour", "GREEN", "other", "").getStatus()).isEqualTo(200);
        assertThat(seen).isEqualTo("RED null");

        assertThat(post("/colour/GREEN").getStatus()).isEqualTo(200);
        assertThat(seen).isEqualTo(Colour.GREEN);
    }

    @ParameterizedTest
    @ValueSource(strings = {"BLUE", "", "green", "0", "RED,GREEN"})
    @DisplayName("should refuse a word that is not on the list")
    void shouldRefuse_unknownConstant(String text) throws Exception {
        assertThat(post("/colour", "colour", text).getStatus()).isEqualTo(400);
        assertThat(post("/colours", "colour", "RED", "colour", text + "x").getStatus()).isEqualTo(400);
        assertThat(post("/colour/" + text + "x").getStatus()).isEqualTo(400);
        assertThat(seen).isNull();
    }

    @Test
    @DisplayName("should read every text of a list as one value")
    void shouldReadEachText_ofList() throws Exception {
        assertThat(post("/lists", "numbers", "1,200", "numbers", "", "numbers", "3", "colours", "RED", "colours", "GREEN")
                .getStatus()).isEqualTo(200);
        assertThat(seen).isEqualTo(new ListsForm(Arrays.asList(1200, null, 3), List.of(Colour.RED, Colour.GREEN)));

        assertThat(post("/lists", "colours", "GREEN").getStatus()).isEqualTo(200);
        assertThat(seen).isEqualTo(new ListsForm(null, List.of(Colour.GREEN)));

        assertThat(post("/colours", "colour", "GREEN", "colour", "RED", "number", "7").getStatus()).isEqualTo(200);
        assertThat(seen).isEqualTo("[GREEN, RED] [7]");
    }

    @ParameterizedTest
    @CsvSource({"numbers, x", "numbers, '1,2'", "numbers, 1.5", "colours, BLUE", "colours, 'RED,GREEN'"})
    @DisplayName("should refuse a list with a value it cannot read")
    void shouldRefuse_unreadableValueInList(String field, String text) throws Exception {
        assertThat(post("/lists", field, text).getStatus()).isEqualTo(400);
        assertThat(seen).isNull();
    }

    @Test
    @DisplayName("should have nothing to show again for a text that was not sent")
    void shouldFindNothing_forMissingText() throws Exception {
        ChangeableForm form = new ChangeableForm();
        form.setName(null);
        WebDataBinder binder = new FormDataBinderFactory(List.of(), null)
                .createBinder(new ServletWebRequest(new MockHttpServletRequest()), form, "form");

        assertThat(binder.getBindingResult().getFieldValue("name")).isNull();
    }

    /** Spring has older converters that load a class, open an address or a file, or compile a pattern. */
    @ParameterizedTest
    @ValueSource(classes = {Class.class, Class[].class, File.class, Path.class, URL.class, InputStream.class, Pattern.class,
            Locale.class, StringBuilder.class, Inner.class, Object.class, MultipartFile.class, char.class, double.class})
    @DisplayName("should make nothing else of a text")
    void shouldRefuse_otherTypes(Class<?> type) throws Exception {
        WebDataBinder binder = new FormDataBinderFactory(List.of(), null)
                .createBinder(new ServletWebRequest(new MockHttpServletRequest()), null, "value");

        for (Object source : new Object[] {"java.lang.String", new String[] {"java.lang.String"}, ""}) {
            assertThatThrownBy(() -> binder.convertIfNecessary(source, type)).isInstanceOf(TypeMismatchException.class);
        }
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {"-, -", "id, ''", "id, x", "id, 1 2", "id, 0x10"})
    @DisplayName("should refuse a request without a needed argument")
    void shouldRefuse_withoutNeededArgument(String name, String text) throws Exception {
        assertThat((name == null ? post("/single") : post("/single", name, text)).getStatus()).isEqualTo(400);
        assertThat(seen).isNull();
    }

    @Test
    @DisplayName("should name every readable type in one place")
    void shouldListFields_ofForm() {
        assertThat(FormClass.fields(PlainForm.class).keySet()).containsExactly("active", "amount", "codes", "colour", "count",
                "known", "name", "tags");
        assertThat(FormClass.fields(ChangeableForm.class).keySet()).containsExactly("host", "name", "number");
    }

    @Test
    @DisplayName("should know what a list may be made of")
    void shouldTellReadableTypes_byTheirElements() {
        assertThat(Arrays.asList(int.class, boolean.class, String.class, String[].class, Colour.class, MultipartFile.class))
                .allMatch(type -> FormClass.isReadable(ResolvableType.forClass(type)));
        assertThat(Arrays.asList(Object.class, Class.class, Locale.class, File.class, List.class, Class[].class))
                .noneMatch(type -> FormClass.isReadable(ResolvableType.forClass(type)));
        assertThat(Arrays.asList(String.class, Integer.class, Colour.class, MultipartFile.class))
                .allMatch(type -> FormClass.isReadable(ResolvableType.forClassWithGenerics(List.class, type)));
        assertThat(Arrays.asList(Object.class, Class.class, File.class, List.class, String[].class, Inner.class))
                .noneMatch(type -> FormClass.isReadable(ResolvableType.forClassWithGenerics(List.class, type)));
    }
}
