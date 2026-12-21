/*
 * Copyright (c) 2026 CARLOS EMR Project. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.eform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/**
 * An eForm action template keeps the provider it names under both the OSCAR spellings
 * ({@code <provider>}, {@code $te{eform.provider}}) and the ones a 2025 package rename gave them
 * ({@code <providers>}, {@code $te{eform.providers}}).
 *
 * <p>Each test runs {@link EFormUtil#writeEformTemplate} on a template holding one prevention,
 * the only template section that needs just one bean, and reads back the prevention it records.</p>
 */
@Tag("unit")
@DisplayName("eForm template provider tags")
class EFormUtilTemplateProviderUnitTest extends CarlosUnitTestBase {

    private static final String SUBMITTER = "111";
    private static final String NAMED = "222";

    private PreventionManager preventionManager;

    @BeforeEach
    void registerPreventionManager() {
        preventionManager = createAndRegisterMock(PreventionManager.class);
        when(preventionManager.getPreventionTypeList()).thenReturn(new ArrayList<>(List.of("MMR")));
    }

    /** Submits an eForm whose template is {@code <prevention>body</prevention>} and returns what it records. */
    private Recorded submit(String preventionBody) {
        return submit(preventionBody, false);
    }

    private Recorded submit(String preventionBody, boolean strict) {
        EForm eForm = new EForm();
        eForm.setFormName("FAKE template form");
        eForm.setDemographicNo("7");
        eForm.setProviderNo(SUBMITTER);
        eForm.setFormDate("2026-10-16");
        eForm.setFormHtml("<html><body><form></form><!-- <template><prevention><type>MMR</type>" + preventionBody
                + "</prevention></template> --></body></html>");

        if (strict) {
            EFormUtil.writeInstanceTemplate(null, List.of(), List.of(), eForm, "5", null, "/carlos");
        } else {
            EFormUtil.writeEformTemplate(null, new ArrayList<>(), new ArrayList<>(), eForm, "5", null, "/carlos");
        }

        ArgumentCaptor<Prevention> prevention = ArgumentCaptor.forClass(Prevention.class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<HashMap<String, String>> exts = ArgumentCaptor.forClass(HashMap.class);
        verify(preventionManager).addPreventionWithExts(prevention.capture(), exts.capture());
        return new Recorded(prevention.getValue().getProviderNo(), exts.getValue().get("comments"), exts.getValue().get("result"));
    }

    private record Recorded(String providerNo, String comments, String result) { }

    @Test
    void shouldFilePreventionWithTheResolvedProviderAndResult() {
        ProviderDao providers = createAndRegisterMock(ProviderDao.class);
        when(providers.getProvider(NAMED)).thenReturn(new Provider());
        Recorded recorded = submit("<provider> 222 </provider><result>PENDING</result>", true);
        assertThat(recorded.providerNo()).isEqualTo(NAMED);
        assertThat(recorded.result()).isEqualTo("pending");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "<date>2026-02-30</date>", "<date>2026-08-01 suffix</date>", "<status>pending</status>",
            "<result>unknown</result>", "<provider>missing</provider>"})
    void shouldRejectPrevention_whenAChartDirectiveIsInvalid(String directive) {
        createAndRegisterMock(ProviderDao.class);
        EForm form = new EForm();
        form.setFormDate("2026-08-01");
        form.setDemographicNo("7");
        form.setProviderNo(SUBMITTER);
        form.setFormHtml("<!-- <template><prevention><type>MMR</type>" + directive
                + "</prevention></template> -->");
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                EFormUtil.writeInstanceTemplate(null, List.of(), List.of(), form, "5", null, "/carlos"))
                .isInstanceOf(EFormInstanceService.EFormInstanceException.class);
        verify(preventionManager, org.mockito.Mockito.never()).addPreventionWithExts(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("should record the prevention under the provider named by the OSCAR <provider> tag")
    void shouldRecordNamedProvider_whenTemplateUsesProviderTag() {
        assertThat(submit("<provider>" + NAMED + "</provider>").providerNo()).isEqualTo(NAMED);
    }

    @Test
    @DisplayName("should record the prevention under the provider named by the <providers> tag")
    void shouldRecordNamedProvider_whenTemplateUsesProvidersTag() {
        assertThat(submit("<providers>" + NAMED + "</providers>").providerNo()).isEqualTo(NAMED);
    }

    @Test
    @DisplayName("should read the <provider> tag first when a template has both")
    void shouldPreferProviderTag_whenTemplateHasBoth() {
        assertThat(submit("<providers>333</providers><provider>" + NAMED + "</provider>").providerNo())
                .isEqualTo(NAMED);
    }

    @Test
    @DisplayName("should record the prevention under the submitting provider when no provider is named")
    void shouldRecordSubmitter_whenTemplateNamesNoProvider() {
        assertThat(submit("<date>2026-01-05</date>").providerNo()).isEqualTo(SUBMITTER);
    }

    @Test
    @DisplayName("should fill $te{eform.provider} with the submitting provider")
    void shouldFillSubmitter_forOscarProviderField() {
        assertThat(submit("<comments>by $te{eform.provider}</comments>").comments()).isEqualTo("by " + SUBMITTER);
    }

    @Test
    @DisplayName("should fill $te{eform.providers} with the submitting provider")
    void shouldFillSubmitter_forProvidersField() {
        assertThat(submit("<comments>by $te{eform.providers}</comments>").comments()).isEqualTo("by " + SUBMITTER);
    }
}
