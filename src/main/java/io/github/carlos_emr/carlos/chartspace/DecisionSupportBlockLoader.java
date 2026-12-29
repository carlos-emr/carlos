/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.chartspace;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.decisionSupport.model.DSConsequence;
import io.github.carlos_emr.carlos.decisionSupport.model.DSGuideline;
import io.github.carlos_emr.carlos.decisionSupport.service.DSService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The ChartSpace Decision Support Alerts box (#4349): the warnings of the decision support
 * guidelines mapped to the signed-in provider, evaluated for the patient, as the legacy box shows
 * them ({@code EctDisplayDecisionSupportAlertsController}). A guideline switched off with the property
 * {@code dsa.skip.<title with underscores>} is skipped. A failed evaluation is reported alongside
 * any warnings from other guidelines. A row is the guideline's title. The tooltip is the
 * warning's text, and the row opens the guideline's detail. Requires read of
 * {@code _newCasemgmt.decisionSupportAlerts} for the patient, as on the legacy box.
 *
 * @since 2026-12-03
 */
@Service
public class DecisionSupportBlockLoader implements ChartSpaceBlockLoader {

    private static final Logger logger = MiscUtils.getLogger();

    /** The block's id in the layout, the page and {@code encounter/chartspace/block?id=}. */
    public static final String BLOCK_ID = "dsAlerts";

    private final DSService dsService;
    private final SecurityInfoManager securityInfoManager;

    @Autowired
    public DecisionSupportBlockLoader(DSService dsService, SecurityInfoManager securityInfoManager) {
        this.dsService = dsService;
        this.securityInfoManager = securityInfoManager;
    }

    @Override
    public String blockId() {
        return BLOCK_ID;
    }

    @Override
    public RowBlockDto load(LoggedInInfo info, int demographicNo) {
        String patient = String.valueOf(demographicNo);
        if (!securityInfoManager.hasPrivilege(info, "_newCasemgmt.decisionSupportAlerts",
                SecurityInfoManager.READ, patient)) {
            return new RowBlockDto(BlockStatus.NO_ACCESS, List.of());
        }
        String providerNo = info.getLoggedInProviderNo();
        List<RowBlockDto.Row> rows = new ArrayList<>();
        boolean failed = false;
        for (DSGuideline guideline : dsService.getDsGuidelinesByProvider(providerNo)) {
            String title = guideline.getTitle() == null ? "" : guideline.getTitle();
            if ("true".equals(CarlosProperties.getInstance().getProperty("dsa.skip." + title.replaceAll(" ", "_"), "false"))) {
                continue;
            }
            List<DSConsequence> consequences;
            try {
                consequences = guideline.evaluate(info, patient);
            } catch (Exception e) {
                // The guideline, not the patient: its id only.
                failed = true;
                logger.error("Unable to evaluate decision support guideline {}", guideline.getId(), e);
                continue;
            }
            if (consequences == null) {
                continue;
            }
            for (DSConsequence consequence : consequences) {
                if (consequence.getConsequenceType() != DSConsequence.ConsequenceType.warning) {
                    continue;
                }
                List<RowFlag> flags = consequence.getConsequenceStrength() == DSConsequence.ConsequenceStrength.warning
                        ? List.of(RowFlag.HIGH_PRIORITY) : List.of();
                String path = guideline.getId() == null ? ""
                        : "/encounter/decisionSupport/guidelineAction?method=detail&guidelineId=" + guideline.getId()
                        + "&provider_no=" + URLEncoder.encode(providerNo, StandardCharsets.UTF_8)
                        + "&demographic_no=" + patient + "&parentAjaxId=Guidelines";
                rows.add(new RowBlockDto.Row(title, "", "", consequence.getText(), path, flags));
            }
        }
        if (failed) {
            // Keep real warnings visible. An unsuccessful evaluation must never read as no alerts.
            return rows.isEmpty() ? new RowBlockDto(BlockStatus.ERROR, List.of())
                    : new RowBlockDto(BlockStatus.OK, rows, true);
        }
        return RowBlockDto.of(rows);
    }
}
