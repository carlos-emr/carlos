/*
 * Copyright (c) 2026 CARLOS Contributors
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import java.util.Arrays;
import java.util.List;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static io.github.carlos_emr.carlos.test.support.ControllerFactory.registered;
import static org.mockito.Mockito.spy;

/**
 * What a prescribing page asks for while a card is staged, edited and saved, for a test that follows a card through
 * several controllers. Each request goes to the controller that has the operation, with the HTTP method and the right
 * that it declares.
 *
 * <p>Each method returns the page that is shown, or {@code null} if the controller has written the answer.</p>
 */
final class PrescribingPage {

    /** Stores the cards. A spy, so that a test can name the prescription itself or see that nothing was stored. */
    final RxStashSaveService saves;
    private final SecurityInfoManager rights = registered(SecurityInfoManager.class);
    private final List<Object> controllers;

    PrescribingPage() {
        this(spy(newController(RxStashSaveService.class)));
    }

    PrescribingPage(RxStashSaveService saves) {
        this.saves = saves;
        controllers = List.of(newController(RxWriteScriptController.class), newController(RxStashController.class),
                newController(RxInstructionController.class), newController(RxRenewalListController.class),
                newController(RxSavePrescriptionController.class, saves), newController(RxSavedDrugController.class),
                newController(RxRetiredEditorController.class));
    }

    /** @param operation the name of the handler method, which only one of the controllers has */
    String send(String operation, HttpServletRequest request, HttpServletResponse response) throws Exception {
        Object controller = controllers.stream().filter(candidate -> Arrays.stream(candidate.getClass().getMethods())
                .anyMatch(method -> method.getName().equals(operation))).findFirst().orElseThrow();
        return PageRequests.answer(controller, operation, rights, request, response);
    }

    String showPrescribingPage(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return send("showPrescribingPage", request, response);
    }

    String showCards(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return send("showCards", request, response);
    }

    String addDrug(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return send("addDrug", request, response);
    }

    String addCustomDrug(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return send("addCustomDrug", request, response);
    }

    String addNote(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return send("addNote", request, response);
    }

    /** The retired full-page editor puts its cursor on a card. */
    String editCard(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return send("editCard", request, response);
    }

    String deleteCard(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return send("deleteCard", request, response);
    }

    String clearCards(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return send("clearCards", request, response);
    }

    String addRenewal(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return send("add", request, response);
    }

    String removeRenewal(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return send("remove", request, response);
    }

    String parseInstructions(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return send("parseInstructions", request, response);
    }

    String updateQuantity(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return send("updateQuantity", request, response);
    }

    String updateProperty(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return send("updateProperty", request, response);
    }

    String updateSpecialInstruction(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return send("updateSpecialInstruction", request, response);
    }

    String saveCustomName(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return send("saveCustomName", request, response);
    }

    String changeToCustomDrug(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return send("changeToCustomDrug", request, response);
    }

    String saveCards(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return send("saveCards", request, response);
    }

    String previewQuantity(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return send("previewQuantity", request, response);
    }

    String listPreviousInstructions(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return send("listPreviousInstructions", request, response);
    }

    String suggestInstructions(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return send("suggestInstructions", request, response);
    }

    String searchSpecialInstructions(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return send("searchSpecialInstructions", request, response);
    }

    /** What an open form of the retired full-page editor sends. */
    String answerForm(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return send("answerForm", request, response);
    }

    String updateLongTermStatus(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return send("updateLongTermStatus", request, response);
    }
}
