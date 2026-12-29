/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2013-2015. Department of Computer Science, University of Victoria. All Rights Reserved.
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
 */

package io.github.carlos_emr.carlos.webserv.rest.conversion;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.utility.JsonUtil;
import io.github.carlos_emr.carlos.commn.model.Favorite;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.to.model.FavoriteTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.MedicationDetails;
import io.github.carlos_emr.carlos.prescript.util.DrugStrength;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter;
import io.github.carlos_emr.carlos.commn.dao.FavoriteDao;
import java.util.Objects;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

/**
 * Converts between domain Favorite and FavoriteTo1 objects.
 * <p>
 * This class represents the transformation between a the SQL schema
 * and the data model that is presented to a client.
 */
@Component
public class FavoriteConverterImpl extends AbstractConverter<Favorite, FavoriteTo1> implements FavoriteConverter {

    private final FavoriteDao favoriteDao;

    public FavoriteConverterImpl(FavoriteDao favoriteDao) {
        this.favoriteDao = Objects.requireNonNull(favoriteDao);
    }

    /**
     * Converts from a transfer object to a Drug domain object.
     *
     * @param loggedInInfo information regarding the current logged in user.
     * @param t            the transfer object to copy the data from
     * @return a Favorite domain object representing the a favorite drug.
     * @throws ConversionException if conversion did not complete properly.
     */
    @Override
    public Favorite getAsDomainObject(LoggedInInfo loggedInInfo, FavoriteTo1 t) throws ConversionException {

        if (t == null) throw new io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException("A favorite is required");
        if (RxUtil.isOnlyRecordedDoseBound(t.getTakeMin(), t.getTakeMax())
                || (t.getTakeMin() == -1f && RxUtil.isOnlyRecordedDoseBound(t.getTakeMax(), t.getTakeMin()))) {
            return copyHistoricalRange(loggedInInfo, t);
        }
        if (!Float.isFinite(t.getTakeMin()) || !Float.isFinite(t.getTakeMax())
                || t.getTakeMin() < 0 || t.getTakeMin() > t.getTakeMax()) {
            throw new io.github.carlos_emr.carlos.commn.model.Drug.InvalidDoseRangeException();
        }
        if (t.getStrength() != null && (!Float.isFinite(t.getStrength()) || t.getStrength() < 0)) {
            throw new io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException("Invalid medication strength");
        }
        Favorite f = new Favorite();

        // Copy fields from DrugTo1 object
        // over to the new Drug object.
        // This is not quite a one-to-one copy, some transformation
        // is done on types.

        try {

            f.setProviderNo(MedicationDetails.requireFits(loggedInInfo.getLoggedInProviderNo(), 6));

            if (t.getFavoriteName() == null || t.getFavoriteName().isBlank()) throw new IllegalArgumentException("A favorite name is required");
            f.setName(MedicationDetails.requireFits(t.getFavoriteName(), 50));
            f.setBn(MedicationDetails.requireFits(t.getBrandName(), 255));
            f.setGcnSeqno("0");
            f.setGn(MedicationDetails.requireFits(t.getGenericName(), 255));
            f.setRegionalIdentifier(MedicationDetails.requireFits(t.getRegionalIdentifier(), 100));
            f.setAtc(MedicationDetails.requireFits(t.getAtc(), 255));
            f.setDrugForm(MedicationDetails.requireFits(t.getForm(), 120));

            f.setSpecial(MedicationDetails.requireMediumText(java.util.Objects.toString(t.getInstructions(), "")));
            f.setMethod(MedicationDetails.requireFits(t.getMethod(), 50));
            f.setTakeMax(t.getTakeMax());
            f.setTakeMin(t.getTakeMin());
            f.setRoute(MedicationDetails.requireFits(t.getRoute(), 120));
            f.setFrequencyCode(MedicationDetails.requireFits(t.getFrequency(), 120));
            f.setPrn(Boolean.TRUE.equals(t.getPrn()));
            f.setNosubs(Boolean.TRUE.equals(t.getNoSubstitutions()));

            String duration = MedicationDetails.requireFits(t.getDurationText(), 1024);
            if (t.getDuration() != null) {
                if (duration != null && !t.getDuration().equals(MedicationDetails.wholeQuantity(duration))) {
                    throw new IllegalArgumentException("Legacy and exact favourite durations disagree");
                }
                if (duration == null) duration = t.getDuration().toString();
            }
            Favorite copy = copyLegacyFavorite(loggedInInfo, t, duration, f.getName());
            if (copy != null) return copy;
            f.setDuration(duration);
            f.setDurationUnit(MedicationDetails.requireFits(t.getDurationUnit(), 1));

            f.setRecordedRepeat(t.getRepeats());

            if (t.getQuantity() != null) f.setQuantity(t.getQuantity().toString());
            var details = t.getMedicationDetails();
            if (details != null) {
                details.validateQuantity(t.getQuantity());
                DrugStrength projected = details.projectedFavoriteStrength(t.getForm(), t.getGenericName());
                details.validateStrength(t.getStrength(), t.getStrengthUnit(), projected);
                f.setUnit(projected.storageUnit());
                f.setQuantity(details.getQuantityText());
                f.setUnitName(details.getDispenseUnit());
                f.setDosage(details.getDosageText());
                f.setMedicationComponents(details.encodeComponents());
                f.setExactMedicationDetails(true);
            } else if (t.getStrength() != null || t.getStrengthUnit() != null) {
                DrugStrength strength = new DrugStrength(t.getStrength(), t.getStrengthUnit());
                f.setDosage(MedicationDetails.requireMediumText(strength.dosageText()));
                f.setUnit(strength.storageUnit());
            }

        } catch (IllegalArgumentException invalid) {
            throw invalid;
        } catch (RuntimeException re) {

            throw new ConversionException();

        }

        return f;

    }

