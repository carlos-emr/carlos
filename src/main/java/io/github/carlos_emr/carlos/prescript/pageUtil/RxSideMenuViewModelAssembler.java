/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.carlosrx.CarlosRxAllergyWrite;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.commn.model.Dxresearch;
import io.github.carlos_emr.carlos.managers.CodingSystemManager;
import io.github.carlos_emr.carlos.managers.RxFavoriteGroupService;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

/**
 * Assembles {@link RxSideMenuViewModel} for the three shared Rx side-menu fragments under both
 * {@code /rx} and {@code /carlosrx}, authorizing each clinical section independently.
 *
 * @since 2027-01-01
 */
@Service
public class RxSideMenuViewModelAssembler {

    private static final Logger logger = MiscUtils.getLogger();
    private static final int SHORT_NAME_THRESHOLD = 13;
    private static final int SHORT_NAME_PREFIX = 10;

    private final DxresearchDAO dxresearchDao;
    private final CodingSystemManager codingSystemManager;
    private final CaseManagementManager caseManagementManager;
    private final RxFavoriteGroupService favoriteGroupService;

    /**
     * Creates a new side-menu assembler.
     *
     * @param dxresearchDao DxresearchDAO for patient disease registry entries
     * @param codingSystemManager CodingSystemManager for diagnosis descriptions
     * @param caseManagementManager CaseManagementManager for medical history notes
     * @param favoriteGroupService RxFavoriteGroupService for grouped favourite templates
     */
    public RxSideMenuViewModelAssembler(DxresearchDAO dxresearchDao, CodingSystemManager codingSystemManager,
            CaseManagementManager caseManagementManager, RxFavoriteGroupService favoriteGroupService) {
        this.dxresearchDao = dxresearchDao;
        this.codingSystemManager = codingSystemManager;
        this.caseManagementManager = caseManagementManager;
        this.favoriteGroupService = favoriteGroupService;
    }

    /**
     * Builds the sidebar view model for the current authorized request.
     *
     * @param user LoggedInInfo authenticated caller
     * @param request HttpServletRequest current Rx or allergy request
     * @param carlosRx boolean {@code true} for {@code /carlosrx}, {@code false} for {@code /rx}
     * @param includeEditSections boolean {@code true} for {@code SideLinksEditFavorites2.jsp}
     * @return RxSideMenuViewModel immutable display state
     */
    public RxSideMenuViewModel assemble(LoggedInInfo user, HttpServletRequest request, boolean carlosRx,
            boolean includeEditSections) {
        RxSessionBean rxBean = RxRequestedPatientAccess.resolveAuthorised(request, "_rx", "r");
        boolean canReadRx = rxBean != null;
        RxSessionBean allergyBean = RxRequestedPatientAccess.resolveAuthorised(request, "_allergy", "r");
        RxSessionBean activeBean = rxBean != null ? rxBean : allergyBean;
        if (activeBean == null) {
            return RxSideMenuViewModel.unauthorized();
        }

        int demographicNo = activeBean.getDemographicNo();
        boolean canReadAllergy = allergyBean != null;
        CarlosRxAllergyWrite.SidebarView allergyView = null;
        int allergyCount = 0;
        String allergyHeadingClass = "PropSheetLevel1CurrentItem";
        if (canReadAllergy) {
            CarlosRxAllergyWrite.Sidebar review = CarlosRxAllergyWrite.forSidebar(
                    user,
                    allergyBean.getDemographicNo(),
                    RxPatientData.getPatient(user, allergyBean.getDemographicNo()).getActiveAllergies());
            boolean complete = review != null && review.complete();
            Allergy[] entries = review == null ? new Allergy[0] : review.entries();
            allergyView = CarlosRxAllergyWrite.sidebarView(entries, complete);
            allergyCount = complete ? entries.length : 0;
            if (!carlosRx && entries.length > 0) {
                allergyHeadingClass = "PropSheetLevel1CurrentItemRed";
            }
        }

        boolean canReadResearch = false;
        List<String> diseaseDescriptions = List.of();
        int diseaseErrorCount = 0;
        List<String> medHistoryNotes = List.of();
        List<RxSideMenuViewModel.FavoriteGroup> favoriteGroups = List.of();
        List<RxSideMenuViewModel.FavoriteItem> ungroupedFavorites = List.of();
        List<RxSideMenuViewModel.FavoriteItem> allFavorites = List.of();
        boolean canStageFavorites = carlosRx
                ? canReadRx && RxRequestedPatientAccess.resolveAuthorised(request, "_rx", "w") != null
                : true;
        if (carlosRx && !includeEditSections) {
            canStageFavorites = RxRequestedPatientAccess.resolveAuthorised(request, "_rx", "w") != null;
        }

        if (includeEditSections) {
            canReadResearch = RxRequestedPatientAccess.resolveAuthorised(request, "_rxresearch", "r") != null;
            if (canReadResearch) {
                DiseaseResult dxResult = loadDiseases(demographicNo);
                diseaseDescriptions = dxResult.descriptions();
                diseaseErrorCount = dxResult.errorCount();
            }
            if (canReadRx) {
                medHistoryNotes = loadMedHistory(activeBean.getProviderNo(), demographicNo);
            }
            if (!carlosRx || canStageFavorites) {
                String favoriteProvider = user != null ? user.getLoggedInProviderNo() : activeBean.getProviderNo();
                RxFavoriteGroupService.View favoriteView = favoriteGroupService.view(favoriteProvider);
                favoriteGroups = buildGroups(favoriteView);
                ungroupedFavorites = favoriteView.favorites().stream()
                        .filter(favorite -> favorite.groupIds().isEmpty())
                        .map(favorite -> toItem(favorite.id(), favorite.name()))
                        .toList();
            }
        } else if (!carlosRx || canStageFavorites) {
            RxPrescriptionData.Favorite[] favorites = new RxPrescriptionData().getFavorites(activeBean.getProviderNo());
            List<RxSideMenuViewModel.FavoriteItem> items = new ArrayList<>(favorites.length);
            for (RxPrescriptionData.Favorite favorite : favorites) {
                items.add(toItem(favorite.getFavoriteId(), favorite.getFavoriteName()));
            }
            allFavorites = items;
        }

        String contextPath = request.getContextPath();
        String basePath = carlosRx ? "/carlosrx" : "/rx";
        String allergiesUrl = contextPath + LocalAddress.of(carlosRx ? "/carlosrx/allergies" : "/rx/showAllergy")
                .with("demographicNo", demographicNo);
        String favoriteGroupsUrl = contextPath + LocalAddress.of(basePath + "/favoriteGroups")
                .with("demographicNo", demographicNo);
        String editFavoritesUrl = contextPath + LocalAddress.of(basePath + "/ViewEditFavorites2")
                .with("demographicNo", demographicNo);
        String copyFavoritesUrl = contextPath + LocalAddress.of(basePath + "/copyFavorite")
                .with("demographicNo", demographicNo);
        String chooseFavoriteBaseUrl = contextPath
                + LocalAddress.of(carlosRx ? "/carlosrx/prescribe" : "/rx/choosePatient")
                        .with("demographicNo", demographicNo)
                        .with("usefav", true)
                + "&favid=";

        return new RxSideMenuViewModel(
                true,
                demographicNo,
                canReadAllergy,
                allergyView,
                allergyCount,
                allergyHeadingClass,
                canReadResearch,
                diseaseDescriptions,
                diseaseErrorCount,
                canReadRx,
                canStageFavorites,
                medHistoryNotes,
                favoriteGroups,
                ungroupedFavorites,
                allFavorites,
                !favoriteGroups.isEmpty(),
                allergiesUrl,
                favoriteGroupsUrl,
                editFavoritesUrl,
                copyFavoritesUrl,
                chooseFavoriteBaseUrl);
    }

