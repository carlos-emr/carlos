/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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
package io.github.carlos_emr.carlos.form.engine.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.status.HandlerState;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** A FAKE package that claims {@code /form/fakeold.jsp}, the names "FAKE visit" and "Visit FAKE" and the class "FakeVisit". */
@Tag("unit")
class NativeFormRouterUnitTest {
    private final FormCatalog catalog = mock(FormCatalog.class);
    private final EncounterFormDao registry = mock(EncounterFormDao.class);
    private final List<EncounterForm> rows = new ArrayList<>();
    private final FormPlan plan = WebFixture.plan();
    private final NativeFormRouter router = new NativeFormRouter(catalog, registry);

    @BeforeEach
    void setUp() {
        when(catalog.active()).thenReturn(Map.of("fake-visit", plan));
        when(catalog.route(anyString(), anyMap())).thenReturn(Optional.empty());
        when(catalog.route(eq("/form/fakeold.jsp"), anyMap())).thenReturn(Optional.of(new FormCatalog.Route(plan, null, null, null, null, null)));
        when(catalog.byName(anyString())).thenReturn(Optional.empty());
        for (String name : List.of("FAKE visit", "Visit FAKE", "FakeVisit")) when(catalog.byName(name)).thenReturn(Optional.of(plan));
        when(catalog.routeProblem(anyString())).thenReturn(Optional.empty());
        when(catalog.nameProblem(anyString())).thenReturn(Optional.empty());
        when(registry.findAll()).thenReturn(rows);
    }

    private void register(String name, String address) {
        EncounterForm row = new EncounterForm();
        row.setFormName(name);
        row.setFormValue(address);
        row.setFormTable("");
        rows.add(row);
    }

    private static Map<String, String[]> query(String query) {
        var parameters = new java.util.LinkedHashMap<String, String[]>();
        if (query == null || query.isEmpty()) return parameters;
        for (String part : query.split("&")) {
            String[] pair = part.split("=", 2);
            parameters.merge(pair[0], new String[] {pair[1]}, (a, b) -> new String[] {a[0], b[0]});
        }
        return parameters;
    }

    private String url(String path, String query) throws RequestRefused {
        return router.claim(path, query(query)).map(NativeFormRouter.Claim::url).orElse(null);
    }

