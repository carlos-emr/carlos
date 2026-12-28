/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * Originally written for the Department of Family Medicine, McMaster University.
 * Now maintained by the CARLOS EMR Project.
 * https://github.com/carlos-emr/carlos
 *
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.prescript.util;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import java.time.Duration;
import java.util.HashMap;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import java.util.Vector;

/**
 * Client-side interface to the DrugRef XML-RPC web service for drug database lookups.
 *
 * <p>Provides methods for ATC code resolution, drug-drug interaction checking, allergy
 * warnings, DIN-based drug lookups, and drug reference database health verification.
 * Web service calls are dispatched through {@link #callWebservice} (swallows all errors,
 * returns null on failure) or {@link #callWebserviceLite} (propagates non-zero fault
 * codes as exceptions).</p>
 *
 * <p>The DrugRef server URL is configured via the {@code drugref_url} property in
 * {@link io.github.carlos_emr.CarlosProperties}.</p>
 *
 * @since 2003-09-19
 */
public class RxDrugRef {

    // DRUG CATEGORIES FOR THE DRUG REF SEARCH TABLE.
    public static int CAT_BRAND = 13;
    public static int CAT_COMPOSITE_GENERIC = 12;
    public static int CAT_GENERIC = 11;
    public static int CAT_ATC = 8;
    public static int CAT_AHFS = 10;
    public static int CAT_ACTIVE_INGREDIENT = 14;
    public static int CAT_AI_COMPOSITE_GENERIC = 19;
    public static int CAT_AI_GENERIC = 18;

    private static final Logger logger = MiscUtils.getLogger();
    /** Short per-RPC timeout for lightweight DrugRef health probes so outages fail fast. */
    private static final Duration VERIFY_TIMEOUT = Duration.ofSeconds(5);
    /** A complete interaction check cannot fit in one DrugRef request. */
    public static final class InteractionLimitException extends IllegalArgumentException {
        @java.io.Serial
        private static final long serialVersionUID = 1L;
        private final Integer maxCodes;

        public InteractionLimitException(Integer maxCodes) {
            super("DrugRef interaction request exceeds the per-request limit"
                    + (maxCodes == null ? "" : " (" + maxCodes + " ATC entries)"));
            this.maxCodes = maxCodes;
        }

        public Integer getMaxCodes() {
            return maxCodes;
        }
    }
    private static final List<Map<String, Object>> NO_MATCH_SUGGESTION = List.of(Map.of("id", 0, "name", "None found"));

    private String server_url = null;

    /**
     * Creates a new RxDrugRef instance using the DrugRef URL from application properties.
     * The URL is read from the {@code drugref_url} key in {@link CarlosProperties}.
     *
     * @since 2003-09-19
     */
    public RxDrugRef() {
        server_url = CarlosProperties.getInstance().getProperty("drugref_url");
    }

    /**
     * Creates a new RxDrugRef instance using an explicitly provided server URL.
     * Used for testing and for overriding the configured URL at runtime.
     *
     * @param url String the full URL of the DrugRef XML-RPC server
     * @since 2026-02-26
     */
    public RxDrugRef(String url) {
        server_url = url;
    }

    /**
     * Returns the DrugRef server URL in use by this instance.
     *
     * @return String the configured DrugRef XML-RPC server URL, or null if not set
     * @since 2026-02-26
     */
    public String getDrugRefURL() {
        return server_url;
    }

    /**
     * Looks up a drug record by its Drug Identification Number (DIN).
     *
     * @param DIN     String the Drug Identification Number to look up
     * @param boolVal Boolean whether to include additional product details in the response
     * @return Hashtable&lt;String, Object&gt; drug data keyed by field name, or null if the result cannot verify the DIN
     * @throws Exception if the DrugRef service is unavailable, returns a non-zero fault, or answers with
     *         a malformed or ambiguous result
     * @since 2026-02-26
     */
    public Hashtable<String, Object> getDrugByDIN(String DIN, Boolean boolVal) throws Exception {
        Vector params = new Vector();
        params.addElement(DIN);
        params.addElement(boolVal);
        Object answer = callWebserviceLite("get_drug_by_DIN", params);
        // An unknown DIN is "not found", not a failure (#5006): DrugRef answers it with an empty
        // array, and a DrugRef that returned a Java null for it put an XML-RPC empty string on
        // the wire. Both mean "no product"; the caller then searches by name. Any other shape is
        // a broken answer and stays an error.
        if (answer == null || "".equals(answer)) {
            return null;
        }
        if (!(answer instanceof Vector<?> results)) {
            throw new IllegalStateException("DrugRef: unexpected get_drug_by_DIN answer (" + answer.getClass().getSimpleName() + ")");
        }
        if (results.isEmpty()) {
            return null;
        }
        if (results.size() != 1 || !(results.getFirst() instanceof Hashtable<?, ?> product)) {
            throw new IllegalStateException("DrugRef: expected a single product from get_drug_by_DIN");
        }
        // Older DrugRef catalogues can resolve a product row ID against the search table.
        if (DIN == null || DIN.isBlank() || !DIN.equals(product.get("regional_identifier"))) {
            logger.warn("DrugRef: product DIN could not be verified");
            return null;
        }
        return (Hashtable<String, Object>) product;
    }