    /** A legacy GET omits the dispense unit and ingredients even when it can represent both numeric amounts. */
    private Favorite copyLegacyFavorite(LoggedInInfo info, FavoriteTo1 submitted, String duration, String name) {
        if (submitted.getMedicationDetails() != null || submitted.getId() == null || submitted.getId() <= 0) return null;
        Favorite source = favoriteDao.find(submitted.getId());
        String provider = info.getLoggedInProviderNo();
        if (source == null || provider == null || !provider.equals(source.getProviderNo())) {
            throw new IllegalArgumentException("Original favourite is unavailable");
        }
        var original = copyProjection(info, source, submitted, name);
        Integer quantity = submitted.getQuantity();
        boolean amountEdited = quantity != null && !quantity.equals(original.getQuantity());
        if (amountEdited) {
            // The old dispensing unit or directions can be embedded in a free-text amount.
            if (StringUtils.isNotBlank(source.getQuantity()) && !RxUtil.isStringToNumber(source.getQuantity())) {
                throw new IllegalArgumentException("Supply medication details to edit a free-text dispensing quantity");
            }
            original.setQuantity(quantity);
        }
        if (copyFields(original).equals(copyFields(submitted))) {
            Favorite copy = source.copyWithName(name);
            if (amountEdited) {
                String amount = quantity.toString();
                PrescriptionDispensingFooter.requireConsistentDispensing(source.getSpecial(), amount,
                        source.getUnitName(), source.getRecordedRepeat());
                copy.setQuantity(amount);
            }
            return copy;
        }
        if (StringUtils.isNotBlank(source.getUnitName()) || StringUtils.isNotBlank(source.getMedicationComponents())) {
            throw new IllegalArgumentException("Supply medication details when editing a favourite with a dispensing unit or ingredients");
        }
        if (duration == null && omittedByWholeNumberField(source.getDuration())
                || submitted.getQuantity() == null && omittedByWholeNumberField(source.getQuantity())) {
            throw new IllegalArgumentException("Supply the exact course or dispensing quantity when editing this favourite");
        }
        return null;
    }

    private static boolean omittedByWholeNumberField(String text) {
        return StringUtils.isNotBlank(text) && MedicationDetails.wholeQuantity(text) == null;
    }

