/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.form;

import java.io.File;
import java.util.List;
import java.util.Locale;

import io.github.carlos_emr.carlos.app.mvc.InvalidPageException;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import jakarta.servlet.http.HttpServletRequest;

import org.apache.logging.log4j.Level;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

@Tag("unit")
@DisplayName("Form binder")
class FormBinderUnitTest {

    @Nested
    @DisplayName("What a request can fill in")
    class Accepted {

        @Test
        @DisplayName("should fill in the marked fields through their setters")
        void shouldFillInField_whenMarked() {
            Visit visit = bind("reason", " FAKE reason ", "count", "3", "code", "a", "code", "b,c");

            assertThat(visit.reason).isEqualTo("[ FAKE reason ]");
            assertThat(visit.count).isEqualTo(3);
            assertThat(visit.code).containsExactly("a", "b,c");
        }

        @Test
        @DisplayName("should take the first letter of a name in either case")
        void shouldFillInField_forEitherCaseOfFirstLetter() {
            assertThat(bind("Reason", "FAKE").reason).isEqualTo("[FAKE]");
            assertThat(bind("REASON", "FAKE").reason).isNull();
        }

        @Test
        @DisplayName("should use the name of the setter where the value is stored under another name")
        void shouldFillInField_bySetterName() {
            assertThat(bind("brandName", "FAKE").bn).isEqualTo("FAKE");
            assertThat(bind("bn", "FAKE").bn).isNull();
        }

        @Test
        @DisplayName("should create the form object for its first value")
        void shouldCreateFormObject_forFirstValue() {
            Visit visit = bind("address.city", "FAKE City", "address.floor", "2");

            assertThat(visit.address.city).isEqualTo("FAKE City");
            assertThat(visit.address.floor).isEqualTo(2);
            assertThat(bind("reason", "FAKE").address).isNull();
        }

        @Test
        @DisplayName("should keep the form object the controller already has")
        void shouldKeepFormObject_whenPresent() {
            Visit visit = new Visit();
            Address existing = visit.fixed;

            FormBinder.bind(visit, request("fixed.city", "FAKE City"), Locale.ENGLISH);

            assertThat(visit.fixed).isSameAs(existing);
            assertThat(existing.city).isEqualTo("FAKE City");
        }

        @Test
        @DisplayName("should fail when there is neither a form object nor a way to store a new one")
        void shouldThrow_whenFormObjectIsMissing() {
            assertThatThrownBy(() -> FormBinder.bind(new NeverCreated(), request("reason.city", "FAKE City"), Locale.ENGLISH))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("getReason");
        }

        @Test
        @DisplayName("should fill in marked fields of a base class")
        void shouldFillInField_whenInherited() {
            assertThat(bind("base", "FAKE").getBase()).isEqualTo("FAKE");
        }

        @Test
        @DisplayName("should fill in marked fields and setters of a base class that is not public")
        void shouldFillInField_whenBaseClassIsHidden() {
            Shown shown = new Shown();

            FormBinder.bind(shown, request("field", "FAKE 1", "setter", "FAKE 2"), Locale.ENGLISH);

            assertThat(shown.field).isEqualTo("FAKE 1");
            assertThat(shown.stored).isEqualTo("FAKE 2");
        }

        @Test
        @DisplayName("should set the values in the order of their names")
        void shouldSetValues_byNameOrder() {
            assertThat(bind("second", "2", "first", "1").order).containsExactly("first", "second");
        }
    }

    @Nested
    @DisplayName("What a request cannot reach")
    class Refused {

        @ParameterizedTest
        @ValueSource(strings = {"secret", "class", "class.name", "address.class.name", "address", "address.owner.name",
                "address.owner", "address[0].city", "address['city']", "Address.city", "reason[]", "_reason", "!reason",
                "reason.bytes", "session.user", "#reason", "", "upload"})
        @DisplayName("should leave everything alone for a name that is not on the list")
        void shouldIgnoreName_whenNotOnTheList(String name) {
            Visit visit = bind(name, "FAKE");

            assertThat(visit).usingRecursiveComparison().isEqualTo(new Visit());
        }