    /**
     * Returns all matching ATC codes for a given drug name fragment.
     * Search is case-insensitive. Returns a list of {@code {'code': '...', 'text': '...'}} dicts,
     * or {@code [{'code':'0', 'text':'None found'}]} when no results match.
     *
     * @param drug String the drug name or partial name to search for
     * @return Vector of Hashtables each containing {@code code} and {@code text} entries,
     *         or null if the service is unavailable
     * @since 2026-02-26
     */
    public Vector atc(String drug) {
        Vector params = new Vector();
        params.addElement(drug);
        return (Vector) callWebservice("atc", params);
    }

    /**
     * Returns all ATC codes associated with a given Drug Identification Number.
     * Search is case-insensitive.
     *
     * @param din String the Drug Identification Number to resolve to ATC codes
     * @return Vector of ATC code strings, or null if the service is unavailable
     * @since 2026-02-26
     */
    public Vector atcFromDIN(String din) {
        Vector params = new Vector();
        params.addElement(din);
        return (Vector) callWebservice("get_atcs_by_din", params);
    }

    /**
     * Returns all matching ATC codes for a given brand name fragment.
     * Search is case-insensitive. Returns a list of {@code {'code': '...', 'text': '...'}} dicts,
     * or {@code [{'code':'0', 'text':'None found'}]} when no results match.
     *
     * @param drug String the brand name or partial brand name to search for
     * @return Vector of Hashtables each containing {@code code} and {@code text} entries,
     *         or null if the service is unavailable
     * @since 2026-02-26
     */
    public Vector atcFromBrand(String drug) {
        Vector params = new Vector();
        params.addElement(drug);
        return (Vector) callWebservice("atcFromBrand", params);
    }

    /**
     * Returns the English name of a drug matching the given ATC code prefix.
     * Returns a list of {@code {'code': '...', 'text': '...'}} dicts,
     * or {@code [{'code':'0', 'text':'None found'}]} when no results match.
     *
     * @param code String the ATC code or code prefix to look up
     * @return Vector of Hashtables each containing {@code code} and {@code text} entries,
     *         or null if the service is unavailable
     * @since 2026-02-26
     */
    public Vector atc2text(String code) {
        Vector params = new Vector();
        params.addElement(code);
        return (Vector) callWebservice("atc2text", params);
    }

    /**
     * Returns drug-drug interactions for the given list of ATC codes at the default
     * minimum significance level of 1.
     *
     * @param atclist Vector of String ATC codes representing the current drug regimen
     * @return Vector of interaction result Hashtables, or null if the service is unavailable
     * @since 2026-02-26
     */
    public Vector interaction(Vector atclist) {
        return interaction(atclist, 1);
    }

    /**
     * Returns drug-drug interactions for the given list of ATC codes above a minimum
     * significance threshold.
     *
     * @param atclist              Vector of String ATC codes representing the current drug regimen
     * @param minimum_significance int interactions with significance below this value are excluded
     * @return Vector of interaction result Hashtables, or null if the service is unavailable
     * @since 2026-02-26
     */
    public Vector interaction(Vector atclist, int minimum_significance) {
        Vector params = new Vector();
        params.addElement(atclist);
        params.addElement(Integer.valueOf(minimum_significance));
        return (Vector) callWebservice("interaction", params);
    }

    /**
     * Returns drug-drug interactions using regional drug identifiers instead of ATC codes.
     *
     * @param regionalIdentifierList List of String regional drug identifiers for the drug regimen
     * @param minimum_significance   int interactions with significance below this value are excluded
     * @return Vector of interaction result Hashtables, or null if the service is unavailable
     * @since 2026-02-26
     */
    public Vector interactionByRegionalIdentifier(List regionalIdentifierList, int minimum_significance) {
        Vector params = new Vector();
        params.addElement(new Vector(regionalIdentifierList));
        params.addElement(Integer.valueOf(minimum_significance));
        return (Vector) callWebservice("interaction_by_regional_identifier", params);
    }

    /**
     * Returns full drug record data for the given primary key.
     *
     * @param pKey    String the DrugRef primary key identifying the drug record
     * @param boolVal Boolean whether to include additional product details in the response
     * @return Hashtable of drug field names to values, or null if not found
     * @throws Exception if the DrugRef service is unavailable or returns a non-zero fault
     * @since 2026-02-26
     */
    public Hashtable getDrug(String pKey, Boolean boolVal) throws Exception {
        Vector params = new Vector();
        params.addElement(pKey);
        params.addElement(boolVal);
        Vector vec = (Vector) callWebserviceLite("get_drug", params);
        if (vec == null || vec.isEmpty()) {
            return null;
        }
        return (Hashtable) vec.get(0);
    }

