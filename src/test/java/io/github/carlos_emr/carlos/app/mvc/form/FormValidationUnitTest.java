/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.form;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.stereotype.Controller;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;

/** What happens to a form that breaks a rule of its fields. */
@DisplayName("Rules on form objects")
@Tag("unit")
class FormValidationUnitTest {

    private static final String NAME = "encounter.immunization.config.createImmunizationSetinit.formSetName";
    private static final String ROWS = "encounter.immunization.config.createImmunizationSetinit.formNRows";

    private static Object seen;
    private static final List<String> asked = new ArrayList<>();

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private PageServletFixture pages;
    private MockHttpServletRequest request;

    /** Rules on fields, on the values of a list, between fields, and on what the form makes of its fields. */
    public record SetForm(
            @Label(NAME) @NotBlank(message = "errors.required")
            @Size(max = 10, message = "errors.maxlength") @Pattern(regexp = "[^<]*", message = "errors.invalid")
            String name,
            @Label(ROWS) @NotNull(message = "errors.required") @Positive(message = "Error.numRows.below.zero")
            Integer rows,
            List<@Pattern(regexp = "[a-z0-9]+,[^,]+", message = "Error.numCols.non.numeric") String> codes,
            String first, String last) {

        @AssertTrue(message = "schedule.scheduletemplateapplying.msgDateOrder")
        public boolean isInOrder() {
            asked.add("order");
            return first == null || last == null || first.compareTo(last) <= 0;
        }

        public List<@Valid Row> getDivided() {
            return codes == null ? List.of() : codes.stream().map(code -> new Row(code == null ? null : code.substring(code.indexOf(',') + 1))).toList();
        }
    }

    /** One value of a list, taken apart. */
    public record Row(@Size(max = 3, message = "Error.numCols.below.zero") String code) {
    }

    /** Its methods calculate with its values, as a form does that takes a text apart. */
    public record SumForm(@WholeNumber(max = 99, message = "Error.numCols.non.numeric") String first, Integer second,
                          List<@Pattern(regexp = "[^,]+,[^,]*", message = "Error.setName.missing") String> pairs) {

        public List<@Valid Pair> getDivided() {
            asked.add("parts");
            return pairs == null ? List.of() : pairs.stream().map(pair -> pair.split(",", -1))
                    .map(pair -> new Pair(Integer.valueOf(first), pair[0], pair[1])).toList();
        }

        @AssertTrue(message = "schedule.scheduletemplateapplying.msgDateOrder")
        public boolean isSmall() {
            asked.add("sum");
            return getDivided().stream().mapToInt(Pair::sum).sum() < 100;
        }
    }

    /** One text of the form above. */
    public record Pair(Integer factor, @Label(NAME) @NotBlank(message = "errors.required") String name,
                       @Label(ROWS) @NotBlank(message = "errors.required")
                       @WholeNumber(max = 999, message = "errors.invalid") String number) {

        int sum() {
            return factor * Integer.parseInt(number);
        }

        @AssertTrue(message = "Error.numCols.below.zero")
        public boolean isPositive() {
            return sum() >= 0;
        }
    }

    /** A text with a table: a line for each part. */
    public record TableForm(@NotBlank(message = "Error.setName.missing") String text) {

        public List<@Valid Line> getLines() {
            asked.add("parts");
            return text.lines().map(line -> List.of(line.split(";")))
                    .map(line -> new Line(line.getFirst(), line.subList(1, line.size()))).toList();
        }
    }

    /** Its method calculates with values that each have a rule. */
    public record Line(@Label(NAME) @NotBlank(message = "errors.required") String name,
                       @Label(ROWS) List<@WholeNumber(message = "errors.invalid") String> numbers) {

        @AssertTrue(message = "Error.numCols.below.zero")
        public boolean isSmall() {
            asked.add("small");
            return numbers.stream().mapToInt(Integer::parseInt).sum() < 100;
        }
    }

    /** The request has another name for the field with the rule. */
    public static class RenamedForm {

        @Pattern(regexp = "[^,]+,[^,]+", message = "Error.numCols.non.numeric")
        private String pair;

        public void setText(String text) {
            this.pair = text;
        }

        public List<@Valid Row> getDivided() {
            asked.add("parts");
            return pair == null ? List.of() : List.of(new Row(pair.split(",")[1]));
        }
    }

    /** The other shape. */
    public static class ChangeableForm {

        @Label(ROWS)
        @NotNull(message = "errors.required")
        @Positive(message = "Error.numRows.below.zero")
        private Integer rows;

