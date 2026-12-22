/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.operation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mockito;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AssignableTypeFilter;

@Tag("unit")
@DisplayName("Operation catalogue")
class DefaultOperationCatalogueTest {
    private final OperationFixture fixture = new OperationFixture();
    private final PropertyDao table = mock(PropertyDao.class);
    private final SiteSettings settings = new SiteSettings(_ -> null, table, mock(UserPropertyDAO.class));
    private final List<FormOperation> beans = beans();
    private final DefaultOperationCatalogue catalogue = new DefaultOperationCatalogue(beans, fixture.security, settings);

    /** Every operation bean that Spring would find, with mocked collaborators. */
    private List<FormOperation> beans() {
        var scanner = new ClassPathScanningCandidateComponentProvider(true);
        scanner.addIncludeFilter(new AssignableTypeFilter(FormOperation.class));
        var found = new ArrayList<FormOperation>();
        for (var candidate : scanner.findCandidateComponents(ClinicalOperation.class.getPackageName())) {
            try {
                var type = Class.forName(candidate.getBeanClassName());
                if (!FormOperation.class.isAssignableFrom(type) || type.isRecord() || java.lang.reflect.Modifier.isAbstract(type.getModifiers())) continue;
                Constructor<?> constructor = type.getDeclaredConstructors()[0];
                constructor.setAccessible(true);
                var collaborators = java.util.Arrays.stream(constructor.getParameterTypes())
                        .map(parameter -> parameter == SiteSettings.class ? settings : Mockito.mock(parameter)).toArray();
                found.add((FormOperation) constructor.newInstance(collaborators));
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException(failure);
            }
        }
        return found;
    }

    @Test
    void shouldOfferExactlyTheDeclaredOperations_toPackages() {
        var declared = DeclaredOperations.catalogue();

        assertThat(catalogue.ids()).isEqualTo(declared.ids()).isNotEmpty();
        for (var id : catalogue.ids()) {
            var running = catalogue.find(id).orElseThrow();
            var known = declared.find(id).orElseThrow();
            assertThat(id).matches("[a-z][A-Za-z]*(\\.[a-zA-Z]+)+@[1-9]");
            assertThat(running.input()).isEqualTo(known.input());
            assertThat(running.output()).isEqualTo(known.output()).isNotEmpty();
            assertThat(running.privileges()).isEqualTo(known.privileges());
            assertThat(running.privileges("_billing")).isEqualTo(known.privileges("_billing"));
            assertThatThrownBy(() -> known.execute(fixture.reading(), Map.of())).isInstanceOf(UnsupportedOperationException.class);
        }
        assertThat(catalogue.find("nothing@1")).isEmpty();
    }

    /** The closed list of what only serves the open form. Everything else reaches into other forms or parts of the chart and keeps its own right. */
    @Test
    void shouldAskForTheRightOfTheForm_inTheseEntriesOnly() {
        assertThat(catalogue.ids().stream().filter(id -> !catalogue.find(id).orElseThrow().privileges("_billing").equals(catalogue.find(id).orElseThrow().privileges())))
                .containsExactlyInAnyOrder("code.search@1", "directory.provider@1", "directory.specialist@1", "directory.letterhead@1", "preset.answers@1");
        assertThat(Links.TARGETS.entrySet().stream().filter(link -> !link.getValue().needs("_billing").equals(link.getValue().needs())).map(Map.Entry::getKey))
                .containsExactlyInAnyOrder("form.history", "form.view");
    }

    @ParameterizedTest
    @CsvSource({"_billing, _billing, true, false", "_billing, _form, false, false", "_form, _form, true, true", "_form, _billing, false, true"})
    void shouldOfferHistoryOfTheForm_toThoseWhoMayOpenIt(String held, String opens, boolean history, boolean otherForm) {
        fixture.allowOnly(held);
        for (var target : List.of("form.history", "form.view")) assertThat(catalogue.url(target, Map.of(), fixture.reading(opens)).isPresent()).as(target).isEqualTo(history);
        assertThat(catalogue.url("form", Map.of("name", "other"), fixture.reading(opens)).isPresent()).isEqualTo(otherForm);
    }