    /**
     * Returns extended drug record data (version 2 API) for the given primary key.
     *
     * @param pKey    String the DrugRef primary key identifying the drug record
     * @param boolVal Boolean whether to include additional product details in the response
     * @return Hashtable of drug field names to values, or null if not found
     * @throws Exception if the DrugRef service is unavailable or returns a non-zero fault
     * @since 2026-02-26
     */
    public Hashtable getDrug2(String pKey, Boolean boolVal) throws Exception {
        Vector params = new Vector();
        params.addElement(pKey);
        params.addElement(boolVal);
        Vector vec = (Vector) callWebserviceLite("get_drug_2", params);
        if (vec == null || vec.isEmpty()) {
            return null;
        }
        return (Hashtable) vec.get(0);
    }

    /**
     * Returns the dosage form data for the given drug primary key.
     *
     * @param pKey String the DrugRef primary key identifying the drug record
     * @return Hashtable of form field names to values, or null if not found
     * @throws Exception if the DrugRef service is unavailable or returns a non-zero fault
     * @since 2026-02-26
     */
    public Hashtable getDrugForm(String pKey) throws Exception {
        Vector params = new Vector();
        params.addElement(pKey);
        Vector vec = (Vector) callWebserviceLite("get_form", params);
        if (vec == null || vec.isEmpty()) {
            return null;
        }
        return (Hashtable) vec.get(0);
    }

    /**
     * Submits a suggested alias (alternative name) for a drug to the DrugRef service.
     *
     * @param alias        String the suggested alias for the drug
     * @param aliasComment String a comment or rationale for the suggested alias
     * @param id           String the DrugRef identifier for the drug
     * @param name         String the drug name associated with the suggestion
     * @param provider     String the provider submitting the suggestion
     * @return Vector of response values from the DrugRef service
     * @throws Exception if the DrugRef service is unavailable or returns a non-zero fault
     * @since 2026-02-26
     */
    public Vector suggestAlias(String alias, String aliasComment, String id, String name, String provider) throws Exception {
        Vector params = new Vector();
        params.addElement(alias);
        params.addElement(aliasComment);
        params.addElement(id);
        params.addElement(name);
        params.addElement(provider);
        return (Vector) callWebserviceLite("suggestAlias", params);
    }

    /**
     * Returns the generic name record for the given drug primary key.
     *
     * @param pKey String the DrugRef primary key identifying the drug record
     * @return Hashtable of generic name field names to values, or null if not found
     * @throws Exception if the DrugRef service is unavailable or returns a non-zero fault
     * @since 2026-02-26
     */
    public Hashtable getGenericName(String pKey) throws Exception {
        Vector params = new Vector();
        params.addElement(pKey);
        Vector vec = (Vector) callWebserviceLite("get_generic_name", params);
        if (vec == null || vec.isEmpty()) {
            return null;
        }
        return (Hashtable) vec.get(0);
    }

    /**
     * Returns a list of ATC codes for the given drug name, with drug names stripped from results.
     * Calls the {@code atc} function on the DrugRef backend and returns only the codes.
     *
     * @param drug String the drug name or partial name to resolve to ATC codes
     * @return Vector of ATC code strings, or null if the service is unavailable
     * @since 2026-02-26
     */
    public Vector drug2atclist(String drug) {
        Vector params = new Vector();
        params.addElement(drug);
        return (Vector) callWebservice("drug2atclist", params);
    }

    /**
     * Returns a list of ATC codes for a list of drug names.
     *
     * @param druglist Vector of String drug names to resolve to ATC codes
     * @return Vector of ATC code strings, or null if the service is unavailable
     * @since 2026-02-26
     */
    public Vector druglist2atclist(Vector druglist) {
        Vector params = new Vector();
        params.addElement(druglist);
        return (Vector) callWebservice("druglist2atclist", params);
    }

    /**
     * Returns drug-drug interactions for a list of drug names above a minimum significance threshold.
     *
     * @param druglist             Vector of String drug names representing the current drug regimen
     * @param minimum_significance int interactions with significance below this value are excluded
     * @return Vector of interaction result Hashtables, or null if the service is unavailable
     * @since 2026-02-26
     */
    public Vector interaction_by_drugnames(Vector druglist, int minimum_significance) {
        Vector params = new Vector();
        params.addElement(druglist);
        params.addElement(Integer.valueOf(minimum_significance));
        return (Vector) callWebservice("interaction_by_drugnames", params);
    }

