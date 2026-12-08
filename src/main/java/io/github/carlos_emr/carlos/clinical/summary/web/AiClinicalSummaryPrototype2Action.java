/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary.web;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.clinical.summary.ClinicalSummaryArtifact;
import io.github.carlos_emr.carlos.clinical.summary.ChartClinicalSummaryProvider;
import io.github.carlos_emr.carlos.clinical.summary.ClinicalSummaryArtifactProvider;
import io.github.carlos_emr.carlos.clinical.summary.ClinicalSummaryRequest;
import io.github.carlos_emr.carlos.clinical.summary.SyntheticClinicalSummaryProvider;
import io.github.carlos_emr.carlos.clinical.summary.SyntheticSummaryScope;
import io.github.carlos_emr.carlos.clinical.summary.ClinicalSummaryGenerationService;
import io.github.carlos_emr.carlos.clinical.summary.ClinicalSummaryGenerationException;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import java.util.NoSuchElementException;

/** Read-only view with explicit, validated demographic scope. No artifact-path or model parameters. */
public final class AiClinicalSummaryPrototype2Action extends ActionSupport {
    public static final String ENABLED_PROPERTY = "clinical.ai_summary_prototype.enabled";
    private final SecurityInfoManager securityInfoManager;
    private final ClinicalSummaryArtifactProvider provider = new SyntheticClinicalSummaryProvider();
    private final ClinicalSummaryArtifactProvider chartProvider;
    private final ClinicalSummaryGenerationService generator;

    /** Struts creates the action with no arguments; this is the one place its bean is looked up. */
    public AiClinicalSummaryPrototype2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class), null, null);
    }

    AiClinicalSummaryPrototype2Action(SecurityInfoManager securityInfoManager, ClinicalSummaryArtifactProvider chartProvider,
            ClinicalSummaryGenerationService generator) {
        this.securityInfoManager = securityInfoManager;
        this.chartProvider = chartProvider;
        this.generator = generator;
    }

    @Override
    public String execute() throws Exception {
        return render(false);
    }

    public String generate() throws Exception {
        return render(true);
    }

    private String render(boolean generate) throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Referrer-Policy", "no-referrer");
        if (generate ? !"POST".equals(request.getMethod())
                : !"GET".equals(request.getMethod()) && !"HEAD".equals(request.getMethod())) {
            response.setHeader("Allow", generate ? "POST" : "GET, HEAD");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (user == null || !securityInfoManager.hasPrivilege(user, "_eChart", "r", null)) {
            throw new SecurityException("missing required sec object (_eChart)");
        }
        if (!"true".equals(CarlosProperties.getInstance().getProperty(ENABLED_PROPERTY, "false"))) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        boolean generationEnabled = "true".equals(CarlosProperties.getInstance()
                .getProperty(ClinicalSummaryGenerationService.ENABLED_PROPERTY, "false"));
        if (generate && !generationEnabled) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        ClinicalSummaryArtifact artifact;
        String[] demographicValues = request.getParameterValues("demographicNo");
        if (demographicValues == null) {
            if (generate) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
            artifact = provider.load(user, ClinicalSummaryRequest.synthetic());
        } else {
            int demographicNo;
            try {
                if (demographicValues.length != 1 || demographicValues[0] == null
                        || !demographicValues[0].matches("[1-9][0-9]{0,9}")) {
                    throw new NumberFormatException();
                }
                demographicNo = Integer.parseInt(demographicValues[0]);
            } catch (NumberFormatException invalid) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
            if ("HEAD".equals(request.getMethod())) {
                // A HEAD carries no body, so it must not cost a chart load: that read every stored document (F2).
                response.setStatus(HttpServletResponse.SC_OK);
                return NONE;
            }
            // The chart window's CAISI program, the way the other eChart modules resolve it: the window's signed
            // chartContext when the link carries one, otherwise the program captured for THIS patient when the eChart
            // was opened. The session-wide "case_program_id" is not used (nothing on the eChart path sets it, and it
            // could name another patient's program). Null means no authorized context: the notes are left out.
            String program = ChartProgramContext.resolve(request);
            try {
                ClinicalSummaryArtifactProvider selected = chartProvider == null
                        ? new ChartClinicalSummaryProvider() : chartProvider;
                artifact = selected.load(user, ClinicalSummaryRequest.chart(demographicNo, program));
                boolean eligible = SyntheticSummaryScope.isEligible(artifact);
                request.setAttribute("summaryGenerationEnabled", generationEnabled);
                request.setAttribute("summaryGenerationAllowed", generationEnabled && eligible);
                if (generate) {
                    if (!eligible) {
                        response.sendError(HttpServletResponse.SC_FORBIDDEN);
                        return NONE;
                    }
                    LogAction.addLogSynchronous(user, "ClinicalSummary.generate", LogConst.CON_AI_CLINICAL_SUMMARY, null,
                            demographicNo, "demographicNo=" + demographicNo);
                    try {
                        ClinicalSummaryArtifact draft = (generator == null ? new ClinicalSummaryGenerationService() : generator)
                                .generate(artifact);
                        // Recheck access and freshness after the potentially long-running model request.
                        ClinicalSummaryArtifact fresh = selected.load(user, ClinicalSummaryRequest.chart(demographicNo, program));
                        if (!SyntheticSummaryScope.isEligible(fresh)
                                || !artifact.getView().get("sources").equals(fresh.getView().get("sources"))
                                || !artifact.getView().get("patient_context").equals(fresh.getView().get("patient_context"))) {
                            artifact = fresh;
                            request.setAttribute("summaryGenerationAllowed", false);
                            throw new ClinicalSummaryGenerationException("The chart changed during generation. The draft was discarded; review the refreshed evidence.");
                        }
                        artifact = draft;
                        request.setAttribute("summaryGenerated", true);
                    } catch (ClinicalSummaryGenerationException rejected) {
                        // Even a failed request must not render a stale snapshot after access has changed.
                        artifact = selected.load(user, ClinicalSummaryRequest.chart(demographicNo, program));
                        request.setAttribute("summaryGenerationAllowed", SyntheticSummaryScope.isEligible(artifact));
                        request.setAttribute("summaryGenerationError", rejected.getMessage());
                        LogAction.addLogSynchronous(user, "ClinicalSummary.generateRejected", LogConst.CON_AI_CLINICAL_SUMMARY,
                                null, demographicNo, "demographicNo=" + demographicNo);
                    } catch (IllegalArgumentException configuration) {
                        artifact = selected.load(user, ClinicalSummaryRequest.chart(demographicNo, program));
                        request.setAttribute("summaryGenerationAllowed", SyntheticSummaryScope.isEligible(artifact));
                        request.setAttribute("summaryGenerationError", "The summary agent is not configured correctly. The chart extract is unchanged.");
                    }
                }
            } catch (NoSuchElementException missing) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND);
                return NONE;
            } catch (IllegalArgumentException unreadable) {
                // A chart source this build cannot read (the per-row cases are handled where they occur) must end
                // in a plain answer, not in the Struts error page; the message of the exception is never shown.
                response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "The chart extract could not be prepared.");
                return NONE;
            }
            request.setAttribute("summaryDemographicNo", demographicNo);
        }
        request.setAttribute("summaryArtifact", artifact.getView());
        request.setAttribute("summaryClaims", artifact.getClaimsById());
        request.setAttribute("summaryRenderable", artifact.isRenderable());
        return SUCCESS;
    }
}
