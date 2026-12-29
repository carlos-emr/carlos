/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.eform;

import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.utils.EntityDataGenerator;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.report.data.ParameterizedSql;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration tests for {@link EFormUtil} behavior used by the eForm edit JSP.
 *
 * @since 2026-04-22
 */
@DisplayName("EFormUtil Integration Tests")
@Tag("integration")
@Tag("eform")
@Transactional
class EFormUtilIntegrationTest extends CarlosTestBase {

    private static final String PATIENT = "279279";

    @Autowired
    private EFormDao eFormDao;

    @Autowired
    private EFormDataDao eFormDataDao;

    @Test
    @DisplayName("should return fid as String when loading persisted eForm")
    void shouldReturnFidAsString_whenLoadingPersistedEForm() throws Exception {
        EForm persistedForm = new EForm();
        EntityDataGenerator.generateTestDataForModelClass(persistedForm);
        persistedForm.setFormName("LOAD_EFORM_FID_TYPE");
        eFormDao.persist(persistedForm);
        hibernateTemplate.flush();

        HashMap<String, Object> loadedForm = EFormUtil.loadEForm(persistedForm.getId().toString());

        assertThat(loadedForm).containsEntry("fid", persistedForm.getId().toString());
    }

    @Test
    @DisplayName("should list each current eForm with the editor its Edit action opens")
    void shouldListEditorKind_forEachCurrentEForm() throws Exception {
        String generated = "<html><head><title>v</title></head><body><div id='eform_container'>"
                + "<form id=\"inputForm\"><div class=\"page_container\"></div></form></div></body></html>";
        EForm visual = persistForm("EDITOR_KIND_VISUAL", true, "<html><head>"
                + "<meta name='carlos-eform-editor' content='visual' data-fingerprint='"
                + EFormEditorResolver.fingerprint(generated) + "'>" + generated.substring("<html><head>".length()));
        EForm legacyVisual = persistForm("EDITOR_KIND_LEGACY_VISUAL", true, generated);
        EForm generator = persistForm("EDITOR_KIND_GENERATOR", true,
                "<html><body><div id=\"page1\" style=\"position:relative;\"><img id=\"BGImage1\" src=\"a.png\">"
                        + "</div></body></html>");
        EForm handWritten = persistForm("EDITOR_KIND_HTML", true,
                "<html><body><form><textarea name='letter'></textarea></form></body></html>");
        EForm deleted = persistForm("EDITOR_KIND_DELETED", false,
                "<html><head><meta name='carlos-eform-editor' content='visual'></head><body></body></html>");
        hibernateTemplate.flush();

        List<HashMap<String, ? extends Object>> listing =
                EFormUtil.listEFormsWithEditor(EFormUtil.NAME, EFormUtil.CURRENT);

        assertThat(editorKindOf(listing, visual)).isEqualTo(EFormEditorResolver.EditorKind.VISUAL);
        assertThat(editorKindOf(listing, legacyVisual)).isEqualTo(EFormEditorResolver.EditorKind.CONVERTIBLE);
        assertThat(editorKindOf(listing, generator)).isEqualTo(EFormEditorResolver.EditorKind.CONVERTIBLE);
        assertThat(editorKindOf(listing, handWritten)).isEqualTo(EFormEditorResolver.EditorKind.HTML);
        assertThat(listing).noneMatch(row -> deleted.getId().toString().equals(row.get("fid")));
    }

    @Test
    @DisplayName("should leave the plain listing without the editor key")
    void shouldOmitEditorKind_fromPlainListing() throws Exception {
        EForm visual = persistForm("EDITOR_KIND_PLAIN_LISTING", true,
                "<html><head><meta name='carlos-eform-editor' content='visual'></head><body></body></html>");
        hibernateTemplate.flush();

        List<HashMap<String, ? extends Object>> listing = EFormUtil.listEForms(EFormUtil.NAME, EFormUtil.CURRENT);

        assertThat(listing).filteredOn(row -> visual.getId().toString().equals(row.get("fid")))
                .singleElement()
                .satisfies(row -> assertThat(row).doesNotContainKey("editorKind"));
    }

