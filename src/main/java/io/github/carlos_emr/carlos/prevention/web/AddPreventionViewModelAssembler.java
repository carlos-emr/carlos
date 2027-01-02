/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.prevention.web;

import java.text.MessageFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.CVCImmunizationDao;
import io.github.carlos_emr.carlos.commn.dao.CVCMappingDao;
import io.github.carlos_emr.carlos.commn.dao.ConsentDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionsLotNrsDao;
import io.github.carlos_emr.carlos.commn.model.CVCImmunization;
import io.github.carlos_emr.carlos.commn.model.CVCMapping;
import io.github.carlos_emr.carlos.commn.model.CVCMedicationLotNumber;
import io.github.carlos_emr.carlos.commn.model.Consent;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.demographic.data.DemographicData;
import io.github.carlos_emr.carlos.managers.CanadianVaccineCatalogueManager;
import io.github.carlos_emr.carlos.prevention.PreventionData;
import io.github.carlos_emr.carlos.prevention.PreventionDisplayConfig;
import io.github.carlos_emr.carlos.prevention.PreventionFormCodes;
import io.github.carlos_emr.carlos.prevention.PreventionSubmissionGuard;
import io.github.carlos_emr.carlos.prevention.PreventionTypeAliases;
import io.github.carlos_emr.carlos.prevention.dto.PreventionSourceUnavailableException;
import io.github.carlos_emr.carlos.prevention.web.AddPreventionViewModel.ClientSettings;
import io.github.carlos_emr.carlos.prevention.web.AddPreventionViewModel.LotOption;
import io.github.carlos_emr.carlos.prevention.web.AddPreventionViewModel.ProviderOption;
import io.github.carlos_emr.carlos.prevention.web.AddPreventionViewModel.TradeNameOption;
import io.github.carlos_emr.carlos.providers.data.ProviderData;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Builds the {@link AddPreventionViewModel} for adding or editing a prevention record.
 */
@Service
public class AddPreventionViewModelAssembler {

    private static final String DATE_FORMAT = "yyyy-MM-dd HH:mm";
    private static final Map<String, String> GENDERS = Map.of("M", "Male", "F", "Female", "U", "Unknown");

    private final CanadianVaccineCatalogueManager cvcManager;
    private final CVCMappingDao cvcMappingDao;
    private final CVCImmunizationDao cvcImmunizationDao;
    private final PartialDateDao partialDateDao;
    private final PreventionsLotNrsDao preventionsLotNrsDao;
    private final ConsentDao consentDao;

    /**
     * Creates the assembler with all required collaborators.
     *
     * @param cvcManager          CanadianVaccineCatalogueManager vaccine and lot lookup manager
     * @param cvcMappingDao       CVCMappingDao SNOMED-to-OSCAR mapping lookup
     * @param cvcImmunizationDao  CVCImmunizationDao immunization lookup for consent checks
     * @param partialDateDao      PartialDateDao partial date precision lookup
     * @param preventionsLotNrsDao PreventionsLotNrsDao clinic lot list lookup
     * @param consentDao          ConsentDao DHIR patient consent lookup
     */
    public AddPreventionViewModelAssembler(
            CanadianVaccineCatalogueManager cvcManager,
            CVCMappingDao cvcMappingDao,
            CVCImmunizationDao cvcImmunizationDao,
            PartialDateDao partialDateDao,
            PreventionsLotNrsDao preventionsLotNrsDao,
            ConsentDao consentDao) {
        this.cvcManager = cvcManager;
        this.cvcMappingDao = cvcMappingDao;
        this.cvcImmunizationDao = cvcImmunizationDao;
        this.partialDateDao = partialDateDao;
        this.preventionsLotNrsDao = preventionsLotNrsDao;
        this.consentDao = consentDao;
    }

    /**
     * Dose value and selected unit after resolving stored, prefilled, and resubmitted parameters.
     *
     * @param dose dose text field value
     * @param unit selected dose unit code
     */
    public record DoseSelection(String dose, String unit) {
    }

