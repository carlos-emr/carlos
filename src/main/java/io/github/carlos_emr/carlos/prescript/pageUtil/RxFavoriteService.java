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

import com.google.common.base.Ascii;
import io.github.carlos_emr.carlos.commn.dao.FavoriteDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Favorite;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription;
import io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.utility.DoseText;
import io.github.carlos_emr.carlos.webserv.rest.to.model.MedicationDetails;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.util.Objects;

/** Stores the favourite drugs of a prescriber. Everyone reads and changes only the own ones here. */
@Service
public class RxFavoriteService {

    private static final int NAME_LENGTH = 50;
    private static final int QUANTITY_LENGTH = 1024;
    private static final int UNIT_LENGTH = 50;

    private final FavoriteDao favorites;

    public RxFavoriteService(FavoriteDao favorites) {
        this.favorites = favorites;
    }

    /**
     * @throws ResponseStatusException 404 if there is none
     * @throws SecurityException       if it belongs to somebody else
     */
    @Transactional(readOnly = true)
    public Favorite find(String providerNo, int favoriteId) {
        return own(providerNo, favoriteId);
    }

    private static Favorite own(String providerNo, int favoriteId) {
        Favorite favorite = new RxPrescriptionData().getFavorite(favoriteId);
        if (favorite == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        // The numbers can be guessed, and a favourite shows how its owner prescribes (#3908).
        if (providerNo == null || !providerNo.equals(favorite.getProviderNo())) {
            throw new SecurityException("missing required sec object (_rx)");
        }
        return favorite;
    }

    /** Two windows can change the same favourite. The second one waits here and sees what the first has stored. */
    private Favorite lockOwn(String providerNo, int favoriteId) {
        favorites.findForUpdate(favoriteId);
        return own(providerNo, favoriteId);
    }

    /** Makes a favourite of a saved drug. The caller has checked the right to its patient. */
    @Transactional
    public void add(String providerNo, String name, Drug drug) {
        requireStored(RxPrescriptionData.addToFavorites(providerNo, name, drug));
    }

    /** Makes a favourite of a card of the prescribing page. */
    @Transactional
    public void add(String providerNo, String name, Prescription card) {
        requireStored(card.AddToFavorites(providerNo, name));
    }

    private static void requireStored(boolean stored) {
        if (!stored) {
            throw new IllegalStateException("The favourite was not stored");
        }
    }

    /** Deletes a favourite, with the same refusals as {@link #find}. */
    @Transactional
    public void delete(String providerNo, int favoriteId) {
        lockOwn(providerNo, favoriteId);
        favorites.remove(favoriteId);
    }

    /**
     * Stores what the prescriber changed in the list of favourites, with the same refusals as {@link #find}. A field
     * that the form does not name stays as it is.
     *
     * @throws ResponseStatusException 400 if a value cannot be stored
     * @throws PrescriptionDispensingFooter.ConflictingInstructionsException if the directions name another quantity
     *         or other refills than the fields
     */
    @Transactional
    public void edit(String providerNo, RxUpdateFavoriteForm form) {
        Favorite favorite = lockOwn(providerNo, form.favoriteId());
        if (form.favoriteName() != null) {
            favorite.setFavoriteName(form.favoriteName());
        }
        changeDispensing(favorite, form);
        changeDose(favorite, form.takeMin(), form.takeMax());
        favorite.setFrequencyCode(form.frequencyCode());
        changeDuration(favorite, form.duration(), form.durationUnit());
        favorite.setPrn(form.prn());
        favorite.setCustomInstr(form.customInstr());
        // The page has no field for it. Only a sender that names it changes it.
        if (form.dispenseInternal() != null) {
            favorite.setDispenseInternal(Boolean.parseBoolean(form.dispenseInternal()));
        }
        requireStorableTexts(favorite);
        PrescriptionDispensingFooter.requireConsistentDispensing(favorite.getSpecial(), favorite.getQuantity(),
                favorite.getUnitName(), favorite.getRecordedRepeat());
        favorite.Save();
    }

    /** The end of the directions repeats the quantity and the refills, so it is written anew with them. */
    private static void changeDispensing(Favorite favorite, RxUpdateFavoriteForm form) {
        Integer repeat = form.repeatCount();
        if (repeat == null && favorite.getRecordedRepeat() != null) {
            throw notStorable();
        }
        boolean sameProduct = changeCustomName(favorite, form.customName());
        if (form.special() != null) {
            favorite.setSpecial(form.special());
        }
        if (favorite.getRecordedRepeat() == null) {
            PrescriptionDispensingFooter.requireReconciledRefills(favorite.getSpecial(), repeat);
        }
        String packageUnit = sameProduct ? PrescriptionDispensingFooter.writtenPackageUnit(favorite.getSpecial(),
                favorite.getQuantity(), favorite.getUnitName(), favorite.getRecordedRepeat()) : null;
        favorite.removeGeneratedDispensingFooter();
        changeQuantity(favorite, form.quantity(), form.quantityIncludesUnit());
        favorite.setRecordedRepeat(repeat);
        favorite.setNosubs(form.nosubs());
        if (packageUnit != null) {
            favorite.setSpecial(PrescriptionDispensingFooter.favoriteDirections(favorite.getSpecial(),
                    favorite.getQuantity(), favorite.getUnitName(), repeat, form.nosubs(), packageUnit));
        }
    }

    /** @return whether the favourite still names the same product; the recorded ingredients belong to that one only */
    private static boolean changeCustomName(Favorite favorite, String customName) {
        if (customName == null) {
            return true;
        }
        String name = StringUtils.isBlank(customName) ? null : customName;
        if (name != null && Ascii.equalsIgnoreCase(name.strip(), "null")) {
            throw notStorable();
        }
        boolean sameProduct = Objects.equals(name, favorite.getCustomName());
        if (!sameProduct) {
            favorite.setMedicationComponents(null);
        }
        favorite.setCustomName(name);
        return sameProduct;
    }

    private static void changeDose(Favorite favorite, String minimumText, String maximumText) {
        float minimum = doseBound(minimumText, favorite.getTakeMin());
        float maximum = doseBound(maximumText, favorite.getTakeMax());
        if (Float.compare(minimum, favorite.getTakeMin()) == 0 && Float.compare(maximum, favorite.getTakeMax()) == 0) {
            return;
        }
        // Older favourites have -1 for a bound that nobody recorded, or 0 for an upper bound that nobody confirmed.
        boolean minimumStorable = minimum >= 0 || minimum == -1f && favorite.getTakeMin() == -1f;
        boolean maximumStorable = maximum >= 0 || maximum == -1f && favorite.getTakeMax() == -1f;
        boolean unconfirmedMaximum = maximum == 0 && favorite.getTakeMax() == 0 && favorite.getTakeMin() > 0;
        if (!Float.isFinite(minimum) || !Float.isFinite(maximum) || !minimumStorable || !maximumStorable
                || maximum >= 0 && minimum > maximum && !unconfirmedMaximum) {
            throw notStorable();
        }
        favorite.setTakeMin(minimum);
        favorite.setTakeMax(maximum);
    }

    /** A dose that the column would round is refused: the prescriber would not see that it was changed. */
    private static float doseBound(String entered, float stored) {
        if (entered == null) {
            return stored;
        }
        try {
            float value = Float.parseFloat(entered);
            if (Float.isFinite(value)
                    && new BigDecimal(entered.strip()).compareTo(new BigDecimal(Float.toString(value))) != 0) {
                throw notStorable();
            }
            return value;
        } catch (NumberFormatException _) {
            throw notStorable();
        }
    }

    private static ResponseStatusException notStorable() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }

