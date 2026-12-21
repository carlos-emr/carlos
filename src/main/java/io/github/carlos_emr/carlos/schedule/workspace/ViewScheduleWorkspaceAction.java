/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.io.IOException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;
import org.springframework.web.util.WebUtils;

import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.SiteChoice;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

/**
 * {@code GET}/{@code HEAD /schedule/workspace}: the Schedule Workspace page.
 *
 * <p>The page runs under its own Content-Security-Policy, which browsers apply together with the
 * baseline policy every response carries: scripts only from CARLOS itself (plus the two inline
 * blocks the shared CSRF bootstrap and logout broadcast write, admitted by a per-response nonce), no
 * script in an attribute, style sheets only from CARLOS, and no connection to any other origin. The
 * page and every JSON answer behind it are {@code no-store}.</p>
 *
 * <p>A {@code site} parameter selects the clinic as the legacy month view does: only a site this
 * login is offered is remembered; any other value means all clinics.</p>
 *
 * @since 2026-12-21
 */
@Component(ViewScheduleWorkspaceAction.SPRING_BEAN_NAME)
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class ViewScheduleWorkspaceAction extends ActionSupport {

    public static final String SPRING_BEAN_NAME = "viewScheduleWorkspaceAction";

    /** The request attribute {@code csrf-token.jspf} and {@code LogoutBroadcastFilter} read the nonce from. */
    static final String NONCE_ATTRIBUTE = "cspNonce";
    /** The request attribute the JSP reads the page from. */
    static final String PAGE_ATTRIBUTE = "schedulePage";
    static final String SITE_SELECTED = "site_selected";
    /**
     * The session attribute the legacy booking pages read the schedule's program from
     * ({@code addappointment.jsp}, the add-record and group-record pages, repeat booking,
     * {@code AppointmentAddRecord2Action}). The legacy day sheet sets it to {@code "0"} each time
     * it is drawn, and those pages parse it without a null check, so a login that opens only the
     * workspace needs it set here before it opens one of them.
     */
    static final String PROGRAM_VIEW = "programId_oscarView";
    /** The program every schedule view uses: none (the legacy day sheet's constant). */
    static final String NO_PROGRAM = "0";
    private static final int NONCE_BYTES = 18;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final transient ScheduleWorkspaceRequestValidator validator;
    private final transient ScheduleWorkspaceViewModelAssembler assembler;
    private final transient SecurityInfoManager securityInfoManager;
    private final transient SiteDao siteDao;
    private final transient ScheduleViewContextLoader viewContextLoader;
    private final boolean multisites;

    /**
     * Creates the action; Struts asks Spring for a new one per request. Whether sites apply comes
     * from the {@code multisites} property.
     *
     * @param validator           checks the page request and the caller's read privileges
     * @param assembler           builds the page's view model
     * @param securityInfoManager decides which sites this login is offered
     * @param siteDao             reads the sites
     * @param viewContextLoader   the session's site and schedule view, read as one snapshot
     */
    @Autowired
    public ViewScheduleWorkspaceAction(ScheduleWorkspaceRequestValidator validator,
                                       ScheduleWorkspaceViewModelAssembler assembler,
                                       SecurityInfoManager securityInfoManager, SiteDao siteDao,
                                       ScheduleViewContextLoader viewContextLoader) {
        this(validator, assembler, securityInfoManager, siteDao, viewContextLoader, IsPropertiesOn.isMultisitesEnable());
    }

    ViewScheduleWorkspaceAction(ScheduleWorkspaceRequestValidator validator,
                                ScheduleWorkspaceViewModelAssembler assembler,
                                SecurityInfoManager securityInfoManager, SiteDao siteDao,
                                ScheduleViewContextLoader viewContextLoader, boolean multisites) {
        this.validator = validator;
        this.assembler = assembler;
        this.securityInfoManager = securityInfoManager;
        this.siteDao = siteDao;
        this.viewContextLoader = viewContextLoader;
        this.multisites = multisites;
    }

    /**
     * Validates the request, remembers an offered site, sets the schedule program the legacy
     * booking pages read ({@link #PROGRAM_VIEW}), and forwards to the page under its own
     * Content-Security-Policy.
     *
     * @return {@link #SUCCESS} to render the page, or {@link #NONE} when an error status was written
     * @throws SecurityException without a session, a required read privilege, or access to the
     *                           provider the request names
     * @throws IOException       if writing an error status fails
     */
    @Override
    public String execute() throws IOException {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        Optional<ScheduleWorkspaceRequest> validated = validator.validatePage(request, response);
        if (validated.isEmpty()) {
            return NONE;
        }
        ScheduleWorkspaceRequest page = validated.get();
        HttpSession session = request.getSession();
        ScheduleRangeComposer.ViewContext view = viewContextLoader.load(request, page.providerNo());
        String site = request.getParameter("site");
        boolean siteChosen = site != null && multisites;
        if (siteChosen) {
            List<Site> offered = SiteChoice.offeredSites(siteDao, page.providerNo(),
                    SiteChoice.hasAccessPrivacy(securityInfoManager, page.loggedInInfo()));
            view = view.withRememberedSite(SiteChoice.offeredOrNull(site, offered));
        }
        String contextPath = request.getContextPath();
        // Built with the chosen site; a page refused for it (a provider that site does not offer)
        // throws here and leaves the session's site as it was.
        ScheduleWorkspaceViewModel model = assembler.assemble(page, view,
                new ScheduleWorkspaceViewModelAssembler.PageContext(contextPath,
                        ScheduleViewRoute.legacyUrl(contextPath, request), session.getCreationTime()));
        if (siteChosen) {
            synchronized (WebUtils.getSessionMutex(session)) {
                session.setAttribute(SITE_SELECTED, view.rememberedSite()); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- only a site this login is offered (SiteChoice.offeredOrNull), or null
            }
        }
        // A constant, as the legacy day sheet writes it: the booking form this page opens reads it.
        session.setAttribute(PROGRAM_VIEW, NO_PROGRAM);

        String nonce = nonce();
        request.setAttribute(NONCE_ATTRIBUTE, nonce);
        request.setAttribute(PAGE_ATTRIBUTE, model);
        response.addHeader("Content-Security-Policy", policy(nonce));
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        return SUCCESS;
    }

    /**
     * The page's policy. FullCalendar positions events with {@code style} attributes, so those are
     * allowed; {@code <style>} elements and inline script are not.
     *
     * @param nonce this response's nonce
     * @return the {@code Content-Security-Policy} value
     */
    static String policy(String nonce) {
        return "script-src 'self' 'nonce-" + nonce + "'; script-src-attr 'none'; style-src-elem 'self'; "
                + "style-src-attr 'unsafe-inline'; connect-src 'self'; img-src 'self' data:; font-src 'self'";
    }

    /** @return a fresh nonce: 144 random bits, Base64 URL-safe without padding */
    static String nonce() {
        byte[] bytes = new byte[NONCE_BYTES];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
