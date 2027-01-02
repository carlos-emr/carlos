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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.gate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("FormViewRoutes Tests")
@Tag("unit")
@Tag("form")
class FormViewRoutesTest {

    @Test
    void shouldRetireLegacySetupFormAndArbitraryActions() {
        assertThat(FormViewRoutes.resolveActionPath("../form/SetupForm.do?formName=VTForm&demographic_no=")).isNull();
        assertThat(FormViewRoutes.resolveActionPath("/form/SetupForm?formName=VTForm&demographic_no=101")).isNull();
        assertThat(FormViewRoutes.isRetiredActionPath("/form/SetupForm")).isTrue();
        assertThat(FormViewRoutes.isOriginalView("form/SetupForm")).isTrue();
        assertThat(FormViewRoutes.resolveActionPath("/form/ArbitraryAction.do?demographic_no=101")).isNull();
    }

    @Test
    void shouldResolveActiveEncounterFormDbValues_andRetireRemovedLegacyForms() {
        assertThat(FormViewRoutes.resolveActionPath("../form/formDischargeSummary.jsp?demographic_no="))
                .isEqualTo("/form/formDischargeSummary?demographic_no=");
        assertThat(FormViewRoutes.resolveActionPath("../form/formcounsellorassessment.jsp?demographic_no="))
                .isEqualTo("/form/formcounsellorassessment?demographic_no=");
        assertThat(FormViewRoutes.resolveActionPath("../form/formreceptionassessment.jsp?demographic_no="))
                .isEqualTo("/form/formreceptionassessment?demographic_no=");
        assertThat(FormViewRoutes.resolveActionPath("../form/formrourke2017complete.jsp?demographic_no=")).isNull();
        assertThat(FormViewRoutes.resolveActionPath("../form/formrourke2020complete.jsp?demographic_no=")).isNull();
        assertThat(FormViewRoutes.resolveActionPath("../form/formrourke2009complete.jsp?demographic_no=")).isNull();
        assertThat(FormViewRoutes.resolveActionPath("../form/formannual.jsp?demographic_no=")).isNull();
    }

    @Test
    void shouldRecognizeRetiredLabEntryAsOriginalView_andRetireTheHtmlPrintPage() {
        assertThat(FormViewRoutes.isOriginalView(null)).isFalse();
        assertThat(FormViewRoutes.isOriginalView("formlabreq")).isFalse();
        assertThat(FormViewRoutes.isOriginalView("form/formlabreq")).isTrue();
        assertThat(FormViewRoutes.isRetiredActionPath("/form/formlabreq")).isTrue();
        assertThat(FormViewRoutes.isOriginalView("form/formlabreqprint")).isFalse();
        assertThat(FormViewRoutes.resolveActionPath("/form/formlabreqprint.jsp")).isNull();
    }

    @Test
    void shouldResolveActiveLegacyFormJsp_toItsAddress() {
        assertThat(FormViewRoutes.resolveActionPath("/form/formDischargeSummary.jsp?demographic_no="))
                .isEqualTo("/form/formDischargeSummary?demographic_no=");
    }

    @Test
    void shouldResolveLegacyFormXmlUploadJsp_toExplicitPageRoute() {
        assertThat(FormViewRoutes.resolveActionPath("/form/formXmlUpload.jsp"))
                .isEqualTo("/form/formXmlUpload");
        assertThat(FormViewRoutes.resolveActionPath("/form/formXmlUpload.jsp?source=legacy"))
                .isEqualTo("/form/formXmlUpload?source=legacy");
    }

    @Test
    void shouldResolveSpecialLegacyRoutes_andRetireBpmh() {
        assertThat(FormViewRoutes.resolveActionPath("../form/forwardshortcutname.jsp?formname=Rourke"))
                .isEqualTo("/form/forwardshortcutname?formname=Rourke");
        assertThat(FormViewRoutes.resolveActionPath("/form/pharmaForms/formBPMH.jsp")).isNull();
        assertThat(FormViewRoutes.isRetiredActionPath("/formBPMH")).isTrue();
    }

