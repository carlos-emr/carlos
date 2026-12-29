/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.tickler.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/** Dedicated suggested-text route; request parameters cannot select the tickler editor. */
@PageController
public class EditTicklerTextSuggestController extends EditTicklerController {
    @Override
    protected boolean suggestedTextRoute() { return true; }

    @RequestMapping(path = "/tickler/EditTicklerTextSuggest", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "failure", view = "/WEB-INF/jsp/error/failure.jsp")
    @Outcome(name = "close", view = "/WEB-INF/jsp/common/closenreload.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/error/errorpage.jsp")
    public String editTicklerTextSuggest() {
        return execute();
    }
}
