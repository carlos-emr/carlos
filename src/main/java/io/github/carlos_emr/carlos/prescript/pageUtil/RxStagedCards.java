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

import io.github.carlos_emr.carlos.carlosrx.CarlosRxFilter;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.apache.commons.lang3.Strings;

import jakarta.servlet.http.HttpServletRequest;

import java.util.List;
import java.util.Objects;

/**
 * What the pages and the save share of the cards: the prescriptions of a patient that are staged in
 * {@link RxSessionBean} and not saved yet.
 *
 * @since 2026-12-31
 */
final class RxStagedCards {

    /**
     * Request attribute holding the bundle key of the notice left in the staging pane when the picked item could not
     * be staged. prescribe.jsp shows it in the user's language.
     */
    static final String STAGE_ERROR_KEY_ATTRIBUTE = "rxStageErrorKey";
    static final String STAGE_NOT_PRESCRIBABLE_KEY = "SearchDrug.msgStageNotPrescribable";
    static final String STAGE_ALREADY_STAGED_KEY = "SearchDrug.msgStageAlreadyStaged";
    static final String STAGE_LOAD_FAILED_KEY = "SearchDrug.msgStageLoadFailed";

    /** One to nine digits: an id or count that fits an int. */
    static final String UP_TO_NINE_DIGITS = "\\d{1,9}";

    private RxStagedCards() {
    }

    /** The staged card carrying the request's key, or {@code null} for a malformed or unknown key. */
    static RxPrescriptionData.Prescription stagedCard(RxSessionBean bean, String rawKey) {
        if (rawKey == null || !rawKey.trim().matches(UP_TO_NINE_DIGITS)) {
            return null;
        }
        return bean.getStashItem2(Integer.parseInt(rawKey.trim()));
    }

    /**
     * The JSP runs after the controller releases the workspace lock. Capture the displayed values,
     * draft revision and calculation sequence together so another window's edit cannot give
     * an older set of directions a current acknowledgement. Renewal batches also enter here.
     */
    @SuppressWarnings("java:S2445") // Same workspace monitor used by calculation and save.
    static void setRenderedCards(HttpServletRequest request, RxSessionBean bean,
                                 List<RxPrescriptionData.Prescription> cards) {
        if (CarlosRxFilter.isWorkspace(request)) {
            synchronized (bean) {
                cards = cards.stream().map(RxPrescriptionData.Prescription::copyForCalculation).toList();
            }
        }
        request.setAttribute("listRxDrugs", cards);
    }

    /**
     * Adds a new card to the draft and says what prescribe.jsp shows for it. The caller holds the bean's
     * monitor.
     *
     * <p>The card is drawn exactly when the draft gained it. {@link RxSessionBean#addStashItem} decides
     * what counts as the same card (a renewal copy and a new card of one product are two cards); a second,
     * different rule here left cards in the draft that the page never showed, and Save then refused the
     * page's cards as stale (#6915). When the draft already had the card, the page says so.
     *
     * @return the cards to draw: the new one, or none
     */
    static List<RxPrescriptionData.Prescription> stageNewCard(HttpServletRequest request, LoggedInInfo loggedInInfo,
                                                              RxSessionBean bean, RxPrescriptionData.Prescription rx) {
        int index = bean.addStashItem(loggedInInfo, rx);
        bean.setStashIndex(index);
        if (bean.getStashItem(index) == rx) {
            return List.of(rx);
        }
        request.setAttribute(STAGE_ERROR_KEY_ATTRIBUTE, STAGE_ALREADY_STAGED_KEY);
        return List.of();
    }

    /** The text as the form of a card posts it: trimmed, with the line ends of a text area made one. */
    static String formText(String text) {
        return Objects.toString(text, "").trim().replace("\r\n", "\n").replace('\r', '\n');
    }

    /** The special instruction to store: nothing for an empty box or the hint inside it. */
    static String specialInstructionValue(String value) {
        return value.isBlank() || Strings.CI.equals(value, "Enter Special Instruction") ? null : value;
    }
}