    /**
     * Returns all matching drug search elements (names, IDs, categories) for the given
     * search string. Search is case-insensitive.
     *
     * @param searchStr String the drug name or partial name to search for
     * @return Vector of search result Hashtables, each containing name, id, and category fields
     * @throws Exception if the DrugRef service is unavailable or returns a non-zero fault
     * @since 2026-02-26
     */
    public Vector list_drug_element(String searchStr) throws Exception {
        Vector params = new Vector();
        params.addElement(searchStr);
        return (Vector) callWebserviceLite("list_search_element", params);
    }

    /**
     * Verifies connectivity to the drug reference service and retrieves system metadata.
     *
     * <p>Performs a health check by calling multiple web service endpoints to gather
     * information about the connected drug database system. Retrieves the last database update
     * timestamp, identifies the drug database type, and obtains the current database version.</p>
     *
     * @return Map&lt;String, String&gt; containing drug reference metadata with the following keys:
     *         {@code "lastUpdate"} — ISO timestamp of the most recent database update,
     *         {@code "drugDatabase"} — identifier of the drug database system in use,
     *         {@code "version"} — version number of the drug reference database
     * @throws Exception if the drug reference service is unavailable or any web service call fails
     * @since 2026-01-21
     */
    public Map<String, String> verify() throws Exception {
        Vector params = new Vector();
        String lastUpdateTime = (String) callWebserviceLite("getLastUpdateTime", params, null, VERIFY_TIMEOUT);
        Object identifyResult = callWebserviceLite("identify", params, null, VERIFY_TIMEOUT);
        if (identifyResult == null) {
            throw new Exception("DrugRef: 'identify' returned no result");
        }
        String drugDatabase = identifyResult.toString();
        Object versionResult = callWebserviceLite("version", params, null, VERIFY_TIMEOUT);
        if (versionResult == null) {
            throw new Exception("DrugRef: 'version' returned no result");
        }
        String version = versionResult.toString();
        Map<String, String> verify = new HashMap<>();
        verify.put("lastUpdate", lastUpdateTime);
        verify.put("drugDatabase", drugDatabase);
        verify.put("version", version);
        return verify;
    }

    /**
     * Triggers a database update on the DrugRef server and returns the result message.
     *
     * @return String the server's response message describing the update result
     * @throws Exception if the DrugRef service is unavailable or returns a non-zero fault
     * @since 2026-02-26
     */
    public String updateDB() throws Exception {
        Vector params = new Vector();
        return (String) callWebserviceLite("updateDB", params);
    }

    /**
     * Returns the timestamp of the most recent drug database update on the DrugRef server.
     *
     * @return String ISO timestamp of the last database update
     * @throws Exception if the DrugRef service is unavailable or returns a non-zero fault
     * @since 2026-02-26
     */
    public String getLastUpdateTime() throws Exception {
        Vector params = new Vector();
        return (String) callWebserviceLite("getLastUpdateTime", params);
    }

    /**
     * Returns the outcome of the most recent {@link #updateDB()} attempt on the DrugRef server.
     *
     * <p>{@link #getLastUpdateTime()} answers only a date or the literal {@code "updating"}; it
     * cannot say that an update failed, or why. DrugRef's {@code getUpdateStatus} can. The map
     * carries {@code state} ({@code IDLE}, {@code RUNNING}, {@code SUCCEEDED}, {@code FAILED}),
     * {@code step}, {@code message}, {@code startedAt}, {@code finishedAt} and {@code lastUpdate},
     * every value a String, empty when the server did not supply one. Those keys are always
     * present: this method seeds them before overlaying the struct, so a caller never has to
     * tell "the server sent nothing" apart from "the server sent an empty value". Any further
     * key the server sends is passed through.</p>
     *
     * @return Map&lt;String, String&gt; of the status struct, never missing a documented key
     * @throws Exception if the DrugRef service is unavailable, predates {@code getUpdateStatus}
     *                   (an XML-RPC fault), or answers with something other than a struct
     * @since 2026-09-05
     */
    public Map<String, String> getUpdateStatus() throws Exception {
        Vector params = new Vector();
        Object result = callWebserviceLite("getUpdateStatus", params);
        if (!(result instanceof Map<?, ?> struct)) {
            throw new Exception("DrugRef: 'getUpdateStatus' returned no struct");
        }
        return normalizeStatusStruct(struct);
    }

    /**
     * The status a caller should report when DrugRef cannot be reached at all: {@code state} of
     * {@code UNAVAILABLE}, and every other documented key present and empty.
     *
     * <p>Exists so the outage payload is built from the same contract as a real answer instead of
     * being hand-assembled at the call site. A client that meets the full set of keys on the
     * success path and a bare {@code state} on the outage path has to cope with a shape change on
     * exactly the path where it has least information to work with.</p>
     *
     * @return a mutable map carrying every key of {@link #getUpdateStatus()}
     * @since 2026-09-06
     */
    public static Map<String, String> unavailableStatus() {
        return normalizeStatusStruct(Map.of("state", "UNAVAILABLE"));
    }

