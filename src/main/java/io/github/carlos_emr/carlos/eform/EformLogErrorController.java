package io.github.carlos_emr.carlos.eform;


import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.jsoup.internal.StringUtil;
import org.owasp.encoder.Encode;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/**
 * Struts2 action for logging errors that occur during eForm processing.
 *
 * <p>This action provides a silent logging mechanism for eForm errors without
 * returning any user-facing response. It receives error details via HTTP parameters,
 * sanitizes the error message to prevent XSS vulnerabilities, and persists the
 * error information to the eForm error log.</p>
 *
 * <p>This is a 2Action class following the OpenO EMR Struts2 migration pattern,
 * designed to coexist with legacy Struts 1.x actions during the framework transition.</p>
 *
 * <p><strong>Security Features:</strong></p>
 * <ul>
 *   <li>Validates formId is numeric to prevent injection attacks</li>
 *   <li>Sanitizes error messages using HTML entity encoding via OWASP Encoder</li>
 *   <li>Performs null and empty checks on the formId parameter</li>
 * </ul>
 *
 * @see EFormUtil#logError(int, String)
 * @since 2026-01-24
 */
@PageController
public class EformLogErrorController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    public EformLogErrorController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Processes and logs eForm errors received via HTTP request parameters.
     *
     * <p>This method extracts the form ID and error message from the request,
     * validates the form ID is numeric, sanitizes the error message to prevent
     * cross-site scripting (XSS) attacks, and persists the error to the eForm
     * error log. The action returns null to indicate no view should be rendered,
     * making this a silent logging operation suitable for AJAX calls.</p>
     *
     * <p><strong>Expected Request Parameters:</strong></p>
     * <ul>
     *   <li><code>formId</code> (String) - The numeric identifier of the eForm that encountered an error</li>
     *   <li><code>error</code> (String) - The error message to be logged</li>
     * </ul>
     *
     * <p><strong>Validation Rules:</strong></p>
     * <ul>
     *   <li>formId must be non-null, non-empty, and numeric</li>
     *   <li>If validation fails, the error is silently ignored (no logging occurs)</li>
     *   <li>Error message is sanitized using HTML4 entity encoding</li>
     * </ul>
     *
     * @return String Always returns null to prevent view rendering
     * @throws Exception if an error occurs during error logging or parameter processing
     */
    @RequestMapping(path = "/eform/logEformError", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws Exception {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_eform", "r", null)) {
            throw new SecurityException("missing required sec object (_eform)");
        }

        String formId = request.getParameter("formId");
        String error = request.getParameter("error");

        /*
         * silent update to the eform error log.
         */

         if (formId != null && !formId.isEmpty() && StringUtil.isNumeric(formId)) {
		String sanitizedError = Encode.forHtml(error);
		EFormUtil.logError(Integer.parseInt(formId), sanitizedError);
	 }

         return null;
    }
}