    @Test
    void shouldRetireBcSeededBpmhLink() {
        // The BC seed's encounterForm row for BPMH (#4732) is now retired.
        assertThat(FormViewRoutes.resolveActionPath("../formBPMH.do?demographic_no=")).isNull();
        assertThat(FormViewRoutes.resolveActionPath("/formBPMH.do")).isNull();
    }

    @Test
    void shouldReturnNull_forRemovedEcaresRoute() {
        // eCARES was removed; legacy form links must no longer resolve to the
        // deleted route.
        assertThat(FormViewRoutes.resolveActionPath("/form/eCARES/formeCARES.jsp")).isNull();
    }

    @Test
    void shouldRejectUnsafeLegacyFormPath() {
        assertThat(FormViewRoutes.resolveActionPath("/form/../../WEB-INF/web.xml")).isNull();
        assertThat(FormViewRoutes.resolveActionPath("/WEB-INF/jsp/form/formDischargeSummary.jsp")).isNull();
    }

    @Test
    void shouldRejectLegacyPathsOutsideWildcardAllowlist() {
        assertThat(FormViewRoutes.resolveActionPath("/form/eCARES/sections/info.jsp")).isNull();
        assertThat(FormViewRoutes.resolveActionPath("/form/formSaveAndExit.jsp")).isNull();
        assertThat(FormViewRoutes.isAllowedWildcardFormView("formDischargeSummary")).isTrue();
        assertThat(FormViewRoutes.isAllowedWildcardFormView("formcounsellorassessment")).isTrue();
        assertThat(FormViewRoutes.isAllowedWildcardFormView("formreceptionassessment")).isTrue();
        assertThat(FormViewRoutes.isAllowedWildcardFormView("formselect")).isTrue();
        assertThat(FormViewRoutes.isAllowedWildcardFormView("formannual")).isFalse();
        assertThat(FormViewRoutes.isAllowedWildcardFormView("formXmlUpload")).isFalse();
        assertThat(FormViewRoutes.isAllowedWildcardFormView("eCARES/sections/info")).isFalse();
    }

    @Test
    void shouldResolveInternalViewFromFormLink_forKeptAndRetiredOriginalViews() {
        assertThat(FormViewRoutes.resolveInternalViewFromFormLink("formDischargeSummary.jsp"))
                .isEqualTo("/WEB-INF/jsp/form/formDischargeSummary.jsp");
        assertThat(FormViewRoutes.resolveInternalViewFromFormLink("formannual.jsp"))
                .isEqualTo("/WEB-INF/jsp/form/formannual.jsp");
        assertThat(FormViewRoutes.resolveInternalViewFromFormLink("../formannual.jsp")).isNull();
    }

    @Test
    void shouldResolveExtensionlessFormLink_whenViewIsKeptOrRetiredOriginal() {
        assertThat(FormViewRoutes.resolveInternalViewFromFormLink("formDischargeSummary"))
                .isEqualTo("/WEB-INF/jsp/form/formDischargeSummary.jsp");
        assertThat(FormViewRoutes.resolveInternalViewFromFormLink("formrourke2017complete"))
                .isEqualTo("/WEB-INF/jsp/form/formrourke2017complete.jsp");
        assertThat(FormViewRoutes.resolveInternalViewFromFormLink("formrourke2017complete.jsp"))
                .isEqualTo("/WEB-INF/jsp/form/formrourke2017complete.jsp");
    }

    @Test
    void shouldRejectExtensionlessFormLink_whenViewIsUnknownOrUnsafe() {
        for (String link : new String[] {null, "", "unknown", "../formrourke2017complete",
                "formrourke2017complete?x=1", "/WEB-INF/web.xml", "formSaveAndExit"}) {
            assertThat(FormViewRoutes.resolveInternalViewFromFormLink(link)).as(link).isNull();
        }
    }

}