    private EForm persistForm(String name, boolean current, String formHtml) throws Exception {
        EForm form = new EForm();
        EntityDataGenerator.generateTestDataForModelClass(form);
        form.setFormName(name);
        form.setCurrent(current);
        form.setFormHtml(formHtml);
        eFormDao.persist(form);
        return form;
    }

    private static Object editorKindOf(List<HashMap<String, ? extends Object>> listing, EForm form) {
        return listing.stream()
                .filter(row -> form.getId().toString().equals(row.get("fid")))
                .findFirst()
                .orElseThrow(() -> new AssertionError("eForm " + form.getFormName() + " is not listed"))
                .get("editorKind");
    }

    @Test
    @DisplayName("should run an AP query whose literals carry backslash escapes")
    void shouldReturnValues_whenApQueryUsesBackslashEscapeLiteral() throws Exception {
        // A clinic's own AP field joins rows with '\n'. When the SQL safety gate in getValuesOrNull
        // refuses that literal, the query never reaches JDBC and the eForm field stays empty.
        EForm persistedForm = new EForm();
        EntityDataGenerator.generateTestDataForModelClass(persistedForm);
        persistedForm.setFormName("AP_BACKSLASH_LITERAL");
        eFormDao.persist(persistedForm);
        hibernateTemplate.flush();

        ParameterizedSql query = new ParameterizedSql(
                "SELECT CONCAT(form_name, '\\n') AS joinedName FROM eform WHERE fid = ?",
                List.of(persistedForm.getId()));
        List<String> values = EFormUtil.getValuesOrNull(List.of("joinedName"), query);

        assertThat(values).as("a query the safety gate accepts").isNotNull().hasSize(1);
        assertThat(values.get(0)).startsWith("AP_BACKSLASH_LITERAL");
    }

    @Test
    @DisplayName("should refuse an AP query whose literal end depends on the sql_mode")
    void shouldReturnNull_whenApQueryBackslashCanEscapeClosingQuote() {
        ParameterizedSql query = new ParameterizedSql(
                "SELECT 'x\\' AS joinedName FROM eform WHERE fid = ?", List.of(Integer.MAX_VALUE));

        assertThat(EFormUtil.getValuesOrNull(List.of("joinedName"), query)).isNull();
    }

    /** Imported and hand-loaded rows can lack what a normal save always fills. */
    @ParameterizedTest
    @ValueSource(strings = {EFormUtil.DATE, EFormUtil.NAME, EFormUtil.SUBJECT})
    void shouldListEverySavedForm_whenSomeLackDateTimeOrText(String sortBy) {
        EFormData old = savedForm("FAKE old", "a", "2020-01-02", "09:30:00");
        EFormData withoutDate = savedForm("FAKE without date", "b", null, "10:00:00");
        EFormData withoutTime = savedForm("FAKE without time", "c", "2021-01-02", null);
        EFormData withoutText = savedForm(null, null, "2022-01-02", "11:00:00");
        EFormData newest = savedForm("FAKE newest", "d", "2023-01-02", "12:00:00");
        hibernateTemplate.flush();
        List<String> all = fdids(old, withoutDate, withoutTime, withoutText, newest);

        assertThat(EFormUtil.listPatientEForms(sortBy, EFormUtil.CURRENT, PATIENT, null))
                .extracting(EFormUtilIntegrationTest::fdid).containsExactlyInAnyOrderElementsOf(all);
        assertThat(EFormUtil.listPatientEForms(sortBy, EFormUtil.CURRENT, PATIENT, null, 0, 20))
                .extracting(EFormUtilIntegrationTest::fdid).containsExactlyInAnyOrderElementsOf(all);
        assertThat(EFormUtil.getFormsSameFidSamePatient(newest.getId().toString(), sortBy, (String) null))
                .extracting(EFormUtilIntegrationTest::fdid).containsExactlyInAnyOrderElementsOf(all);
        assertThat(EFormUtil.loadEformsByFdis(List.of(old.getId(), withoutDate.getId(), withoutTime.getId(),
                withoutText.getId(), newest.getId())))
                .extracting(EFormUtilIntegrationTest::fdid).containsExactlyInAnyOrderElementsOf(all);

        for (EFormData form : List.of(old, withoutDate, withoutTime, withoutText, newest)) {
            form.setPatientIndependent(true);
        }
        hibernateTemplate.flush();
        assertThat(EFormUtil.listPatientIndependentEForms(sortBy, EFormUtil.CURRENT))
                .extracting(EFormUtilIntegrationTest::fdid).containsAll(all);
    }