    /** Copies a provider's own one-sided favourite, preserving its unreported bound. */
    private Favorite copyHistoricalRange(LoggedInInfo info, FavoriteTo1 submitted) throws ConversionException {
        var source = submitted.getId() == null || submitted.getId() <= 0 ? null : favoriteDao.find(submitted.getId());
        String provider = info.getLoggedInProviderNo();
        if (source == null || provider == null || !provider.equals(source.getProviderNo())) {
            throw new io.github.carlos_emr.carlos.commn.model.Drug.InvalidDoseRangeException();
        }
        String name = MedicationDetails.requireFits(submitted.getFavoriteName(), 50);
        if (name == null || name.isBlank()) throw new IllegalArgumentException("A favorite name is required");
        var original = copyProjection(info, source, submitted, name);
        boolean replaceMaximum = source.getTakeMin() == -1f && RxUtil.isOnlyRecordedDoseBound(source.getTakeMax(), source.getTakeMin())
                && submitted.getTakeMin() == -1f;
        if (replaceMaximum) {
            original.setTakeMax(submitted.getTakeMax());
        }
        // Compare the same fields the client could read. Copy the underlying row so a legacy response
        // that omitted ingredient details or projected SQL NULL as zero cannot erase them.
        if (!copyFields(original).equals(copyFields(submitted))) {
            throw new io.github.carlos_emr.carlos.commn.model.Drug.InvalidDoseRangeException();
        }
        Favorite copy = source.copyWithName(name);
        if (replaceMaximum) {
            copy.setTakeMax(submitted.getTakeMax());
        }
        return copy;
    }

    private FavoriteTo1 copyProjection(LoggedInInfo info, Favorite source, FavoriteTo1 submitted, String name) {
        var original = getAsTransferObject(info, source);
        original.setFavoriteName(name);
        if (submitted.getMedicationDetails() != null || submitted.getDurationText() != null) {
            original.setDurationText(source.getDuration());
        }
        if (submitted.getMedicationDetails() == null) {
            if (submitted.getProviderIdentifier() == null) original.setProviderIdentifier(null);
        } else {
            original.setMedicationDetails(MedicationDetails.read(source.getQuantity(), source.getUnitName(),
                    source.getDosage(), source.getMedicationComponents()));
        }
        return original;
    }

    private static ObjectNode copyFields(FavoriteTo1 favorite) {
        ObjectNode fields = JsonUtil.pojoToJson(favorite, null);
        if (fields.get("medicationDetails") instanceof ObjectNode details) {
            // These are read-only descriptions of the stored ingredient list.
            details.remove(java.util.List.of("componentDataComplete", "componentDataInvalid"));
        }
        return fields;
    }

    /**
     * Converts from the Drug domain model object to a serializable Drug transfer object.
     *
     * @param loggedInInfo information for the logged in user (unused).
     * @param f            the Favorite drug domain object to convert from.
     * @return a serializable transfer object that represents the Favorite object
     * @throws ConversionException if the conversion fails.
     */
    @Override
    public FavoriteTo1 getAsTransferObject(LoggedInInfo loggedInInfo, Favorite f) throws ConversionException {

        FavoriteTo1 t = new FavoriteTo1();

        // Copy over the fields from the Drug to the new transfer object.
        // This is not a one-to-one mapping, some transformation is
        // done on types.

        // medication fields
        t.setId(f.getId());
        String provider = f.getProviderNo();
        if (provider != null && provider.matches("[0-9]{1,6}")) t.setProviderNo(Integer.valueOf(provider));
        t.setProviderIdentifier(provider);
        t.setFavoriteName(f.getName());
        t.setBrandName(f.getBn());
        t.setGenericName(f.getGn());
        t.setRegionalIdentifier(f.getRegionalIdentifier());
        t.setAtc(f.getAtc());
        t.setForm(f.getDrugForm());

        // instruction fields
        t.setInstructions(f.getSpecial());
        t.setMethod(f.getMethod());
        t.setTakeMax(f.getTakeMax());
        t.setTakeMin(f.getTakeMin());
        t.setRoute(f.getRoute());
        t.setFrequency(f.getFrequencyCode());
        t.setPrn(f.isPrn());
        t.setNoSubstitutions(f.isNosubs());

        // prescription fields
        String duration = f.getDuration();
        t.setDuration(MedicationDetails.wholeQuantity(duration));
        t.setDurationUnit(f.getDurationUnit());
        t.setRepeats(f.getRecordedRepeat());

        t.setQuantity(MedicationDetails.wholeQuantity(f.getQuantity()));
        DrugStrength strength = MedicationDetails.read(null, null, f.getDosage(), f.getMedicationComponents())
                .projectedFavoriteStrength(f.getDrugForm(), f.getGn());
        t.setStrength(strength.amount());
        t.setStrengthUnit(strength.unit());

        return t;

    }

}