    /** The keys {@link #getUpdateStatus()} guarantees, whatever the DrugRef build answers with. */
    static final String[] STATUS_KEYS =
            {"state", "step", "message", "startedAt", "finishedAt", "lastUpdate"};

    /**
     * Applies {@link #getUpdateStatus()}'s contract to a raw XML-RPC struct: the documented keys
     * are seeded to empty first, so an answer that omits one still yields a String rather than a
     * gap, and any extra key the server sends is carried through.
     *
     * <p>Seeded, not merely null-normalized. The current DrugRef sends all six, but this is a
     * relay across a version boundary — the pin can move — and an omitted key left the relayed
     * JSON without it, reaching the admin page as {@code undefined} instead of the empty string
     * the contract promises.
     *
     * <p>Package-private and separated from the call itself so the contract is testable without
     * a DrugRef server and without widening the network method.
     */
    static Map<String, String> normalizeStatusStruct(Map<?, ?> struct) {
        Map<String, String> status = new HashMap<>();
        for (String key : STATUS_KEYS) {
            status.put(key, "");
        }
        for (Map.Entry<?, ?> entry : struct.entrySet()) {
            status.put(String.valueOf(entry.getKey()),
                    entry.getValue() == null ? "" : String.valueOf(entry.getValue()));
        }
        return status;
    }

    /**
     * Returns all matching drug search elements using the version 2 search API.
     * Search is case-insensitive.
     *
     * @param searchStr String the drug name or partial name to search for
     * @return Vector of search result Hashtables, each containing name, id, and category fields
     * @throws Exception if the DrugRef service is unavailable or returns a non-zero fault
     * @since 2026-02-26
     */
    public Vector list_drug_element2(String searchStr) throws Exception {
        Vector params = new Vector();
        params.addElement(searchStr);
        return (Vector) callWebserviceLite("list_search_element2", params);
    }

    /**
     * Returns all matching drug search elements using the version 3 search API.
     * Supports an optional right-wildcard-only mode for prefix-only matching.
     *
     * @param searchStr         String the drug name or partial name to search for
     * @param rightWildcardOnly boolean if true, only right-side wildcard matching is applied
     *                          (prefix search); if false, both-side wildcard matching is used
     * @return Vector of search result Hashtables, each containing name, id, and category fields
     * @throws Exception if the DrugRef service is unavailable or returns a non-zero fault
     * @since 2026-02-26
     */
    public Vector list_drug_element3(String searchStr, boolean rightWildcardOnly) throws Exception {
        Vector vec = (Vector) searchElements(searchStr, rightWildcardOnly, null);
        return vec == null ? new Vector<>() : vec;
    }

    /**
     * Searches the live catalogue for autocomplete. An explicit no-result fault uses the same
     * placeholder as DrugRef's successful no-match response. A missing result remains null.
     *
     * @param searchStr the search term
     * @param rightWildcardOnly whether to match only the beginning of each name
     * @return catalogue rows, including a single no-match row, or null for a missing response
     * @throws Exception if the remote call fails
     */
    public List<?> searchDrugSuggestions(String searchStr, boolean rightWildcardOnly) throws Exception {
        return (List<?>) searchElements(searchStr, rightWildcardOnly, NO_MATCH_SUGGESTION);
    }

    private Object searchElements(String searchStr, boolean rightWildcardOnly, Object noResult) throws Exception {
        Vector<String> params = new Vector<>();
        params.add(searchStr);
        String method = rightWildcardOnly ? "list_search_element3_right" : "list_search_element3";
        return callWebserviceLite(method, params, noResult);
    }

    /**
     * Returns all matching drug search elements filtered by route of administration.
     * Search is case-insensitive.
     *
     * @param searchStr   String the drug name or partial name to search for
     * @param searchRoute String the route of administration to filter results by (e.g., "oral")
     * @return Vector of search result Hashtables, each containing name, id, and category fields
     * @throws Exception if the DrugRef service is unavailable or returns a non-zero fault
     * @since 2026-02-26
     */
    public Vector list_drug_element_route(String searchStr, String searchRoute) throws Exception {
        Vector params = new Vector();
        params.addElement(searchStr);
        params.addElement(searchRoute);
        return (Vector) callWebserviceLite("list_search_element_route", params);
    }

    /**
     * Returns all brand name products associated with the given DrugRef element ID.
     *
     * @param drugRefId String the DrugRef element identifier
     * @return Vector of brand product Hashtables, each containing name and product details
     * @throws Exception if the DrugRef service is unavailable or returns a non-zero fault
     * @since 2026-02-26
     */
    public Vector list_brands_from_element(String drugRefId) throws Exception {
        Vector params = new Vector();
        params.addElement(drugRefId);
        return (Vector) callWebserviceLite("list_brands_from_element", params);
    }