    /**
     * Resolves the dose value and unit dropdown code for initial edits, new entries, and refused
     * submission redisplays.
     *
     * @param storedDose       stored dose extension value (may be {@code null})
     * @param submittedDose    submitted or prefilled {@code dose} parameter value (never {@code null})
     * @param submittedUnit    submitted or prefilled {@code doseUnit} parameter value (never {@code null})
     * @param hasSubmittedDose whether a {@code dose} request parameter was explicitly submitted
     * @param existing         whether editing an existing stored prevention record
     * @return DoseSelection containing resolved dose text and unit code
     */
    public static DoseSelection resolveDose(String storedDose, String submittedDose, String submittedUnit,
            boolean hasSubmittedDose, boolean existing) {
        String dose = Objects.toString(submittedDose, "");
        String rawStored = Objects.toString(storedDose, "");
        String d1 = (!existing || hasSubmittedDose) ? dose : rawStored;
        // The brand picker's unit as the form's own (VIAL is vial, DOSE is dose).
        String d2 = (!existing || hasSubmittedDose) ? PreventionFormCodes.doseUnitCode(Objects.toString(submittedUnit, "")) : "";
        String[] doseParts = rawStored.split(" ", -1);
        if (!hasSubmittedDose && doseParts.length == 2
                && doseParts[0].matches("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)")) {
            String unit = PreventionFormCodes.doseUnitCode(doseParts[1]);
            // Splitting must reconstruct the exact stored text on an unchanged save.
            if (PreventionFormCodes.isOfferedDoseUnit(unit)
                    && rawStored.equals(doseParts[0] + " " + unit)) {
                d1 = doseParts[0];
                d2 = unit;
            }
        }
        // mL is only the default for a new record that names no unit. An existing
        // record's blank dose stays blank: saving the edit must not store "mL" for it.
        if (!existing && "".equals(rawStored) && "".equals(d2)) {
            d2 = "mL";
        }
        return new DoseSelection(d1, d2);
    }

