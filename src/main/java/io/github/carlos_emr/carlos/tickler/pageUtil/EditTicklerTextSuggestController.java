/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.tickler.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.TicklerTextSuggestDao;
import io.github.carlos_emr.carlos.documentManager.TicklerAttachmentService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Dedicated suggested-text route; request parameters cannot select the tickler editor. */
@PageController
public class EditTicklerTextSuggestController extends EditTicklerController {

    public EditTicklerTextSuggestController(TicklerManager ticklerManager, SecurityInfoManager securityInfoManager,
            TicklerAttachmentService ticklerAttachmentService, PlatformTransactionManager platformTransactionManager,
            TicklerTextSuggestDao ticklerTextSuggestDao) {
        super(ticklerManager, securityInfoManager, ticklerAttachmentService, platformTransactionManager,
                ticklerTextSuggestDao);
    }

    @Override
    protected boolean suggestedTextRoute() { return true; }

    @PostMapping("/tickler/EditTicklerTextSuggest")
    @RequiresPrivilege(value = "_tickler", level = SecurityInfoManager.UPDATE)
    @Outcome(name = "failure", view = "/WEB-INF/jsp/error/failure.jsp")
    @Outcome(name = "close", view = "/WEB-INF/jsp/common/closenreload.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/error/errorpage.jsp")
    public String editTicklerTextSuggest(HttpServletRequest request, HttpServletResponse response,
            @RequestParam(required = false) String[] activeText, @RequestParam(required = false) String[] inactiveText,
            PageMessages messages) {
        return execute(request, response, activeText, inactiveText, messages);
    }
}
