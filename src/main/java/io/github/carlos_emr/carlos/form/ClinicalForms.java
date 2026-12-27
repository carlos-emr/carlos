/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.form.ClinicalFormType.ProvinceScope;
import io.github.carlos_emr.carlos.form.model.clinical.FormAdfV2;
import io.github.carlos_emr.carlos.form.model.clinical.FormAlpha;
import io.github.carlos_emr.carlos.form.model.clinical.FormAnnual;
import io.github.carlos_emr.carlos.form.model.clinical.FormAnnualV2;
import io.github.carlos_emr.carlos.form.model.clinical.FormBCClientChartChecklist;
import io.github.carlos_emr.carlos.form.model.clinical.FormBCHP;
import io.github.carlos_emr.carlos.form.model.clinical.FormChf;
import io.github.carlos_emr.carlos.form.model.clinical.FormConsult;
import io.github.carlos_emr.carlos.form.model.clinical.FormCounseling;
import io.github.carlos_emr.carlos.form.model.clinical.FormDischargeSummary;
import io.github.carlos_emr.carlos.form.model.clinical.FormGrowthChart;
import io.github.carlos_emr.carlos.form.model.clinical.FormImmunAllergy;
import io.github.carlos_emr.carlos.form.model.clinical.FormMMSE;
import io.github.carlos_emr.carlos.form.model.clinical.FormMentalHealth;
import io.github.carlos_emr.carlos.form.model.clinical.FormMentalHealthForm1;
import io.github.carlos_emr.carlos.form.model.clinical.FormMentalHealthForm14;
import io.github.carlos_emr.carlos.form.model.clinical.FormMentalHealthForm42;
import io.github.carlos_emr.carlos.form.model.clinical.FormPalliativeCare;
import io.github.carlos_emr.carlos.form.model.clinical.FormPeriMenopausal;
import io.github.carlos_emr.carlos.form.model.clinical.FormPositionHazard;
import io.github.carlos_emr.carlos.form.model.clinical.FormReceptionAssessment;
import io.github.carlos_emr.carlos.form.model.clinical.FormSelfAssessment;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Registry of the 22 single-table clinical forms migrated from JDBC {@code Frm*Record} classes
 * to JPA entities (issue #5693).
 *
 * <p>Fifteen forms retired their {@code Frm*Record} classes completely and are routed by
 * {@link FrmRecordFactory} directly to {@link ClinicalForm}. Seven forms keep thin
 * {@link ClinicalForm} subclasses because existing JSP pages import their constants or call
 * extra provider/CAISI helper methods ({@code FrmchfRecord}, {@code FrmConsultantRecord},
 * {@code FrmDischargeSummaryRecord}, {@code FrmMentalHealthRecord},
 * {@code FrmMentalHealthForm1Record}, {@code FrmMentalHealthForm14Record},
 * {@code FrmMentalHealthForm42Record}).</p>
 *
 * @since 2026-12-26
 */
public final class ClinicalForms {
    static final ClinicalFormType<FormAdfV2> ADF_V2 = new ClinicalFormType<>(
            "AdfV2", Set.of("formadfv2"), "formAdfV2",
            FormAdfV2.class, FormAdfV2::new, FormAdfV2.columns(),
            ClinicalFormValues.DEFAULT_DATE_FORMAT, ProvinceScope.COMMON, false);

    static final ClinicalFormType<FormAlpha> ALPHA = new ClinicalFormType<>(
            "Alpha", Set.of("formalpha"), "formAlpha",
            FormAlpha.class, FormAlpha::new, FormAlpha.columns(),
            ClinicalFormValues.DEFAULT_DATE_FORMAT, ProvinceScope.COMMON, false);

    static final ClinicalFormType<FormAnnual> ANNUAL = new ClinicalFormType<>(
            "Annual", Set.of("formannual", "formannualfemale", "formannualmale", "formannualfemaleprint"),
            "formAnnual", FormAnnual.class, FormAnnual::new, FormAnnual.columns(),
            ClinicalFormValues.DEFAULT_DATE_FORMAT, ProvinceScope.COMMON, false);

    static final ClinicalFormType<FormAnnualV2> ANNUAL_V2 = new ClinicalFormType<>(
            "AnnualV2", Set.of("formannualV2", "formannualfemaleV2", "formannualmaleV2"),
            "formAnnualV2", FormAnnualV2.class, FormAnnualV2::new, FormAnnualV2.columns(),
            ClinicalFormValues.DEFAULT_DATE_FORMAT, ProvinceScope.COMMON, false);

    static final ClinicalFormType<FormBCClientChartChecklist> BC_CLIENT_CHART_CHECKLIST = new ClinicalFormType<>(
            "BCClientChartChecklist", Set.of("formbcclientchartchecklist"), "formBCClientChartChecklist",
            FormBCClientChartChecklist.class, FormBCClientChartChecklist::new, FormBCClientChartChecklist.columns(),
            ClinicalFormValues.DAY_FIRST_DATE_FORMAT, ProvinceScope.BC_ONLY, false);

    static final ClinicalFormType<FormBCHP> BCHP = new ClinicalFormType<>(
            "BCHP", Set.of("formbchp", "formbchppg1", "formbchppg2"), "formBCHP",
            FormBCHP.class, FormBCHP::new, FormBCHP.columns(),
            ClinicalFormValues.DAY_FIRST_DATE_FORMAT, ProvinceScope.COMMON, false);

    static final ClinicalFormType<FormChf> CHF = new ClinicalFormType<>(
            "chf", Set.of("formchf"), "formchf",
            FormChf.class, FormChf::new, FormChf.columns(),
            ClinicalFormValues.DEFAULT_DATE_FORMAT, ProvinceScope.COMMON, true);

    static final ClinicalFormType<FormConsult> CONSULTANT = new ClinicalFormType<>(
            "Consultant", Set.of("formConsultant"), "formConsult",
            FormConsult.class, FormConsult::new, FormConsult.columns(),
            ClinicalFormValues.DEFAULT_DATE_FORMAT, ProvinceScope.COMMON, true);

    static final ClinicalFormType<FormCounseling> COUNSELING = new ClinicalFormType<>(
            "Counseling", Set.of("formCounseling"), "formCounseling",
            FormCounseling.class, FormCounseling::new, FormCounseling.columns(),
            ClinicalFormValues.DAY_FIRST_DATE_FORMAT, ProvinceScope.COMMON, false);

    static final ClinicalFormType<FormDischargeSummary> DISCHARGE_SUMMARY = new ClinicalFormType<>(
            "DischargeSummary", Set.of("formDischargeSummary", "formDischargeSummaryPrint"), "formDischargeSummary",
            FormDischargeSummary.class, FormDischargeSummary::new, FormDischargeSummary.columns(),
            ClinicalFormValues.DEFAULT_DATE_FORMAT, ProvinceScope.COMMON, true);

    static final ClinicalFormType<FormGrowthChart> GROWTH_CHART = new ClinicalFormType<>(
            "GrowthChart", Set.of("formGrowthChart"), "formGrowthChart",
            FormGrowthChart.class, FormGrowthChart::new, FormGrowthChart.columns(),
            ClinicalFormValues.DEFAULT_DATE_FORMAT, ProvinceScope.COMMON, false);

    static final ClinicalFormType<FormImmunAllergy> IMMUN_ALLERGY = new ClinicalFormType<>(
            "ImmunAllergy", Set.of("formimmunallergy"), "formImmunAllergy",
            FormImmunAllergy.class, FormImmunAllergy::new, FormImmunAllergy.columns(),
            ClinicalFormValues.DEFAULT_DATE_FORMAT, ProvinceScope.COMMON, false);

    static final ClinicalFormType<FormMentalHealth> MENTAL_HEALTH = new ClinicalFormType<>(
            "MentalHealth", Set.of("formmentalhealth", "formmhreferral", "formmhassessment", "formmhoutcome"),
            "formMentalHealth", FormMentalHealth.class, FormMentalHealth::new, FormMentalHealth.columns(),
            ClinicalFormValues.DEFAULT_DATE_FORMAT, ProvinceScope.COMMON, true);

    static final ClinicalFormType<FormMentalHealthForm1> MENTAL_HEALTH_FORM_1 = new ClinicalFormType<>(
            "MentalHealthForm1", Set.of("formMentalHealthForm1"), "formMentalHealthForm1",
            FormMentalHealthForm1.class, FormMentalHealthForm1::new, FormMentalHealthForm1.columns(),
            ClinicalFormValues.DEFAULT_DATE_FORMAT, ProvinceScope.COMMON, true);

    static final ClinicalFormType<FormMentalHealthForm14> MENTAL_HEALTH_FORM_14 = new ClinicalFormType<>(
            "MentalHealthForm14", Set.of("formMentalHealthForm14"), "formMentalHealthForm14",
            FormMentalHealthForm14.class, FormMentalHealthForm14::new, FormMentalHealthForm14.columns(),
            ClinicalFormValues.DEFAULT_DATE_FORMAT, ProvinceScope.COMMON, true);

    static final ClinicalFormType<FormMentalHealthForm42> MENTAL_HEALTH_FORM_42 = new ClinicalFormType<>(
            "MentalHealthForm42", Set.of("formMentalHealthForm42"), "formMentalHealthForm42",
            FormMentalHealthForm42.class, FormMentalHealthForm42::new, FormMentalHealthForm42.columns(),
            ClinicalFormValues.DEFAULT_DATE_FORMAT, ProvinceScope.COMMON, true);

    static final ClinicalFormType<FormMMSE> MMSE = new ClinicalFormType<>(
            "MMSE", Set.of("formmmse"), "formMMSE",
            FormMMSE.class, FormMMSE::new, FormMMSE.columns(),
            ClinicalFormValues.DEFAULT_DATE_FORMAT, ProvinceScope.COMMON, false);

    static final ClinicalFormType<FormPalliativeCare> PALLIATIVE_CARE = new ClinicalFormType<>(
            "PalliativeCare", Set.of("formpalliativecare"), "formPalliativeCare",
            FormPalliativeCare.class, FormPalliativeCare::new, FormPalliativeCare.columns(),
            ClinicalFormValues.DEFAULT_DATE_FORMAT, ProvinceScope.COMMON, false);

    static final ClinicalFormType<FormPeriMenopausal> PERI_MENOPAUSAL = new ClinicalFormType<>(
            "PeriMenopausal", Set.of("formperimenopausal"), "formPeriMenopausal",
            FormPeriMenopausal.class, FormPeriMenopausal::new, FormPeriMenopausal.columns(),
            ClinicalFormValues.DEFAULT_DATE_FORMAT, ProvinceScope.COMMON, false);

    static final ClinicalFormType<FormPositionHazard> POSITION_HAZARD = new ClinicalFormType<>(
            "PositionHazard", Set.of("formPositionHazard"), "formPositionHazard",
            FormPositionHazard.class, FormPositionHazard::new, FormPositionHazard.columns(),
            ClinicalFormValues.DEFAULT_DATE_FORMAT, ProvinceScope.ONTARIO_ONLY, false);

    static final ClinicalFormType<FormReceptionAssessment> RECEPTION_ASSESSMENT = new ClinicalFormType<>(
            "ReceptionAssessment", Set.of("formreceptionassessment"), "formreceptionassessment",
            FormReceptionAssessment.class, FormReceptionAssessment::new, FormReceptionAssessment.columns(),
            ClinicalFormValues.DEFAULT_DATE_FORMAT, ProvinceScope.COMMON, false);

    static final ClinicalFormType<FormSelfAssessment> SELF_ASSESSMENT = new ClinicalFormType<>(
            "SelfAssessment", Set.of("formSelfAssessment"), "formSelfAssessment",
            FormSelfAssessment.class, FormSelfAssessment::new, FormSelfAssessment.columns(),
            ClinicalFormValues.DAY_FIRST_DATE_FORMAT, ProvinceScope.COMMON, false);

    private static final List<ClinicalFormType<?>> TYPES = List.of(
            ADF_V2,
            ALPHA,
            ANNUAL,
            ANNUAL_V2,
            BC_CLIENT_CHART_CHECKLIST,
            BCHP,
            CHF,
            CONSULTANT,
            COUNSELING,
            DISCHARGE_SUMMARY,
            GROWTH_CHART,
            IMMUN_ALLERGY,
            MENTAL_HEALTH,
            MENTAL_HEALTH_FORM_1,
            MENTAL_HEALTH_FORM_14,
            MENTAL_HEALTH_FORM_42,
            MMSE,
            PALLIATIVE_CARE,
            PERI_MENOPAUSAL,
            POSITION_HAZARD,
            RECEPTION_ASSESSMENT,
            SELF_ASSESSMENT);

    private ClinicalForms() { }

    /** @return every registered clinical form type, in form-class order */
    public static List<ClinicalFormType<?>> all() {
        return TYPES;
    }

    /**
     * @param formClass the router's exact, case-sensitive {@code form_class} name; may be {@code null}
     * @return the matching form descriptor, or empty when not registered here
     */
    public static Optional<ClinicalFormType<?>> forFormClass(String formClass) {
        return TYPES.stream().filter(type -> type.formClass().equals(formClass)).findFirst();
    }

    /**
     * @param view the exact, case-sensitive {@code form/<view>} route name; may be {@code null}
     * @return the matching form descriptor whose JSP renders that view, or empty for any other page
     */
    public static Optional<ClinicalFormType<?>> forView(String view) {
        return view == null ? Optional.empty()
                : TYPES.stream().filter(type -> type.views().contains(view)).findFirst();
    }
}