    /** The declared parameters of a package have no order. */
    private static String[] parts(String url) {
        return url.split("[?&]");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/form/fakeold", "/form/fakeold.jsp", "/form/fakeold.do"})
    void shouldFindThePackage_inEverySpellingOfItsAddress(String path) throws RequestRefused {
        assertThat(url(path, "demographic_no=12&formId=41&provNo=101")).isEqualTo("/form/native?form=fake-visit&demographic_no=12&formId=41");
    }

    @ParameterizedTest
    @CsvSource({"/form/forwardshortcutname,formname=FAKE visit&demographic_no=12,&formId=latestOrNew", "/form/forwardshortcutname,formname=FAKE+visit&demographic_no=12,&formId=latestOrNew",
            "/form/forwardshortcutname,formname=Visit%20FAKE&demographic_no=12&formId=0,&formId=0", "/form/forwardshortcutname,formname=FAKE visit&demographic_no=12&formId=LATEST,&formId=latestOrNew",
            "/form/forwardshortcutname,formname=FAKE visit&demographic_no=12&formId=41,&formId=41", "/form/SetupForm,formName=FakeVisit&demographic_no=12,''",
            "/form/SubmitForm,value(formName)=FakeVisit&demographic_no=12,''", "/form/formname,form_class=FakeVisit&demographic_no=12&formId=41,&formId=41&view=print",
            "/form/forwardname,form_link=fakeold.jsp&demographic_no=12&formId=41,&formId=41"})
    void shouldFindThePackage_throughEveryEntryThatCarriesAName(String path, String query, String rest) throws RequestRefused {
        assertThat(url(path, query)).isEqualTo("/form/native?form=fake-visit&demographic_no=12" + rest);
    }

    @ParameterizedTest
    @CsvSource({"/form/other,demographic_no=12", "/form/forwardshortcutname,formname=Other&demographic_no=12", "/form/forwardshortcutname,demographic_no=12",
            "/form/formname,form_class=Other", "/form/forwardname,form_link=other.jsp", "/form/forwardname,form_link=../../fakeold.jsp", "/provider/providercontrol,formname=FAKE visit",
            "/form/native,form=fake-visit&formname=FAKE visit", "/form/nativeSave,form=fake-visit", "/,''"})
    void shouldLeaveEverythingElseToCarlos_thatNoPackageClaims(String path, String query) throws RequestRefused {
        assertThat(router.claim(path, query(query))).isEmpty();
    }

    @Test
    void shouldUseTheAddressOfTheSiteRow_beforeTheNameOfAPackage() throws RequestRefused {
        FormPlan other = WebFixture.plan("fake-other", "cd".repeat(32), null, Map.of());
        when(catalog.route(eq("/form/fakeother"), anyMap())).thenReturn(Optional.of(new FormCatalog.Route(other, "preset", null, null, null, null)));
        register("FAKE visit", "../form/fakeother.jsp?weeks=6&reason=a%20b&demographic_no=");

        assertThat(parts(url("/form/forwardshortcutname", "formname=FAKE visit&demographic_no=12&weeks=9"))).containsExactlyInAnyOrder(
                "/form/native", "form=fake-other", "demographic_no=12", "formId=latestOrNew", "entry=preset", "weeks=6", "reason=a%20b");
    }

    @Test
    void shouldUseTheNameOfThePackage_whenTheRowLeadsNowhere() throws RequestRefused {
        register("FAKE visit", "../form/gone.jsp?demographic_no=");

        assertThat(url("/form/forwardshortcutname", "formname=FAKE visit&demographic_no=12")).isEqualTo("/form/native?form=fake-visit&demographic_no=12&formId=latestOrNew");
    }

    @Test
    void shouldFollowTheMappingOfThePackage_forPatientRecordPageEntryAndView() throws RequestRefused {
        when(catalog.route(eq("/fake/print"), anyMap())).thenReturn(Optional.of(new FormCatalog.Route(plan, "visit", "second", "demoNo", "id", "print")));

        assertThat(parts(url("/fake/print", "demoNo=12&id=41&formId=99&appointmentNo=5&reason=a%2B&page=evil&weeks="))).containsExactlyInAnyOrder("/form/native",
                "form=fake-visit", "demographic_no=12", "formId=41", "entry=visit", "page=second", "view=print", "appointmentNo=5", "reason=a%252B", "weeks=");
    }

    @Test
    void shouldAcceptTheOtherPatientParameter_onlyWhenBothAgree() throws RequestRefused {
        assertThat(url("/form/fakeold", "demographicNo=12")).isEqualTo("/form/native?form=fake-visit&demographic_no=12");
        assertThat(url("/form/fakeold", "demographicNo=12&demographic_no=12")).isEqualTo("/form/native?form=fake-visit&demographic_no=12");
        assertThatThrownBy(() -> url("/form/fakeold", "demographicNo=13&demographic_no=12")).isInstanceOf(RequestRefused.class);
    }

    @ParameterizedTest
    @CsvSource({"/form/fakeold,demographic_no=12&demographic_no=13", "/form/fakeold,demographic_no=12&formId=1&formId=2", "/form/fakeold,reason=a&reason=b",
            "/form/forwardshortcutname,formname=FAKE visit&formname=Other"})
    void shouldRefuseAParameterThatIsThereTwice_whenItDecidesAnything(String path, String query) {
        assertThatThrownBy(() -> url(path, query)).isInstanceOf(RequestRefused.class);
    }

    /** Nobody's upload may be parsed here to learn that the address is not a form. */
    @Test
    void shouldNotReadAnyParameter_ofAnAddressThatIsNotAForm() throws RequestRefused {
        var untouched = new AbstractMap<String, String[]>() {
            @Override
            public String[] get(Object name) {
                throw new AssertionError("A parameter was read");
            }

            @Override
            public Set<Entry<String, String[]>> entrySet() {
                throw new AssertionError("The parameters were read");
            }
        };

        assertThat(router.claim("/documentManager/addDocument", untouched)).isEmpty();
        verify(registry, never()).findAll();
    }

    /** The policy of a site names an address without the plan of the package, which could not be read. */
    @ParameterizedTest
    @CsvSource({"/form/fakebroken.jsp,demographic_no=12&formId=0,&formId=0", "/form/fakebroken,demographicNo=12,''", "/form/forwardname,form_link=fakebroken.jsp&demographic_no=12&formId=41,&formId=41",
            "/form/forwardshortcutname,formname=FAKE broken&demographic_no=12,&formId=latestOrNew", "/form/SetupForm,formName=FakeBroken&demographic_no=12,''",
            "/form/SubmitForm,value(formName)=FakeBroken&demographic_no=12,''",
            "/form/SubmitFormAndExit,value(formName)=FakeBroken&demographic_no=12,''",
            "/form/formname,form_class=FakeBroken&demographic_no=12&formId=41,&formId=41",
            "/form/SaveForm,form_class=FakeBroken&demographic_no=12&formId=41,&formId=41",
            "/form/SaveFormAndClose,form_class=FakeBroken&demographic_no=12&formId=41,&formId=41",
            "/form/SaveFormAndPrint,form_class=FakeBroken&demographic_no=12&formId=41,&formId=41",
            "/form/AutosaveForm,form_class=FakeBroken&demographic_no=12&formId=41,&formId=41",
            "/form/FormSaved,form_link=fakebroken.jsp&demographic_no=12&formId=41,&formId=41",
            "/form/formname,form_class=BrokenTable&demographic_no=12,''"})
    void shouldKeepEveryEntryOfAForm_whoseFilesAreDamaged(String path, String query, String rest) throws RequestRefused {
        HandlerProblem problem = damaged();
        when(catalog.active()).thenReturn(Map.of());
        when(catalog.routeProblem("/form/fakebroken")).thenReturn(Optional.of(problem));
        for (String name : List.of("FAKE broken", "FakeBroken", "formBrokenTable")) when(catalog.nameProblem(name)).thenReturn(Optional.of(problem));

        NativeFormRouter.Claim claim = router.claim(path, query(query)).orElseThrow();

        assertThat(claim).isEqualTo(new NativeFormRouter.Claim("fake-broken", null, "/form/native?form=fake-broken&demographic_no=12" + rest, problem));
    }

    /** An older policy names no addresses. Then the site's own list still tells whose address or renamed form it is. */
    @ParameterizedTest
    @CsvSource({"/form/oldpage.jsp,''", "/form/forwardshortcutname,formname=Renamed here"})
    void shouldKeepTheRegisteredAddress_whenOnlyTheTableIsKnown(String path, String query) throws RequestRefused {
        HandlerProblem problem = damaged();
        when(catalog.nameProblem("formFakeBroken")).thenReturn(Optional.of(problem));
        register("Renamed here", "../form/oldpage.jsp?demographic_no=");
        rows.getFirst().setFormTable("formFakeBroken");

        assertThat(router.claim(path, query(query)).map(NativeFormRouter.Claim::problem)).contains(problem);
    }

    @Test
    void shouldLeaveOtherFormsAlone_whileOneIsDamaged() throws RequestRefused {
        damaged();
        register("Other", "../form/other.jsp?demographic_no=");

        assertThat(router.claim("/form/other", query("demographic_no=12"))).isEmpty();
        assertThat(router.claim("/form/forwardshortcutname", query("formname=Other"))).isEmpty();
        assertThat(url("/form/fakeold", "demographic_no=12")).isEqualTo("/form/native?form=fake-visit&demographic_no=12");
    }

    @Test
    void shouldOpenThePreset_thatHasTheNameInTheMenu() throws RequestRefused {
        when(catalog.byName("fake second")).thenReturn(Optional.of(plan));

        assertThat(url("/form/forwardshortcutname", "formname=fake second&demographic_no=12&formId=0")).isEqualTo("/form/native?form=fake-visit&demographic_no=12&formId=0&entry=second");
    }

    private HandlerProblem damaged() {
        HandlerProblem problem = HandlerProblem.of(HandlerState.UNREADABLE, "fake-broken", "FAKE broken", "FAKE digest");
        when(catalog.problems()).thenReturn(List.of(problem));
        return problem;
    }

    @Test
    void shouldDoNothing_whenNoFormIsInstalled() throws RequestRefused {
        when(catalog.active()).thenReturn(Map.of());

        assertThat(url("/form/fakeold", "demographic_no=12")).isNull();
        verify(catalog, never()).route(any(), any());
    }
}
