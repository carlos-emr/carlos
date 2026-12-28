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
package io.github.carlos_emr.carlos.webserv.rest.conversion.summary;

import java.util.List;

import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.prescript.data.UniqueMedicationList;
import io.github.carlos_emr.carlos.managers.PrescriptionManager;
import io.github.carlos_emr.carlos.carlosrx.RxPageResolver;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.to.model.SummaryItemTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.SummaryTo1;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsMedicationCompatibilityException;
import io.github.carlos_emr.carlos.commn.model.CdsLegacyProjectionException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestHttpException;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;


@Component
public class RxSummary implements Summary {

    private final PrescriptionManager rxManager;
    private final CdsLegacyProjectionService projection;

    @Autowired
    public RxSummary(PrescriptionManager rxManager, CdsLegacyProjectionService projection) {
        this.rxManager = java.util.Objects.requireNonNull(rxManager);
        this.projection = java.util.Objects.requireNonNull(projection);
    }

    protected static final String ELLIPSES = "...";
    protected static final int MAX_LEN_TITLE = 48;
    protected static final int CROP_LEN_TITLE = 45;
    protected static final int MAX_LEN_KEY = 12;
    protected static final int CROP_LEN_KEY = 9;

    public SummaryTo1 getSummary(LoggedInInfo loggedInInfo, Integer demographicNo, String summaryCode) {
        try { projection.requireSupported(demographicNo, Set.of("MedicationsAndTreatments")); }
        catch (CdsLegacyProjectionException unsupported) { throw importedMedicationUnsupported(demographicNo); }

        SummaryTo1 summary = new SummaryTo1("Meds", 0, SummaryTo1.MEDICATIONS_CODE);

        List<SummaryItemTo1> list = summary.getSummaryItem();
        int count = 0;

        fillRx(loggedInInfo, list, demographicNo, count);

        return summary;
    }

    private void fillRx(LoggedInInfo loggedInInfo, List<SummaryItemTo1> list, Integer demographicNo, int count) {

        List<Drug> drugList = rxManager.getUniqueDrugsByPatient(loggedInInfo, demographicNo);

        String entryUrl = ".." + RxPageResolver.prescribe(loggedInInfo) + "?demographicNo=" + demographicNo;
        for (Drug drug : drugList) {
            // Defend the legacy Date-only shape even if a damaged chart has lost source metadata.
            try { CdsMedicationCompatibilityException.requireLegacyCompatible(drug); }
            catch (CdsMedicationCompatibilityException unsupported) {
                throw importedMedicationUnsupported(demographicNo);
            }
            if (!UniqueMedicationList.isActive(drug) || drug.isHideFromDrugProfile()) {
                continue;
            }

            String title = Drug.getFullOutLine(UniqueMedicationList.displayText(drug)).replace(';', ' ');
            String strTitle = StringUtils.maxLenString(title, MAX_LEN_TITLE, CROP_LEN_TITLE, ELLIPSES);

            SummaryItemTo1 summaryItem = new SummaryItemTo1(drug.getId(), strTitle, "action", "rx");
            summaryItem.setDate(drug.getRxDate());
            summaryItem.setAction(entryUrl);  // for now, open the Rx module if the user clicks on any meds.

            list.add(summaryItem);
            count++;
        }
    }

    private static RestHttpException importedMedicationUnsupported(Integer demographicNo) {
        return new RestHttpException(ResponseEntity.status(HttpStatus.CONFLICT)
                .contentType(MediaType.TEXT_PLAIN)
                .header("Cache-Control", "no-store")
                .body(new CdsMedicationCompatibilityException().getMessage()
                        + " (/demographic/cdsSourceFields?demographicNo=" + demographicNo
                        + "&category=MedicationsAndTreatments)"));
    }
}
