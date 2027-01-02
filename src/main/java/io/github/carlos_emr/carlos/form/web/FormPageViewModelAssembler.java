/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.form.web;

import java.util.Optional;
import java.util.Properties;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.form.RehabStudyFormService;
import io.github.carlos_emr.carlos.form.RehabStudyFormType;
import io.github.carlos_emr.carlos.form.RehabStudyForms;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Reads what the page of a medical form draws by delegating to each form family's assembler.
 *
 * @since 2026-12-31
 */
@Service
public class FormPageViewModelAssembler {

    private final RehabStudyFormService questionnaires;
    private final AnnualAndLabReqFormPageAssembler annualAndLabReq;
    private final BcAr2007FormPageAssembler bcAr2007;
    private final BcAr2012FormPageAssembler bcAr2012;
    private final BcAr2020FormPageAssembler bcAr2020;
    private final BcArClassicFormPageAssembler bcArClassic;
    private final BcNewbornFormPageAssembler bcNewborn;
    private final BcPerinatalOtherFormPageAssembler bcPerinatalOther;
    private final ClinicalPartAFormPageAssembler clinicalPartA;
    private final ClinicalPartBFormPageAssembler clinicalPartB;
    private final MentalHealthFormPageAssembler mentalHealth;
    private final RehabStudyPartAFormPageAssembler rehabStudyPartA;
    private final RehabStudyPartBFormPageAssembler rehabStudyPartB;
    private final RhAndGrowthFormPageAssembler rhAndGrowth;

    public FormPageViewModelAssembler(
            RehabStudyFormService questionnaires,
            AnnualAndLabReqFormPageAssembler annualAndLabReq,
            BcAr2007FormPageAssembler bcAr2007,
            BcAr2012FormPageAssembler bcAr2012,
            BcAr2020FormPageAssembler bcAr2020,
            BcArClassicFormPageAssembler bcArClassic,
            BcNewbornFormPageAssembler bcNewborn,
            BcPerinatalOtherFormPageAssembler bcPerinatalOther,
            ClinicalPartAFormPageAssembler clinicalPartA,
            ClinicalPartBFormPageAssembler clinicalPartB,
            MentalHealthFormPageAssembler mentalHealth,
            RehabStudyPartAFormPageAssembler rehabStudyPartA,
            RehabStudyPartBFormPageAssembler rehabStudyPartB,
            RhAndGrowthFormPageAssembler rhAndGrowth) {
        this.questionnaires = questionnaires;
        this.annualAndLabReq = annualAndLabReq;
        this.bcAr2007 = bcAr2007;
        this.bcAr2012 = bcAr2012;
        this.bcAr2020 = bcAr2020;
        this.bcArClassic = bcArClassic;
        this.bcNewborn = bcNewborn;
        this.bcPerinatalOther = bcPerinatalOther;
        this.clinicalPartA = clinicalPartA;
        this.clinicalPartB = clinicalPartB;
        this.mentalHealth = mentalHealth;
        this.rehabStudyPartA = rehabStudyPartA;
        this.rehabStudyPartB = rehabStudyPartB;
        this.rhAndGrowth = rhAndGrowth;
    }

    /**
     * Resolves a form view model and optional dispatched view without a session draft.
     *
     * @param request FormPageRequest request context
     * @return Optional&lt;FormPageResolution&gt; assembled view model, or empty if unhandled
     */
    public Optional<FormPageResolution> resolve(FormPageRequest request) {
        return resolve(request, null);
    }

