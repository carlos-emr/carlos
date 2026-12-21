/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.ObjectStreamClass;
import java.io.ObjectStreamField;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

@Tag("unit")
@Tag("encounter")
class EncounterPatientContextUnitTest {
    @ParameterizedTest
    @MethodSource("validPatients")
    void shouldResolveCanonicalPositiveDatabaseId(String name, String value, String expected) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter(name, value);
        assertThat(EncounterPatientContext.requireDemographicNo(request)).isEqualTo(expected);
    }

    static Stream<Arguments> validPatients() {
        return Stream.of("demographicNo", "demographic_no").flatMap(name -> Stream.of(
                Arguments.of(name, "1", "1"), Arguments.of(name, "123", "123"),
                Arguments.of(name, "0000000123", "123"),
                Arguments.of(name, "2147483647", "2147483647")));
    }

    @Test
    void shouldAcceptRepeatedEquivalentValuesAcrossBothAliases() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("demographicNo", "123", "00123", "123");
        request.setParameter("demographic_no", "0123", "123");
        assertThat(EncounterPatientContext.requireDemographicNo(request)).isEqualTo("123");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"0", "000", "-1", "+1", " 1", "1 ", "1\n", "1.0", "1e2",
            "abc", "1,2", "2147483648", "9999999999", "10000000000", "١", "１"})
    void shouldRejectInvalidValuesEvenWhenAnotherValueIsValid(String invalid) {
        for (String alias : new String[]{"demographicNo", "demographic_no"}) {
            MockHttpServletRequest request = new MockHttpServletRequest();
            request.setParameter(alias, new String[]{"123", invalid});
            assertThatIllegalArgumentException()
                    .as("alias %s, invalid value <%s>", alias, invalid)
                    .isThrownBy(() -> EncounterPatientContext.requireDemographicNo(request));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"demographicNo", "demographic_no"})
    void shouldRejectConflictingRepeatedValues(String alias) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter(alias, "123", "456");
        assertThatIllegalArgumentException().isThrownBy(() -> EncounterPatientContext.requireDemographicNo(request));
    }

    @Test
    void shouldRejectConflictingAliases() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("demographicNo", "123");
        request.setParameter("demographic_no", "456");
        assertThatIllegalArgumentException().isThrownBy(() -> EncounterPatientContext.requireDemographicNo(request));
    }

    @Test
    void shouldRejectMissingIdentityDespiteRequestAndSessionChartState() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        EctSessionBean lastChart = new EctSessionBean();
        lastChart.demographicNo = "456";
        request.getSession().setAttribute("EctSessionBean", lastChart);
        request.getSession().setAttribute("eChartID", "456");
        request.setAttribute("demographicNo", "123");
        assertThatIllegalArgumentException().isThrownBy(() -> EncounterPatientContext.requireDemographicNo(request));
    }

    @Test
    void shouldPreferExplicitRequestOverStaleSessionState() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.getSession().setAttribute("eChartID", "456");
        request.setParameter("demographic_no", "123");
        assertThat(EncounterPatientContext.requireDemographicNo(request)).isEqualTo("123");
        assertThat(request.getSession().getAttribute("eChartID")).isEqualTo("456");
    }

    @Test
    void shouldRetainIndependentSnapshotsAfterOriginalAndReturnedBeansAreMutated() {
        MockHttpServletRequest entry = new MockHttpServletRequest();
        EctSessionBean a = metadata("101", "A", "9001");
        EctSessionBean b = metadata("202", "B", "9002");
        EncounterPatientContext.rememberEncounter(entry, a);
        EncounterPatientContext.rememberEncounter(entry, b);
        assertThat(entry.getAttribute("EctSessionBean")).isSameAs(b);
        overwriteMetadata(a);
        overwriteMetadata(b);

        MockHttpServletRequest read = new MockHttpServletRequest();
        read.setSession(entry.getSession());
        EctSessionBean firstA = EncounterPatientContext.findEncounter(read, "000101");
        EctSessionBean firstB = EncounterPatientContext.findEncounter(read, "202");
        assertMetadata(firstA, "101", "A", "9001");
        assertMetadata(firstB, "202", "B", "9002");
        assertThat(firstA).isNotSameAs(a).isNotSameAs(firstB);
        assertThat(firstB).isNotSameAs(b);
        overwriteMetadata(firstA);
        overwriteMetadata(firstB);

        EctSessionBean nextA = EncounterPatientContext.findEncounter(read, "101");
        EctSessionBean nextB = EncounterPatientContext.findEncounter(read, "000202");
        assertMetadata(nextA, "101", "A", "9001");
        assertMetadata(nextB, "202", "B", "9002");
        assertThat(nextA).isNotSameAs(firstA);
        assertThat(nextB).isNotSameAs(firstB);
    }

    @Test
    void shouldRetainSourceAndIndependentTemplates_whenEntryAndRestoredListsChange() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        EctSessionBean first = metadata("101", "A", "9001");
        first.source = "messenger";
        first.templateNames = new java.util.ArrayList<>(java.util.List.of("A template", "Shared template"));
        EctSessionBean second = metadata("202", "B", "9002");
        second.source = "encounter";
        second.templateNames = new java.util.ArrayList<>(java.util.List.of("B template"));
        EncounterPatientContext.rememberEncounter(request, first);
        EncounterPatientContext.rememberEncounter(request, second);

        first.source = "encounter";
        first.templateNames.clear();
        second.templateNames.add("Later template");
        EctSessionBean restored = EncounterPatientContext.findEncounter(request, "101");
        assertThat(restored.source).isEqualTo("messenger");
        assertThat(restored.templateNames).containsExactly("A template", "Shared template");
        restored.source = "changed";
        restored.templateNames.add("Request-only template");

        EctSessionBean next = EncounterPatientContext.findEncounter(request, "101");
        assertThat(next.source).isEqualTo("messenger");
        assertThat(next.templateNames).containsExactly("A template", "Shared template");
        EctSessionBean otherPatient = EncounterPatientContext.findEncounter(request, "202");
        assertThat(otherPatient.source).isEqualTo("encounter");
        assertThat(otherPatient.templateNames).containsExactly("B template");
    }

    @Test
    void shouldRestoreMutableEmptyTemplates_whenEntryHasNoTemplateList() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        EctSessionBean entry = metadata("101", "A", "9001");
        entry.source = null;
        entry.templateNames = null;
        EncounterPatientContext.rememberEncounter(request, entry);

        EctSessionBean restored = EncounterPatientContext.findEncounter(request, "101");
        assertThat(restored.source).isNull();
        assertThat(restored.templateNames).isEmpty();
        restored.templateNames.add("Request-only template");
        assertThat(EncounterPatientContext.findEncounter(request, "101").templateNames).isEmpty();
    }

    @Test
    void shouldRestoreLegacySerializedEncounter_whenTemplateComponentWasNotPresent() throws Exception {
        // Generated with the exact twelve-String SavedEncounter record at 53ba0564a62^.
        // Unlike a current round trip, these bytes contain neither source nor templateNames.
        Object restored;
        try (InputStream fixture = getClass().getResourceAsStream("/encounter/saved-encounter-before-templates.ser")) {
            assertThat(fixture).as("pre-upgrade encounter session fixture").isNotNull();
            try (ObjectInputStream input = new ObjectInputStream(fixture) {
                @Override
                protected ObjectStreamClass readClassDescriptor() throws IOException, ClassNotFoundException {
                    ObjectStreamClass descriptor = super.readClassDescriptor();
                    if (descriptor.getName().endsWith("EncounterPatientContext$SavedEncounter")) {
                        assertThat(descriptor.getFields()).extracting(ObjectStreamField::getName)
                                .hasSize(12).doesNotContain("source", "templateNames");
                    }
                    return descriptor;
                }
            }) {
                restored = input.readObject();
            }
        }
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.getSession().setAttribute(EncounterPatientContext.class.getName() + ".101", restored);

        EctSessionBean first = EncounterPatientContext.findEncounter(request, "101");
        assertMetadata(first, "101", "A", "9001");
        assertThat(first.source).isNull();
        assertThat(first.templateNames).isEmpty();
        first.templateNames.add("Request-only template");
        EctSessionBean next = EncounterPatientContext.findEncounter(request, "101");
        assertMetadata(next, "101", "A", "9001");
        assertThat(next.templateNames).isEmpty();
        assertThat(next.templateNames).isNotSameAs(first.templateNames);
    }

    @Test
    void shouldKeepIndependentTemplateCopies_afterCurrentSessionSnapshotSerialization() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        EctSessionBean entry = metadata("101", "A", "9001");
        entry.source = "messenger";
        entry.templateNames = new java.util.ArrayList<>(java.util.List.of("A template", "Shared template"));
        EncounterPatientContext.rememberEncounter(request, entry);
        String key = EncounterPatientContext.class.getName() + ".101";
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream output = new ObjectOutputStream(bytes)) {
            output.writeObject(request.getSession().getAttribute(key));
        }
        try (ObjectInputStream input = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            request.getSession().setAttribute(key, input.readObject());
        }
        entry.templateNames.clear();
        EctSessionBean first = EncounterPatientContext.findEncounter(request, "101");
        assertMetadata(first, "101", "A", "9001");
        assertThat(first.source).isEqualTo("messenger");
        assertThat(first.templateNames).containsExactly("A template", "Shared template");
        first.templateNames.clear();

        EctSessionBean next = EncounterPatientContext.findEncounter(request, "101");
        assertThat(next.templateNames).containsExactly("A template", "Shared template")
                .isNotSameAs(first.templateNames);
    }

    @Test
    void shouldRefreshOnlyTheRememberedPatientWithoutChangingPriorRequestCopies() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        EncounterPatientContext.rememberEncounter(request, metadata("00101", "A", "9001"));
        EncounterPatientContext.rememberEncounter(request, metadata("202", "B", "9002"));
        EctSessionBean olderA = EncounterPatientContext.findEncounter(request, "101");
        EncounterPatientContext.rememberEncounter(request, metadata("101", "Updated A", "9003"));
        assertMetadata(EncounterPatientContext.findEncounter(request, "101"), "101", "Updated A", "9003");
        assertMetadata(EncounterPatientContext.findEncounter(request, "202"), "202", "B", "9002");
        assertMetadata(olderA, "101", "A", "9001");
    }

    @Test
    void shouldReturnNullForUnrememberedPatientDespiteOtherCachedAndGlobalPatients() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        EctSessionBean b = metadata("202", "B", "9002");
        EncounterPatientContext.rememberEncounter(request, b);
        request.getSession().setAttribute("EctSessionBean", b);
        request.getSession().setAttribute("eChartID", "202");
        assertThat(EncounterPatientContext.findEncounter(request, "101")).isNull();
        assertMetadata(EncounterPatientContext.findEncounter(request, "202"), "202", "B", "9002");
    }

    @Test
    void shouldFallBackToLoggedInIdentity_whenEncounterMetadataWasEvicted() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        EctSessionBean original = metadata("101", "A", "9001");
        EncounterPatientContext.rememberEncounter(request, original);
        EctSessionBean requestCopy = EncounterPatientContext.findEncounter(request, "101");
        // Clinical editor state has a separate lifetime from disposable encounter metadata.
        Object unsavedEditor = new Object();
        request.getSession().setAttribute("caseManagementEntryForm101", unsavedEditor);
        int cacheEntries = io.github.carlos_emr.carlos.utility.BoundedSessionAttributes.MAX_ENTRIES;
        for (int patient = 1000; patient < 1000 + cacheEntries; patient++) {
            EncounterPatientContext.rememberEncounter(request,
                    metadata(Integer.toString(patient), "Other", "9999"));
        }

        EctSessionBean restored = EncounterPatientContext.entryOrLoggedIn(request, loggedIn("999998"), "101");

        assertThat(EncounterPatientContext.findEncounter(request, "101")).isNull();
        assertThat(EncounterPatientContext.entryProvider(request, loggedIn("999998"), "101"))
                .isEqualTo("999998");
        assertThat(restored.demographicNo).isEqualTo("101");
        assertThat(restored.providerNo).isEqualTo("999998");
        assertThat(restored.curProviderNo).isEqualTo("999998");
        assertThat(restored.appointmentNo).isNull();
        assertThat(restored.reason).isNull();
        assertThat(restored.templateNames).isNullOrEmpty();
        assertMetadata(requestCopy, "101", "A", "9001");
        String latestPatient = Integer.toString(1000 + cacheEntries - 1);
        assertMetadata(EncounterPatientContext.findEncounter(request, latestPatient), latestPatient, "Other", "9999");
        assertThat(request.getSession().getAttribute("caseManagementEntryForm101")).isSameAs(unsavedEditor);
    }

    @Test
    void shouldForgetOnlyAAndRetainBAndUnrelatedSessionState() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        EncounterPatientContext.rememberEncounter(request, metadata("101", "A", "9001"));
        EctSessionBean b = metadata("202", "B", "9002");
        EncounterPatientContext.rememberEncounter(request, b);
        request.getSession().setAttribute("EctSessionBean", b);
        request.getSession().setAttribute("login", "retained");
        EncounterPatientContext.forgetEncounter(request, "303");
        assertMetadata(EncounterPatientContext.findEncounter(request, "101"), "101", "A", "9001");
        EncounterPatientContext.forgetEncounter(request, "000101");
        EncounterPatientContext.forgetEncounter(request, "101");
        assertThat(EncounterPatientContext.findEncounter(request, "101")).isNull();
        assertMetadata(EncounterPatientContext.findEncounter(request, "202"), "202", "B", "9002");
        assertThat(request.getSession().getAttribute("EctSessionBean")).isSameAs(b);
        assertThat(request.getSession().getAttribute("login")).isEqualTo("retained");
    }

    @Test
    void shouldReadAndForgetWithoutCreatingASession() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        assertThat(request.getSession(false)).isNull();
        assertThat(EncounterPatientContext.findEncounter(request, "101")).isNull();
        assertThat(request.getSession(false)).isNull();
        EncounterPatientContext.forgetEncounter(request, "101");
        assertThat(request.getSession(false)).isNull();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"0", "-1", "abc", "2147483648"})
    void shouldRejectInvalidCachePatientWithoutCreatingASession(String invalid) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        assertThatIllegalArgumentException().isThrownBy(() -> EncounterPatientContext.findEncounter(request, invalid));
        assertThatIllegalArgumentException().isThrownBy(() -> EncounterPatientContext.forgetEncounter(request, invalid));
        EctSessionBean bean = metadata(invalid, "Invalid", "9001");
        assertThatIllegalArgumentException().isThrownBy(() -> EncounterPatientContext.rememberEncounter(request, bean));
        assertThat(request.getSession(false)).isNull();
    }

    @Test
    void shouldReturnOwnEntryCopy_whenThisPatientsChartWasEntered() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        EctSessionBean aEntry = metadata("123", "A", "700");
        EncounterPatientContext.rememberEncounter(request, aEntry);
        request.getSession().setAttribute("EctSessionBean", metadata("456", "B", "800"));

        EctSessionBean entry = EncounterPatientContext.entryOrLoggedIn(request, loggedIn("999998"), "00123");

        assertMetadata(entry, "123", "A", "700");
        assertThat(entry).isNotSameAs(aEntry);
        overwriteMetadata(entry);
        assertMetadata(EncounterPatientContext.findEncounter(request, "123"), "123", "A", "700");
    }

    @Test
    void shouldUseLoggedInIdentity_whenOnlyAnotherChartWasEntered() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        EncounterPatientContext.rememberEncounter(request, metadata("456", "B", "800"));
        request.getSession().setAttribute("userfirstname", "Casey");
        request.getSession().setAttribute("userlastname", "Clinician");

        EctSessionBean entry = EncounterPatientContext.entryOrLoggedIn(request, loggedIn("999998"), "123");

        assertThat(entry.demographicNo).isEqualTo("123");
        assertThat(entry.providerNo).isEqualTo("999998");
        assertThat(entry.curProviderNo).isEqualTo("999998");
        assertThat(entry.userName).isEqualTo("Casey Clinician");
        assertThat(entry.appointmentNo).isNull();
        assertThat(entry.reason).isNull();
        assertThat(entry.appointmentDate).matches("[0-9]{4}-[0-9]{2}-[0-9]{2}");
        assertThat(entry.currentDate).isNotNull();
    }

    @Test
    void shouldGiveEachChartItsOwnEntryProvider_whenAnotherChartWasEnteredLast() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        EncounterPatientContext.rememberEncounter(request, metadata("123", "A", "700"));
        // Chart B entered last in another window: the login-wide bean is B's.
        EctSessionBean b = metadata("456", "B", "800");
        EncounterPatientContext.rememberEncounter(request, b);
        request.getSession().setAttribute("EctSessionBean", b);

        assertThat(EncounterPatientContext.entryProvider(request, loggedIn("999998"), "123")).isEqualTo("A provider");
        assertThat(EncounterPatientContext.entryProvider(request, loggedIn("999998"), "456")).isEqualTo("B provider");
        // A chart this login has not entered, or no chart at all: the logged-in provider.
        assertThat(EncounterPatientContext.entryProvider(request, loggedIn("999998"), "789")).isEqualTo("999998");
        assertThat(EncounterPatientContext.entryProvider(request, loggedIn("999998"), null)).isEqualTo("999998");
    }

    @Test
    void shouldUseTheLoggedInProvider_whenTheChartsEntryNamesNone() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        EctSessionBean entry = metadata("123", "A", "700");
        entry.providerNo = "";
        EncounterPatientContext.rememberEncounter(request, entry);

        assertThat(EncounterPatientContext.entryProvider(request, loggedIn("999998"), "123")).isEqualTo("999998");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "abc"})
    void shouldRejectInvalidPatient_forEntryLookup(String invalid) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        assertThatIllegalArgumentException()
                .isThrownBy(() -> EncounterPatientContext.entryOrLoggedIn(request, loggedIn("999998"), invalid));
    }

    private static io.github.carlos_emr.carlos.utility.LoggedInInfo loggedIn(String providerNo) {
        io.github.carlos_emr.carlos.utility.LoggedInInfo login = org.mockito.Mockito.mock(
                io.github.carlos_emr.carlos.utility.LoggedInInfo.class);
        org.mockito.Mockito.when(login.getLoggedInProviderNo()).thenReturn(providerNo);
        return login;
    }

    private static EctSessionBean metadata(String patient, String name, String appointment) {
        EctSessionBean bean = new EctSessionBean();
        bean.demographicNo = patient;
        bean.providerNo = name + " provider";
        bean.curProviderNo = name + " current provider";
        bean.userName = name + " user";
        bean.appointmentNo = appointment;
        bean.appointmentDate = name + " date";
        bean.startTime = name + " time";
        bean.encType = name + " visit";
        bean.reason = name + " reason";
        bean.patientFirstName = name + " first";
        bean.patientLastName = name + " last";
        bean.status = name + " status";
        return bean;
    }

    private static void assertMetadata(EctSessionBean bean, String patient, String name, String appointment) {
        assertThat(bean).isNotNull();
        assertThat(bean.demographicNo).isEqualTo(patient);
        assertThat(bean.providerNo).isEqualTo(name + " provider");
        assertThat(bean.curProviderNo).isEqualTo(name + " current provider");
        assertThat(bean.userName).isEqualTo(name + " user");
        assertThat(bean.appointmentNo).isEqualTo(appointment);
        assertThat(bean.appointmentDate).isEqualTo(name + " date");
        assertThat(bean.startTime).isEqualTo(name + " time");
        assertThat(bean.encType).isEqualTo(name + " visit");
        assertThat(bean.reason).isEqualTo(name + " reason");
        assertThat(bean.patientFirstName).isEqualTo(name + " first");
        assertThat(bean.patientLastName).isEqualTo(name + " last");
        assertThat(bean.status).isEqualTo(name + " status");
    }

    private static void overwriteMetadata(EctSessionBean bean) {
        bean.demographicNo = "999";
        bean.providerNo = "changed";
        bean.curProviderNo = "changed";
        bean.userName = "changed";
        bean.appointmentNo = "9999";
        bean.appointmentDate = "changed";
        bean.startTime = "changed";
        bean.encType = "changed";
        bean.reason = "changed";
        bean.patientFirstName = "changed";
        bean.patientLastName = "changed";
        bean.status = "changed";
    }
}
