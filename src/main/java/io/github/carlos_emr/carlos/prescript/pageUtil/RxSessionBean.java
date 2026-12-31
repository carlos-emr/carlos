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

import io.github.carlos_emr.carlos.prescript.data.*;
import org.apache.commons.lang3.builder.ToStringBuilder;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.CarlosProperties;

import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

public class RxSessionBean implements java.io.Serializable {
    private static final Logger logger = MiscUtils.getLogger();

    private String providerNo = null;
    private int demographicNo = 0;

    private ArrayList<RxPrescriptionData.Prescription> stash = new ArrayList();
    // private ArrayList stash=new ArrayList();
    private HashMap<Integer, Long> favIdRandomIdMap = new HashMap<Integer, Long>();
    private int stashIndex = -1;
    private Hashtable allergyWarnings = new Hashtable();
    private Hashtable missingAllergyWarnings = new Hashtable();
    private transient Hashtable workingAllergyWarnings = new Hashtable();
    private CopyOnWriteArrayList reRxDrugIdList = new CopyOnWriteArrayList<>();
    private HashMap randomIdDrugIdPair = new HashMap();
    private List<HashMap<String, String>> listMedHistory = new ArrayList();

    @java.io.Serial
    private void readObject(java.io.ObjectInputStream in) throws java.io.IOException, ClassNotFoundException {
        in.defaultReadObject();
        this.workingAllergyWarnings = new Hashtable();
    }

    public List<HashMap<String, String>> getListMedHistory() {
        return listMedHistory;
    }

    public void setListMedHistory(List<HashMap<String, String>> l) {
        listMedHistory = l;
    }

    /** Retires only cards acknowledged by this receipt, under the workspace's existing monitor. */
    public synchronized void retirePendingCards(String token) {
        for (int index = getStashSize() - 1; index >= 0; index--) {
            var card = getStashItem(index);
            if (token.equals(card.getPendingSubmission())) {
                getRandomIdDrugIdPair().remove(card.getRandomId());
                removeStashItem(index);
            }
        }
    }

    public HashMap getRandomIdDrugIdPair() {
        return randomIdDrugIdPair;
    }

    public void setRandomIdDrugIdPair(HashMap hm) {
        randomIdDrugIdPair = hm;
    }

    public void addRandomIdDrugIdPair(long r, int d) {
        randomIdDrugIdPair.put(r, d);
    }

    /**
     * Adds a source drug id to the ReRx list; the save archives a listed source when its
     * replacement is saved. Callers that stage a copy use {@code RxRePrescribeController.recordReRxSource},
     * which adds an id once.
     *
     * @param s the source drug id
     */
    public synchronized void addReRxDrugIdList(String s) {
        reRxDrugIdList.add(s);
    }

    public synchronized void setReRxDrugIdList(List<String> sList) {
        reRxDrugIdList = (CopyOnWriteArrayList) sList;
    }

    public synchronized CopyOnWriteArrayList<String> getReRxDrugIdList() {
        return reRxDrugIdList;
    }

    /**
     * Empties the ReRx list (after a completed save or an explicit reset).
     */
    public synchronized void clearReRxDrugIdList() {
        reRxDrugIdList = new CopyOnWriteArrayList<>();
    }

    public String getProviderNo() {
        return this.providerNo;
    }

    public void setProviderNo(String RHS) {
        this.providerNo = RHS;
    }

    public int getDemographicNo() {
        return this.demographicNo;
    }

    public void setDemographicNo(int RHS) {
        this.demographicNo = RHS;
    }

    //--------------------------------------------------------------------------

    /**
     * The selected staged item (the cursor), or -1 when none is selected. Always within the
     * stash: a cursor left past the end by a removal that bypassed {@link #removeStashItem}
     * (for example an iterator over {@link #getStashList()}) is pulled back to the last item.
     */
    public synchronized int getStashIndex() {
        if (this.stashIndex >= this.stash.size()) {
            this.stashIndex = this.stash.size() - 1;
        }
        return this.stashIndex;
    }