    /**
     * Assembles the add/edit prevention popup model for the given request.
     *
     * @param user    LoggedInInfo current authenticated user
     * @param request HttpServletRequest holding form/query parameters and session
     * @param errors  optional list of save error messages to redisplay
     * @return AddPreventionViewModel ready for rendering
     */
    public AddPreventionViewModel assemble(LoggedInInfo user, HttpServletRequest request, List<String> errors) {
        HttpSession session = request.getSession(false);
        Locale locale = LocaleUtils.resolveBundleLocale(request);
        String demographicNo = request.getParameter("demographic_no");
        String snomedId = request.getParameter("snomedId");
        String id = request.getParameter("id");
        Map<String, Object> existingPrevention = null;

        String providerName = "";
        String lot = "";
        String provider = session == null ? "" : Objects.toString(session.getAttribute("user"), "");
        String prevDate = UtilDateUtilities.getToday(DATE_FORMAT);
        String completed = "0";
        String nextDate = "";
        String summary = "";
        String creatorProviderNo = "";
        String creatorName = "";
        String expiryDate = "";

        boolean never = false;
        Map<String, String> extraData = new HashMap<>();
        boolean dhirEnabled = "true".equals(CarlosProperties.getInstance().getProperty("dhir.enabled", "false"));

        if (id != null) {
            // When the record cannot be shown, this window shows only the reason. The entry form with
            // today's date and empty fields would present defaults as the saved record and let them
            // be saved over it.
            String recordUnavailableKey = null;
            try {
                existingPrevention = PreventionData.getPreventionById(id);
                if (existingPrevention == null) {
                    recordUnavailableKey = "prevention.unreadable.recordNotFound";
                }
            } catch (PreventionSourceUnavailableException unavailable) {
                PreventionData.logUnreadable("prevention record popup", demographicNo);
                recordUnavailableKey = "prevention.unreadable.record";
            }
            if (recordUnavailableKey != null) {
                return AddPreventionViewModel.unavailable(recordUnavailableKey);
            }

            prevDate = (String) existingPrevention.get("preventionDate");
            prevDate = partialDateDao.getDatePartial(prevDate, PartialDate.PREVENTION, Integer.parseInt(id),
                    PartialDate.PREVENTION_PREVENTIONDATE);

            providerName = Objects.toString(existingPrevention.get("providerName"), "");
            provider = Objects.toString(existingPrevention.get("provider_no"), "");
            creatorProviderNo = Objects.toString(existingPrevention.get("creator"), "");

            if (existingPrevention.get("refused") != null) {
                completed = (String) existingPrevention.get("refused");
            }
            if ("1".equals(existingPrevention.get("never"))) {
                never = true;
            }
            nextDate = (String) existingPrevention.get("next_date");
            if (nextDate == null || nextDate.equalsIgnoreCase("null") || nextDate.equals("0000-00-00")) {
                nextDate = "";
            }
            summary = Objects.toString(existingPrevention.get("summary"), "");
            extraData = PreventionData.getPreventionKeyValues(id);
            if (extraData == null) {
                extraData = new HashMap<>();
            }
            lot = Objects.toString(extraData.get("lot"), "");
            expiryDate = Objects.toString(extraData.get("expiryDate"), "");
            snomedId = (String) existingPrevention.get("snomedId");
        }

        String prevention = request.getParameter("prevention");
        if (existingPrevention != null) {
            prevention = (String) existingPrevention.get("preventionType");
        }

        String prevResultDesc = StringUtils.defaultString(request.getParameter("prevResultDesc"));
        String addByLotNbr = request.getParameter("lotNumber");
        boolean lotLookup = existingPrevention == null && StringUtils.isNotBlank(addByLotNbr);
        boolean foundByLotNumber = lotLookup
                || (existingPrevention == null && StringUtils.isNotEmpty(request.getParameter("search")));
        PreventionDisplayConfig pdc = PreventionDisplayConfig.getInstance();
        CVCImmunization brandName = null;
        if (foundByLotNumber) {
            String brandCode = request.getParameter("brandSnomedId");
            if (lotLookup) {
                CVCMedicationLotNumber medLot = cvcManager.findByLotNumber(user, addByLotNbr);
                if (medLot != null && medLot.getExpiryDate() != null) {
                    expiryDate = medLot.expiryDay().toString();
                }
                brandCode = medLot == null || medLot.getMedication() == null
                        ? null : medLot.getMedication().getSnomedCode();
            }
            if (StringUtils.isNotBlank(brandCode)) {
                brandName = cvcManager.getBrandNameImmunizationBySnomedCode(user, brandCode);
            }
            // An imported lot may have a brand but no parent in the clinic's catalogue.
            CVCImmunization generic = null;
            if (brandName != null) {
                String parentCode = brandName.isGeneric()
                        ? brandName.getSnomedConceptId() : brandName.getParentConceptId();
                if (StringUtils.isNotBlank(parentCode) && (lotLookup || parentCode.equals(snomedId))) {
                    generic = brandName.isGeneric() ? brandName
                            : cvcManager.getBrandNameImmunizationBySnomedCode(user, parentCode);
                }
            }
            if (generic == null || StringUtils.isBlank(generic.getSnomedConceptId())) {
                return AddPreventionViewModel.unavailable("prevention.cvc.selectionUnavailable");
            }
            // Without brand choices there is no client-side lot selector to populate the manual field.
            if (lotLookup) {
                lot = addByLotNbr;
            }
            snomedId = generic.getSnomedConceptId();
            prevention = generic.getPicklistName();
            Map<String, String> selected = pdc.getPrevention(prevention);
            // A preferred generic can represent several configured types. Use
            // its resolved add type below instead of taking the first mapping.
            if (selected == null || !selected.containsKey("addType")
                    || !snomedId.equals(selected.get("snomedConceptCode"))) {
                CVCMapping mapping = cvcMappingDao.findBySnomedId(snomedId);
                if (mapping != null) {
                    prevention = mapping.getOscarName();
                }
            }
        }

        // Resolve after the lot and catalogue lookups, which can return an
        // imported mapping under its retired OSCAR name.
        prevention = PreventionTypeAliases.current(prevention);
        // For new doses use the preferred vaccine's label and form, but submit
        // the configured type. Direct links may still supply the picklist label.
        HashMap<String, String> prevHash = pdc.getPrevention(prevention);
        String displayName = prevention;
        if (existingPrevention == null && prevHash != null) {
            String preferredName = pdc.preferredName(prevention);
            // A chart link can select one of several names for this code. Only
            // show it when the catalogue confirms both the type and the code.
            String requestedLabel = request.getParameter("vaccineLabel");
            if (!foundByLotNumber && pdc.isOffered(requestedLabel)
                    && prevention.equals(pdc.confirmedType(requestedLabel, snomedId))) {
                preferredName = requestedLabel;
            }
            HashMap<String, String> preferred = pdc.getPrevention(preferredName);
            String preferredCode = preferred == null ? null : preferred.get("snomedConceptCode");
            if (StringUtils.isBlank(snomedId)) {
                snomedId = preferredCode;
            }
            if (StringUtils.isNotBlank(preferredCode) && preferredCode.equals(snomedId)) {
                displayName = preferredName;
                prevention = prevHash.getOrDefault("addType", prevention);
                prevHash = preferred;
            }
        }

        List<String> lotNrList = preventionsLotNrsDao.findLotNrs(prevention, false);
        boolean cvc = snomedId != null;
        String layoutType = prevHash == null || prevHash.get("layout") == null ? "default" : prevHash.get("layout");

        List<Map<String, String>> providers = ProviderData.getProviderList();
        List<Map<String, String>> allProviders = ProviderData.getProviderListOfAllTypes(true);

        boolean providerFoundInActiveList = false;
        for (Map<String, String> h : providers) {
            if (h.get("providerNo").equals(provider)) {
                providerFoundInActiveList = true;
                break;
            }
        }
        // Skipped if provider == -1 ("other") because system accounts often share -1.
        if (!providerFoundInActiveList && !"-1".equals(provider)) {
            for (Map<String, String> h : allProviders) {
                if (h.get("providerNo").equals(provider)) {
                    providers.add(h);
                    break;
                }
            }
        }

        if (creatorProviderNo.isEmpty()) {
            creatorProviderNo = provider;
        }
        for (Map<String, String> h : allProviders) {
            if (h.get("providerNo").equals(creatorProviderNo)) {
                creatorName = h.get("lastName") + " " + h.get("firstName");
            }
        }

        List<ProviderOption> providerOptions = new ArrayList<>();
        for (Map<String, String> h : providers) {
            String providerNo = h.get("providerNo");
            providerOptions.add(new ProviderOption(providerNo, h.get("lastName") + " " + h.get("firstName"),
                    providerNo.equals(provider)));
        }

        Integer demographicId = Integer.valueOf(demographicNo);
        Date dob = PreventionData.getDemographicDateOfBirth(user, demographicId);
        Date dateOfPrev = parseDate(prevDate);
        String age = dateOfPrev != null ? UtilDateUtilities.calcAgeAtDate(dob, dateOfPrev) : "";
        String[] demoInfo = new DemographicData().getNameAgeSexArray(user, demographicId);
        String nameAge = demoInfo[0] + ", " + demoInfo[1] + " " + demoInfo[2] + " " + age;
        String genderLabel = GENDERS.getOrDefault(demoInfo[2], GENDERS.get("U"));

        String pBrand = StringUtils.defaultString(request.getParameter("brandName"));
        String pDin = StringUtils.defaultString(request.getParameter("din"));
        String pDose = StringUtils.defaultString(request.getParameter("dose"));
        String pRoute = StringUtils.defaultString(request.getParameter("route"));
        String pUnit = StringUtils.defaultString(request.getParameter("doseUnit"));
        String pMaker = StringUtils.defaultString(request.getParameter("manufacture"));

        boolean hasOneIdEmail = session != null && session.getAttribute("oneIdEmail") != null;
        boolean dhirWarning = dhirEnabled && !hasOneIdEmail;

        String submissionToken = (prevHash != null && session != null)
                ? PreventionSubmissionGuard.issue(session, demographicNo, id) : "";

        // A date box cannot hold a date known only to its year or month, and the form needs a
        // full date. Show the recorded date beside the box, and add a note to the comments.
        String comments = extraData.get("comments");
        boolean partialDate = existingPrevention != null && prevDate != null
                && prevDate.matches("\\d{4}(-\\d{2})?");
        String recordedDateHint = "";
        if (partialDate) {
            String noteKey = "oscarprevention.addpreventiondata."
                    + (prevDate.length() == 4 ? "recordedYearNote" : "recordedMonthNote");
            String note = MessageFormat.format(LocaleUtils.getMessage(locale, noteKey), prevDate);
            recordedDateHint = MessageFormat.format(
                    LocaleUtils.getMessage(locale, "oscarprevention.addpreventiondata.recordedDate"), prevDate);
            comments = StringUtils.isBlank(comments) ? note : comments + "\n" + note;
        }
        comments = StringUtils.defaultString(comments);

        String prevDateInput = prevDate != null && prevDate.length() >= 10
                ? prevDate.substring(0, 10) : StringUtils.defaultString(prevDate);

        List<TradeNameOption> tradeNames = new ArrayList<>();
        if (snomedId != null) {
            List<CVCImmunization> tnList = cvcManager.getImmunizationsByParent(snomedId);
            if (tnList != null) {
                for (CVCImmunization tn : tnList) {
                    boolean selected = false;
                    if (existingPrevention != null) {
                        String brandSnomedId = (String) existingPrevention.get("brandSnomedId");
                        selected = brandSnomedId != null && brandSnomedId.equals(tn.getSnomedConceptId());
                    }
                    if (!selected && foundByLotNumber && brandName != null) {
                        String brandSnomedId = brandName.getSnomedConceptId();
                        selected = brandSnomedId != null && brandSnomedId.equals(tn.getSnomedConceptId());
                    }
                    tradeNames.add(new TradeNameOption(tn.getSnomedConceptId(), tn.getDisplayName(), selected));
                }
            }
        }

        String nameValue = !pBrand.isEmpty() ? pBrand : Objects.toString(extraData.get("name"), "");
        String rawLocation = extraData.get("location");
        String location = rawLocation == null ? "Unknown" : rawLocation;
        boolean otherLocationSelected = "Other".equals(StringUtils.defaultString(rawLocation));
        String location2 = StringUtils.defaultString(extraData.get("location2"));

        String storedRoute = extraData.get("route");
        String route = PreventionFormCodes.routeCode(storedRoute != null ? storedRoute : pRoute);
        String customRoute = (!route.isEmpty() && !PreventionFormCodes.isOfferedRoute(route)) ? route : "";

        String din = Objects.toString(extraData.get("din"), pDin);
        boolean hasSubmittedDose = request.getParameter("dose") != null;
        DoseSelection doseSelection = resolveDose(extraData.get("dose"), pDose, pUnit, hasSubmittedDose,
                existingPrevention != null);
        String customDoseUnit = (!doseSelection.unit().isEmpty()
                && !PreventionFormCodes.isOfferedDoseUnit(doseSelection.unit())) ? doseSelection.unit() : "";

        List<LotOption> lotOptions = new ArrayList<>();
        if (lotNrList != null) {
            for (String lotNr : lotNrList) {
                lotOptions.add(new LotOption(lotNr, lotNr.equals(lot)));
            }
        }

        String manufacture = Objects.toString(extraData.get("manufacture"), pMaker);
        boolean bothFirstResponders = "true".equalsIgnoreCase(StringUtils.defaultString(extraData.get("firstresponder")));

        String result = StringUtils.defaultIfEmpty(extraData.get("result"), "pending");
        boolean showSaveAndSubmit = false;
        if (dhirEnabled && hasOneIdEmail) {
            Consent ispaConsent = consentDao.findByDemographicAndConsentType(demographicId, "dhir_ispa_consent");
            Consent nonIspaConsent = consentDao.findByDemographicAndConsentType(demographicId, "dhir_non_ispa_consent");
            CVCImmunization selectedVaccine = StringUtils.isBlank(snomedId) ? null
                    : cvcImmunizationDao.findBySnomedConceptId(snomedId);
            boolean ispa = selectedVaccine != null && selectedVaccine.isIspa();
            boolean hasIspaConsent = ispaConsent != null && !ispaConsent.isOptout();
            boolean hasNonIspaConsent = nonIspaConsent != null && !nonIspaConsent.isOptout();
            showSaveAndSubmit = (ispa && hasIspaConsent) || (!ispa && hasNonIspaConsent);
        }

        String initialBrandSnomedId = (existingPrevention != null && snomedId != null
                && existingPrevention.get("brandSnomedId") != null)
                ? String.valueOf(existingPrevention.get("brandSnomedId")) : "";

        ClientSettings clientSettings = new ClientSettings(
                request.getContextPath() + "/prevention/FindVaccineLots",
                cvc,
                foundByLotNumber,
                initialBrandSnomedId);

        return new AddPreventionViewModel(
                null,
                dhirWarning,
                errors == null ? List.of() : errors,
                prevHash == null,
                prevHash != null && "true".equals(prevHash.get("catalogueUncertain")),
                submissionToken,
                StringUtils.defaultString(prevention),
                StringUtils.defaultString(displayName),
                StringUtils.defaultString(demographicNo),
                StringUtils.defaultString(provider),
                providerName,
                creatorName,
                snomedId,
                id,
                layoutType,
                summary,
                nameAge,
                genderLabel,
                age,
                user.getLoggedInProviderNo(),
                cvc,
                completed,
                never,
                nextDate,
                StringUtils.defaultString(extraData.get("neverReason")),
                prevDateInput,
                partialDate,
                recordedDateHint,
                comments,
                providerOptions,
                "-1".equals(provider),
                tradeNames,
                nameValue,
                location,
                otherLocationSelected,
                location2,
                route,
                customRoute,
                din,
                doseSelection.dose(),
                doseSelection.unit(),
                customDoseUnit,
                lot,
                lotOptions,
                expiryDate,
                manufacture,
                StringUtils.defaultString(extraData.get("location")),
                location2,
                StringUtils.defaultString(extraData.get("route")),
                StringUtils.defaultString(extraData.get("dose")),
                "true".equals(extraData.get("dose1")),
                "true".equals(extraData.get("dose2")),
                StringUtils.defaultString(extraData.get("chronic")).toLowerCase(Locale.ROOT),
                "true".equals(extraData.get("pregnant")),
                "true".equals(extraData.get("remote")),
                StringUtils.defaultString(extraData.get("healthcareworker")).toLowerCase(Locale.ROOT),
                "true".equals(extraData.get("householdcontact")),
                bothFirstResponders || "true".equals(extraData.get("firstresponderpolice")),
                bothFirstResponders || "true".equals(extraData.get("firstresponderfire")),
                "true".equals(extraData.get("swineworker")),
                "true".equals(extraData.get("poultryworker")),
                "true".equals(extraData.get("firstnations")),
                prevResultDesc,
                result,
                StringUtils.defaultString(extraData.get("reason")),
                showSaveAndSubmit,
                id != null,
                clientSettings);
    }

    private static Date parseDate(String dt) {
        if (dt == null) {
            return null;
        }
        SimpleDateFormat fmt = null;
        if (dt.length() == 4) {
            fmt = new SimpleDateFormat("yyyy");
        } else if (dt.length() == 7) {
            fmt = new SimpleDateFormat("yyyy-MM");
        } else if (dt.length() == 10) {
            fmt = new SimpleDateFormat("yyyy-MM-dd");
        } else if (dt.length() == 16) {
            fmt = new SimpleDateFormat(DATE_FORMAT);
        }
        if (fmt != null) {
            try {
                return fmt.parse(dt);
            } catch (ParseException e) {
                return null;
            }
        }
        return null;
    }
}