    private static void requireStorableTexts(Favorite favorite) {
        if (StringUtils.isBlank(favorite.getFavoriteName())) {
            throw notStorable();
        }
        try {
            MedicationDetails.requireFits(favorite.getFrequencyCode(), 120);
            MedicationDetails.requireFits(favorite.getDurationUnit(), 1);
            MedicationDetails.requireMediumText(favorite.getSpecial());
            MedicationDetails.requireFits(favorite.getFavoriteName(), NAME_LENGTH);
            MedicationDetails.requireFits(favorite.getQuantity(), QUANTITY_LENGTH);
            MedicationDetails.requireFits(favorite.getCustomName(), 120);
            MedicationDetails.requireFits(favorite.getDuration(), 1024);
        } catch (IllegalArgumentException _) {
            throw notStorable();
        }
    }

    private static void changeDuration(Favorite favorite, String duration, String unit) {
        boolean hasDuration = duration != null && !duration.isBlank();
        favorite.setDuration(hasDuration ? duration : null);
        // The page sends an empty choice for a favourite without a recorded unit.
        favorite.setDurationUnit(hasDuration && unit != null && !unit.isEmpty() ? unit : null);
    }

    /** @param includesUnit whether the text is the quantity with its unit, as the page shows both in one field */
    private static void changeQuantity(Favorite favorite, String entered, boolean includesUnit) {
        if (entered == null) {
            return;
        }
        if (entered.isBlank()) {
            favorite.setQuantity(includesUnit ? null : entered);
            if (includesUnit) {
                favorite.setUnitName(null);
            }
            return;
        }
        if (showsStoredText(favorite, entered) || changesOnlyTheUnit(favorite, entered, includesUnit)
                || includesUnit && favorite.getUnitName() != null && entered.equals(favorite.getQuantityWithUnit())) {
            return;
        }
        RxUtil.QuantityParts split = RxUtil.splitLeadingQuantityAndUnit(entered);
        // A successful split already limits the unit to the length of its column.
        if (split != null && split.amount().length() <= QUANTITY_LENGTH) {
            favorite.setQuantity(split.amount());
            favorite.setUnitName(split.unit());
            return;
        }
        String normalized = DoseText.ofNumericText(entered);
        // An amount alone goes with the unit that is stored. A text that describes another supply has its own.
        if (includesUnit || !RxUtil.isBareQuantity(normalized)) {
            favorite.setUnitName(null);
        }
        favorite.setQuantity(normalized);
    }

    /** Older quantities can hold their unit in the same column. They stay as they are when only the name changes. */
    private static boolean showsStoredText(Favorite favorite, String entered) {
        return favorite.getUnitName() != null
                && entered.equals(RxUtil.recordedDispenseText(favorite.getQuantity(), favorite.getUnitName()));
    }

    /** Takes over a new unit behind the same amount, and with it the way in which the amount is written. */
    private static boolean changesOnlyTheUnit(Favorite favorite, String entered, boolean includesUnit) {
        String quantity = favorite.getQuantity();
        if (StringUtils.isBlank(quantity) || !entered.startsWith(quantity)) {
            return false;
        }
        String unit = entered.substring(quantity.length());
        if (unit.isEmpty()) {
            if (includesUnit && favorite.getUnitName() != null) {
                favorite.setUnitName(null);
                return true;
            }
            return false;
        }
        if (Character.isWhitespace(unit.charAt(0)) && RxUtil.isDispenseUnit(unit)
                && unit.strip().length() <= UNIT_LENGTH) {
            favorite.setUnitName(unit.strip());
            return true;
        }
        return false;
    }
}
