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
 * Modifications made by CARLOS Contributors in 2026: preserve imported source clinical meaning.
 */


package io.github.carlos_emr.carlos.rx;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.function.IntFunction;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.prescript.data.MedicationTimeline;
import io.github.carlos_emr.carlos.prescript.data.RxMedicationReview;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.data.RxProviderData;
import io.github.carlos_emr.carlos.prescript.data.UniqueMedicationList;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;

public class StaticScriptBean {
    private static final Logger logger = MiscUtils.getLogger();

    public static class DrugDisplayData {
        // Display order only: null source timing remains unknown and never becomes import time.
        public static final Comparator<DrugDisplayData> DATE_COMPARATOR = Comparator
                .comparing((DrugDisplayData row) -> row.dateStartDate,
                        Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(row -> !row.isLocal)
                .thenComparing(row -> row.localDrugId, Comparator.nullsLast(Comparator.naturalOrder()));

        public Integer localDrugId = null;
        public Integer ownerDemographicNo;
        public boolean customNote;
        public boolean voidedOrSuperseded;

        /** Locally stored history can include drugs belonging to a linked chart. */
        public boolean belongsTo(int demographicNo) {
            return Integer.valueOf(demographicNo).equals(ownerDemographicNo);
        }

        public String providerName = null;
        public String startDate = null;
        protected Date dateStartDate = null;
        public String endDate = null;
        public boolean durationUnknown;
        public String writtenDate = null;
        public String prescriptionDetails = null;
        public String genericName = null;
        public String regionalIdentifier = null;
        public String customName = null;
        public String brandName = null;
        public boolean isArchived = false;
        public boolean isLocal = true;
        public boolean nonAuthoritative = false;
        public String cdsCurrentness;
        public Boolean cdsNonAuthoritative;
        public Boolean cdsSubstitutionNotAllowed;
        public Boolean cdsProjectionIncomplete;
        public String pickupDate = null;
        public String pickupTime = null;
        public String eTreatmentType = null;
        public String rxStatus = null;
        public String dispenseInterval;
        public Integer refillQuantity;
        public Integer refillDuration;
    }

    public static ArrayList<DrugDisplayData> getDrugList(LoggedInInfo loggedInInfo, int demographicId, String regionalIdentifier, String customName, String brandName) {
        return getDrugList(loggedInInfo, demographicId, regionalIdentifier, customName, brandName, null);
    }

    public static ArrayList<DrugDisplayData> getDrugList(LoggedInInfo loggedInInfo, int demographicId, String regionalIdentifier, String customName, String brandName, String atc) {
        String identifier = StringUtils.trimToNull(regionalIdentifier);
        String name = StringUtils.trimToNull(customName);
        String code = StringUtils.trimToNull(atc);
        DrugDao drugDao = SpringUtils.getBean(DrugDao.class);
        IntFunction<List<Drug>> lookup = chart ->
                drugDao.findByDemographicIdSimilarDrugOrderByDate(chart, identifier, name, brandName, code);
        // Match the profile's chart group and keep each course's owner for the action controls.
        var drugs = RxMedicationReview.complete(loggedInInfo, demographicId, lookup.apply(demographicId), lookup);
        ArrayList<DrugDisplayData> results = new ArrayList<>(drugs.size());
        for (Drug drug : drugs) {
            results.add(getDrugDisplayData(drug));
        }

        Collections.sort(results, DrugDisplayData.DATE_COMPARATOR);
        return (results);
    }

