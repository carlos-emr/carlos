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

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Predicate;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.DocumentDao.DocumentType;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.EDocUtil.EDocSort;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayDocsController;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayEconsultController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Data logic of the ChartSpace Documents block (#4349).
 *
 * <p>Lists what the legacy eChart's Documents box lists ({@link EctDisplayDocsController}): the
 * patient's active documents, newest observation date first, with the urgent and abnormal flags
 * ({@link RowFlag}). eConsult documents are left to the eConsult block ({@link EconsultBlockLoader})
 * when the reader gets it, and listed here when not. Each row carries the legacy viewer that opens it, and
 * its document type as the tooltip. The legacy box's optional inbox-manager mode ({@code inboxmnger})
 * and its folders by document type are not reproduced yet.</p>
 *
 * <p>Reads go through {@link EDocUtil#listDocs}, as the legacy box's do; nothing is logged here.</p>
 *
 * @since 2026-11-30
 */
@Service
public class DocumentBlockLoader implements ChartSpaceBlockLoader {

    /** The block's id in the layout, the page and {@code encounter/chartspace/block?id=}. */
    public static final String BLOCK_ID = "documents";

    private final SecurityInfoManager securityInfoManager;
    private final BiFunction<LoggedInInfo, Integer, List<EDoc>> activeDocuments;
    private final Predicate<String> urgent;

    @Autowired
    public DocumentBlockLoader(SecurityInfoManager securityInfoManager) {
        this(securityInfoManager,
                (info, demographicNo) -> EDocUtil.listDocs(info, "demographic", String.valueOf(demographicNo), null,
                        EDocUtil.PRIVATE, EDocSort.OBSERVATIONDATE, "active"),
                EDocUtil::getDocUrgentFlag);
    }

    /** Test seam: replaces the document list and the urgent-flag read. */
    DocumentBlockLoader(SecurityInfoManager securityInfoManager,
                        BiFunction<LoggedInInfo, Integer, List<EDoc>> activeDocuments, Predicate<String> urgent) {
        this.securityInfoManager = securityInfoManager;
        this.activeDocuments = activeDocuments;
        this.urgent = urgent;
    }

    @Override
    public String blockId() {
        return BLOCK_ID;
    }

    @Override
    public RowBlockDto load(LoggedInInfo info, int demographicNo) {
        if (!securityInfoManager.hasPrivilege(info, "_edoc", "r", String.valueOf(demographicNo))) {
            return new RowBlockDto(BlockStatus.NO_ACCESS, List.of());
        }
        List<EDoc> documents = new ArrayList<>(activeDocuments.apply(info, demographicNo));
        EctDisplayDocsController.sortByDate(documents);
        if (EctDisplayEconsultController.listsReports(securityInfoManager, info, String.valueOf(demographicNo))) {
            documents.removeIf(document -> DocumentType.ECONSULT.getName().equals(document.getType()));
        }
        String providerNo = info.getLoggedInProviderNo();
        List<RowBlockDto.Row> rows = new ArrayList<>();
        for (EDoc document : documents) {
            Date date = EctDisplayDocsController.observationDate(document.getObservationDate());
            List<RowFlag> flags = new ArrayList<>();
            if (urgent.test(document.getDocId())) {
                flags.add(RowFlag.URGENT);
            }
            if ("true".equals(document.getAbnormal())) {
                flags.add(RowFlag.ABNORMAL);
            }
            // The document type and source are the row's labelled details (shown on hover).
            rows.add(new RowBlockDto.Row(document.getDescription(), "",
                    date == null ? "" : new SimpleDateFormat("yyyy-MM-dd").format(date),
                    "", viewerPath(document, providerNo), flags, List.of(
                            new RowBlockDto.Detail("type", document.getType()),
                            new RowBlockDto.Detail("source", document.getSource()))));
        }
        return RowBlockDto.of(rows);
    }

    /** The legacy box's viewer: the PDF viewer for a PDF, the document display otherwise. */
    static String viewerPath(EDoc document, String providerNo) {
        String id = URLEncoder.encode(String.valueOf(document.getDocId()), StandardCharsets.UTF_8);
        if (document.isPDF()) {
            return "/documentManager/ViewShowDocument?inWindow=true&segmentID=" + id;
        }
        return "/documentManager/ManageDocument?method=display&doc_no=" + id + "&providerNo="
                + URLEncoder.encode(providerNo == null ? "" : providerNo, StandardCharsets.UTF_8);
    }
}
