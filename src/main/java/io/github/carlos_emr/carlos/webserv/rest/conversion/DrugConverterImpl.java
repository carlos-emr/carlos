/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2013-2015. Department of Computer Science, University of Victoria. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * Department of Computer Science
 * LeadLab
 * University of Victoria
 * Victoria, Canada
 * <p>
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications made by CARLOS Contributors in 2026: preserve imported clinical uncertainty.
 */

package io.github.carlos_emr.carlos.webserv.rest.conversion;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsMedicationCompatibilityException;
import io.github.carlos_emr.carlos.managers.DrugLookUp;
import io.github.carlos_emr.carlos.prescript.util.DrugStrength;
import io.github.carlos_emr.carlos.webserv.rest.to.model.MedicationDetails;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DrugSearchTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DrugTo1;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;

/**
 * Converts between domain Drug object and transfer Drug objects.
 * <p>
 * This class represents the transformation between a the SQL schema
 * and the data model that is presented to a client.
 */
@Component
public class DrugConverterImpl extends AbstractConverter<Drug, DrugTo1> implements DrugConverter {
    private static Logger logger = MiscUtils.getLogger();

    @Autowired
    protected DrugLookUp drugLookUpManager;

    /**
     * Converts from a transfer object to a Drug domain object.
     *
     * @param loggedInInfo information regarding the current logged in user.
     * @param t            the transfer object to copy the data from
     * @return a Drug domain object representing this data.
     * @throws ConversionException if conversion did not complete properly.
     */
    @Override
    public Drug getAsDomainObject(LoggedInInfo loggedInInfo, DrugTo1 t) throws ConversionException {

        Drug d = new Drug();

        // Copy fields from DrugTo1 object
        // over to the new Drug object.
        // This is not quite a one-to-one copy, some transformation
        // is done on types.

        if (t.getStrength() != null && (!Float.isFinite(t.getStrength()) || t.getStrength() < 0f)) {
            throw new IllegalArgumentException("Invalid medication strength");
        }

        try {

            d.setId(t.getDrugId());
            d.setRowVersion(t.getRowVersion());
            d.setBrandName(MedicationDetails.requireFits(t.getBrandName(), 255));
            d.setGenericName(MedicationDetails.requireFits(t.getGenericName(), 255));
            d.setCustomName(MedicationDetails.requireFits(t.getCustomName(), 120));
            d.setDemographicId(t.getDemographicNo());
            if (t.getProviderNo() == null) {
                d.setProviderNo(MedicationDetails.requireFits(loggedInInfo.getLoggedInProviderNo(), 6));
            } else {
                d.setProviderNo(MedicationDetails.requireFits(t.getProviderNo(), 6));
            }
            d.setAtc(MedicationDetails.requireFits(t.getAtc(), 20));
            d.setRegionalIdentifier(MedicationDetails.requireFits(t.getRegionalIdentifier(), 100));
            d.setDosage(MedicationDetails.requireMediumText(new DrugStrength(t.getStrength(), t.getStrengthUnit()).dosageText()));
            d.setTakeMax(Objects.requireNonNullElse(t.getTakeMax(), 0f));
            d.setTakeMin(Objects.requireNonNullElse(t.getTakeMin(), 0f));
            d.setRxDate(t.getRxDate());
            d.setEndDate(t.getEndDate());
            d.setWrittenDate(t.getWrittenDate());
            d.setFreqCode(MedicationDetails.requireFits(t.getFrequency(), 120));
            d.setDuration(convertToStringOrNull(t.getDuration())); // Cast to string.
            d.setDurUnit(MedicationDetails.requireFits(t.getDurationUnit(), 1));
            d.setRepeat(t.getRepeats());
            d.setSpecial(MedicationDetails.requireMediumText(t.getInstructions()));
            d.setArchived(t.isArchived());
            d.setArchivedReason(MedicationDetails.requireFits(t.getArchivedReason(), 100));
            d.setArchivedDate(t.getArchivedDate());
            d.setRoute(MedicationDetails.requireFits(t.getRoute(), 120));
            d.setDrugForm(MedicationDetails.requireFits(t.getForm(), 120));
            d.setMethod(MedicationDetails.requireFits(t.getMethod(), 50));
            d.setPrn(t.isPrn());
            d.setLongTerm(t.getLongTerm());
            d.setNoSubs(t.getNoSubstitutions());
            d.setPosition(1);
            d.setOutsideProviderName(MedicationDetails.requireFits(t.getExternalProvider(), 101));
            d.setSpecialInstruction(MedicationDetails.requireMediumText(t.getAdditionalInstructions()));

            d.setDispenseInterval(MedicationDetails.requireFits(t.getDispenseIntervalNumber(), 100));
            if (t.getMedicationDetails() == null) {
                d.setRefillDuration(zeroIfNull(t.getRefillDuration()));
                d.setRefillQuantity(zeroIfNull(t.getRefillQuantity()));
            } else {
                d.setImportedRefillDuration(t.getRefillDuration());
                d.setImportedRefillQuantity(t.getRefillQuantity());
            }

            d.recordRestFieldPresence(t.hasSubmittedQuantity(), t.hasSubmittedTakeMin(), t.hasSubmittedTakeMax(),
                    t.hasSubmittedRepeats());
            if (t.getQuantity() != null) {
                d.setQuantity(t.getQuantity().toString());
            }

            var details = t.getMedicationDetails();
            if (details != null) {
                details.validateQuantity(t.getQuantity());
                DrugStrength projected = details.projectedDrugStrength(t.getForm(), t.getGenericName());
                if (d.getId() != null && d.getId() > 0 && !details.componentsWereSupplied()) {
                    d.deferRestStrengthEcho(t.getStrength(), t.getStrengthUnit());
                } else {
                    details.validateStrength(t.getStrength(), t.getStrengthUnit(), projected);
                }
                d.setUnit(projected.storageUnit());
                d.setExactMedicationDetails(details.getQuantityText(), details.getDispenseUnit(),
                        details.getDosageText(), details.encodeComponents(), details.componentsWereSupplied());
            } else {
                populateDrugStrength(d, t);
            }

        } catch (IllegalArgumentException invalid) {
            throw invalid;
        } catch (RuntimeException re) {
            logger.error("Runtime EX", re);
            throw new ConversionException();

        }

        return d;

    }