    /**
     * Returns the drug information page data for the given DrugRef ID.
     *
     * @param drugRefId String the DrugRef identifier for the drug
     * @return Vector of drug information page entries, or null if the service is unavailable
     * @since 2026-02-26
     */
    public Vector getDrugInfoPage(String drugRefId) {
        Vector params = new Vector();
        params.addElement(drugRefId);
        return (Vector) callWebservice("getDrugInfoPage", params);
    }

    /**
     * Returns all matching drug search elements filtered by the given category list,
     * using both-side wildcard matching.
     *
     * @param searchStr String the drug name or partial name to search for
     * @param catVec    Vector of Integer category codes to restrict results to
     * @return Vector of search result Hashtables, or null if the service is unavailable
     * @since 2026-02-26
     */
    public Vector list_search_element_select_categories(String searchStr, Vector catVec) {
        return list_search_element_select_categories(searchStr, catVec, false);
    }

    /**
     * Returns all matching drug search elements filtered by the given category list,
     * with optional right-wildcard-only matching mode.
     *
     * @param searchStr         String the drug name or partial name to search for
     * @param catVec            Vector of Integer category codes to restrict results to
     * @param wildcardRightOnly boolean if true, only right-side wildcard matching is applied;
     *                          if false, both-side wildcard matching is used
     * @return Vector of search result Hashtables, or null if the service is unavailable
     * @since 2026-02-26
     */
    public Vector list_search_element_select_categories(String searchStr, Vector catVec, boolean wildcardRightOnly) {
        Vector params = new Vector();
        params.addElement(searchStr);
        params.addElement(catVec);
        String method = wildcardRightOnly ? "list_search_element_select_categories_right"
                : "list_search_element_select_categories";
        Object result = callWebservice(method, params, new Vector<>());
        return result instanceof Vector<?> rows ? rows : null;
    }

    /**
     * Returns all drugs belonging to the given drug class categories.
     *
     * @param classVec Vector of drug class identifiers to look up
     * @return Vector of drug Hashtables for the specified classes, or null if unavailable
     * @since 2026-02-26
     */
    public Vector list_drug_class(Vector classVec) {
        Vector params = new Vector();
        params.addElement(classVec);
        Object result = callWebservice("list_drug_class", params, new Vector<>());
        return result instanceof Vector<?> rows ? rows : null;
    }

    /**
     * Returns all drugs sharing the same active ingredient as the given DrugRef ID.
     *
     * @param drugRefId String the DrugRef identifier for the reference drug
     * @return Vector of Hashtables for drugs with the same active ingredient, or null if unavailable
     * @since 2026-02-26
     */
    public Vector getAISameByDrugCode(String drugRefId) {
        Vector params = new Vector();
        params.addElement(drugRefId);
        return (Vector) callWebservice("getAISameByDrugCode", params);
    }

    /**
     * Returns the dosage form records associated with the given drug code.
     *
     * @param drugCode String the DrugRef drug code to look up forms for
     * @return Vector of form Hashtables, or null if the service is unavailable
     * @since 2026-02-26
     */
    public Vector getFormFromDrugCode(String drugCode) {
        Vector params = new Vector();
        params.addElement(drugCode);
        return (Vector) callWebservice("getFormFromDrugCode", params);
    }

    /**
     * Returns all distinct dosage forms available in the drug reference database.
     *
     * @return Vector of String form names, or null if the service is unavailable
     * @since 2026-02-26
     */
    public Vector getDistinctForms() {
        Vector params = new Vector();
        return (Vector) callWebservice("getDistinctForms", params);
    }

    /**
     * Returns the routes of administration associated with the given drug code.
     *
     * @param drugCode String the DrugRef drug code to look up routes for
     * @return Vector of route Hashtables, or null if the service is unavailable
     * @since 2026-02-26
     */
    public Vector getRouteFromDrugCode(String drugCode) {
        Vector params = new Vector();
        params.addElement(drugCode);
        return (Vector) callWebservice("getRouteFromDrugCode", params);
    }

    /**
     * Returns available strengths for the given drug code.
     *
     * @param drugCode String the DrugRef drug code to look up strengths for
     * @return Vector of strength Hashtables, or null if the service is unavailable
     * @since 2026-02-26
     */
    public Vector getStrengths(String drugCode) {
        Vector params = new Vector();
        params.addElement(drugCode);
        return (Vector) callWebservice("getStrengths", params);
    }

    /**
     * Returns product data for the given DrugRef ID.
     *
     * @param drugRefId String the DrugRef identifier for the drug product
     * @return Vector of product data Hashtables, or null if the service is unavailable
     * @since 2026-02-26
     */
    public Vector getProductData(String drugRefId) {
        Vector params = new Vector();
        params.addElement(drugRefId);
        return (Vector) callWebservice("getProductData", params);
    }

