/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.form;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.stream.Stream;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.stereotype.Controller;
import org.springframework.validation.BindingResult;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;

/** The mistakes in rules that stop the start. */
@DisplayName("Mistakes in the rules on form objects")
@Tag("unit")
class FormRulesUnitTest {

    private static final String LABEL = "encounter.immunization.config.createImmunizationSetinit.formSetName";

    /** Nobody sees a text for a plain 400, so its rules need none. */
    @Controller
    @PublicPage
    public static class Good {
        public record PlainForm(String name) {
            // Only what it declares is looked at.
        }

        public record RuledForm(@NotBlank @Size(max = 5) String name, List<@NotBlank String> names) {
            @AssertTrue
            public boolean isSmall() {
                return true;
            }

            @Valid
            public Part getPart() {
                return new Part(1);
            }

            public List<@Valid Part> getParts() {
                return List.of(getPart());
            }
        }

        public record Part(@Positive Integer number) {
            // Only what it declares is looked at.
        }

        public record ShownForm(@Label(LABEL) @NotBlank(message = "errors.required") String name,
                                @NotNull(message = "Error.numRows.missing") Integer rows) {
            // Only what it declares is looked at.
        }

        @PostMapping("/plain")
        public void plain(@ModelAttribute PlainForm form, HttpServletResponse response) {
            // Only what it declares is looked at.
        }

        @PostMapping("/ruled")
        public void ruled(@Valid @ModelAttribute RuledForm form, BindingResult problems, HttpServletResponse response) {
            // Only what it declares is looked at.
        }

        @PostMapping("/shown")
        public String shown(@Valid @ModelAttribute ShownForm form, BindingResult problems, PageMessages messages) {
            return "page";
        }
    }

    @Test
    @DisplayName("should start with rules that are checked and, where they are shown, have texts")
    void shouldStart_withUsableRules() {
        assertThatCode(() -> new PageServletFixture(Good.class).close()).doesNotThrowAnyException();
    }

    static Stream<Arguments> mistakes() {
        return Stream.of(
                Arguments.of(OnParameter.class, "nothing checks @NotBlank on the argument name"),
                Arguments.of(OnParameterList.class, "nothing checks @Size on the argument names"),
                Arguments.of(TwiceOnParameter.class, "nothing checks @Pattern on the argument name"),
                Arguments.of(OnPathVariable.class, "nothing checks @Positive on the argument number"),
                Arguments.of(OnMessages.class, "nothing checks @Valid on the argument messages"),
                Arguments.of(OnFormItself.class, "nothing checks @NotNull on the argument form"),
                Arguments.of(SpringsOwn.class, "nothing checks @Validated on the argument form"),
                Arguments.of(NoRules.class, "@Valid has nothing to check: NoRulesForm has no rules"),
                Arguments.of(Forgotten.class, "nothing checks the rules of ForgottenForm without @Valid"),
                Arguments.of(NoGetter.class, "@AssertTrue on NoGetterForm.complete() is in the wrong place"),
                Arguments.of(NoPrimitive.class, "@AssertTrue on NoPrimitiveForm.isComplete() is in the wrong place"),
                Arguments.of(NoRulesInside.class, "@Valid has nothing to check: Part has no rules"),
                Arguments.of(OnList.class, "OnListForm.getParts() has the type List<Part> with @Valid, but a form has only"),
                Arguments.of(NoRulesInList.class, "@Valid has nothing to check: Part has no rules"),
                Arguments.of(ForGroup.class, "nothing checks @NotBlank on ForGroupForm.name: it is for a group"),
                Arguments.of(WrongType.class, "a rule does not fit WrongTypeForm.number"),
                Arguments.of(WrongTypeInList.class, "a rule does not fit WrongTypeInListForm.numbers"),
                Arguments.of(NoText.class, "@NotBlank on NoTextForm.name needs a text for the user"),
                Arguments.of(NoTextInList.class, "@NotBlank on NoTextInListForm.names needs a text for the user"),
                Arguments.of(UnknownText.class, "@NotBlank on UnknownTextForm.name needs a text for the user"),
                Arguments.of(NoLabel.class, "the text of @NotBlank on NoLabelForm.name names the field"),
                Arguments.of(NoField.class, "the text of @AssertTrue on NoFieldForm.complete names the field"),
                Arguments.of(UnknownLabel.class, "no text file has the label no.such.key of UnknownLabelForm.name"));
    }