    @Test
    void shouldShowBlankFirst_forMissingDate() {
        EFormData old = savedForm("FAKE old", "a", "2020-01-02", "09:30:00");
        EFormData withoutDate = savedForm("FAKE without date", "b", null, null);
        hibernateTemplate.flush();

        List<HashMap<String, ? extends Object>> listing =
                EFormUtil.listPatientEForms(EFormUtil.DATE, EFormUtil.CURRENT, PATIENT, null);

        assertThat(listing).extracting(EFormUtilIntegrationTest::fdid)
                .containsExactly(withoutDate.getId().toString(), old.getId().toString());
        assertThat(listing).extracting(row -> String.valueOf(row.get("formDate"))).containsExactly("", "2020-01-02");
        assertThat(listing).extracting(row -> String.valueOf(row.get("formTime"))).containsExactly("", "09:30:00");
        assertThat(new io.github.carlos_emr.carlos.eform.data.EForm(withoutDate.getId().toString()).getFormDate())
                .isEmpty();
    }

    @Test
    void shouldKeepTheOtherForms_whenOneRowCannotBeListed() {
        EFormData old = savedForm("FAKE old", "a", "2020-01-02", "09:30:00");
        savedForm("FAKE without template", "b", "2021-01-02", "10:00:00").setFormId(null);
        EFormData newest = savedForm("FAKE newest", "c", "2022-01-02", "11:00:00");
        hibernateTemplate.flush();

        assertThat(EFormUtil.listPatientEForms(EFormUtil.DATE, EFormUtil.CURRENT, PATIENT, null))
                .extracting(EFormUtilIntegrationTest::fdid)
                .containsExactly(old.getId().toString(), newest.getId().toString());
    }

    private EFormData savedForm(String name, String subject, String date, String time) {
        EFormData form = new EFormData();
        form.setFormId(27900);
        form.setFormName(name);
        form.setSubject(subject);
        form.setDemographicId(Integer.valueOf(PATIENT));
        form.setCurrent(true);
        form.setFormDate(date == null ? null : java.sql.Date.valueOf(date));
        form.setFormTime(time == null ? null : java.sql.Time.valueOf(time));
        eFormDataDao.persist(form);
        return form;
    }

    private static List<String> fdids(EFormData... forms) {
        return Arrays.stream(forms).map(form -> form.getId().toString()).toList();
    }

    private static String fdid(HashMap<String, ? extends Object> row) {
        return (String) row.get("fdid");
    }

    @Test
    @DisplayName("should return no such form message when loading unknown eForm")
    void shouldReturnNoSuchFormMessage_whenLoadingUnknownEForm() {
        HashMap<String, Object> loadedForm = EFormUtil.loadEForm(String.valueOf(Integer.MAX_VALUE));

        assertThat(loadedForm).doesNotContainKey("fid");
        assertThat(loadedForm).containsEntry("formName", "");
        assertThat(loadedForm).containsEntry("formHtml", "No Such Form in Database");
    }
}
