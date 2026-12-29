/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.chartspace;

import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayEconsultController;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * The ChartSpace eConsult box: the eConsult reports imported for the patient, as the legacy box
 * lists them ({@link EctDisplayEconsultController}), newest first. A row opens the report. The Documents
 * box leaves these reports to this one for every reader who gets it, so the two change together.
 *
 * <p>The legacy box's launch links are not reproduced: a ChartSpace box holds records.</p>
 *
 * @since 2026-12-24
 */
@Service
public class EconsultBlockLoader implements ChartSpaceBlockLoader {

    /** The block's id in the layout, the page and {@code encounter/chartspace/block?id=}. */
    public static final String BLOCK_ID = "econsults";

    private final SecurityInfoManager securityInfoManager;
    private final ConsultationManager consultationManager;

    public EconsultBlockLoader(SecurityInfoManager securityInfoManager, ConsultationManager consultationManager) {
        this.securityInfoManager = securityInfoManager;
        this.consultationManager = consultationManager;
    }

    @Override
    public String blockId() {
        return BLOCK_ID;
    }

    @Override
    public RowBlockDto load(LoggedInInfo info, int demographicNo) {
        if (!EctDisplayEconsultController.canReadReports(securityInfoManager, info, String.valueOf(demographicNo))) {
            return new RowBlockDto(BlockStatus.NO_ACCESS, List.of());
        }
        List<RowBlockDto.Row> rows = new ArrayList<>();
        for (Document report : EctDisplayEconsultController.newestFirst(
                consultationManager.getEconsultDocuments(info, demographicNo))) {
            rows.add(new RowBlockDto.Row(EctDisplayEconsultController.reportTitle(report), "",
                    RowBlockDto.isoDay(EctDisplayEconsultController.reportDate(report)), "",
                    "/documentManager/ManageDocument?method=display&doc_no=" + report.getDocumentNo(), List.of()));
        }
        return RowBlockDto.of(rows);
    }
}