        @Test
        @DisplayName("should not take a value from a header or an attribute")
        void shouldIgnoreHeader_withFieldName() {
            MockHttpServletRequest request = request();
            request.addHeader("reason", "FAKE");
            request.setAttribute("reason", "FAKE");
            Visit visit = new Visit();

            assertThat(FormBinder.bind(visit, request, Locale.ENGLISH)).isEmpty();

            assertThat(visit.reason).isNull();
        }

        @Test
        @DisplayName("should not touch the request when the controller takes no parameter")
        void shouldNotReadRequest_whenNothingIsMarked() {
            HttpServletRequest request = mock(HttpServletRequest.class);

            assertThat(FormBinder.bind(new Unmarked(), request, Locale.ENGLISH)).isEmpty();

            verifyNoInteractions(request);
        }
    }

    @Nested
    @DisplayName("Values that cannot be used")
    class Unusable {

        @Test
        @DisplayName("should report the name and leave the field as it was")
        void shouldReportName_whenTextIsUnreadable() {
            Visit visit = new Visit();
            visit.count = 7;

            List<String> unreadable = FormBinder.bind(visit,
                    request("count", "FAKE", "address.floor", "FAKE", "reason", "ok"), Locale.ENGLISH);

            assertThat(unreadable).containsExactly("address.floor", "count");
            assertThat(visit.count).isEqualTo(7);
            assertThat(visit.reason).isEqualTo("[ok]");
        }

        @Test
        @DisplayName("should go on when a setter throws, and log neither the text nor the message")
        void shouldContinue_whenSetterThrows() {
            try (LogCapture log = LogCapture.forLogger(FormBinder.class)) {
                Visit visit = bind("fragile", "FAKE-SECRET", "reason", "ok");

                assertThat(visit.reason).isEqualTo("[ok]");
                assertThat(log.events()).hasSize(1);
                assertThat(log.events().get(0).getLevel()).isEqualTo(Level.WARN);
                assertThat(log.events().get(0).getMessage().getFormattedMessage())
                        .contains("setFragile", "IllegalArgumentException").doesNotContain("FAKE-SECRET");
                assertThat(log.events().get(0).getThrown()).isNull();
            }
        }

        @Test
        @DisplayName("should not hide an error of the virtual machine")
        void shouldPassOnError_fromSetter() {
            assertThatThrownBy(() -> bind("broken", "FAKE")).isInstanceOf(StackOverflowError.class);
        }

        @Test
        @DisplayName("should not go on when a setter says that the user may not do this")
        void shouldPassOnRefusal_fromSetter() {
            assertThatThrownBy(() -> bind("guarded", "FAKE")).isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_fake)");
        }