    private DiseaseResult loadDiseases(int demographicNo) {
        List<String> descriptions = new ArrayList<>();
        int errorCount = 0;
        for (Dxresearch dx : dxresearchDao.getByDemographicNo(demographicNo)) {
            if ("CKDSCREEN".equals(dx.getDxresearchCode())) {
                continue;
            }
            try {
                String codeDescr = codingSystemManager.getCodeDescription(dx.getCodingSystem(), dx.getDxresearchCode());
                if (codeDescr != null) {
                    descriptions.add(codeDescr);
                }
            } catch (Exception e) {
                errorCount++;
                logger.warn("Unable to resolve disease description: {}", LogSafe.exceptionTrace(e));
            }
        }
        return new DiseaseResult(descriptions, errorCount);
    }

    private List<String> loadMedHistory(String providerNo, int demographicNo) {
        List<Issue> issues = caseManagementManager.getIssueInfoByCode(providerNo, "MedHistory");
        if (issues == null || issues.isEmpty()) {
            return List.of();
        }
        String[] issueIds = new String[]{String.valueOf(issues.get(0).getId())};
        List<CaseManagementNote> notes = caseManagementManager.getNotes(String.valueOf(demographicNo), issueIds);
        if (notes == null || notes.isEmpty()) {
            return List.of();
        }
        List<String> visibleNotes = new ArrayList<>();
        for (CaseManagementNote note : notes) {
            if (!note.isLocked() && !note.isArchived()) {
                visibleNotes.add(note.getNote());
            }
        }
        return visibleNotes;
    }

    private static List<RxSideMenuViewModel.FavoriteGroup> buildGroups(RxFavoriteGroupService.View favoriteView) {
        List<RxSideMenuViewModel.FavoriteGroup> groups = new ArrayList<>(favoriteView.groups().size());
        for (RxFavoriteGroupService.Group group : favoriteView.groups()) {
            List<RxSideMenuViewModel.FavoriteItem> items = favoriteView.favorites().stream()
                    .filter(favorite -> favorite.groupIds().contains(group.id()))
                    .map(favorite -> toItem(favorite.id(), favorite.name()))
                    .toList();
            groups.add(new RxSideMenuViewModel.FavoriteGroup(group.id(), group.name(), items));
        }
        return groups;
    }

    private static RxSideMenuViewModel.FavoriteItem toItem(int id, String rawName) {
        String name = rawName == null ? "" : rawName;
        String shortName = name.length() > SHORT_NAME_THRESHOLD
                ? name.substring(0, SHORT_NAME_PREFIX) + "..."
                : name;
        return new RxSideMenuViewModel.FavoriteItem(id, name, shortName);
    }

    private record DiseaseResult(List<String> descriptions, int errorCount) {
    }
}