    /**
     * Resolves a form view model and optional dispatched view, passing an optional session handoff draft for lab
     * requisition forms.
     *
     * @param request      FormPageRequest request context
     * @param sessionDraft Properties optional prenatal session draft for {@code formlabreq07}/{@code formlabreq10}
     * @return Optional&lt;FormPageResolution&gt; assembled view model, or empty if unhandled
     */
    public Optional<FormPageResolution> resolve(FormPageRequest request, Properties sessionDraft) {
        if (request == null || request.view() == null) {
            return Optional.empty();
        }
        return switch (request.view()) {
            case "formSF36" -> Optional.of(FormPageResolution.ofModel(
                    questionnaire(request.user(), request.view(), request.demographicNo(), request.formId(), request.viewOnly())));
            case "formannual", "formannualV2", "formannualfemale", "formannualfemaleV2",
                    "formannualfemaleprint", "formannualmale", "formannualmaleV2",
                    "formlabreq" -> annualAndLabReq.resolve(request);
            case "formlabreq07", "formlabreq10" -> annualAndLabReq.resolve(request, sessionDraft);
            case "formbcar2007", "formbcar2007pg1", "formbcar2007pg2", "formbcar2007pg3" ->
                    bcAr2007.resolve(request);
            case "formbcar2012", "formbcar2012pg1", "formbcar2012pg2", "formbcar2012pg3" ->
                    bcAr2012.resolve(request);
            case "formBCAR2020pg1", "formBCAR2020pg2", "formBCAR2020pg3",
                    "formBCAR2020pg4", "formBCAR2020pg5", "formBCAR2020Attachments",
                    "demographicMeasurementModal" -> bcAr2020.resolve(request);
            case "formbcar", "formbcarpg1", "formbcarpg2", "formbcarpg3",
                    "formbcarpg1namepopup" -> bcArClassic.resolve(request);
            case "formbcnewborn", "formBCNewBorn2008",
                    "formbcnewbornpg1", "formbcnewbornpg2", "formbcnewbornpg3",
                    "formBCNewBorn2008pg1", "formBCNewBorn2008pg2", "formBCNewBorn2008pg3" ->
                    bcNewborn.resolve(request);
            case "formbchp", "formbchppg1", "formbchppg2", "formbcclientchartchecklist",
                    "formbcbirthsummo", "formbcbirthsummo2008", "formbcinr" ->
                    bcPerinatalOther.resolve(request);
            case "formadfv2", "formalpha", "formimmunallergy", "formchf",
                    "formConsultant", "formCounseling", "formInvoice" ->
                    clinicalPartA.resolve(request);
            case "formcounsellorassessment", "formmmse", "formperimenopausal",
                    "formreceptionassessment", "formpalliativecare",
                    "formPositionHazard", "formSelfAssessment" ->
                    clinicalPartB.resolve(request);
            case "formmentalhealth", "formmhreferral", "formmhassessment", "formmhoutcome",
                    "formmhreferralprint", "formmhassessmentprint", "formmhoutcomeprint",
                    "formMentalHealthForm1", "formMentalHealthForm14", "formMentalHealthForm42" ->
                    mentalHealth.resolve(request);
            case "form2minwalk", "formCESD", "formInternetAccess", "formSF36caregiver",
                    "formSatisfactionScale", "formcaregiver", "formcostquestionnaire",
                    "formfalls", "formgripstrength", "formhomefalls", "formintakeinfo" ->
                    rehabStudyPartA.resolve(request);
            case "formlatelifeFDIdisability", "formlatelifeFDIfunction",
                    "formselfadministered", "formselfefficacy", "formselfmanagement",
                    "formtreatmentpref", "formlatelifedisabilityvisualAid1",
                    "formlatelifedisabilityvisualAid2", "formlatelifefunctionvisualAid1",
                    "formlatelifefunctionvisualAid2" ->
                    rehabStudyPartB.resolve(request);
            case "formRhImmuneGlobulin", "addRhInjection", "RhInjectionDisplay",
                    "formGrowth0_36", "formGrowth0_36Print",
                    "formGrowthChart", "formGrowthChartPrint",
                    "formDischargeSummary", "formDischargeSummaryPrint" ->
                    rhAndGrowth.resolve(request);
            default -> Optional.empty();
        };
    }

    /**
     * @param view   the name of the page, such as {@code formSF36}
     * @param formId the saved version as the request names it; nothing or 0 for a new form
     * @return empty for a page that reads its record itself or does not return a {@link FormPageViewModel}
     * @throws SecurityException     if the user may not read the form of this patient, or it is no form of this patient
     * @throws NumberFormatException if the version is no number; an empty form would look like a lost record
     */
    public Optional<FormPageViewModel> assemble(LoggedInInfo user, String view, int patient, String formId, boolean viewOnly) {
        return switch (view) {
            case "formSF36" -> Optional.of(questionnaire(user, view, patient, version(formId), viewOnly));
            default -> Optional.empty();
        };
    }

    private static int version(String formId) {
        return StringUtils.isBlank(formId) ? 0 : Integer.parseInt(formId.trim());
    }

    private FormPageViewModel questionnaire(LoggedInInfo user, String view, int patient, int formId, boolean viewOnly) {
        RehabStudyFormType<?> type = RehabStudyForms.forView(view).orElseThrow();
        return new FormPageViewModel(view + ".jsp", formId, viewOnly,
                questionnaires.load(user, type, patient, formId).entrySet().stream()
                        .collect(Collectors.toMap(value -> (String) value.getKey(), value -> (String) value.getValue())));
    }
}
