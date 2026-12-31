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

import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.prescript.data.RxDrugData;
import io.github.carlos_emr.carlos.prescript.data.RxDrugData.DrugMonograph;
import io.github.carlos_emr.carlos.prescript.data.RxDrugData.DrugMonograph.DrugComponent;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription;
import io.github.carlos_emr.carlos.prescript.data.StagedSig;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.utility.DoseText;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.webserv.rest.to.model.MedicationDetails;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Fills a new card: a drug of the drug database, a custom drug or a custom note, with the quantity that the prescriber
 * wants for new cards. The card is not staged yet, and nothing is stored.
 *
 * @since 2026-12-31
 */
@Component
class RxCardComposer {

    private static final Logger logger = MiscUtils.getLogger();
    private static final String DEFAULT_QUANTITY = "30";

    private final UserPropertyDAO userPropertyDAO;

    RxCardComposer(UserPropertyDAO userPropertyDAO) {
        this.userPropertyDAO = userPropertyDAO;
    }

    /**
     * The prescriber's default quantity for a new card. It belongs to one request only and is
     * handed to the code that fills the card, so another prescriber's request cannot replace it.
     */
    String defaultQuantity(LoggedInInfo user) {
        String quantity = null;
        try {
            UserProperty prop = userPropertyDAO.getProp(user.getLoggedInProviderNo(), UserProperty.RX_DEFAULT_QUANTITY);
            quantity = prop == null ? null : prop.getValue();
        } catch (RuntimeException e) {
            logger.error("Default quantity for prescriptions not read ({})", LogSafe.exceptionTrace(e));
        }
        // Preferences stores an empty row when the box is empty: the prescriber set no quantity.
        return StringUtils.defaultIfBlank(quantity, DEFAULT_QUANTITY).trim();
    }

    /** A note in free text. The caller holds the monitor of the patient's workspace, as for the other two. */
    Prescription composeNote(RxSessionBean bean, String key) {
        Prescription rx = blankCard(bean, key);
        rx.setCustomNote(true);
        RxUtil.setDefaultSpecialQuantityRepeat(rx, DEFAULT_QUANTITY);
        fillCustomQuantity(rx);
        return rx;
    }

    /**
     * A drug that the prescriber names.
     *
     * @param name may be missing: the name can be typed on the card
     */
    Prescription composeCustomDrug(RxSessionBean bean, String key, String name, String defaultQuantity) {
        Prescription rx = blankCard(bean, key);
        if (name != null && !name.isEmpty()) {
            rx.setCustomName(name);
        }
        RxUtil.setDefaultSpecialQuantityRepeat(rx, defaultQuantity);
        fillCustomQuantity(rx);
        return rx;
    }