    @ParameterizedTest
    @MethodSource("mistakes")
    @DisplayName("should not start with a rule that is never checked or cannot be shown")
    void shouldStopStart_forMistake(Class<?> controller, String reason) {
        assertThatThrownBy(() -> new PageServletFixture(controller)).rootCause()
                .hasMessageContaining(controller.getSimpleName() + ".save").hasMessageContaining(reason);
    }

    // One mistake each.

    @Controller
    @PublicPage
    public static class OnParameter {
        @PostMapping("/mistake")
        public void save(@RequestParam @NotBlank String name, HttpServletResponse response) {
            // Only what it declares is looked at.
        }
    }

    @Controller
    @PublicPage
    public static class OnParameterList {
        @PostMapping("/mistake")
        public void save(@RequestParam List<@Size(max = 3) String> names, HttpServletResponse response) {
            // Only what it declares is looked at.
        }
    }

    @Controller
    @PublicPage
    public static class TwiceOnParameter {
        @PostMapping("/mistake")
        public void save(@RequestParam @Pattern(regexp = "a.*") @Pattern(regexp = ".*b") String name,
                         HttpServletResponse response) {
            // Only what it declares is looked at.
        }
    }

    @Controller
    @PublicPage
    public static class OnPathVariable {
        @PostMapping("/mistake/{number}")
        public void save(@PathVariable @Positive Integer number, HttpServletResponse response) {
            // Only what it declares is looked at.
        }
    }

    @Controller
    @PublicPage
    public static class OnMessages {
        @PostMapping("/mistake")
        public String save(@Valid PageMessages messages) {
            return "page";
        }
    }

    @Controller
    @PublicPage
    public static class OnFormItself {
        @PostMapping("/mistake")
        public void save(@NotNull @ModelAttribute Good.PlainForm form, HttpServletResponse response) {
            // Only what it declares is looked at.
        }
    }

    @Controller
    @PublicPage
    public static class SpringsOwn {
        @PostMapping("/mistake")
        public void save(@Validated @ModelAttribute Good.PlainForm form, HttpServletResponse response) {
            // Only what it declares is looked at.
        }
    }

    @Controller
    @PublicPage
    public static class NoRules {
        public record NoRulesForm(String name) {
            // Only what it declares is looked at.
        }

        @PostMapping("/mistake")
        public void save(@Valid @ModelAttribute NoRulesForm form, HttpServletResponse response) {
            // Only what it declares is looked at.
        }
    }

    @Controller
    @PublicPage
    public static class Forgotten {
        public record ForgottenForm(@NotBlank String name) {
            // Only what it declares is looked at.
        }

        @PostMapping("/mistake")
        public void save(@ModelAttribute ForgottenForm form, HttpServletResponse response) {
            // Only what it declares is looked at.
        }
    }

    @Controller
    @PublicPage
    public static class NoGetter {
        public record NoGetterForm(@NotBlank String name) {
            @AssertTrue
            public boolean complete() {
                return true;
            }
        }

        @PostMapping("/mistake")
        public void save(@Valid @ModelAttribute NoGetterForm form, HttpServletResponse response) {
            // Only what it declares is looked at.
        }
    }

    @Controller
    @PublicPage
    public static class NoPrimitive {
        public record NoPrimitiveForm(@NotBlank String name) {
            @AssertTrue
            public Boolean isComplete() {
                return true;
            }
        }

        @PostMapping("/mistake")
        public void save(@Valid @ModelAttribute NoPrimitiveForm form, HttpServletResponse response) {
            // Only what it declares is looked at.
        }
    }

    @Controller
    @PublicPage
    public static class NoRulesInside {
        public record NoRulesInsideForm(@NotBlank String name) {
            @Valid
            public Part getPart() {
                return new Part(name);
            }
        }

        public record Part(String name) {
            // Only what it declares is looked at.
        }

