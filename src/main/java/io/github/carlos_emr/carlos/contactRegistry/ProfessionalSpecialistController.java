package io.github.carlos_emr.carlos.contactRegistry;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.managers.ProfessionalSpecialistsManager;
import io.github.carlos_emr.carlos.utility.JsonUtil;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.form.JSONUtil;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts2 action class for managing professional specialist contact registry operations in the OpenO EMR system.
 *
 * <p>This action handles retrieval and search functionality for professional specialists (physicians, consultants,
 * and other healthcare professionals) that healthcare providers may need to contact for referrals, consultations,
 * or collaboration. The action provides JSON-based API endpoints for retrieving individual specialist records
 * and performing keyword-based searches across the specialist registry.</p>
 *
 * <p>This class follows the 2Action migration pattern, extending Struts2's ActionSupport and providing both
 * backwards-compatible dispatch routing via the execute() method and direct method-based routing for modern
 * integrations. It maintains healthcare context through LoggedInInfo session tracking.</p>
 *
 * <p><strong>Rights:</strong> {@link #get} serves the consultation request form and needs {@code _con} read;
 * {@link #search} returns whole directory records and needs {@code _admin} read.</p>
 *
 * @since 2026-01-24
 * @see io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist
 * @see io.github.carlos_emr.carlos.managers.ProfessionalSpecialistsManager
 * @see io.github.carlos_emr.carlos.utility.LoggedInInfo
 */
@PageController
public class ProfessionalSpecialistController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;

    private final ProfessionalSpecialistsManager professionalSpecialistsManager;

    public ProfessionalSpecialistController(SecurityInfoManager securityInfoManager,
            ProfessionalSpecialistsManager professionalSpecialistsManager) {
        this.securityInfoManager = securityInfoManager;
        this.professionalSpecialistsManager = professionalSpecialistsManager;
    }

    /**
     * Main execution entry point for backwards-compatible action routing.
     *
     * <p>This method provides dispatch routing based on the actionType parameter to maintain
     * backwards compatibility with legacy URL patterns. Modern integrations should invoke
     * the get() or search() methods directly rather than relying on this dispatch mechanism.</p>
     *
     * <p>Supported action types:</p>
     * <ul>
     *   <li>/getProfessionalSpecialist - Routes to get() method for retrieving a single specialist by ID</li>
     *   <li>/searchProfessionalSpecialist - Routes to search() method for keyword-based specialist search</li>
     * </ul>
     *
     * @return String always returns null as this action writes directly to the response stream
     */
    public String execute(HttpServletRequest request, HttpServletResponse response) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "r", null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }


        /*
         * Designed for backwards compatibility.
         * Otherwise use the dispatch action methods.
         */
        if ("/getProfessionalSpecialist".equals(actionType)) {
            this.get(request, response);
        }

        if ("/searchProfessionalSpecialist".equals(actionType)) {
            this.search(request, response);
        }

        return null;
    }

    /**
     * Writes what the consultation request form shows about the chosen specialist, as JSON:
     * {@code firstName}, {@code lastName}, {@code streetAddress}, {@code annotation} (the referral
     * instructions) and {@code eformId} (the linked eForm). A field without a value is {@code null}.
     *
     * <p>The rest of the directory record, such as private telephone numbers, is left out: the reader
     * needs only {@code _con} read, not administrator rights. Nothing is written without an {@code id}
     * parameter or for an unknown specialist.</p>
     *
     * @throws NumberFormatException if the id parameter cannot be parsed as an integer
     */
    @RequestMapping(path = "/getProfessionalSpecialist", method = {RequestMethod.GET, RequestMethod.POST})
    public void get(HttpServletRequest request, HttpServletResponse response) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_con", "r", null)) {
            throw new SecurityException("missing required sec object (_con)");
        }
        String specialistId = request.getParameter("id");
        ProfessionalSpecialist professionalSpecialist = null;

        if (specialistId != null && !specialistId.isEmpty()) {
            professionalSpecialist = professionalSpecialistsManager.getProfessionalSpecialist(loggedInInfo, Integer.parseInt(specialistId));
        }

        if (professionalSpecialist != null) {
            ObjectNode details = JsonNodeFactory.instance.objectNode();
            details.put("firstName", professionalSpecialist.getFirstName());
            details.put("lastName", professionalSpecialist.getLastName());
            details.put("streetAddress", professionalSpecialist.getStreetAddress());
            details.put("annotation", professionalSpecialist.getAnnotation());
            details.put("eformId", professionalSpecialist.getEformId());
            JSONUtil.jsonResponse(response, details.toString());
        }
    }

    /**
     * Performs a keyword-based search across the professional specialist registry and returns matching records as JSON.
     *
     * <p>This method searches the professional specialist contact registry using a keyword provided via
     * the "keyword" request parameter. The search typically matches against specialist names, specialties,
     * and other relevant contact information fields. All matching specialist records are serialized to a
     * JSON array and written directly to the HTTP response stream.</p>
     *
     * <p>The method extracts the logged-in user's healthcare context to ensure proper audit logging and
     * facility-scoped data access. If the keyword parameter is not provided or no matching specialists
     * are found, the method returns without writing to the response stream.</p>
     *
     * <p><strong>Request Parameters:</strong></p>
     * <ul>
     *   <li>keyword (String) - The search term to match against specialist records. Common search fields
     *       include specialist name, specialty type, and contact information. If null or empty, no
     *       response is generated.</li>
     * </ul>
     *
     * <p><strong>Response Format:</strong></p>
     * <ul>
     *   <li>Content-Type: application/json</li>
     *   <li>Body: JSON array of ProfessionalSpecialist entities matching the search criteria</li>
     *   <li>Returns nothing if keyword not provided or no matches found</li>
     * </ul>
     */
    @RequestMapping(path = "/searchProfessionalSpecialist", method = {RequestMethod.GET, RequestMethod.POST})
    public void search(HttpServletRequest request, HttpServletResponse response) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "r", null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }
        String search_keyword = request.getParameter("keyword");
        List<ProfessionalSpecialist> professionalSpecialist = null;

        if (search_keyword != null && !search_keyword.isEmpty()) {
            professionalSpecialist = professionalSpecialistsManager.searchProfessionalSpecialist(loggedInInfo, search_keyword);
        }

        if (professionalSpecialist != null) {
            String professionalSpecialistJSON = JsonUtil.pojoCollectionToJson(professionalSpecialist);
            JSONUtil.jsonResponse(response, professionalSpecialistJSON);
        }
    }

    @FormField
    private String actionType; // Determines the type of action

    /**
     * Retrieves the action type used for backwards-compatible dispatch routing.
     *
     * <p>The action type determines which method is invoked by the execute() method's dispatch
     * logic. This field supports legacy URL patterns that specify the operation type as a
     * parameter value.</p>
     *
     * @return String the action type path (e.g., "/getProfessionalSpecialist", "/searchProfessionalSpecialist")
     */
    public String getActionType() {
        return actionType;
    }

    /**
     * Sets the action type for backwards-compatible dispatch routing.
     *
     * <p>This setter is invoked by Struts2's parameter interceptor to populate the actionType
     * field from the request parameters, enabling the execute() method to route to the
     * appropriate operation handler.</p>
     *
     * @param actionType String the action type path that determines which method to invoke
     */
    public void setActionType(String actionType) {
        this.actionType = actionType;
    }
}
