/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.carlosrx.CarlosRxAllergyWrite;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;

import java.io.IOException;
import java.time.YearMonth;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.prescript.data.AllergyAtcClass;
import io.github.carlos_emr.carlos.prescript.data.AllergyDrugIdentifierResolver;
import io.github.carlos_emr.carlos.prescript.data.RxDrugData;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;


import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public final class RxAddAllergyController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;

    public RxAddAllergyController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Handles allergy mutations for users with {@code _allergy} write privilege.
     * Requests must use {@code POST}; other methods return HTTP 405 with
     * {@code Allow: POST} and {@link #NONE}. Missing, malformed, or
     * mismatched rendered patient context returns HTTP 403 and {@link #NONE}.
     * An amendment ({@code allergyToArchive}) of an allergy that is no longer active returns
     * HTTP 409 and {@link #NONE} without writing anything (issue #4410).
     * An {@code atc} parameter that is not an ATC class code returns HTTP 400 and {@link #NONE};
     * a valid one is stored for an ATC class allergen (type 8, issue #4576). A start date that is not
     * a real {@code yyyy}, {@code yyyy-mm} or {@code yyyy-mm-dd}, and a new age of onset that is not a
     * whole number, also return HTTP 400; {@code X-Allergy-Invalid-Field} names the refused field.
     * The exact identity an old Penicillin or Sulfa shortcut posted (its fixed DrugRef id, type 10 and its
     * description) is saved as that shortcut's ATC class allergen instead.
     * Valid add and amendment requests return {@link #SUCCESS}.
     */
    public String execute(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_allergy", "w", null)) {
            throw new SecurityException("missing required sec object (_allergy)");
        }

        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        // The write target is the patient the request explicitly names (demographicNo), never the
        // session's last-opened Rx patient (per-patient state, #3875). The rendered form's own
        // formDemographicNo must name that same patient: a request naming one patient while the
        // form carries another is refused rather than written to either. This replaces the old
        // equality check against the shared "Patient" session attribute.
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_allergy", "w");
        RxPatientData.Patient patient = null;
        if (bean != null && isSamePatient(request.getParameter("formDemographicNo"), bean.getDemographicNo())) {
            patient = RxSessionBeanResolver.resolvePatient(request, bean.getDemographicNo());
        }
        if (patient == null) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return NONE;
        }

        // Resolve the redirect context before claiming the save or changing the chart.
        chartContext = ChartProgramContext.token(request);
        String id = request.getParameter("ID");

            if (id == null || "null".equals(id)) {
            id = "";
        }

        String name = request.getParameter("name");
        String type = request.getParameter("type");
        String description = request.getParameter("reactionDescription");

        String startDate = StringUtils.trimToEmpty(request.getParameter("startDate"));
        String ageOfOnset = request.getParameter("ageOfOnset");
        String severityOfReaction = request.getParameter("severityOfReaction");
        String onSetOfReaction = request.getParameter("onSetOfReaction");
        String lifeStage = request.getParameter("lifeStage");
        String allergyToArchive = request.getParameter("allergyToArchive");

        // An edit must name an existing allergy of this patient before its replacement is
        // persisted. Otherwise a stale or cross-patient form silently becomes a new allergy.
        Integer archiveId = null;
        Allergy original = null;
        if (allergyToArchive != null && !allergyToArchive.isEmpty() && !"null".equals(allergyToArchive)) {
            try {
                archiveId = Integer.valueOf(allergyToArchive);
                if (archiveId <= 0) {
                    throw new NumberFormatException("Non-positive allergy id");
                }
            } catch (NumberFormatException _) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
            original = patient.getAllergy(archiveId);
            if (original == null) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN);
                return NONE;
            }
        }

        String nonDrug = request.getParameter("nonDrug");

        // The class shortcuts send the ATC class they file the allergy under (#4576). A code that
        // is sent must be one: a malformed code would save a class allergy that no prescription
        // can be compared against.
        String atc = StringUtils.trimToNull(request.getParameter("atc"));
        if (atc != null && AllergyAtcClass.classCode(atc) == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        // The dates are read leniently below, which would file another real date (or none) under
        // the one that was typed.
        if (!isStartDate(startDate)) {
            return refuseField(response, "startDate");
        }
        // An imported allergy can hold other text; an amendment that leaves it alone keeps it.
        if (!isAgeOfOnset(ageOfOnset) && (original == null || !ageOfOnset.equals(original.getAgeOfOnset()))) {
            return refuseField(response, "ageOfOnset");
        }

        // Retry safety (#3488): the dialogue keeps its entries after a failed save and resubmits
        // the same saveToken, so a retry whose first attempt actually persisted must not add a
        // second allergy. Claimed only after every validation above so a rejected request
        // never burns the token.
        String saveToken = request.getParameter("saveToken");
        if (!AllergySaveTokens.isAcceptable(saveToken)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        jakarta.servlet.http.HttpSession session = request.getSession();
        String fingerprint = AllergySaveTokens.fingerprint(id, name, type, description, startDate,
                ageOfOnset, severityOfReaction, onSetOfReaction, lifeStage, allergyToArchive, nonDrug,
                String.valueOf(patient.getDemographicNo()), atc);
        AllergySaveTokens.Claim claim = AllergySaveTokens.claim(session, saveToken, fingerprint);
        if (claim == AllergySaveTokens.Claim.ALREADY_SAVED) {
            demographicNo = patient.getDemographicNo();
            return succeed(patient.getDemographicNo());
        }
        if (claim == AllergySaveTokens.Claim.IN_PROGRESS || claim == AllergySaveTokens.Claim.PAYLOAD_MISMATCH) {
            // A mismatch means an earlier attempt with this token may already have been saved with
            // different values; refuse rather than report values as saved that were never written.
            // The header tells the dialogue this 409 is not the stale-amendment refusal (#4410):
            // the allergy may already be recorded, so it must not be reported as NOT saved.
            response.setHeader("X-Allergy-Save-Token", "conflict");
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }
        try {
            // An amendment of an allergy that is no longer active comes from a form opened before
            // someone else amended or inactivated it. Saving it would add a second active version
            // beside theirs (issue #4410), so it is refused and the clinician reviews the list.
            // Checked after the claim: a retry of this dialogue's own amendment that did persist
            // finds the original archived too, and must be answered by the token as saved.
            if (original != null && original.getArchived()) {
                response.sendError(HttpServletResponse.SC_CONFLICT);
                return NONE;
            }
            return saveAllergy(request, response, patient, id, name, type, atc, description, startDate, ageOfOnset,
                    severityOfReaction, onSetOfReaction, lifeStage, archiveId, original, nonDrug, saveToken);
        } finally {
            AllergySaveTokens.release(session, saveToken);
        }
    }

    private String saveAllergy(HttpServletRequest request, HttpServletResponse response,
            RxPatientData.Patient patient, String id, String name, String type,
                               String atc, String description, String startDate, String ageOfOnset,
                               String severityOfReaction, String onSetOfReaction, String lifeStage,
                               Integer archiveId, Allergy original, String nonDrug, String saveToken) throws IOException {
        Allergy allergy = new Allergy();
        int typeCode;
        try {
            typeCode = Integer.parseInt(type);
        } catch (NumberFormatException invalidType) {
            // An old amendment dialog can submit the literal "null" for an untyped record.
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        // An ATC class allergen is filed under its class code and no DrugRef id (#4576). The old
        // Penicillin and Sulfa shortcuts posted a fixed DrugRef id that names another product in
        // current DrugRef data; that exact identity, sent by a page loaded before the fix or by the
        // amendment of an allergy it recorded, is saved as the shortcut's ATC class instead.
        AllergyAtcClass.Shortcut legacyShortcut = AllergyAtcClass.Shortcut.recordedByLegacyShortcut(id, typeCode, name);
        if (legacyShortcut != null) {
            id = "";
            typeCode = AllergyAtcClass.TYPE_CODE;
            allergy.setAtc(legacyShortcut.atcClass());
        } else if (typeCode == AllergyAtcClass.TYPE_CODE && atc != null) {
            allergy.setAtc(AllergyAtcClass.classCode(atc));
        }
        allergy.setDrugrefId(id);
        // A DrugRef search id is not a DIN. Only retain codes from the original
        // type-zero record or use resolved brand identifiers below.
        allergy.setDescription(name);
        allergy.setTypeCode(typeCode);
        allergy.setReaction(description);

        if (startDate.length() >= 8 && getCharOccur(startDate, '-') == 2) {
            allergy.setStartDate(RxUtil.StringToDate(startDate, "yyyy-MM-dd"));
        } else if (startDate.length() >= 6 && getCharOccur(startDate, '-') >= 1) {
            allergy.setStartDate(RxUtil.StringToDate(startDate, "yyyy-MM"));
            allergy.setStartDateFormat(PartialDate.YEARMONTH);
        } else if (startDate.length() >= 4) {
            allergy.setStartDate(RxUtil.StringToDate(startDate, "yyyy"));
            allergy.setStartDateFormat(PartialDate.YEARONLY);
        }
        allergy.setAgeOfOnset(ageOfOnset);
        allergy.setSeverityOfReaction(severityOfReaction);
        allergy.setOnsetOfReaction(onSetOfReaction);
        allergy.setLifeStage(lifeStage);

        boolean sameAllergen = original != null && Integer.valueOf(typeCode).equals(original.getTypeCode())
                && java.util.Objects.equals(name, original.getDescription())
                && (typeCode == 0 || java.util.Objects.equals(StringUtils.trimToNull(id),
                        StringUtils.trimToNull(original.getDrugrefId())))
                && (typeCode != AllergyAtcClass.TYPE_CODE || atc == null
                        || java.util.Objects.equals(allergy.getAtc(), original.getAtc()));
        if (sameAllergen) {
            // CDS distinguishes allergy from adverse reaction separately from the symptom description.
            allergy.setReactionType(original.getReactionType());
            // CDS also stores broad ATC groups (e.g. J01) omitted by the class shortcut form.
            if (typeCode == AllergyAtcClass.TYPE_CODE && atc == null) {
                allergy.setAtc(StringUtils.trimToNull(original.getAtc()));
            }
        }
        boolean sameFreeTextAllergen = sameAllergen && typeCode == 0;
        if (sameFreeTextAllergen) {
            // CDS can identify an allergen without a DrugRef catalogue entry.
            allergy.setRegionalIdentifier(StringUtils.trimToNull(original.getRegionalIdentifier()));
            allergy.setAtc(StringUtils.trimToNull(original.getAtc()));
        }
        if ("on".equals(nonDrug) || "off".equals(nonDrug)) {
            allergy.setNonDrug("on".equals(nonDrug));
        } else if (sameAllergen && (typeCode == 0 || typeCode == AllergyAtcClass.TYPE_CODE)) {
            // Imported records can have an unknown classification that the form omits.
            // A different allergen can replace an NKDA row and must not inherit its classification.
            allergy.setNonDrug(original.isNonDrug());
        }

        // DrugRef's getDrug resolves only a brand-product search id (category 13) to a DIN and ATC
        // code. The ids of ingredient (14), generic (11/12) and class (8/10) results are not drug
        // codes, so asking for them always fails (#4435), and they are not looked up. DrugRef checks
        // those allergens from their type and name; an ATC class allergen also carries its class
        // code, set above, which RxDrugData.getAllergyWarnings compares itself (#4576).
        if (BRAND_TYPE.equals(type)) {
            // A search id is a row number of one DrugRef build, so it is not asked for codes an
            // amended allergy already holds, and it is believed only when the product it names is
            // this allergen (#6989).
            AllergyDrugIdentifierResolver.Identifiers identifiers =
                    new AllergyDrugIdentifierResolver(DRUG_REF).resolve(name, id, original);
            if (identifiers.din() != null) {
                allergy.setRegionalIdentifier(identifiers.din());
            }
            allergy.setAtc(identifiers.atc());
            // The allergy is still saved (the clinician's record must not be lost), but the user
            // is told whenever a brand allergen ends up without an ATC code, including when no id
            // was submitted so no lookup could be tried (e.g. editing a legacy allergy that has
            // no drugref_id): it may not be checkable against prescriptions.
            identifiersUnresolved = StringUtils.isBlank(allergy.getAtc());
        }

        allergy.setDemographicNo(patient.getDemographicNo());
        demographicNo = patient.getDemographicNo();
        allergy.setArchived(false);

        boolean saved = CarlosRxAllergyWrite.apply(LoggedInInfo.getLoggedInInfoFromSession(request),
                patient, allergy, archiveId, () -> {
            if (archiveId != null) return patient.amendActiveAllergy(RxUtil.Today(), allergy, archiveId);
            patient.addAllergy(RxUtil.Today(), allergy);
            return true;
        });
        if (!saved) {
            // The active list now conflicts with the form, or its original was already archived.
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }
        // Add (and, for an edit, archive) committed in one transaction: a retry with this token
        // must not write again.
        AllergySaveTokens.markSaved(request.getSession(), saveToken);

        String ip = request.getRemoteAddr();
        // The row names the allergy by id. The allergen and reaction are clinical text and stay in the
        // allergies table (archived rows are kept there), never in the audit log.
        LogAction.addLog(LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo(), LogConst.ADD, LogConst.CON_ALLERGY, "" + allergy.getAllergyId(), ip, "" + patient.getDemographicNo(), null);
        if (archiveId != null) {
            LogAction.addLog(LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo(), LogConst.ARCHIVE, LogConst.CON_ALLERGY, String.valueOf(archiveId), ip, "" + patient.getDemographicNo(), null);
        }

        return succeed(patient.getDemographicNo());
    }

    @RequestMapping(path = {"/rx/addAllergy", "/rx/addAllergy2"}, method = {RequestMethod.GET, RequestMethod.POST})
    public String addAllergy(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        return thenShow("/rx/showAllergy", execute(request, response));
    }

    @RequestMapping(path = {"/carlosrx/addAllergy", "/carlosrx/addAllergy2"},
            method = {RequestMethod.GET, RequestMethod.POST})
    public String addCarlosRxAllergy(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        return thenShow("/carlosrx/allergies", execute(request, response));
    }

    /** After a save, the way back to the allergy list of the patient it was made for. */
    private String thenShow(String allergyList, String outcome) {
        if (!SUCCESS.equals(outcome)) {
            return outcome;
        }
        return REDIRECT + LocalAddress.of(allergyList)
                .with("demographicNo", demographicNo)
                .with("identifiersUnresolved", identifiersUnresolved)
                .withOptional("chartContext", chartContext);
    }

    /** Ends a successful save: the redirect back to this patient's allergy list. */
    private String succeed(int patientDemographicNo) {
        demographicNo = patientDemographicNo;
        return SUCCESS;
    }

    /**
     * The patient this request added the allergy for, used by the success redirect back to that
     * patient's allergy page. Read-only: it is set from the resolved patient, never bound from
     * request parameters.
     *
     * @return the patient's demographic number, or 0 before a successful write
     */
    public int getDemographicNo() {
        return demographicNo;
    }

    /** @return the originating chart window's validated token, or null for a standalone visit */
    public String getChartContext() {
        return chartContext;
    }

    private int demographicNo;
    private String chartContext;

    /** DrugRef search category of a branded product, the only allergen type with a drug-code id. */
    private static final String BRAND_TYPE = String.valueOf(AllergyDrugIdentifierResolver.BRAND_TYPE_CODE);

    /** DrugRef as the identifier rules ask it. A client is made per lookup, as before. */
    private static final AllergyDrugIdentifierResolver.DrugLookup DRUG_REF = new AllergyDrugIdentifierResolver.DrugLookup() {
        @Override
        public AllergyDrugIdentifierResolver.Product bySearchId(String searchId) throws Exception {
            return product(new RxDrugData().getDrug(searchId));
        }

        @Override
        public AllergyDrugIdentifierResolver.Product byDin(String din) throws Exception {
            return product(new RxDrugData().getDrugByDIN(din));
        }

        private AllergyDrugIdentifierResolver.Product product(RxDrugData.DrugMonograph monograph) {
            return monograph == null ? null
                    : new AllergyDrugIdentifierResolver.Product(monograph.product, monograph.regionalIdentifier, monograph.getAtc());
        }
    };

    private boolean identifiersUnresolved;

    /**
     * Whether a brand allergen was saved without its DrugRef identifiers, so the redirect target
     * can warn that it may not be checked against prescriptions. Read-only; never request-bound.
     */
    public boolean isIdentifiersUnresolved() {
        return identifiersUnresolved;
    }

    /** Whether {@code formValue} is a well-formed demographic number equal to {@code demographicNo}. */
    private static boolean isSamePatient(String formValue, int demographicNo) {
        if (formValue == null || !formValue.trim().matches("\\d{1,9}")) {
            return false;
        }
        return Integer.parseInt(formValue.trim()) == demographicNo;
    }

    /**
     * Refuses the save because of one entry. The dialogue reads the header to name the entry in the
     * user's language; the saveToken is not claimed, so the corrected form can be sent again.
     */
    private String refuseField(HttpServletResponse response, String field) throws IOException {
        response.setHeader("X-Allergy-Invalid-Field", field);
        response.sendError(HttpServletResponse.SC_BAD_REQUEST);
        return NONE;
    }

    /** Whether the start date is empty or a real year, year and month, or day of the calendar. */
    private static boolean isStartDate(String value) {
        if (value.isEmpty()) {
            return true;
        }
        Matcher parts = START_DATE.matcher(value);
        if (!parts.matches()) {
            return false;
        }
        int year = Integer.parseInt(parts.group(1));
        int month = parts.group(2) == null ? 1 : Integer.parseInt(parts.group(2));
        int day = parts.group(3) == null ? 1 : Integer.parseInt(parts.group(3));
        return year > 0 && month >= 1 && month <= 12 && YearMonth.of(year, month).isValidDay(day);
    }

    private static final Pattern START_DATE = Pattern.compile("(\\d{4})(?:-(\\d{1,2})(?:-(\\d{1,2}))?)?");

    /** Whether the age of onset is empty or the whole number of at most three digits the form asks for. */
    private static boolean isAgeOfOnset(String value) {
        return StringUtils.isBlank(value) || value.trim().matches("\\d{1,3}");
    }

    private int getCharOccur(String str, char ch) {
        int occurence = 0, from = 0;
        while (str.indexOf(ch, from) >= 0) {
            occurence++;
            from = str.indexOf(ch, from) + 1;
        }
        return occurence;
    }
}