    private static DrugDisplayData getDrugDisplayData(Drug drug) {
        DrugDisplayData drugDisplayData = new DrugDisplayData();

        drugDisplayData.localDrugId = drug.getId();
        drugDisplayData.ownerDemographicNo = drug.getDemographicId();
        drugDisplayData.customNote = Boolean.TRUE.equals(drug.isCustomNote());
        drugDisplayData.voidedOrSuperseded = MedicationTimeline.isVoidedOrSuperseded(drug);

        if (drug.getCdsCurrentness() != null) {
            drugDisplayData.providerName = drug.getOutsideProviderName() == null
                    ? "Unknown source prescriber" : drug.getOutsideProviderName();
        } else {
            RxProviderData.Provider prov = new RxProviderData().getProvider(drug.getProviderNo());
            drugDisplayData.providerName = prov.getFirstName() + ' ' + prov.getSurname();
        }

        boolean partial = false;
        drugDisplayData.startDate = "";
        if (drug.getRxDate() != null) {
            var dates = SpringUtils.getBean(PartialDateDao.class);
            String precision = dates.getFormat(PartialDate.DRUGS, drug.getId(), PartialDate.DRUGS_STARTDATE);
            partial = UniqueMedicationList.partialDate(precision);
            if (UniqueMedicationList.recordedStart(drug, partial) != null) {
                drugDisplayData.startDate = dates.getDatePartial(RxUtil.DateToString(drug.getRxDate()), precision);
                drugDisplayData.dateStartDate = drug.getRxDate();
            }
        }
        var end = UniqueMedicationList.recordedEnd(drug, partial);
        var written = UniqueMedicationList.recordedDate(drug.getWrittenDate());
        drugDisplayData.endDate = RxUtil.DateToString(end);
        drugDisplayData.durationUnknown = end != null && UniqueMedicationList.uncertainDuration(drug);
        drugDisplayData.writtenDate = RxUtil.DateToString(written);

        drugDisplayData.prescriptionDetails = RxPrescriptionData.getFullOutLine(UniqueMedicationList.displayText(drug))
                .replace(';', ' ');

        drugDisplayData.nonAuthoritative = drug.isNonAuthoritative();
        drugDisplayData.cdsCurrentness = drug.getCdsCurrentness();
        drugDisplayData.cdsNonAuthoritative = drug.getNonAuthoritative();
        drugDisplayData.cdsSubstitutionNotAllowed = drug.getNoSubs();
        drugDisplayData.cdsProjectionIncomplete = drug.getCdsProjectionIncomplete();
        if (drug.getCdsCurrentness() != null) {
            if (drugDisplayData.dateStartDate == null) drugDisplayData.startDate = "Unknown";
            if (written == null) drugDisplayData.writtenDate = "Unknown";
            if (end == null) drugDisplayData.endDate = "Unknown";
        }

        drugDisplayData.genericName = drug.getGenericName();
        drugDisplayData.regionalIdentifier = drug.getRegionalIdentifier();

        drugDisplayData.customName = drug.getCustomName();

        drugDisplayData.brandName = drug.getBrandName();

        drugDisplayData.isArchived = drug.isArchived();

        drugDisplayData.pickupDate = RxUtil.DateToString(drug.getPickUpDateTime(), "yyyy-MM-dd");

        // A pick-up date saved without a time is stored at midnight, and shows no time. Decided on the stored
        // value: the formatted text depends on the locale ("12:00 AM", or "12:00 a.m." under en_CA).
        drugDisplayData.pickupTime = hasPickupTime(drug.getPickUpDateTime())
                ? RxUtil.DateToString(drug.getPickUpDateTime(), "hh:mm aa")
                : "";

        drugDisplayData.eTreatmentType = drug.getETreatmentType();

        drugDisplayData.rxStatus = drug.getRxStatus();

        drugDisplayData.dispenseInterval = drug.getDispenseInterval();

        drugDisplayData.refillDuration = drug.getRefillDuration();

        drugDisplayData.refillQuantity = drug.getRefillQuantity();

        return (drugDisplayData);
    }

    /**
     * Whether a pick-up date-time carries a time of day. A pick-up date saved without a time is stored at
     * midnight, so midnight counts as no time. The static script and the drug record view
     * ({@code DisplayRxRecord.jsp}) both use it, so they agree.
     *
     * @param pickUp Date the stored pick-up date-time, or null
     * @return boolean true when there is a pick-up time other than midnight
     */
    public static boolean hasPickupTime(Date pickUp) {
        if (pickUp == null) {
            return false;
        }
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(pickUp);
        return calendar.get(Calendar.HOUR_OF_DAY) != 0 || calendar.get(Calendar.MINUTE) != 0;
    }
}