        @ParameterizedTest
        @ValueSource(classes = {FailingGetter.class, FailingStore.class, FailingConstructor.class})
        @DisplayName("should not go on without the form object, nor blame the setter of a value for it")
        void shouldPassOnFailure_ofFormObject(Class<?> type) throws Exception {
            Object controller = type.getConstructor().newInstance();
            try (LogCapture log = LogCapture.forLogger(FormBinder.class)) {
                assertThatThrownBy(() -> FormBinder.bind(controller, request("address.city", "FAKE City"), Locale.ENGLISH))
                        .extracting(NestedExceptionUtils::getMostSpecificCause, as(InstanceOfAssertFactories.THROWABLE))
                        .isExactlyInstanceOf(IllegalArgumentException.class).hasMessage("FAKE");

                assertThat(log.events()).isEmpty();
            }
        }
    }

    @Nested
    @DisplayName("Mistakes found at start")
    class Mistakes {

        @ParameterizedTest
        @ValueSource(classes = {NoSetter.class, FileField.class, ListField.class, LibraryObject.class,
                NoConstructor.class, TwoSetters.class})
        @DisplayName("should refuse a mark a request cannot fill in")
        void shouldRefuseMark_whenNotFillable(Class<?> controller) {
            assertThatThrownBy(() -> FormShape.of(controller)).isInstanceOf(InvalidPageException.class)
                    .hasMessageContaining(controller.getName());
        }

        @Test
        @DisplayName("should not fill in a value that all requests share")
        void shouldRefuseMark_onStaticSetter() {
            assertThatThrownBy(() -> FormShape.of(SharedSetter.class)).isInstanceOf(InvalidPageException.class)
                    .hasMessageContaining("setReason");
            assertThatThrownBy(() -> FormShape.of(SharedField.class)).isInstanceOf(InvalidPageException.class)
                    .hasMessageContaining("reason");
        }

        @Test
        @DisplayName("should store a new form object through the setter of its own type")
        void shouldChooseSetter_byTypeOfFormObject() {
            OverloadedStore controller = new OverloadedStore();

            FormBinder.bind(controller, request("address.city", "FAKE City"), Locale.ENGLISH);

            assertThat(controller.address.city).isEqualTo("FAKE City");
        }

        @Test
        @DisplayName("should pass over a method that is only called set")
        void shouldIgnoreMethod_withoutPropertyName() {
            assertThat(FormShape.of(PlainSet.class).names()).containsOnlyKeys("reason", "Reason");
        }

        @Test
        @DisplayName("should list the accepted names with their types")
        void shouldListNames_forWholeClass() {
            assertThat(FormShape.of(Visit.class).names()).containsEntry("reason", String.class)
                    .containsEntry("Reason", String.class).containsEntry("address.floor", Integer.class)
                    .containsEntry("brandName", String.class)
                    .doesNotContainKeys("secret", "address", "address.owner", "upload", "bn");
        }
    }

    private static Visit bind(String... namesAndTexts) {
        Visit visit = new Visit();
        FormBinder.bind(visit, request(namesAndTexts), Locale.ENGLISH);
        return visit;
    }

    private static MockHttpServletRequest request(String... namesAndTexts) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        for (int i = 0; i < namesAndTexts.length; i += 2) {
            request.addParameter(namesAndTexts[i], namesAndTexts[i + 1]);
        }
        return request;
    }

    public static class Base {
        @FormField
        private String base;

        public String getBase() {
            return base;
        }

        public void setBase(String base) {
            this.base = base;
        }
    }

    abstract static class Hidden {
        @FormField
        String field;
        String stored;

        public void setField(String field) {
            this.field = field;
        }

        public void setSetter(@FormField String value) {
            this.stored = value;
        }
    }

    public static class Shown extends Hidden {
    }

    public static class Visit extends Base {
        @FormField
        private String reason;
        @FormField
        private int count;
        @FormField
        private String[] code;
        @FormField
        private Address address;
        @FormField
        private final Address fixed = new Address();
        @FormField
        private String fragile;
        @FormField
        private String broken;
        @FormField
        private String guarded;
        @FormField
        private String first;
        @FormField
        private String second;
        private String bn;
        private String secret;
        private File upload;
        private final List<String> order = new java.util.ArrayList<>();

        public void setReason(String reason) {
            this.reason = "[" + reason + "]";
        }

        public void setCount(int count) {
            this.count = count;
        }

        public void setCode(String[] code) {
            this.code = code;
        }

        public Address getAddress() {
            return address;
        }

        public void setAddress(Address address) {
            this.address = address;
        }

        public Address getFixed() {
            return fixed;
        }

        public void setFragile(String fragile) {
            throw new IllegalArgumentException("cannot store " + fragile);
        }

        public void setBroken(String broken) {
            throw new StackOverflowError();
        }

        public void setGuarded(String guarded) {
            throw new SecurityException("missing required sec object (_fake)");
        }

        public void setFirst(String first) {
            order.add("first");
        }

        public void setSecond(String second) {
            order.add("second");
        }

        public void setBrandName(@FormField String brandName) {
            this.bn = brandName;
        }

        public void setSecret(String secret) {
            this.secret = secret;
        }

        public void setUpload(File upload) {
            this.upload = upload;
        }
    }

    public static class Address {
        private String city;
        private Integer floor;
        private Address owner;

        public void setCity(String city) {
            this.city = city;
        }

        public void setFloor(Integer floor) {
            this.floor = floor;
        }

        public Address getOwner() {
            return owner;
        }

        public void setOwner(Address owner) {
            this.owner = owner;
        }
    }

    /** Cannot say whether it has a form object. */
    public static class FailingGetter {
        @FormField
        private Address address;

        public Address getAddress() {
            throw new IllegalArgumentException("FAKE");
        }

        public void setAddress(Address address) {
            this.address = address;
        }
    }

    /** Does not take the new form object. */
    public static class FailingStore {
        @FormField
        private Address address;

        public Address getAddress() {
            return address;
        }

        public void setAddress(Address address) {
            throw new IllegalArgumentException("FAKE");
        }
    }

    /** Cannot be made. */
    public static class Unmade {
        public Unmade() {
            throw new IllegalArgumentException("FAKE");
        }

        public void setCity(String city) {
            // Never called.
        }
    }

    public static class FailingConstructor {
        @FormField
        private Unmade address;

        public Unmade getAddress() {
            return address;
        }

        public void setAddress(Unmade address) {
            this.address = address;
        }
    }

    public static class Unmarked {
        private String reason;

        public void setReason(String reason) {
            this.reason = reason;
        }
    }

    public static class NoSetter {
        @FormField
        private String reason;
    }

    public static class FileField {
        @FormField
        private File reason;

        public void setReason(File reason) {
            this.reason = reason;
        }
    }

    public static class ListField {
        @FormField
        private List<String> reason;

        public void setReason(List<String> reason) {
            this.reason = reason;
        }
    }

    public static class LibraryObject {
        @FormField
        private Thread reason;

        public Thread getReason() {
            return reason;
        }

        public void setReason(Thread reason) {
            this.reason = reason;
        }
    }

    public static class Unbuildable {
        Unbuildable(String city) {
        }

        public void setCity(String city) {
            // only its presence matters
        }
    }

    public static class NoConstructor {
        @FormField
        private Unbuildable reason;

        public Unbuildable getReason() {
            return reason;
        }

        public void setReason(Unbuildable reason) {
            this.reason = reason;
        }
    }

    public static class NeverCreated {
        @FormField
        private Address reason;

        public Address getReason() {
            return reason;
        }
    }

    public static class SharedSetter {
        private static String reason;

        public static void setReason(@FormField String value) {
            reason = value;
        }
    }

    public static class SharedField {
        @FormField
        private static String reason;

        public static void setReason(String value) {
            reason = value;
        }
    }

    public static class OverloadedStore {
        @FormField
        private Address address;

        public Address getAddress() {
            return address;
        }

        public void setAddress(String text) {
            throw new IllegalStateException("not the setter of the form object");
        }

        public void setAddress(Address address) {
            this.address = address;
        }

        public void setAddress(Object address) {
            throw new IllegalStateException("not the setter of the form object");
        }
    }

    public static class PlainSet {
        @FormField
        private String reason;

        public void set(String value) {
            throw new IllegalStateException();
        }

        public void setReason(String reason) {
            this.reason = reason;
        }
    }

    public static class TwoSetters {
        @FormField
        private String reason;

        public void setReason(String reason) {
            this.reason = reason;
        }

        public void setReason(int reason) {
            this.reason = String.valueOf(reason);
        }
    }
}
