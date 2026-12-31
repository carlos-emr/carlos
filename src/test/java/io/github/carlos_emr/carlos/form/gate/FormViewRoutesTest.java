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
    void shouldRecognizeRetiredAddresses_withoutOfferingABuiltInReader() {
        for (String view : new String[]{"formmentalhealth", "formmhreferral", "formmhassessment", "formmhoutcome",
                "formmhreferralprint", "formmhassessmentprint", "formmhoutcomeprint"}) {
            assertThat(FormViewRoutes.isOriginalView("form/" + view)).isTrue();
            assertThat(FormViewRoutes.resolveActionPath("../form/" + view + ".jsp?demographic_no=")).isNull();
            assertThat(FormViewRoutes.isAllowedWildcardFormView(view)).isFalse();
            assertThat(FormViewRoutes.resolveInternalViewFromFormLink(view)).endsWith("/" + view + ".jsp");
        }
    }

    @Test
    void shouldResolveRegisteredLegacySetupFormWithoutChangingItsPatientQuery() {
        assertThat(FormViewRoutes.resolveActionPath("../form/SetupForm.do?formName=VTForm&demographic_no="))
                .isEqualTo("/form/SetupForm?formName=VTForm&demographic_no=");
        assertThat(FormViewRoutes.resolveActionPath("/form/SetupForm?formName=VTForm&demographic_no=101"))
                .isEqualTo("/form/SetupForm?formName=VTForm&demographic_no=101");
        assertThat(FormViewRoutes.resolveActionPath("/form/ArbitraryAction.do?demographic_no=101")).isNull();
    }

    @Test
    void shouldResolveActionRoutes_forEncounterFormDbValues() {
        // Regression: these strings are stored in the encounterForm.form_value column
        // (seeded in the Flyway baseline, database/mysql/migration/**).
        // EctDisplayForm2Action concatenates them with the demographic number to
        // build the "add new form" popup URL, so they must resolve to a valid
        // extensionless Struts action route (not the moved /form/*.jsp path which
        // now returns 404).
        assertThat(FormViewRoutes.resolveActionPath("../form/formrourke2017complete.jsp?demographic_no="))
                .isEqualTo("/form/formrourke2017complete?demographic_no=");
        assertThat(FormViewRoutes.resolveActionPath("../form/formrourke2020complete.jsp?demographic_no="))
                .isEqualTo("/form/formrourke2020complete?demographic_no=");
        assertThat(FormViewRoutes.resolveActionPath("../form/formrourke2009complete.jsp?demographic_no="))
                .isEqualTo("/form/formrourke2009complete?demographic_no=");
        assertThat(FormViewRoutes.resolveActionPath("../form/formannual.jsp?demographic_no="))
                .isEqualTo("/form/formannual?demographic_no=");
    }

    @Test
    void shouldKeepLabEntryButRetireTheHtmlPrintPage() {
        assertThat(FormViewRoutes.isOriginalView(null)).isFalse();
        assertThat(FormViewRoutes.isOriginalView("formlabreq")).isFalse();
        assertThat(FormViewRoutes.isOriginalView("form/formlabreq")).isTrue();
        assertThat(FormViewRoutes.isOriginalView("form/formlabreqprint")).isFalse();
        assertThat(FormViewRoutes.resolveActionPath("/form/formlabreqprint.jsp")).isNull();
    }

    @Test
    void shouldResolveLegacyFormJspToActionRoute() {
        assertThat(FormViewRoutes.resolveActionPath("/form/formannual.jsp?demographic_no="))
                .isEqualTo("/form/formannual?demographic_no=");
    }

    @Test
    void shouldResolveLegacyFormXmlUploadJsp_toExplicitPageRoute() {
        assertThat(FormViewRoutes.resolveActionPath("/form/formXmlUpload.jsp"))
                .isEqualTo("/form/formXmlUpload");
        assertThat(FormViewRoutes.resolveActionPath("/form/formXmlUpload.jsp?source=legacy"))
                .isEqualTo("/form/formXmlUpload?source=legacy");
    }

    @Test
    void shouldResolveSpecialLegacyRoutes() {
        assertThat(FormViewRoutes.resolveActionPath("../form/forwardshortcutname.jsp?formname=Rourke"))
                .isEqualTo("/form/forwardshortcutname?formname=Rourke");
        assertThat(FormViewRoutes.resolveActionPath("/form/pharmaForms/formBPMH.jsp"))
                .isEqualTo("/formBPMH");
    }

    @Test
    void shouldResolveBcSeededBpmhLink_toExtensionlessRoute() {
        // The BC seed's encounterForm row for BPMH (#4732).
        assertThat(FormViewRoutes.resolveActionPath("../formBPMH.do?demographic_no="))
                .isEqualTo("/formBPMH?demographic_no=");
        assertThat(FormViewRoutes.resolveActionPath("/formBPMH.do"))
                .isEqualTo("/formBPMH");
    }

    @Test
    void shouldReturnNull_forRemovedEcaresRoute() {
        // eCARES was removed; legacy form links must no longer resolve to the
        // deleted Struts route.
        assertThat(FormViewRoutes.resolveActionPath("/form/eCARES/formeCARES.jsp")).isNull();
    }

    @Test
    void shouldRejectUnsafeLegacyFormPath() {
        assertThat(FormViewRoutes.resolveActionPath("/form/../../WEB-INF/web.xml")).isNull();
        assertThat(FormViewRoutes.resolveActionPath("/WEB-INF/jsp/form/formannual.jsp")).isNull();
    }

    @Test
    void shouldRejectLegacyPathsOutsideWildcardAllowlist() {
        assertThat(FormViewRoutes.resolveActionPath("/form/eCARES/sections/info.jsp")).isNull();
        assertThat(FormViewRoutes.resolveActionPath("/form/formSaveAndExit.jsp")).isNull();
        assertThat(FormViewRoutes.isAllowedWildcardFormView("formannual")).isTrue();
        assertThat(FormViewRoutes.isAllowedWildcardFormView("formXmlUpload")).isFalse();
        assertThat(FormViewRoutes.isAllowedWildcardFormView("eCARES/sections/info")).isFalse();
    }

    @Test
    void shouldResolveInternalViewFromFormLink() {
        assertThat(FormViewRoutes.resolveInternalViewFromFormLink("formannual.jsp"))
                .isEqualTo("/WEB-INF/jsp/form/formannual.jsp");
        assertThat(FormViewRoutes.resolveInternalViewFromFormLink("../formannual.jsp")).isNull();
    }
    @Test
    void shouldResolveExtensionlessFormLink_whenViewIsAllowed() {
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