        @NotEmpty(message = "Error.setName.missing")
        private String name;

        public Integer getRows() {
            return rows;
        }

        public void setRows(Integer rows) {
            this.rows = rows;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        @AssertTrue(message = "Error.numCols.below.zero")
        public boolean isShort() {
            asked.add("short");
            return name.length() < rows * 10;
        }
    }

    /** Passes on what it is given. */
    @Controller
    @RequiresPrivilege("_admin")
    public static class Sets {

        @PostMapping("/refuses")
        public void refuses(@Valid @ModelAttribute SetForm form, HttpServletResponse response) {
            seen = form;
        }

        @PostMapping("/shows")
        public String shows(@Valid @ModelAttribute SetForm form, BindingResult problems, PageMessages messages) {
            seen = form;
            messages.addErrors(problems);
            return problems.hasErrors() ? "again" : "done";
        }

        @PostMapping("/changeable")
        public String changeable(@Valid @ModelAttribute ChangeableForm form, BindingResult problems,
                                 PageMessages messages) {
            seen = form;
            messages.addErrors(problems);
            return problems.hasErrors() ? "again" : "done";
        }

        @PostMapping("/sums")
        public String sums(@Valid @ModelAttribute SumForm form, BindingResult problems, PageMessages messages) {
            messages.addErrors(problems);
            return problems.hasErrors() ? "again" : "done";
        }

        @PostMapping("/table")
        public String table(@Valid @ModelAttribute TableForm form, BindingResult problems, PageMessages messages) {
            messages.addErrors(problems);
            return problems.hasErrors() ? "again" : "done";
        }

        @PostMapping("/table-refuses")
        public void tableRefuses(@Valid @ModelAttribute TableForm form, HttpServletResponse response) {
            seen = form;
        }

        @PostMapping("/renamed")
        public String renamed(@Valid @ModelAttribute RenamedForm form, BindingResult problems, PageMessages messages) {
            messages.addErrors(problems);
            return problems.hasErrors() ? "again" : "done";
        }

        @PostMapping("/changeable-refuses")
        public void changeableRefuses(@Valid @ModelAttribute ChangeableForm form, HttpServletResponse response) {
            seen = form;
        }
    }

    @BeforeEach
    void start() {
        seen = null;
        asked.clear();
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        pages = PageServletFixture.with(rights, Sets.class, Sets::new);
    }

    @AfterEach
    void stop() {
        pages.close();
    }

    /** Sends name and value pairs. */
    private MockHttpServletResponse post(Locale language, String address, String... parameters) throws Exception {
        request = pages.signedIn("POST", address);
        request.addPreferredLocale(language);
        for (int i = 0; i < parameters.length; i += 2) {
            request.addParameter(parameters[i], parameters[i + 1]);
        }
        return pages.send(request);
    }

    private MockHttpServletResponse post(String address, String... parameters) throws Exception {
        return post(Locale.CANADA, address, parameters);
    }

    private static String page(MockHttpServletResponse answer) {
        return answer.getForwardedUrl();
    }

    private String toldAboveForm() {
        return String.valueOf(request.getAttribute("actionErrors"));
    }

    /** The text of each field that has one. */
    private String told() {
        return String.valueOf(request.getAttribute("fieldErrors"));
    }

    @Test
    @DisplayName("should give the handler a form that keeps the rules")
    void shouldCallHandler_whenTheRulesAreKept() throws Exception {
        String[] good = {"name", "FAKE set", "rows", "3", "codes", "icd9,250", "codes", "icd9,41", "first", "a", "last", "b"};

        assertThat(post("/refuses", good).getStatus()).isEqualTo(200);
        assertThat(((SetForm) seen).name()).isEqualTo("FAKE set");
        assertThat(page(post("/shows", good))).endsWith("/done.jsp");
        assertThat(page(post("/changeable", "name", "FAKE set", "rows", "3"))).endsWith("/done.jsp");
    }

    @ParameterizedTest
    @CsvSource({"name, ' '", "name, FAKE-too-long", "rows, 0", "rows, ''", "codes, no-comma", "codes, 'icd9,2500'",
            "first, z"})
    @DisplayName("should answer 400 when the handler does not take the problems")
    void shouldRefuseRequest_whenARuleIsBroken(String field, String text) throws Exception {
        MockHttpServletRequest sent = pages.signedIn("POST", "/refuses");
        sent.setParameter("name", "FAKE set");
        sent.setParameter("rows", "3");
        sent.setParameter("last", "b");
        sent.setParameter(field, text);

        assertThat(pages.send(sent).getStatus()).isEqualTo(400);
        assertThat(seen).isNull();

        assertThat(post("/changeable-refuses", "rows", "3").getStatus()).isEqualTo(400);
        assertThat(seen).isNull();
    }

