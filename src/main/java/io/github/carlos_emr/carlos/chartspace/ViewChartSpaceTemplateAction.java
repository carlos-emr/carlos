/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Gate action for the ChartSpace template editor ({@code encounter/chartspace/template}, #4349): the
 * ChartSpace page drawn for a made-up patient ({@link ChartSpaceSamplePatient}), where a provider
 * edits their layout without opening anyone's health record.
 *
 * <p>Check order is the contract: HTTP method (GET or HEAD, else 405), a logged-in session (else
 * {@link SecurityException}), {@code _pref w} (editing one's own layout; else
 * {@link SecurityException}), then the parameters (400). The page reads no patient: it takes no
 * patient id, and its boxes are filled in the browser with invented rows
 * ({@code chartspace-samples.js}). Its layout is the provider's own, which the layout endpoint saves
 * with its own checks.</p>
 *
 * <p>Parameters: {@code sample} is {@code none}, {@code some} (the default) or {@code lots};
 * {@code from} is {@code preferences} (the default) or {@code echart}, where the editor was opened
 * from.</p>
 *
 * @since 2026-12-09
 */
@Component(ViewChartSpaceTemplateAction.SPRING_BEAN_NAME)
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class ViewChartSpaceTemplateAction extends ActionSupport {

    public static final String SPRING_BEAN_NAME = "viewChartSpaceTemplateAction";
    /** Where the editor was opened from. */
    static final String FROM_PREFERENCES = "preferences";
    static final String FROM_ECHART = "echart";

    private final transient ChartSpaceLayoutService layoutService;
    private final transient SecurityInfoManager securityInfoManager;
    private final transient ChartSpaceViewModelAssembler pages;

    public ViewChartSpaceTemplateAction(ChartSpaceLayoutService layoutService, SecurityInfoManager securityInfoManager,
                                        ChartSpaceViewModelAssembler pages) {
        this.layoutService = layoutService;
        this.securityInfoManager = securityInfoManager;
        this.pages = pages;
    }

    @Override
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (HTTP method); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (HTTP method); not a security or authorization decision")
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();

        String method = request.getMethod();
        if (!"GET".equalsIgnoreCase(method) && !"HEAD".equalsIgnoreCase(method)) {
            response.setHeader("Allow", "GET, HEAD");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        LoggedInInfo loggedIn = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedIn == null) {
            throw new SecurityException("missing session");
        }
        if (!securityInfoManager.hasPrivilege(loggedIn, "_pref", "w", null)) {
            throw new SecurityException("missing required sec object (_pref)");
        }
        String sampleParam = request.getParameter("sample");
        Optional<ChartSpaceSamplePatient.Sample> sample = sampleParam == null
                ? Optional.of(ChartSpaceSamplePatient.Sample.SOME) : ChartSpaceSamplePatient.Sample.fromId(sampleParam);
        String from = request.getParameter("from") == null ? FROM_PREFERENCES : request.getParameter("from");
        if (sample.isEmpty() || !(FROM_PREFERENCES.equals(from) || FROM_ECHART.equals(from))) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        var resolved = layoutService.resolve(loggedIn.getLoggedInProviderNo());
        request.setAttribute(ChartSpaceViewModel.ATTRIBUTE,
                pages.template(request, loggedIn, resolved, sample.get(), from));
        return SUCCESS;
    }
}