    private String convertToStringOrNull(Integer integer) {
        try {
            String ret = integer.toString();
            return ret;
        } catch (Exception e) {
            logger.debug("value was not parseable " + integer);
        }
        return null;
    }

    private boolean falseIfNull(Boolean b) {
        if (b == null) {
            return false;
        }
        return b.booleanValue();
    }

    private int zeroIfNull(Integer i) {
        if (i == null) {
            return 0;
        }
        return i.intValue();
    }

    /**
     * Converts from the Drug domain model object to a serializable Drug transfer
     * object.
     *
     * @param loggedInInfo information for the logged in user (unused).
     * @param d            the Drug domain object to convert from.
     * @return a serializable transfer object that represents the Drug object
     * @throws ConversionException if the conversion fails.
     */
    @Override
    public DrugTo1 getAsTransferObject(LoggedInInfo loggedInInfo, Drug d) throws ConversionException {

        // This Date/float-based protocol cannot carry partial dates, source dose text,
        // unknown authority/substitution or independent imported lifecycle states.
        CdsMedicationCompatibilityException.requireLegacyCompatible(d);
        return transfer(d, false);
    }

    /** Explicit CDS detail reads omit precision-anchored dates and retain nullable clinical flags. */
    @Override
    public DrugTo1 getImportedMedication(Drug d) {
        return transfer(d, true);
    }

