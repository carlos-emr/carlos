/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.form;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

import jakarta.servlet.jsp.jstl.core.Config;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.form.web.ClinicalPartAFormPageAssembler;
import io.github.carlos_emr.carlos.form.web.FormPageRequest;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

@Tag("integration")
@Tag("form")
class CounselingProviderJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/form/formCounseling.jsp";
    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static ClinicalPartAFormPageAssembler assembler;

    @BeforeAll
    static void start() throws Exception {
        var forms = mock(ClinicalFormService.class);
        var demographics = mock(DemographicDao.class);
        var providers = mock(ProviderDao.class);
        var patient = new Demographic();
        patient.setDemographicNo(42);
        patient.setFirstName("FAKE");
        patient.setLastName("Patient");
        when(demographics.getDemographic("42")).thenReturn(patient);
        when(providers.getProviderName("55")).thenReturn("FAKE Smith & Jones");
        when(forms.load(any(), eq(ClinicalForms.COUNSELING), eq(42), eq(0)))
                .thenAnswer(_ -> answers("999998"));
        when(forms.load(any(), eq(ClinicalForms.COUNSELING), eq(42), eq(1)))
                .thenAnswer(_ -> answers(""));
        when(forms.load(any(), eq(ClinicalForms.COUNSELING), eq(42), eq(2)))
                .thenAnswer(_ -> answers("55"));

        assembler = new ClinicalPartAFormPageAssembler(forms, demographics, providers);
        server = JspRenderServer.builder(directory).jsp(PAGE).grantRole("doctor", "x").start();
    }

    private static Properties answers(String provider) {
        var record = new Properties();
        record.setProperty("demographic_no", "42");
        record.setProperty("provider_no", provider);
        return record;
    }

    @AfterAll
    static void stop() throws Exception {
        if (server != null) server.close();
    }

    @ParameterizedTest
    @CsvSource({"en,NOT VALIDATED", "fr,NON VALIDÉ", "es,NO VALIDADO", "pl,NIE ZATWIERDZONE", "pt-BR,NÃO VALIDADO"})
    void shouldPostTheTranslatedLabel_whenTheSigningProviderIsUnknown(String language, String label) throws Exception {
        assertThat(postedName("0", language)).isEqualTo(label);
        assertThat(postedName("1", language)).isEqualTo(label);
    }

    @Test
    void shouldStillPostTheNamedProvider_whenOneIsRecorded() throws Exception {
        assertThat(postedName("2", "fr")).isEqualTo("FAKE Smith & Jones");
    }

    @Test
    void shouldUseChosenLanguage_whenItDiffersFromBrowserLanguage() throws Exception {
        assertThat(postedName("0", "en", Locale.FRENCH)).isEqualTo("NON VALIDÉ");
    }

    private static String postedName(String form, String language) throws Exception {
        return postedName(form, language, null);
    }

    private static String postedName(String form, String language, Locale chosen) throws Exception {
        var actor = new LoggedInInfo();
        actor.setLoggedInProvider(new Provider("999998"));
        Locale locale = chosen != null ? chosen : Locale.forLanguageTag(language);
        Object pageModel = assembler.resolve(new FormPageRequest(
                actor, "formCounseling", 42, Integer.parseInt(form), false, "/carlos",
                locale, Map.of(), null, "doctor"))
                .orElseThrow().pageModel();

        var page = server.request(PAGE).parameter("formId", form).parameter("demographic_no", "42")
                .header("Accept-Language", language).render(request -> {
                    var session = request.getSession();
                    if (chosen != null) Config.set(session, Config.FMT_LOCALE, chosen);
                    session.setAttribute("userrole", "doctor");
                    session.setAttribute("user", "999998");
                    LoggedInInfo.setLoggedInInfoIntoSession(session, actor);
                    request.setAttribute("page", pageModel);
                }).assertOk().document();

        var field = page.select("form[action$='/form/SaveForm'] input[type=hidden][name=doc_name]");
        assertThat(field).hasSize(1);
        return field.first().val();
    }
}
