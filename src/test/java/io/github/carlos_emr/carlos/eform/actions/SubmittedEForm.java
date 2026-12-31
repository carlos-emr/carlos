/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.actions;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.eform.service.EFormSubmissionService;
import io.github.carlos_emr.carlos.test.support.TransactionalServices;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static io.github.carlos_emr.carlos.test.support.ControllerFactory.registered;

/** Sends a filled-in eForm to the controller, which gets what the test has registered and stores in its transactions. */
final class SubmittedEForm {

    static final String INCOMPLETE = "eform/EFormRenderMissingContent";
    static final String BUSY = "eform/EFormRenderCapacity";
    static final String FAX = "eform/EFormFaxPreparation";
    static final String NOTICE = "eform/EFormFollowUpNotice";

    private SubmittedEForm() {
    }

    static AddEFormController controller() {
        return newController(AddEFormController.class, TransactionalServices.around(
                newController(EFormSubmissionService.class), registered(PlatformTransactionManager.class)));
    }

    static String save(HttpServletRequest request, HttpServletResponse response) {
        return save(controller(), request, response);
    }

    static String save(AddEFormController controller, HttpServletRequest request, HttpServletResponse response) {
        return controller.save(request, response, LoggedInInfo.getLoggedInInfoFromSession(request), PageRequests.messages());
    }
}
