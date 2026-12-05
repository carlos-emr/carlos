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
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DrugSearchTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DrugTo1;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;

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

        try {

            d.setId(t.getDrugId());
            d.setRowVersion(t.getRowVersion());
            d.setBrandName(t.getBrandName());
            d.setGenericName(t.getGenericName());
            d.setCustomName(t.getCustomName());
            d.setDemographicId(t.getDemographicNo());
            if (t.getProviderNo() == null) {
                d.setProviderNo(loggedInInfo.getLoggedInProviderNo());
            } else {
                d.setProviderNo(t.getProviderNo()); // Cast to string.
            }
            d.setAtc(t.getAtc());
            d.setRegionalIdentifier(t.getRegionalIdentifier());
            d.setDosage(t.getStrength() + t.getStrengthUnit());
            d.setTakeMax(t.getTakeMax());
            d.setTakeMin(t.getTakeMin());
            d.setRxDate(t.getRxDate());
            d.setEndDate(t.getEndDate());
            d.setWrittenDate(t.getWrittenDate());
            d.setFreqCode(t.getFrequency());
            d.setDuration(convertToStringOrNull(t.getDuration())); // Cast to string.
            d.setDurUnit(t.getDurationUnit());
            d.setRepeat(t.getRepeats());
            d.setSpecial(t.getInstructions());
            d.setArchived(t.isArchived());
            d.setArchivedReason(t.getArchivedReason());
            d.setArchivedDate(t.getArchivedDate());
            d.setRoute(t.getRoute());
            d.setDrugForm(t.getForm());
            d.setMethod(t.getMethod());
            d.setPrn(t.isPrn());
            d.setLongTerm(t.getLongTerm());
            d.setNoSubs(t.getNoSubstitutions());
            d.setPosition(1);
            d.setOutsideProviderName(t.getExternalProvider());
            d.setSpecialInstruction(t.getAdditionalInstructions());

            d.setDispenseInterval(t.getDispenseIntervalNumber());
            d.setRefillDuration(zeroIfNull(t.getRefillDuration()));
            d.setRefillQuantity(zeroIfNull(t.getRefillQuantity()));

            if (t.getQuantity() != null) {
                d.setQuantity(t.getQuantity().toString());
            }

            populateDrugStrength(d, t);

        } catch (RuntimeException re) {
            logger.error("Runtime EX", re);
            throw new ConversionException();

        }

        return d;

    }

    private String convertToStringOrNull(Integer integer) {
        if (integer == null) {
            return null;
        }
        return integer.toString();
    }

    private Integer convertToIntegerOrNull(String integer) {
        if (integer == null || integer.isBlank()) {
            return null;
        }
        try {
            return Integer.parseInt(integer.trim());
        } catch (NumberFormatException _) {
            logger.debug("Duration value was not parseable as integer");
            return null;
        }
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
        t.setTakeMin(d.getTakeMin());
        t.setTakeMax(d.getTakeMax());
        t.setRxDate(d.getRxDate());
        t.setEndDate(d.getEndDate());
        t.setWrittenDate(d.getWrittenDate());
        t.setFrequency(d.getFreqCode());
        t.setDuration(convertToIntegerOrNull(d.getDuration())); // Parse the duration string to an int.
        t.setDurationUnit(d.getDurUnit());
        t.setRoute(d.getRoute());
        t.setForm(d.getDrugForm());
        t.setPrn(d.isPrn());
        t.setMethod(d.getMethod());
        t.setRepeats(d.getRepeat());
        t.setInstructions(d.getSpecial());
        t.setPrn(d.isPrn());
        t.setNoSubstitutions(d.isNoSubs());
        t.setLongTerm(d.isLongTerm());
        t.setArchived(d.isArchived());
        t.setArchivedDate(d.getArchivedDate());
        t.setArchivedReason(d.getArchivedReason());
        t.setExternalProvider(d.getOutsideProviderName());
        t.setAdditionalInstructions(d.getSpecialInstruction());

        if (d.getQuantity() != null) {
            t.setQuantity(Integer.parseInt(d.getQuantity()));
        }

        this.populateStrengthFromDosage(d, t);

        return t;
    }

    private static boolean hasExistingStrength(DrugTo1 t) {
        return t.getStrength() != null || (t.getStrengthUnit() != null && !t.getStrengthUnit().isEmpty());
    }

    private static boolean isAsciiDigit(char ch) {
        return ch >= '0' && ch <= '9';
    }

    private static int findFirstAsciiDigit(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (isAsciiDigit(text.charAt(i))) {
                return i;
            }
        }
        return -1;
    }

    private static int scanAsciiDigits(String text, int start) {
        int pos = start;
        while (pos < text.length() && isAsciiDigit(text.charAt(pos))) {
            pos++;
        }
        return pos;
    }

    private static boolean hasInvalidNumericPrefix(String text, int numberStart) {
        return numberStart > 0 && (text.charAt(numberStart - 1) == '.' || text.charAt(numberStart - 1) == '-');
    }

    private static int scanDecimalEnd(String text, int start) {
        int end = scanAsciiDigits(text, start);
        if (end + 1 < text.length() && text.charAt(end) == '.' && isAsciiDigit(text.charAt(end + 1))) {
            return scanAsciiDigits(text, end + 2);
        }
        return end;
    }

    private static int scanExponentEnd(String text, int start) {
        if (start >= text.length()) {
            return start;
        }
        char expChar = text.charAt(start);
        if (expChar != 'e' && expChar != 'E') {
            return start;
        }
        int digitStart = start + 1;
        if (digitStart < text.length() && (text.charAt(digitStart) == '+' || text.charAt(digitStart) == '-')) {
            digitStart++;
        }
        if (digitStart >= text.length() || !isAsciiDigit(text.charAt(digitStart))) {
            return start;
        }
        return scanAsciiDigits(text, digitStart + 1);
    }

    private static int scanFloatEnd(String text, int start) {
        return scanExponentEnd(text, scanDecimalEnd(text, start));
    }

    private static int scanUnitEnd(String text, int start) {
        int pos = start;
        while (pos < text.length() && !isAsciiDigit(text.charAt(pos))) {
            pos++;
        }
        if (pos > start && Character.isWhitespace(text.charAt(pos - 1))) {
            pos--;
        }
        return pos;
    }

    protected Boolean populateStrengthFromDosage(Drug d, DrugTo1 t) {
        if (hasExistingStrength(t)) {
            return false;
        }
        String dosage = d.getDosage();
        if (dosage == null || dosage.isEmpty()) {
            return false;
        }
        int numberStart = findFirstAsciiDigit(dosage);
        if (numberStart < 0 || hasInvalidNumericPrefix(dosage, numberStart)) {
            return false;
        }
        // Extract first dosage component to match populateTo1Strength behaviour
        int numberEnd = scanFloatEnd(dosage, numberStart);
        if (numberEnd < dosage.length() && dosage.charAt(numberEnd) == '.') {
            return false;
        }
        int unitStart = (numberEnd < dosage.length() && Character.isWhitespace(dosage.charAt(numberEnd)))
                ? numberEnd + 1 : numberEnd;
        String unit = dosage.substring(unitStart, scanUnitEnd(dosage, unitStart));
        if (unit.isBlank()) {
            return false;
        }
        float parsedStrength = Float.parseFloat(dosage.substring(numberStart, numberEnd));
        if (!Float.isFinite(parsedStrength) || parsedStrength <= 0.0f) {
            return false;
        }
        t.setStrength(parsedStrength);
        t.setStrengthUnit(unit);
        return true;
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

        if (hasExistingStrength(t)) {
            // check that the strength is not already set.
            return false;
        }

        if (d.getBrandName() == null || d.getBrandName().isEmpty()) {
            return false;
        }

        try {

            List<DrugSearchTo1> matchedDrugs = this.drugLookUpManager.search(d.getBrandName());
            if (matchedDrugs == null || matchedDrugs.isEmpty() || matchedDrugs.get(0).getId() == null) {
                return false;
            }

            // get the details for the drug in question
            DrugSearchTo1 details = this.drugLookUpManager.details(matchedDrugs.get(0).getId().toString());
            if (details == null || details.getComponents() == null || details.getComponents().isEmpty()) {
                return false;
            }

            DrugSearchTo1.DrugComponentTo1 firstComponent = details.getComponents().get(0);
            Double strength = firstComponent.getStrength();
            String unit = firstComponent.getUnit();
            if (strength == null || unit == null || unit.isBlank()) {
                return false;
            }
            float floatStrength = strength.floatValue();
            if (!Float.isFinite(floatStrength) || floatStrength <= 0.0f) {
                return false;
            }

            t.setStrength(floatStrength);
            t.setStrengthUnit(unit);
            return true;
        } catch (Exception _) {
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

        if (t.getStrengthUnit() != null && t.getStrength() != null) {

            d.setDosage(t.getStrength() + " " + t.getStrengthUnit());
            d.setUnit(t.getStrengthUnit());
            return true;

        } else {

            // if there is no strength we have to look it up in drug ref
            // we use the
            if (this.populateTo1Strength(t, d)) {

                d.setDosage(t.getStrength() + " " + t.getStrengthUnit());
                d.setUnit(t.getStrengthUnit());
                return true;

            } else {

                return false;

            }

        }
    }

}