    @Test
    @DisplayName("should show the page again with one text for each field, in the order of the form")
    void shouldTellFirstBrokenRule_ofEachField() throws Exception {
        assertThat(page(post("/shows", "codes", "icd9,250", "codes", "x", "codes", "y"))).endsWith("/again.jsp");
        assertThat(told()).isEqualTo("{name=[Set Name is required], rows=[Number of Rows is required], "
                + "codes=[You must enter a numeric value for the Columns]}");

        post("/shows", "name", "<FAKE-too-long>", "rows", "-1");
        assertThat(told()).isEqualTo("{name=[Set Name cannot be more than 10 characters], "
                + "rows=[Row value must be greater than 0]}");

        post("/shows", "name", "<FAKE>", "rows", "1");
        assertThat(told()).isEqualTo("{name=[Set Name is invalid]}");
        assertThat(((SetForm) seen).name()).as("the page shows again what was typed").isEqualTo("<FAKE>");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"fr-CA|déterminer le nom du groupe est requis.",
            "pt-BR|Nome do conjunto é obrigatório", "en|Set Name is required"})
    @DisplayName("should use the texts and the label in the language of the user")
    void shouldTranslateTextAndLabel_forTheUser(String language, String text) throws Exception {
        post(Locale.forLanguageTag(language), "/shows", "name", "", "rows", "1");

        assertThat(told()).isEqualTo("{name=[" + text + "]}");
    }

    @Test
    @DisplayName("should show the broken rule of a part above the form, once")
    void shouldTellRuleOfPart_asErrorOfTheForm() throws Exception {
        post("/shows", "name", "FAKE set", "rows", "1", "codes", "icd9,2500", "codes", "icd9,2501");

        assertThat(told()).isEqualTo("{}");
        assertThat(toldAboveForm()).isEqualTo("[Column value must be greater than 0]");
    }