    /**
     * Moves the cursor. Only -1 (nothing selected) or an index of a staged item is accepted; any
     * other value (negative, past the end) is ignored, so a bad index from a request can never
     * point the cursor at nothing and later make a write fail or touch the wrong item.
     */
    public synchronized void setStashIndex(int index) {
        if (index >= -1 && index < this.getStashSize()) {
            this.stashIndex = index;
        }
    }

    /**
     * The staged item the cursor selects, or {@code null} when nothing (valid) is selected.
     */
    public synchronized RxPrescriptionData.Prescription getCurrentStashItem() {
        int index = getStashIndex();
        return index >= 0 ? this.stash.get(index) : null;
    }

    public synchronized int getStashSize() {
        return this.stash.size();
    }

    public synchronized int getIndexFromRx(int randomId) {
        int ret = -1;
        for (int i = 0; i < stash.size(); i++) {
            if (stash.get(i).getRandomId() == randomId) {
                ret = i;
                break;
            }
        }
        logger.debug("in getIndexFromRx=" + ret);
        return ret;
    }

    public synchronized RxPrescriptionData.Prescription[] getStash() {
        RxPrescriptionData.Prescription[] arr = {};

        arr = stash.toArray(arr);

        return arr;
    }

    /**
     * The live stash list. Callers that iterate or mutate it must hold this bean's monitor
     * ({@code synchronized (bean)}), as the accessors above do.
     */
    public ArrayList<RxPrescriptionData.Prescription> getStashList() {
        return this.stash;
    }

    public synchronized RxPrescriptionData.Prescription getStashItem(int index) {
        return stash.get(index);
    }

    /**
     * The staged prescription carrying this random id, or {@code null} when the stash
     * does not hold one.
     *
     * <p>What a miss means is the caller's business, and callers differ: the
     * previous-instructions lookup renders its empty modal, {@code saveCustomName} logs
     * and abandons the rename, {@code normalDrugSetCustom} skips its conversion. This
     * method reports the miss and nothing more.</p>
     *
     * <p>The null ELEMENT check inside the scan is defensive rather than a reproduced
     * defect: no caller puts a null in the stash today. It is here because a
     * NullPointerException raised while scanning would escape as a 500 rather than as
     * the null this method contracts to return — and on the AJAX history lookup, whose
     * modal only opens from the success callback, a 500 is a control that does nothing
     * at all.</p>
     */
    public synchronized RxPrescriptionData.Prescription getStashItem2(int randomId) {
        // The first match, as getIndexFromRx: keys are unique per stash, so there is only one.
        for (RxPrescriptionData.Prescription rx : stash) {
            if (rx != null && rx.getRandomId() == randomId) {
                return rx;
            }
        }
        return null;
    }

    public synchronized void setStashItem(int index, RxPrescriptionData.Prescription item) {
        //this.clearDAM();
        //this.clearDDI();
        stash.set(index, item);
    }

    /**
     * Stages a prescription for this bean's patient. An item equal to one already staged (same drug, by
     * value) is not added twice; the returned index is the item's position either way.
     *
     * @param loggedInInfo the logged-in provider, for allergy and interaction checks
     * @param item         the prescription to stage
     * @return the item's index in the stash
     */
    public synchronized int addStashItem(LoggedInInfo loggedInInfo, RxPrescriptionData.Prescription item) {
        // Two windows of the same patient share this bean. Every stash read and mutation runs
        // under the bean's monitor, the same one RxStashIds allocates keys under, so a key two
        // concurrent staging requests both saw as free cannot end up on two cards, and a card
        // closed from one window cannot shift the indexes another is reading (#3908).
        return addStashItemLocked(loggedInInfo, item);
    }