    private DrugTo1 transfer(Drug d, boolean imported) {
        DrugTo1 t = new DrugTo1();

        // Copy over the fields from the Drug to the new transfer object.
        // This is not a one-to-one mapping, some transformation is
        // done on types.

        t.setDrugId(d.getId());
        t.setBrandName(d.getBrandName());
        t.setGenericName(d.getGenericName());
        t.setCustomName(d.getCustomName());
        t.setAtc(d.getAtc());
        t.setRegionalIdentifier(d.getRegionalIdentifier());
        t.setDemographicNo(d.getDemographicId());
        t.setProviderNo(d.getProviderNo());
        if (imported) {
            io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsMedicationDose.parse(d.getCdsDoseText())
                    .ifPresent(dose -> {
                        t.setTakeMin(dose.minimum());
                        t.setTakeMax(dose.maximum());
                    });
        } else {
            t.setTakeMin(d.getTakeMin());
            t.setTakeMax(d.getTakeMax());
            t.setRxDate(d.getRxDate());
            t.setEndDate(d.getEndDate());
            t.setWrittenDate(d.getWrittenDate());
        }
        t.setFrequency(d.getFreqCode());
        t.setDuration(Drug.legacyDuration(d.getDuration()));
        t.setDurationUnit(d.getDurUnit());
        t.setRoute(d.getRoute());
        t.setForm(d.getDrugForm());
        t.setMethod(d.getMethod());
        t.setRepeats(d.getRepeat());
        t.setDispenseIntervalNumber(d.getDispenseInterval());
        t.setRefillQuantity(d.getRefillQuantity());
        t.setRefillDuration(d.getRefillDuration());
        t.setInstructions(d.getSpecial());
        t.setPrn(d.isPrn());
        t.setNoSubstitutions(imported ? d.getNoSubs() : Boolean.valueOf(d.isNoSubs()));
        t.setLongTerm(imported ? d.getLongTerm() : Boolean.valueOf(d.isLongTerm()));
        t.setArchived(d.isArchived());
        t.setArchivedDate(d.getArchivedDate());
        t.setArchivedReason(d.getArchivedReason());
        t.setExternalProvider(d.getOutsideProviderName());
        t.setAdditionalInstructions(d.getSpecialInstruction());

        // A quantity the Integer field cannot carry ("2.5", of 2.5 mL) is left out: parsing it
        // threw and failed the read of the patient's whole drug list (#6185). The instruction text
        // still states it, and an update that states no quantity keeps the stored one
        // (RxManagerImpl.updateDrug).
        t.setQuantity(MedicationDetails.wholeQuantity(d.getQuantity()));

        this.populateStrengthFromDosage(d, t);

        return t;
    }

    /** Reads the legacy API's single strength from the stored dosage. */
    protected Boolean populateStrengthFromDosage(Drug d, DrugTo1 t) {
        if (t.getStrength() != null || (t.getStrengthUnit() != null && !t.getStrengthUnit().isEmpty())) {
            return false;
        }
        DrugStrength strength = MedicationDetails.legacyStrength(d.getDosage(), d.getMedicationComponents(),
                d.getDrugForm(), d.getGenericName());
        t.setStrength(strength.amount());
        if (strength.unit() != null) {
            t.setStrengthUnit(strength.unit());
        }
        return strength.amount() != null;
    }

    /**
     * Attempts to populate the strength and strength unit fields of the transfer
     * object
     * based on the info in the drug object. Will not overwrite the strength fields
     * if they
     * are already set.
     *
     * @param t a transfer object to populated.
     * @param d a drug object to use as a reference.
     * @return true if populated successfully, false otherwise.
     */
    protected Boolean populateTo1Strength(DrugTo1 t, Drug d) {

        if (t.getStrength() != null || (t.getStrengthUnit() != null && !t.getStrengthUnit().isEmpty())) {
            // check that the strength is not already set.
            return false;
        }

        if (d.getBrandName() == null || d.getBrandName().isEmpty())
            return false;

        try {

            List<DrugSearchTo1> matchedDrugs = this.drugLookUpManager.search(d.getBrandName());
            DrugSearchTo1 details = null;

            if (matchedDrugs.size() >= 1) {

                // get the details for the drug in question
                details = this.drugLookUpManager.details(matchedDrugs.get(0).getId().toString());

                if (details != null) {
                    t.setStrength(details.getComponents().get(0).getStrength().floatValue());
                    t.setStrengthUnit(details.getComponents().get(0).getUnit());
                    return true;
                } else {
                    return false;
                }

            } else {
                // if we did not find a matching drug ignore, not strength populated.
                return false;
            }
        } catch (Exception e) {
            return false;
        }

    }

    /**
     * Attempts to populate the dosage field of the drug object given a transfer
     * object.
     *
     * @param d the drug to populate
     * @param t the transfer object to use as a reference.
     * @return true if successful, false otherwise.
     */
    protected boolean populateDrugStrength(Drug d, DrugTo1 t) {
        boolean hasStrength = t.getStrengthUnit() != null && t.getStrength() != null;
        // A replacement with missing fields may be echoing an incomplete reading of the
        // stored strength. Let the manager reconcile it with the row it is replacing.
        boolean isReplacement = d.getId() != null && d.getId() > 0;
        if (!hasStrength && (isReplacement || !populateTo1Strength(t, d))) {
            return false;
        }
        d.setDosage(MedicationDetails.requireMediumText(new DrugStrength(t.getStrength(), t.getStrengthUnit()).dosageText()));
        d.setUnit(new DrugStrength(t.getStrength(), t.getStrengthUnit()).storageUnit());
        return true;
    }

}