        @PostMapping("/mistake")
        public void save(@Valid @ModelAttribute NoRulesInsideForm form, HttpServletResponse response) {
            // Only what it declares is looked at.
        }
    }

    @Controller
    @PublicPage
    public static class OnList {
        public record OnListForm(@NotBlank String name) {
            @Valid
            public List<Good.Part> getParts() {
                return List.of();
            }
        }

        @PostMapping("/mistake")
        public void save(@Valid @ModelAttribute OnListForm form, HttpServletResponse response) {
            // Only what it declares is looked at.
        }
    }

    @Controller
    @PublicPage
    public static class NoRulesInList {
        public record NoRulesInListForm(@NotBlank String name) {
            public List<NoRulesInside.@Valid Part> getParts() {
                return List.of();
            }
        }

        @PostMapping("/mistake")
        public void save(@Valid @ModelAttribute NoRulesInListForm form, HttpServletResponse response) {
            // Only what it declares is looked at.
        }
    }

    @Controller
    @PublicPage
    public static class ForGroup {
        public record ForGroupForm(@NotBlank(groups = Deprecated.class) String name) {
            // Only what it declares is looked at.
        }

        @PostMapping("/mistake")
        public void save(@Valid @ModelAttribute ForGroupForm form, HttpServletResponse response) {
            // Only what it declares is looked at.
        }
    }

    @Controller
    @PublicPage
    public static class WrongType {
        public record WrongTypeForm(@Size(max = 3) Integer number) {
            // Only what it declares is looked at.
        }

        @PostMapping("/mistake")
        public void save(@Valid @ModelAttribute WrongTypeForm form, HttpServletResponse response) {
            // Only what it declares is looked at.
        }
    }

    @Controller
    @PublicPage
    public static class WrongTypeInList {
        public record WrongTypeInListForm(List<@NotBlank Integer> numbers) {
            // Only what it declares is looked at.
        }

        @PostMapping("/mistake")
        public void save(@Valid @ModelAttribute WrongTypeInListForm form, HttpServletResponse response) {
            // Only what it declares is looked at.
        }
    }

    @Controller
    @PublicPage
    public static class NoText {
        public record NoTextForm(@NotBlank String name) {
            // Only what it declares is looked at.
        }

        @PostMapping("/mistake")
        public String save(@Valid @ModelAttribute NoTextForm form, BindingResult problems, PageMessages messages) {
            return "page";
        }
    }

    @Controller
    @PublicPage
    public static class NoTextInList {
        public record NoTextInListForm(List<@NotBlank String> names) {
            // Only what it declares is looked at.
        }

        @PostMapping("/mistake")
        public String save(@Valid @ModelAttribute NoTextInListForm form, BindingResult problems, PageMessages messages) {
            return "page";
        }
    }

    @Controller
    @PublicPage
    public static class UnknownText {
        public record UnknownTextForm(@NotBlank(message = "no.such.key") String name) {
            // Only what it declares is looked at.
        }

        @PostMapping("/mistake")
        public String save(@Valid @ModelAttribute UnknownTextForm form, BindingResult problems, PageMessages messages) {
            return "page";
        }
    }

    @Controller
    @PublicPage
    public static class NoLabel {
        public record NoLabelForm(@NotBlank(message = "errors.required") String name) {
            // Only what it declares is looked at.
        }

        @PostMapping("/mistake")
        public String save(@Valid @ModelAttribute NoLabelForm form, BindingResult problems, PageMessages messages) {
            return "page";
        }
    }

    @Controller
    @PublicPage
    public static class NoField {
        public record NoFieldForm(String name) {
            @AssertTrue(message = "errors.required")
            public boolean isComplete() {
                return name != null;
            }
        }

        @PostMapping("/mistake")
        public String save(@Valid @ModelAttribute NoFieldForm form, BindingResult problems, PageMessages messages) {
            return "page";
        }
    }

    @Controller
    @PublicPage
    public static class UnknownLabel {
        public record UnknownLabelForm(@Label("no.such.key") String name) {
            // Only what it declares is looked at.
        }

        @PostMapping("/mistake")
        public void save(@ModelAttribute UnknownLabelForm form, HttpServletResponse response) {
            // Only what it declares is looked at.
        }
    }
}