    private int addStashItemLocked(LoggedInInfo loggedInInfo, RxPrescriptionData.Prescription item) {
        // A card for the same drug is not staged twice: return the existing card's position.
        int existing = indexOfSameCard(item);
        if (existing > -1) {
            return existing;
        }
        // A staged card is identified by its key when it is closed, edited or saved, so a key
        // another card already carries (a draw that raced with another window) is replaced
        // before the card is added; the caller renders the card from this same object.
        if (RxStashIds.inUseByAnother(this, item, item.getRandomId())) {
            item.setRandomId(RxStashIds.nextUniqueLocked(this, RxStashIds.DEFAULT_BOUND));
        }
        stash.add(item);
        preloadInteractions();
        preloadAllergyWarnings(loggedInInfo, item.getAtcCode());
        return this.getStashSize() - 1;
    }

    /** The position of the staged card for the same drug as {@code item}, or -1 when there is none. */
    private int indexOfSameCard(RxPrescriptionData.Prescription item) {
        for (int i = 0; i < this.getStashSize(); i++) {
            if (isSameCard(this.getStashItem(i), item)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Whether another staged card already stands for the same drug as {@code item}, by the rule
     * {@link #addStashItem} uses. For a card that is about to be renamed; the card itself is recognized
     * by its key.
     */
    synchronized boolean hasOtherSameCard(RxPrescriptionData.Prescription item) {
        return stash.stream().anyMatch(card -> card.getRandomId() != item.getRandomId() && isSameCard(card, item));
    }

    /**
     * Custom cards are the same card when their custom names match; catalogue cards when brand
     * name and GCN sequence number match. GCN_SEQNO is a String: {@code ==} compared references, so
     * two stash entries for the same drug built from different requests never matched.
     */
    private static boolean isSameCard(RxPrescriptionData.Prescription rx, RxPrescriptionData.Prescription item) {
        // Copies of two different saved drugs are two cards even when they are the same product
        // (same brand and GCN, different sig): collapsing them would leave the second source
        // ticked for ReRx with no replacement to save (#3908).
        if (rx.getDrugReferenceId() != item.getDrugReferenceId()) {
            return false;
        }
        if (item.isCustom()) {
            return rx.isCustom() && rx.getCustomName() != null && rx.getCustomName().equals(item.getCustomName());
        }
        return rx.getBrandName() != null && rx.getBrandName().equals(item.getBrandName())
                && Objects.equals(rx.getGCN_SEQNO(), item.getGCN_SEQNO());
    }

    /**
     * A stash key no staged card carries, drawn under this bean's monitor: the monitor
     * {@link #addStashItem} inserts under, so a key two concurrent staging requests both saw as
     * free cannot end up on two cards (#3908). {@link RxStashIds#nextUnique} delegates here.
     *
     * @param bound the largest key, see {@link RxStashIds#DEFAULT_BOUND}
     * @return an unused key
     */
    public synchronized long nextUniqueStashKey(int bound) {
        return RxStashIds.nextUniqueLocked(this, bound);
    }

    /**
     * {@link RxStashIds#acceptOrNext}: the client's proposed key when it is well formed and unused,
     * else a fresh unique key, decided under this bean's monitor.
     *
     * @param clientKey the proposed key, may be {@code null} or malformed
     * @param bound     the range for a fresh key
     * @return a key no other staged card uses
     */
    public synchronized long acceptOrNextStashKey(String clientKey, int bound) {
        return RxStashIds.acceptOrNextLocked(this, clientKey, bound);
    }

    /**
     * Removes one staged item and keeps the cursor on the same item where it still exists: a
     * removal before the cursor shifts it down with the list, and a removal of the selected (last)
     * item leaves it on the new last item. An index outside the stash is ignored.
     */
    public synchronized void removeStashItem(int index) {
        //    this.clearDDI();
        //    this.clearDAM();
        if (index < 0 || index >= stash.size()) {
            return;
        }
        stash.remove(index);
        if (index < stashIndex) {
            stashIndex--;
        } else if (stashIndex >= stash.size()) {
            stashIndex = stash.size() - 1;
        }
    }

    /**
     * Discards every staged card and pending ReRx selection, and resets the cursor to -1.
     * Both explicit discard actions use this atomic reset; saved chart drugs are unaffected.
     */
    public synchronized void clearStash() {
        //    this.clearDDI();
        //    this.clearDAM();
        stash = new ArrayList();
        stashIndex = -1;
        clearReRxDrugIdList();
    }

    /**
     * {@link #clearStash()} if the check agrees. No other window of the patient changes the cards between the two.
     *
     * @return the answer of the check
     */
    public synchronized boolean clearStashIf(BooleanSupplier check) {
        boolean clear = check.getAsBoolean();
        if (clear) {
            clearStash();
        }
        return clear;
    }

    /**
     * Drops stash items that a completed save already persisted, keeping unsaved drafts and the
     * selected draft's position.
     *
     * <p>A patient's bean is reused when Rx is reopened ({@link RxSessionBeanResolver#activate}),
     * so without this a prescription saved just before the window was closed would reappear
     * staged and could be saved twice. {@code drugId} is 0 until {@code Prescription.Save}
     * writes the row, so {@code drugId > 0} means "already saved". {@code script_no} is not a
     * safe signal: a staged re-prescription copies its source drug's script number.</p>
     *
     * @since 2026-09-24
     */
    public synchronized void removePersistedStashItems() {
        RxPrescriptionData.Prescription selected =
                (stashIndex >= 0 && stashIndex < stash.size()) ? stash.get(stashIndex) : null;
        stash.removeIf(rx -> rx != null && rx.getDrugId() > 0 && rx.getPendingSubmission() == null);
        if (selected != null && stash.contains(selected)) {
            stashIndex = stash.indexOf(selected);
        } else {
            stashIndex = stash.size() - 1;
        }
    }

    public HashMap<Integer, Long> getFavIdRandomIdMaps() {
        return favIdRandomIdMap;
    }

    public void setFavIdRandomIdMap(HashMap<Integer, Long> stashedIds) {
        this.favIdRandomIdMap = stashedIds;
    }

    public void addNewRandomIdToMap(Integer newId, Long newRandomId) {
        this.favIdRandomIdMap.put(newId, newRandomId);
    }

    public Long getStashedFavId(Integer idToGet) {
        return this.favIdRandomIdMap.get(idToGet);
    }

    //--------------------------------------------------------------------------

    public boolean isValid() {
        if (this.demographicNo > 0
                && this.providerNo != null
                && this.providerNo.length() > 0) {
            return true;
        }
        return false;
    }

    private void preloadInteractions() {
        RxInteractionData interact = RxInteractionData.getInstance();
        interact.preloadInteraction(this.getAtcCodes());
    }

    public void clearAllergyWarnings() {
        allergyWarnings = null;
        allergyWarnings = new Hashtable();

        missingAllergyWarnings = null;
        missingAllergyWarnings = new Hashtable();
    }


    private void preloadAllergyWarnings(LoggedInInfo loggedInInfo, String atccode) {
        try {
            Allergy[] allergies = RxPatientData.getPatient(loggedInInfo, getDemographicNo()).getActiveAllergies();
            RxAllergyWarningWorker worker = new RxAllergyWarningWorker(this, atccode, allergies);
            addToWorkingAllergyWarnings(atccode, worker);
            if (!RxPreloads.submit(worker)) worker.cancel(false);
        } catch (Exception e) {
            // The demographic number is a PHI-correlating identifier; log only the failure.
            logger.error("Allergy warning check failed ({})", e.getClass().getSimpleName());
        }
    }

    public void addAllergyWarnings(String atc, Allergy[] allergy) {
        if (atc != null && !atc.isEmpty()) {
            allergyWarnings.put(atc, allergy);
        }
    }

    public void addMissingAllergyWarnings(String atc, Allergy[] allergy) {
        if (atc != null && !atc.isEmpty()) {
            missingAllergyWarnings.put(atc, allergy);
        }
    }

    public void addToWorkingAllergyWarnings(String atc, RxAllergyWarningWorker worker) {
        if (atc != null && !atc.isEmpty()) {
            workingAllergyWarnings.put(atc, worker);
        }
    }

    public void removeFromWorkingAllergyWarnings(String atc, RxAllergyWarningWorker worker) {
        if (atc != null && !atc.isEmpty()) {
            workingAllergyWarnings.remove(atc, worker);
        }
    }


    /**
     * One exact-product allergy check for the full prescription page.
     *
     * @param warnings  the patient's allergies the product matches
     * @param unchecked allergies that could not be compared with the product, such as a shortcut
     *                  class when the DIN's ingredients are unknown; never a clear result
     * @param failed    true when the check could not run, so nothing is known about allergies
     */
    public record AllergyCheck(List<Allergy> warnings, List<Allergy> unchecked, boolean failed) {
        public AllergyCheck {
            warnings = List.copyOf(warnings);
            unchecked = List.copyOf(unchecked);
        }
    }

    /**
     * Returns confirmed and unchecked exact-product results without reusing an ATC-only cache.
     * Like {@link #getAllergyWarnings(LoggedInInfo, String)}, it checks nothing when the
     * {@code RX_ALLERGY_CHECKING} property turns allergy checking off.
     */
    public AllergyCheck checkProductAllergies(LoggedInInfo loggedInInfo, String atccode, String din) {
        if (!CarlosProperties.getInstance().getBooleanProperty("RX_ALLERGY_CHECKING", "yes")) {
            return new AllergyCheck(List.of(), List.of(), false);
        }
        try {
            Allergy[] allergies = RxPatientData.getPatient(loggedInInfo, getDemographicNo()).getActiveAllergies();
            List<Allergy> unchecked = new ArrayList<>();
            Allergy[] warnings = new RxDrugData().getAllergyWarnings(atccode, allergies, unchecked, din);
            return new AllergyCheck(Arrays.asList(warnings), unchecked, false);
        } catch (Exception failure) {
            logger.warn("Allergy warning check failed ({})", failure.getClass().getSimpleName());
            return new AllergyCheck(List.of(), List.of(), true);
        }
    }

    public Allergy[] getAllergyWarnings(LoggedInInfo loggedInInfo, String atccode) {
        Allergy[] allergies = null;

        //Check to see if Allergy checking property is on and if atccode is not null and if atccode is not "" or "null"

        if (CarlosProperties.getInstance().getBooleanProperty("RX_ALLERGY_CHECKING", "yes") && atccode != null && !atccode.equals("") && !atccode.equals("null")) {
            if (allergyWarnings.containsKey(atccode)) {

                allergies = (Allergy[]) allergyWarnings.get(atccode);
            } else if (workingAllergyWarnings.containsKey(atccode)) {

                RxAllergyWarningWorker worker = (RxAllergyWarningWorker) workingAllergyWarnings.get(atccode);
                if (worker != null) {
                    try {
                        worker.get();
                    } catch (java.util.concurrent.CancellationException | java.util.concurrent.ExecutionException unavailable) {
                        return null;
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        return null;
                    }
                }
                allergies = (Allergy[]) allergyWarnings.get(atccode);

            } else {
                logger.debug("NEW ATC CODE for allergy");
                try {
                    RxDrugData drugData = new RxDrugData();
                    Allergy[] allAllergies = RxPatientData.getPatient(loggedInInfo, getDemographicNo()).getActiveAllergies();
                    List<Allergy> missing = new ArrayList<Allergy>();
                    allergies = drugData.getAllergyWarnings(atccode, allAllergies, missing);
                    if (allergies != null) {
                        addAllergyWarnings(atccode, allergies);
                        addMissingAllergyWarnings(atccode, missing.toArray(new Allergy[missing.size()]));
                    }
                } catch (Exception e) {
                    logger.error("Error", e);
                }
            }
        }
        return allergies;
    }


    public Vector getAtcCodes() {
        RxPrescriptionData rxData = new RxPrescriptionData();
        Vector atcCodes = rxData.getCurrentATCCodesByPatient(this.getDemographicNo());
        RxPrescriptionData.Prescription rx;
        for (int i = 0; i < this.getStashSize(); i++) {
            rx = this.getStashItem(i);
            atcCodes.add(rx.getAtcCode());
        }
        return atcCodes;
    }

    public List getRegionalIdentifier() {
        RxPrescriptionData rxData = new RxPrescriptionData();
        List regionalIdentifierCodes = rxData.getCurrentRegionalIdentifiersCodesByPatient(this.getDemographicNo());
        RxPrescriptionData.Prescription rx;
        for (int i = 0; i < this.getStashSize(); i++) {
            rx = this.getStashItem(i);
            regionalIdentifierCodes.add(rx.getRegionalIdentifier());
        }
        return regionalIdentifierCodes;
    }

    /** A partial check can still identify interactions among the medicines with ATC codes. */
    public record InteractionCheck(List<RxDrugData.Interaction> warnings, boolean incomplete) {
        public InteractionCheck {
            warnings = List.copyOf(warnings);
        }
    }

    /** Legacy callers receive null when an incomplete check has no confirmed warnings. */
    public RxDrugData.Interaction[] getInteractions() {
        InteractionCheck check = checkInteractions();
        return check.incomplete() && check.warnings().isEmpty()
                ? null : check.warnings().toArray(RxDrugData.Interaction[]::new);
    }

    /** Check active and staged medicines together, keeping uncoded medicines in the pair count. */
    public InteractionCheck checkInteractions() {
        try {
            var current = new RxPrescriptionData().getActivePrescriptionsByPatient(getDemographicNo());
            Set<String> atcCodes = new LinkedHashSet<>();
            int medications = 0;
            boolean missingCode = false;
            for (var prescriptions : List.of(current, getStash())) {
                for (var rx : prescriptions) {
                    if (rx.isCustomNote()) {
                        continue;
                    }
                    medications++;
                    String code = rx.getAtcCode();
                    if (code == null || code.isBlank()) {
                        missingCode = true;
                    } else {
                        atcCodes.add(code.trim());
                    }
                }
            }
            if (atcCodes.size() < 2) {
                return new InteractionCheck(List.of(), medications > 1 && missingCode);
            }

            RxDrugData.Interaction[] result = RxInteractionData.getInstance().getInteractions(new Vector<>(atcCodes));
            if (result == null) {
                return new InteractionCheck(List.of(), true);
            }
            // As on the staged cards, Holbrook N/n rows describe pairs with no effect.
            // Keep ungraded warnings and leave the shared cache entry untouched.
            var warnings = Arrays.stream(result)
                    .filter(row -> !"N".equalsIgnoreCase(Objects.toString(row.effect, "").trim()))
                    .sorted().toList();
            return new InteractionCheck(warnings, missingCode);
        } catch (Exception failure) {
            logger.warn("Drug interaction check failed ({})", failure.getClass().getSimpleName());
            return new InteractionCheck(List.of(), true);
        }
    }

    @Override
    public String toString() {
        return new ToStringBuilder(this)
                .append("providerNo", providerNo)
                .append("demographicNo", demographicNo)
                .append("stash", stash)
                .append("favIdRandomIdMap", favIdRandomIdMap)
                .append("stashIndex", stashIndex)
                .append("allergyWarnings", allergyWarnings)
                .append("missingAllergyWarnings", missingAllergyWarnings)
                .append("workingAllergyWarnings", workingAllergyWarnings)
                .append("reRxDrugIdList", reRxDrugIdList)
                .append("randomIdDrugIdPair", randomIdDrugIdPair)
                .append("listMedHistory", listMedHistory)
                .toString();
    }
}