    /**
     * Returns the generic name string for the given DrugRef element ID.
     *
     * @param drugRefId String the DrugRef element identifier
     * @return String the generic name, or null if not found or service is unavailable
     * @since 2026-02-26
     */
    public String getGenericNamefromId(String drugRefId) {
        Vector params = new Vector();
        params.addElement(drugRefId);
        Vector vec = (Vector) callWebservice("getGenericNamefromId", params);
        if (vec == null || vec.isEmpty()) {
            return null;
        }
        return vec.get(0).toString();
    }

    /**
     * Calls the DrugRef XML-RPC service, swallowing all errors and returning null on failure.
     * Used by read-only query methods where returning null on failure is preferable to
     * propagating an exception (e.g., interaction checks, ATC lookups, drug form queries).
     *
     * @param procedureName String the XML-RPC method name to call on the DrugRef server
     * @param params        Vector of typed parameters to pass to the remote method
     * @return Object the deserialized response value, or null if any error occurs
     */
    private Object callWebservice(String procedureName, Vector params) {
        return callWebservice(procedureName, params, null);
    }

    // DrugRef also uses code zero for missing methods and unhandled server errors.
    // Only the two legacy no-match responses can stand in for a successful empty search.
    private static boolean isNoMatch(XmlRpcFaultException fault) {
        return fault.code == 0 && ("No result".equals(fault.getMessage()) || "None found".equals(fault.getMessage()));
    }

    /** Category and class searches distinguish an explicit no-match fault from an unavailable lookup. */
    private Object callWebservice(String procedureName, Vector params, Object noResult) {
        MiscUtils.getLogger().debug("#CALLDRUGREF-" + procedureName);
        Object object = null;
        try {
            SimpleXmlRpcClient server = new SimpleXmlRpcClient(server_url);
            object = server.execute(procedureName, params);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            logger.error("DrugRef: call interrupted for procedure '{}'", procedureName);
        } catch (XmlRpcFaultException exception) {
            if (noResult != null && isNoMatch(exception)) {
                return noResult;
            }
            logger.error("DrugRef: XML-RPC fault code={} calling '{}'", exception.code, procedureName);
        } catch (Exception exception) {
            logger.error("DrugRef: failed to call '{}'; failureType={}", procedureName, exception.getClass().getSimpleName());
        }
        return object;
    }

    /**
     * Calls the DrugRef XML-RPC service, propagating non-zero fault codes as exceptions.
     * A fault code of 0 returns null. Only an explicit no-match response can be
     * mapped to the caller's placeholder. Non-zero {@link XmlRpcFaultException} codes are
     * preserved in a sanitized fault; other errors report their class in a plain exception.
     * Raw messages and causes are intentionally not propagated: HTTP/client exceptions can
     * embed the configured URL, including userinfo or query credentials.
     *
     * @param procedureName String the XML-RPC method name to call on the DrugRef server
     * @param params        Vector of typed parameters to pass to the remote method
     * @return Object the deserialized response value, or null if fault code 0 is returned
     * @throws XmlRpcFaultException if the server returns a non-zero XML-RPC fault code
     * @throws Exception            if a network, parse, or timeout error occurs
     */
    private Object callWebserviceLite(String procedureName, Vector params) throws Exception {
        return callWebserviceLite(procedureName, params, null);
    }

    private Object callWebserviceLite(String procedureName, Vector params, Object noResult) throws Exception {
        return callWebserviceLite(procedureName, params, noResult, null);
    }

    private Object callWebserviceLite(String procedureName, Vector params, Object noResult, Duration timeout) throws Exception {
        try {
            SimpleXmlRpcClient server = new SimpleXmlRpcClient(server_url);
            return timeout == null ? server.execute(procedureName, params)
                    : server.execute(procedureName, params, timeout);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new Exception("DrugRef: call interrupted for procedure '" + procedureName + "'");
        } catch (XmlRpcFaultException exception) {
            if (exception.code == 0) {
                logger.warn("DrugRef: XML-RPC fault code=0 calling '{}'", procedureName);
                return isNoMatch(exception) ? noResult : null;
            }
            logger.error("DrugRef: XML-RPC fault code={} calling '{}'", exception.code, procedureName);
            throw new XmlRpcFaultException(exception.code,
                    "DrugRef: XML-RPC fault code=" + exception.code + " calling '" + procedureName + "'");
        } catch (Exception exception) {
            String failureType = exception.getClass().getSimpleName();
            logger.error("DrugRef: call failed for procedure '{}'; failureType={}", procedureName, failureType);
            throw new Exception("DrugRef: call failed for '" + procedureName + "' (" + failureType + ")");
        }
    }