    @Test
    @DisplayName("should show a rule between fields above the form")
    void shouldTellRuleBetweenFields_asErrorOfTheForm() throws Exception {
        post("/shows", "name", "FAKE set", "rows", "1", "first", "b", "last", "a");

        assertThat(told()).isEqualTo("{}");
        assertThat(toldAboveForm()).isEqualTo("[Start date must begin before end date]");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "-", value = {
            "7|1|a,1|{}|-|parts,sum,parts,parts",
            "x|1|a,1|{first=[You must enter a numeric value for the Columns]}|-|-",
            "7|FAKE|a,1|{second=[The value in the field \"second\" could not be read.]}|-|-",
            "7|1|a|{pairs=[You must enter a Set Name]}|-|-",
            "7|1|a,b|{}|[Number of Rows is invalid]|parts",
            "7|1|,|{pairs=[You must enter a Set Name]}|-|-",
            "7|1|' ,'|{}|[Set Name is required, Number of Rows is required]|parts",
            "7|1|a,-1|{}|[Column value must be greater than 0]|parts,sum,parts,parts",
            "7|1|a,99|{}|[Start date must begin before end date]|parts,sum,parts,parts"})
    @DisplayName("should ask a method of the form only when the values it reads are in order")
    void shouldAskMethods_afterTheValues(String first, String second, String pair, String ofFields, String ofForm, String order)
            throws Exception {
        MockHttpServletResponse answer = post("/sums", "first", first, "second", second, "pairs", pair);

        assertThat(answer.getStatus()).isEqualTo(200);
        assertThat(told()).isEqualTo(ofFields);
        assertThat(toldAboveForm()).isEqualTo(ofForm == null ? "[]" : ofForm);
        assertThat(asked).isEqualTo(order == null ? List.of() : List.of(order.split(",")));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "/table|a;1;2|[]|parts,parts,small",
            "/table|a;1;FAKE|[Number of Rows is invalid]|parts",
            "/table|;1;FAKE|[Set Name is required, Number of Rows is invalid]|parts",
            "/table|a;99;1|[Column value must be greater than 0]|parts,parts,small",
            "/renamed|icd9,41|[]|parts,parts",
            "/renamed|icd9,2500|[Column value must be greater than 0]|parts",
            "/renamed|FAKE|[You must enter a numeric value for the Columns]|''"})
    @DisplayName("should ask no method about a value of a list in a part, or of a renamed field, that breaks a rule")
    void shouldAskMethods_afterTheValuesOfEveryField(String address, String text, String ofForm, String order)
            throws Exception {
        MockHttpServletResponse answer = post(address, "text", text);

        assertThat(answer.getStatus()).isEqualTo(200);
        assertThat(told()).isEqualTo("{}");
        assertThat(toldAboveForm()).isEqualTo(ofForm);
        assertThat(String.join(",", asked)).isEqualTo(order);
    }

    @Test
    @DisplayName("should answer 400 for a broken value in a part when the handler does not take the problems")
    void shouldRefuseRequest_forAValueInAPart() throws Exception {
        assertThat(post("/table-refuses", "text", "a;1;2").getStatus()).isEqualTo(200);
        seen = null;

        assertThat(post("/table-refuses", "text", "a;1;FAKE").getStatus()).isEqualTo(400);
        assertThat(seen).isNull();
    }

    // Forms with a method that would be asked before the values that it reads are in order.

    @Controller
    @PublicPage
    public static class PartsWithNameOfField {
        public record BrokenForm(List<@WholeNumber String> values) {
            public List<@Valid Row> getValues() {
                return values.stream().map(Integer::valueOf).map(String::valueOf).map(Row::new).toList();
            }
        }

        @PostMapping("/broken")
        public void save(@Valid @ModelAttribute BrokenForm form, HttpServletResponse response) {
            // Only its form is looked at.
        }
    }

    @Controller
    @PublicPage
    public static class RuleWithNameOfField {
        public record BrokenForm(List<@WholeNumber String> values, boolean small) {
            @AssertTrue
            public boolean isSmall() {
                return values.stream().mapToInt(Integer::parseInt).sum() < 100 || small;
            }
        }

        @PostMapping("/broken")
        public void save(@Valid @ModelAttribute BrokenForm form, HttpServletResponse response) {
            // Only its form is looked at.
        }
    }

    @Controller
    @PublicPage
    public static class RuleOnGetterOfField {
        public static class BrokenForm {
            @WholeNumber
            private String values;

            public void setValues(String values) {
                this.values = values;
            }

            @Size(max = 2)
            public String getValues() {
                return String.valueOf(Integer.parseInt(values));
            }
        }

        @PostMapping("/broken")
        public void save(@Valid @ModelAttribute BrokenForm form, HttpServletResponse response) {
            // Only its form is looked at.
        }
    }

    /** A list that a getter makes, with a rule for each of its values. */
    public record DividedForm(String values) {
        public List<@WholeNumber String> getDivided() {
            return List.of(values.split(";"));
        }

        @AssertTrue
        public boolean isSmall() {
            return getDivided().stream().mapToInt(Integer::parseInt).sum() < 100;
        }
    }

    @Controller
    @PublicPage
    public static class ValuesOfGetter {
        @PostMapping("/broken")
        public void save(@Valid @ModelAttribute DividedForm form, HttpServletResponse response) {
            // Only its form is looked at.
        }
    }

    @Controller
    @PublicPage
    public static class ValuesOfGetterInPart {
        public record BrokenForm(String values) {
            @Valid
            public DividedForm getPart() {
                return new DividedForm(values);
            }
        }

        @PostMapping("/broken")
        public void save(@Valid @ModelAttribute BrokenForm form, HttpServletResponse response) {
            // Only its form is looked at.
        }
    }

    @ParameterizedTest
    @ValueSource(classes = {PartsWithNameOfField.class, RuleWithNameOfField.class, RuleOnGetterOfField.class,
            ValuesOfGetter.class, ValuesOfGetterInPart.class})
    @DisplayName("should not start with a method that would be asked about a broken value")
    void shouldStopStart_forMethodThatIsAskedTooEarly(Class<?> controller) {
        assertThatThrownBy(() -> startAndSendBrokenValue(controller)).rootCause()
                .hasMessageContaining(controller.getSimpleName() + ".save").hasMessageContaining("is in the wrong place");
    }

    private static void startAndSendBrokenValue(Class<?> controller) throws Exception {
        try (PageServletFixture started = new PageServletFixture(controller)) {
            MockHttpServletRequest broken = started.request("POST", "/broken");
            broken.setParameter("values", "FAKE");
            throw new AssertionError("It started, and the answer is " + started.send(broken).getStatus());
        }
    }

    @ParameterizedTest
    @CsvSource({"'', 3, ''", "FAKE set, x, ''", "FAKE set, '', ''", "FAKE set, 3, short"})
    @DisplayName("should not ask a method of a form with setters about a value that is missing or cannot be read")
    void shouldNotAskMethods_whileFieldIsBroken(String name, String rows, String order) throws Exception {
        assertThat(post("/changeable", "name", name, "rows", rows).getStatus()).isEqualTo(200);

        assertThat(String.join(",", asked)).isEqualTo(order);
    }

    @Test
    @DisplayName("should say of an unreadable value only that, and check the other fields all the same")
    void shouldNotCheckRules_ofUnreadableValue() throws Exception {
        post("/shows", "name", "", "rows", "FAKE-Patient");
        assertThat(told()).startsWith("{").contains("rows=[The value in the field \"Number of Rows\" could not be read.]",
                "name=[Set Name is required]").doesNotContain("Number of Rows is required", "FAKE-Patient");

        post("/changeable", "name", "", "rows", "FAKE-Patient");
        assertThat(told()).contains("rows=[The value in the field \"Number of Rows\" could not be read.]",
                "name=[You must enter a Set Name]").doesNotContain("is required", "FAKE-Patient");
    }

    @Test
    @DisplayName("should not look at the form of a user without the right")
    void shouldAskForRight_beforeTheForm() throws Exception {
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(false);

        assertThat(post("/shows", "name", "", "rows", "x").getStatus()).isEqualTo(403);

        assertThat(asked).isEmpty();
        assertThat(seen).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"${1+1}", "#{1+1}", "{0}", "{jakarta.validation.constraints.NotNull.message}",
            "${''.getClass().forName('java.lang.Runtime')}", "'{1}' FAKE-value-of-a-patient"})
    @DisplayName("should not evaluate or repeat what the user typed")
    void shouldNotUseTypedValue_inMessage(String typed) throws Exception {
        String[] form = {"name", typed + "<", "rows", "1", "codes", typed, "first", "z" + typed, "last", "a"};
        try (LogCapture library = LogCapture.forLogger("org.hibernate.validator");
             LogCapture page = LogCapture.forLogger("io.github.carlos_emr.carlos.app.mvc")) {
            post("/shows", form);
            assertThat(told()).startsWith("{name=[Set Name ").contains("codes=[You must enter a numeric value for the Columns]")
                    .doesNotContain(typed, "$", "2");
            assertThat(post("/refuses", form).getStatus()).isEqualTo(400);

            // Without the mistakes in the fields, the parts and the rule between fields are looked at.
            post("/shows", "name", "FAKE set", "rows", "1", "codes", "icd9,long" + typed.replace(',', ' '));
            assertThat(toldAboveForm()).isEqualTo("[Column value must be greater than 0]");
            post("/shows", "name", "FAKE set", "rows", "1", "first", "z" + typed, "last", "a");
            assertThat(toldAboveForm()).isEqualTo("[Start date must begin before end date]");
            assertThat(library.messages()).isNotEmpty().noneMatch(line -> line.contains(typed));
            assertThat(page.messages()).noneMatch(line -> line.contains(typed));
        }
    }

    /** A message that nobody could use on a page, because the start refuses it. */
    record WithExpression(@NotNull(message = "${6*7} {value}") String name) {
    }

    @Test
    @DisplayName("should keep the message of a rule as it is written, and the typed value out of the error")
    void shouldNotEvaluate_theMessageOfARule() {
        try (FormValidator validator = new FormValidator()) {
            assertThat(validator.validate(new WithExpression(null))).singleElement()
                    .satisfies(broken -> assertThat(broken.getMessage()).isEqualTo("${6*7} {value}"));

            BindingResult problems = new BeanPropertyBindingResult(null, "form");
            validator.validate(new SetForm("FAKE-name-of-a-patient", 1, Arrays.asList("FAKE-code", null), "FAKE-b", "FAKE-a"),
                    problems);
            assertThat(problems.getErrorCount()).isEqualTo(2);
            assertThat(problems.toString()).contains("errors.maxlength").doesNotContain("FAKE");

            problems = new BeanPropertyBindingResult(null, "form");
            validator.validate(new SetForm("FAKE", 1, List.of("icd9,FAKE"), "FAKE-b", "FAKE-a"), problems);
            assertThat(problems.getErrorCount()).isEqualTo(1);
            assertThat(problems.toString()).contains("Error.numCols.below.zero").doesNotContain("FAKE");
        }
    }
}
