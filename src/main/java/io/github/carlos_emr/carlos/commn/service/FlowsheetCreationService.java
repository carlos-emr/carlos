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
 * Modifications by CARLOS Contributors, 2026: rewritten from FlowSheetCustom2Action.java.
 */
package io.github.carlos_emr.carlos.commn.service;

import java.time.Instant;
import java.util.Date;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.FlowSheetUserCreatedDao;
import io.github.carlos_emr.carlos.commn.model.FlowSheetUserCreated;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;

/**
 * Creates empty flowsheets for the clinic, which users then fill in the flowsheet editor.
 *
 * @since 2026-12-31
 */
@Service
public class FlowsheetCreationService {

    private final FlowSheetUserCreatedDao flowsheets;
    private final TransactionTemplate transaction;
    /** Held while a name is chosen, stored and made known: two flowsheets created at once must not get the same one. */
    private final Object naming = new Object();

    public FlowsheetCreationService(FlowSheetUserCreatedDao flowsheets, PlatformTransactionManager transactions) {
        this.flowsheets = flowsheets;
        this.transaction = new TransactionTemplate(transactions);
    }

    /**
     * What a user enters for a new flowsheet.
     *
     * @param dxcodeTriggers the diagnoses that offer the flowsheet in a chart, such as {@code icd9:250}
     */
    public record Entry(String displayName, String dxcodeTriggers, String warningColour, String recommendationColour) {
    }

    /**
     * Stores the flowsheet and, when that is committed, makes it known to the running application.
     *
     * @param storageStarted runs within the transaction, before anything is written
     * @return the name that CARLOS gave to the flowsheet
     */
    public String create(Entry entry, Runnable storageStarted) {
        synchronized (naming) {
            FlowSheetUserCreated created = new FlowSheetUserCreated();
            created.setName(unusedName());
            created.setDisplayName(entry.displayName());
            created.setDxcodeTriggers(entry.dxcodeTriggers());
            created.setWarningColour(entry.warningColour());
            created.setRecommendationColour(entry.recommendationColour());
            created.setArchived(false);
            created.setCreatedDate(Date.from(Instant.now()));
            transaction.executeWithoutResult(status -> {
                storageStarted.run();
                flowsheets.persist(created);
            });
            makeKnown(created);
            return created.getName();
        }
    }

    /** @return the name that users see, or {@code null} when there is no such flowsheet any more */
    public String displayName(String name) {
        return MeasurementTemplateFlowSheetConfig.getInstance().getFlowsheetDisplayNames().get(name);
    }

    private static String unusedName() {
        Map<String, String> used = MeasurementTemplateFlowSheetConfig.getInstance().getFlowsheetDisplayNames();
        int number = used.size() + 1;
        while (used.containsKey("U" + number)) {
            number++;
        }
        return "U" + number;
    }

    private static void makeKnown(FlowSheetUserCreated created) {
        MeasurementFlowSheet flowsheet = new MeasurementFlowSheet();
        flowsheet.setName(created.getName());
        flowsheet.parseDxTriggers(created.getDxcodeTriggers());
        flowsheet.setDisplayName(created.getDisplayName());
        flowsheet.setWarningColour(created.getWarningColour());
        flowsheet.setRecommendationColour(created.getRecommendationColour());
        MeasurementTemplateFlowSheetConfig known = MeasurementTemplateFlowSheetConfig.getInstance();
        known.addIndicatorsInCustomFlowsheet(flowsheet);
        flowsheet.loadRuleBase();
        known.addFlowsheet(flowsheet, created.getId());
    }
}