    /**
     * A drug of the drug database.
     *
     * <p>A DrugRef id that resolves to no product surfaces here as an empty monograph (name and product null):
     * typically an autocomplete row that is a drug class or ingredient rather than a prescribable product, or an id
     * absent from a partially-populated drugref2. There is no card then, and the prescriber is told.</p>
     *
     * @param text the name that the prescriber chose. It is clinical text that is saved and printed, and every page
     *             that shows it encodes it for its own context, so it is kept as it was sent (#3952)
     */
    Optional<Prescription> composeDrug(RxSessionBean bean, String key, String drugId, String text,
            String defaultQuantity) throws Exception {
        logger.debug("requesting drug from drugref id={}", LogSafe.sanitize(drugId)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
        DrugMonograph dmono = new RxDrugData().getDrug2(drugId);
        if (dmono == null || (dmono.name == null && (dmono.getProduct() == null || dmono.getProduct().isEmpty()))) {
            logger.warn("No prescribable DrugRef product for drug id {}", LogSafe.sanitize(drugId)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            return Optional.empty();
        }
        Prescription rx = newCard(bean, key);
        fillFromMonograph(rx, dmono, drugId, text, defaultQuantity);
        rx.setDiscontinuedLatest(RxUtil.checkDiscontinuedBefore(rx)); // check and set if rx was discontinued before.
        return Optional.of(rx);
    }

    /**
     * A drug that the prescriber chose on the page with the search results. The entry "drug not found" there has no
     * number: the prescriber names that drug on the card.
     */
    Prescription composeChosenDrug(RxSessionBean bean, String drugId) throws Exception {
        Prescription rx = newCard(bean, null);
        // DrugRef does not refuse a missing number as a wrong one, so it is not asked (#3908).
        if (StringUtils.isBlank(drugId)) {
            leaveNameToThePrescriber(rx);
        } else {
            try {
                fillChosenDrug(rx, new RxDrugData().getDrug(drugId), drugId);
            } catch (NumberFormatException _) {
                leaveNameToThePrescriber(rx);
            }
        }
        rx.setEndDate(null);
        rx.setTakeMin(1);
        rx.setTakeMax(1);
        rx.setFrequencyCode("OID");
        rx.setDuration("30");
        rx.setDurationUnit("D");
        return rx;
    }

    private static void leaveNameToThePrescriber(Prescription rx) {
        rx.setBrandName(null);
        rx.setCustomName("");
        rx.setGCN_SEQNO("0");
    }

    /** The generic name lists the components with their strengths, and the dosage is their combined strength. */
    private static void fillChosenDrug(Prescription rx, DrugMonograph monograph, String drugId) {
        // Two products of one brand are told apart by this number, also when a card is staged twice.
        rx.setGCN_SEQNO(drugId);
        rx.setAtcCode(monograph.atc);
        rx.setBrandName(monograph.product);
        rx.setRegionalIdentifier(monograph.regionalIdentifier);
        StagedSigCalculator.applyMonographFormAndRoute(rx, monograph);
        if (monograph.components == null) {
            rx.setDosage("");
            rx.setGenericName(monograph.name);
            return;
        }
        StringBuilder dosage = new StringBuilder();
        StringBuilder genericName = new StringBuilder();
        for (Object component : monograph.components) {
            DrugComponent dc = (DrugComponent) component;
            if (!dosage.isEmpty()) {
                dosage.append(" / ");
            }
            dosage.append(dc.strength).append(' ').append(dc.unit);
            genericName.append(dc.name).append(' ').append(dc.strength).append(' ').append(dc.unit).append(' ');
        }
        rx.setDosage(dosage.toString());
        rx.setGenericName(genericName.toString());
    }

    /** The page names the key of the card; it must be unused among the staged cards (#3908). */
    private static Prescription newCard(RxSessionBean bean, String key) {
        Prescription rx = new RxPrescriptionData().newPrescription(bean.getProviderNo(), bean.getDemographicNo());
        rx.setRandomId(RxStashIds.acceptOrNext(bean, key, RxStashIds.DEFAULT_BOUND));
        Date today = Date.from(LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant());
        rx.setRxDate(today);
        rx.setWrittenDate(today);
        return rx;
    }

    private static Prescription blankCard(RxSessionBean bean, String key) {
        Prescription rx = newCard(bean, key);
        rx.setGenericName(null);
        rx.setBrandName(null);
        rx.setDrugForm("");
        rx.setRoute("");
        rx.setDosage("");
        rx.setUnit("");
        rx.setGCN_SEQNO("0");
        rx.setRegionalIdentifier("");
        rx.setAtcCode("");
        return rx;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of internal domain values")
    private static void fillFromMonograph(Prescription rx, DrugMonograph dmono, String drugId, String text,
            String defaultQuantity) {
        // this is the drug name the user selected from the autocomplete interface
        rx.setDrugPrescribed(text);

        ArrayList<DrugComponent> drugComponents = dmono.getDrugComponentList();
        if (drugComponents != null && drugComponents.size() > 0) {

            StringBuilder stringBuilder = new StringBuilder();
            int count = 0;
            for (DrugComponent drugComponent : drugComponents) {

                String strength = drugComponent.getStrength();
                String unit = drugComponent.getUnit();
                String drugName = drugComponent.getName();
                String drugForm = dmono.drugForm;

                if (strength == null) {
                    strength = "";
                }

                if (unit == null) {
                    unit = "";
                }

                if (drugName == null) {
                    drugName = "";
                }

                if (drugForm == null) {
                    drugForm = "";
                }

                if (! strength.contains("/")) {
                    strength = strength.toLowerCase().replace(unit.toLowerCase(), "");
                    strength += unit.toLowerCase();
                }

                stringBuilder.append(drugName.trim());

                // The strength is left out only when this ingredient's own name already states
                // it. Looking for it anywhere in the text built so far dropped the strength
                // of a later ingredient whenever an earlier one contained it: "5mg" is inside
                // "12.5mg", and two ingredients can have the same strength (#6185).
                if (!namesStrength(drugName.toLowerCase(), strength.toLowerCase())) {
                    stringBuilder.append( " " + strength.toLowerCase() );
                }

                if (! stringBuilder.toString().toLowerCase().endsWith(drugForm.toLowerCase())) {
                    stringBuilder.append(" " + drugForm.toLowerCase());
                }

                count++;
                if (count > 0 && count != drugComponents.size()) {
                    stringBuilder.append(" / ");
                }
            }

            rx.setGenericName(stringBuilder.toString().trim());
        } else {
            rx.setGenericName(dmono.name);
        }

        if (dmono.getProduct() != null && ! dmono.getProduct().isEmpty()) {
            rx.setBrandName(dmono.getProduct());
        } else {
            rx.setBrandName(text);
        }

        //there's a change there's multiple forms. Select the first one by default
        //save the list in a separate variable to make a drop down in the interface.
        StagedSigCalculator.applyMonographFormAndRoute(rx, dmono);
        // if user specified route in instructions, it'll be changed to the one specified.
        String dosage = "";
        String unit = "";
        List<MedicationDetails.Component> components = new ArrayList<>();
        if (dmono.components != null) {
            for (Object component : dmono.components) {
                DrugComponent drugComp = (DrugComponent) component;
                components.add(new MedicationDetails.Component(drugComp.getName(), drugComp.strength, drugComp.unit));
                String strength = Objects.toString(drugComp.strength, "");
                unit = Objects.toString(drugComp.unit, "");
                // covers all cases when unit is missing -or- included with the strength.
                if (!strength.contains("/")) {
                    strength = strength.toLowerCase().trim().replace(unit.toLowerCase().trim(), "");
                    strength += unit.toLowerCase().trim();
                }
                dosage += (" " + strength.toLowerCase());
            }
        }
        rx.setDosage(removeExtraChars(dosage));
        if (!components.isEmpty()) {
            var details = new MedicationDetails();
            details.setComponents(components);
            rx.setMedicationComponents(details.encodeComponents());
        }
        rx.setUnit(removeExtraChars(unit));
        rx.setGCN_SEQNO(drugId + "");
        rx.setRegionalIdentifier(dmono.regionalIdentifier);
        String atcCode = dmono.atc;
        rx.setAtcCode(atcCode);
        RxUtil.setSpecialQuantityRepeat(rx, defaultQuantity);
        fillCustomQuantity(rx);
    }

    /**
     * Whether an ingredient's name already states its strength ("AMOXICILLIN 250MG" and "250mg"),
     * in which case the generic name does not repeat it. The amount and unit must match in full.
     *
     * @param name the ingredient's name, in lower case; a missing name states no strength
     * @param strength the strength with its unit, as the generic name writes it, in lower case
     * @return true when nothing needs to be added for the strength
     */
    static boolean namesStrength(String name, String strength) {
        if (strength.isEmpty()) {
            return true;
        }
        // The strength is written without a trailing zero; a name that says "250.0mg" states it too.
        String stated = DoseText.withPlainNumbers(name);
        if (stated == null) {
            return false;
        }
        String expected = DoseText.withPlainNumbers(strength);
        for (int at = stated.indexOf(expected); at >= 0; at = stated.indexOf(expected, at + 1)) {
            int before = at == 0 ? ' ' : stated.codePointBefore(at);
            int end = at + expected.length();
            int after = end == stated.length() ? ' ' : stated.codePointAt(end);
            boolean followedByFraction = after == '.' && end + 1 < stated.length()
                    && Character.isDigit(stated.codePointAt(end + 1));
            if (!Character.isDigit(before) && before != '.' && !Character.isLetterOrDigit(after)
                    && after != '/' && !followedByFraction) {
                return true;
            }
        }
        return false;
    }

    private static void fillCustomQuantity(RxPrescriptionData.Prescription rx) {
        RxUtil.normalizeCarriedQuantity(rx, rx.getQuantity(), rx.getUnitName());
        String initialQuantity = rx.getQuantity().strip();
        boolean none = initialQuantity.isEmpty() || "0".equals(initialQuantity);
        if (!RxUtil.applyMitteDuration(rx)) {
            rx.setDuration(RxUtil.findDuration(rx));
        }
        if (none && "0".equals(rx.getQuantity())) {
            boolean automatic = initialQuantity.isEmpty() || rx.isQuantitySuggested();
            rx.leaveQuantityBlank();
            if (automatic) {
                // Neither an absent previous amount nor a zero default is a manual edit on this new card.
                rx.restoreQuantityOriginAndDefault(StagedSig.QuantityOrigin.CLEARED, null);
            } else {
                rx.claimQuantity();
            }
        }
    }

    /** Characters that a product name of the drug database carries when its text was read in a wrong character set. */
    private static String removeExtraChars(String s) {
        return s.replace("" + ((char) 130), "").replace("" + ((char) 194), "").replace("" + ((char) 195), "").replace("" + ((char) 172), "");
    }
}