    /**
     * Removes all null entries from the given Vector in-place.
     * Used to sanitize drug parameter lists before sending to the DrugRef service,
     * since XML-RPC arrays do not support null elements.
     *
     * @param v Vector to remove null entries from; no-op if null or already contains no nulls
     * @since 2026-02-26
     */
    public static void removeNullFromVector(Vector v) {
        while (v != null && v.contains(null)) {
            v.remove(null);
        }
    }

    /**
     * Returns drug-drug interactions for the given list of drugs using ATC-based lookup.
     * Null entries are removed from the input list before the service call. The response
     * may be a Vector of interaction records or a Hashtable keyed by interaction source
     * (e.g., "Holbrook Drug Interactions").
     *
     * <p>An empty answer (an empty list, or a struct naming no source) means DrugRef compared the
     * drugs and found nothing. Any other answer that carries no Holbrook list means nothing was
     * compared and is thrown rather than returned as an empty list, because callers show "no
     * interactions" for an empty list (issue #4506). That covers an answer that is neither a list
     * nor a struct, a struct with DrugRef's {@code Error} key (no interaction source registered),
     * and a source whose own lookup failed and answered with an error struct in place of its
     * list.</p>
     *
     * @param drugs Vector of drug identifiers (ATC codes or drug names) to check for interactions
     * @return Vector of interaction result Hashtables; empty Vector if no interactions found
     * @throws Exception if the DrugRef service is unavailable, returns a non-zero fault, or
     *                   answers without having checked the drugs
     * @since 2026-02-26
     */
    public Vector getInteractions(Vector drugs) throws Exception {
        removeNullFromVector(drugs);
        Vector params = new Vector();
        params.addElement("interactions_byATC");
        params.addElement(drugs);
        Vector vec = new Vector();
        Object obj = callWebserviceLite("fetch", params);
        if (obj instanceof Vector) {
            vec = (Vector) obj;
        } else if (obj instanceof Hashtable) {
            Hashtable<?, ?> sources = (Hashtable<?, ?>) obj;
            // Log only key names — not values, which may contain PHI (medication context).
            // Avoid calling .getClass() on values that may be null.
            if (logger.isDebugEnabled()) {
                logger.debug("DrugRef interaction sources returned: {}", sources.keySet());
            }
            if (sources.containsKey("Error")) {
                throw new Exception("DrugRef: 'interactions_byATC' is not available");
            }
            // Older DrugRef releases omit a source that found no matches. Current
            // releases return its empty list and distinguish input limits from outages.
            Object holbrook = sources.get("Holbrook Drug Interactions");
            if (holbrook instanceof Vector) {
                vec = (Vector) holbrook;
            } else if (holbrook instanceof Map<?, ?> error && "ATC_LIST_TOO_LARGE".equals(error.get("Code"))) {
                Object limit = error.get("MaxCodes");
                throw new InteractionLimitException(limit instanceof Integer max && max > 0 ? max : null);
            } else if (!sources.isEmpty()) {
                throw new Exception("DrugRef: 'interactions_byATC' returned no interaction list");
            }
        } else {
            throw new Exception("DrugRef: 'interactions_byATC' returned no result");
        }
        return vec;
    }

    /**
     * Returns allergy warning records for the given drug against the given allergy list.
     *
     * @param drugs     String the drug name or identifier to check for allergy warnings
     * @param allergies Vector of allergy identifiers (e.g., ATC codes or allergen names) to check against
     * @return Vector of allergy warning Hashtables, or null if the service is unavailable
     * @throws Exception if the DrugRef service is unavailable or returns a non-zero fault
     * @since 2026-02-26
     */
    public Vector getAlergyWarnings(String drugs, Vector allergies) throws Exception {
        Vector params = new Vector();
        params.addElement(drugs);
        params.addElement(allergies);
        return (Vector) callWebserviceLite("get_allergy_warnings", params);
    }

    /**
     * Returns allergy class records for the given list of allergen identifiers.
     *
     * @param allergies Vector of allergy identifiers to resolve to allergy classes
     * @return Vector of allergy class Hashtables, or null if the service is unavailable
     * @throws Exception if the DrugRef service is unavailable or returns a non-zero fault
     * @since 2026-02-26
     */
    public Vector getAllergyClasses(Vector allergies) throws Exception {
        Vector params = new Vector();
        params.addElement(allergies);
        return (Vector) callWebserviceLite("get_allergy_classes", params);
    }

    /**
     * Returns the inactive date record for the given Drug Identification Number.
     * An inactive date indicates when the drug was or will be withdrawn from the market.
     *
     * @param din String the Drug Identification Number to look up the inactive date for
     * @return Vector containing the inactive date record, or null if the service is unavailable
     * @throws Exception if the DrugRef service is unavailable or returns a non-zero fault
     * @since 2026-02-26
     */
    public Vector getInactiveDate(String din) throws Exception {
        Vector params = new Vector();
        params.addElement(din);
        return (Vector) callWebserviceLite("get_inactive_date", params);
    }
}