    @Test
    void shouldNameInputs_thatPackagesCanWrite() {
        var name = Pattern.compile("[A-Za-z][A-Za-z0-9_-]{0,127}(\\.\\*)?");
        catalogue.ids().stream().map(id -> catalogue.find(id).orElseThrow()).forEach(operation -> {
            assertThat(operation.input().keySet()).as(operation.id()).allMatch(input -> name.matcher(input).matches());
            assertThat(operation.output().keySet()).as(operation.id()).allMatch(output -> name.matcher(output).matches());
            assertThat(operation.kind() == FormOperation.Kind.LOOKUP || !operation.privileges().isEmpty()).as(operation.id()).isTrue();
        });
    }

    @Test
    void shouldRefuseToStart_whenOperationsAreRepeatedOrMissing() {
        var repeated = new ArrayList<>(beans);
        repeated.add(beans.getFirst());

        assertThatThrownBy(() -> new DefaultOperationCatalogue(repeated, fixture.security, settings)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new DefaultOperationCatalogue(beans.subList(1, beans.size()), fixture.security, settings))
                .isInstanceOf(IllegalStateException.class);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "encounter|/encounter/IncomingEncounter?demographicNo=4711&appointmentNo=55",
            "consultation.new|/encounter/oscarConsultationRequest/ViewConsultationFormRequest?de=4711&teamVar=&appNo=55",
            "measurement.history|/encounter/oscarMeasurements/SetupHistoryIndex?demographicNo=4711",
            "medication.list|/rx/choosePatient?providerNo=101&demographicNo=4711",
            "prevention.list|/prevention/ViewPreventionIndex?demographic_no=4711",
            "lab.results|/lab/ViewCumulativeLabValues?demographic_no=4711",
            "careTeam|/demographic/ViewManageHealthCareTeam?demographicNo=4711&view=detached",
            "prevention.planner|/decision/annualreview/annualreviewplanner?demographic_no=4711&formId=9&provNo=101",
            "form.view|/form/native?form=example&source=example&demographic_no=4711&formId=9&view=history",
            "form.history|/form/nativeHistory?form=example&demographic_no=4711"})
    void shouldBuildAddress_forPatientOfTheForm(String target, String address) {
        assertThat(catalogue.link(target)).isNotNull();
        assertThat(catalogue.url(target, Map.of(), fixture.saved())).contains(address);
    }

    @Test
    void shouldEncodeParameters_ofLinks() {
        assertThat(catalogue.link("form").get("name")).isEqualTo(new FormOperation.Port(ValueType.TEXT, true, true));
        assertThat(catalogue.url("form", Map.of("name", "Growth 0-36&x=1", "record", "12"), fixture.reading()))
                .contains("/form/forwardname?form_link=Growth+0-36%26x%3D1&demographic_no=4711&formId=12");
        assertThat(catalogue.url("measurement.history", Map.of("type", "A/B C"), fixture.reading()))
                .contains("/encounter/oscarMeasurements/SetupDisplayHistory?demographicNo=4711&type=A%2FB+C");
        assertThat(catalogue.url("form", Map.of(), fixture.reading())).isEmpty();
    }

    /** Only the page knows the number after the first save. The route refuses this address without it. */
    @Test
    void shouldNameThePageAndNoRecord_inTheViewOfANewForm() {
        assertThat(catalogue.link("form.view")).isEqualTo(Map.of("page", new FormOperation.Port(ValueType.TEXT, false, false)));
        assertThat(catalogue.url("form.view", Map.of("page", "ar2-page-1"), fixture.reading()))
                .contains("/form/native?form=example&demographic_no=4711&page=ar2-page-1&view=history");
    }

    @Test
    void shouldOpenNewBill_withSavedClaimReport() {
        assertThat(catalogue.url("billing.new", Map.of("claimReport", "31"), fixture.saved()).orElseThrow())
                .startsWith("/billing?billRegion=").contains("&appointment_no=55&", "&appointment_date=2026-03-09&", "&demographic_no=4711&")
                .endsWith("&newWCBClaim=1&WCBFormId=31");
        assertThat(catalogue.url("billing.new", Map.of(), fixture.reading()).orElseThrow()).contains("&appointment_no=0&").doesNotContain("WCB");
    }

    @Test
    void shouldGiveNoLink_whenABoundParameterHasNoValue() {
        var date = new HashMap<String, Object>();
        date.put("date", null);
        assertThat(catalogue.url("billing.new", date, fixture.reading())).isEmpty();
        assertThat(catalogue.url("measurement.history", Map.of("type", " "), fixture.reading())).isEmpty();
        assertThat(catalogue.url("measurement.history", Map.of(), fixture.reading())).isPresent();
    }

    @Test
    void shouldHideLink_withoutPrivilege() {
        fixture.deny("_rx", "r");

        assertThat(catalogue.url("medication.list", Map.of(), fixture.reading())).isEmpty();
        assertThat(catalogue.url("prevention.list", Map.of(), fixture.reading())).isPresent();
    }

    /** The page of a new consultation asks for both itself. */
    @ParameterizedTest
    @CsvSource({"_con, w, false", "_eChart, r, false", "_con, r, true"})
    void shouldOfferConsultation_onlyToThoseWhoMayWriteOne(String object, String right, boolean offered) {
        fixture.deny(object, right);
        assertThat(catalogue.url("consultation.new", Map.of(), fixture.reading()).isPresent()).isEqualTo(offered);
    }

    @Test
    void shouldRefuseUnknownTargets_andUndeclaredParameters() {
        assertThat(catalogue.link("https://example.org")).isNull();
        assertThatThrownBy(() -> catalogue.url("https://example.org", Map.of(), fixture.reading())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> catalogue.url("encounter", Map.of("demographicNo", "1"), fixture.reading())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> catalogue.url("form", Map.of("name", 3), fixture.reading())).isInstanceOf(IllegalArgumentException.class);
        assertThat(catalogue.url("asset", Map.of("path", "leaflet.pdf"), fixture.reading())).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(nullValues = "none", delimiter = '|', value = {
            "https://example.org/care/|PalliativeCare/Pain|https://example.org/care/PalliativeCare/Pain",
            "https://example.org/care|none|https://example.org/care",
            "http://example.org/care|Rourke/s_burns|http://example.org/care/Rourke/s_burns",
            "ftp://example.org/care|none|none",
            "//example.org/care|none|none",
            "https://example.org/care?patient=1|none|none",
            "https://user@example.org/|none|none",
            "https://example.org/a/../b|none|none",
            "javascript:alert(1)|none|none",
            "https://example.org/care|../other|none"})
    void shouldLeadOnlyToPlainAddresses_ofTheWeb(String stored, String topic, String expected) {
        var row = new Property();
        row.setValue(stored);
        when(table.findByName(org.mockito.ArgumentMatchers.anyString())).thenReturn(List.of(row));
        var parameters = topic == null ? Map.<String, Object>of("name", "resource") : Map.<String, Object>of("name", "resource", "topic", topic);

        assertThat(catalogue.url("reference", parameters, fixture.reading()).orElse(null)).isEqualTo(expected);
        assertThat(catalogue.url("reference", Map.of("name", "smtp_password"), fixture.reading())).isEmpty();
        when(table.findByName(org.mockito.ArgumentMatchers.anyString())).thenReturn(List.of(row, row));
        assertThat(catalogue.url("reference", parameters, fixture.reading())).isEmpty();
    }

    /** A pattern with a group that repeats for each part of the address used to end the thread with a full stack. */
    @Test
    void shouldAnswer_forVeryLongTopics() {
        var row = new Property();
        row.setValue("https://example.org/care");
        when(table.findByName("resource")).thenReturn(List.of(row));
        var parts = "a/".repeat(200_000);

        assertThat(catalogue.url("reference", Map.of("name", "resource", "topic", parts + "b"), fixture.reading())).contains("https://example.org/care/" + parts + "b");
        assertThat(catalogue.url("reference", Map.of("name", "resource", "topic", parts), fixture.reading())).isEmpty();
    }

    @Test
    void shouldTellTypesOfFacts_withoutApplication() {
        var facts = DeclaredOperations.facts();

        assertThat(facts.type("patient.birthDate")).isEqualTo(ValueType.DATE);
        assertThat(facts.type("clinic.phones")).isEqualTo(ValueType.TEXTS);
        assertThat(facts.type("site.setting.password")).isNull();
        assertThatThrownBy(() -> facts.read(fixture.reading(), java.util.Set.of("today"))).isInstanceOf(UnsupportedOperationException.class);
    }
}
