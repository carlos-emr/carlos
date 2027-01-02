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

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsMedicationCompatibilityException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter.ConflictingInstructionsException;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/** Prescribes a favourite: it becomes a card of the prescribing page. */
@Controller
public class RxUseFavoriteController {

    private final SecurityInfoManager securityInfoManager;
    private final RxFavoriteService favorites;
    private final RxPrescribeViewModelAssembler prescribeCards;

    public RxUseFavoriteController(SecurityInfoManager securityInfoManager, RxFavoriteService favorites,
            RxPrescribeViewModelAssembler prescribeCards) {
        this.securityInfoManager = securityInfoManager;
        this.favorites = favorites;
        this.prescribeCards = prescribeCards;
    }

    /** @param randomId the number that the page gave the card */
    @PostMapping("/rx/stageFavorite")
    @RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
    public String stage(@RequestParam int favoriteId, @RequestParam(required = false) String randomId,
            LoggedInInfo user, HttpServletRequest request) {
        addCard(favoriteId, randomId, user, request);
        prescribeCards.populate(request, false);
        return "rx/prescribe";
    }

    /** The same for the pages of CARLOS Rx. */
    @PostMapping("/carlosrx/stageFavorite")
    @RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
    public String stageInCarlosRx(@RequestParam int favoriteId, @RequestParam(required = false) String randomId,
            LoggedInInfo user, HttpServletRequest request) {
        addCard(favoriteId, randomId, user, request);
        prescribeCards.populate(request, true);
        return "carlosrx/prescribe";
    }

    @SuppressWarnings("java:S2445") // The workspace of the patient is the lock of all its windows.
    private void addCard(int favoriteId, String randomId, LoggedInInfo user, HttpServletRequest request) {
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx",
                SecurityInfoManager.WRITE);
        if (bean == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        RxPrescriptionData.Favorite favorite = favorites.find(user.getLoggedInProviderNo(), favoriteId);
        synchronized (bean) {
            RxPrescriptionData.Prescription card = new RxPrescriptionData()
                    .newPrescription(bean.getProviderNo(), bean.getDemographicNo(), favorite);
            card.requireSafeImportedRenewal();
            card.setSpecial(RxUtil.trimSpecial(card));
            card.setRandomId(RxStashIds.acceptOrNext(bean, randomId, RxStashIds.DEFAULT_BOUND));
            // The page draws the card, or says that the drug has one already.
            RxStagedCards.setRenderedCards(request, bean, RxStagedCards.stageNewCard(request, user, bean, card));
            request.setAttribute("BoxNoFillFirstLoad", "true");
        }
    }

    @ExceptionHandler
    public void refuse(ConflictingInstructionsException refusal, HttpServletResponse response) throws IOException {
        RxSaveRefusals.askForReview(response, "dispensing", refusal.getMessage());
    }

    @ExceptionHandler
    public void refuse(CdsMedicationCompatibilityException refusal, HttpServletResponse response) throws IOException {
        RxSaveRefusals.askForReview(response, "cds-reconciliation", refusal.getMessage());
    }

    @ExceptionHandler
    public void refuse(Drug.InvalidDoseRangeException refusal, HttpServletResponse response) throws IOException {
        RxSaveRefusals.askForReview(response, "dose-range", refusal.getMessage());
    }
}
