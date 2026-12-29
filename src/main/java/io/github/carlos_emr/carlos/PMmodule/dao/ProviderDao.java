/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * <p>
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 * <p>
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications made by CARLOS Contributors in 2026: add exact bounded source-provider lookups.
 */

package io.github.carlos_emr.carlos.PMmodule.dao;

import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Map;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.provider.dto.ProviderSummaryDTO;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.model.security.SecProvider;

@SuppressWarnings("unchecked")
public interface ProviderDao {

    /** Snapshot-only schema check; includes the complete physical table but no private values. */
    io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto readCdsExportPublicProviderSchema();
    /** Counts only providers referenced through the selected patient categories. */
    long countCdsExportPublicProviders(int patient, java.util.Set<String> categories);
    /** Bounded binary text-key page; afterKey is the reader's reversible UTF-8 key, never a number. */
    java.util.List<io.github.carlos_emr.carlos.commn.dto.CdsExportProviderRowDto> findCdsExportPublicProvidersAfter(
            int patient, java.util.Set<String> categories, String afterKey, int limit);

    public static final String PR_TYPE_DOCTOR = "doctor";
    public static final String PR_TYPE_RESIDENT = "resident";

    public boolean providerExists(String providerNo);

    public Provider getProvider(String providerNo);

    public String getProviderName(String providerNo);

    public String getProviderNameLastFirst(String providerNo);

    public List<Provider> getProviders();

    public List<Provider> getProviders(String[] providers);

    public List<Provider> getProviderFromFirstLastName(String firstname, String lastname);

    public List<Provider> getProviderLikeFirstLastName(String firstname, String lastname);

    public List<Provider> getActiveProviderLikeFirstLastName(String firstname, String lastname);

    public List<SecProvider> getActiveProviders(Integer programId);

    public List<Provider> getActiveProviders(String facilityId, String programId);

    public List<Provider> getActiveProviders();

    public List<Provider> getActiveProviders(boolean filterOutSystemAndImportedProviders);

    public List<Provider> getActiveProvidersByRole(String role);

    public List<Provider> getDoctorsWithOhip();

    public List<Provider> getBillableProviders();

    public List<Provider> getBillableProvidersInBC(LoggedInInfo loggedInInfo);

    public List<Provider> getBillableProvidersInBC();

    public List<Provider> getProviders(boolean active);

    public List<Provider> getActiveProviders(String providerNo, Integer shelterId);

    public List<Provider> getActiveProvider(String providerNo);

    public List<Provider> search(String name);

    /**
     * Searches active providers with a nonblank {@code faxnumber} user property.
     *
     * <p>The {@code property} table has no unique key on (provider_no, name), and the existing
     * write paths update different rows when a provider has duplicates. A provider is therefore
     * offered only when every one of their {@code faxnumber} rows holds the same nonblank number
     * (compared by canonical base without extensions). A cleared or conflicting row excludes them, so a fax is never routed to
     * a number the provider removed or replaced. Each provider is returned once, so
     * {@code limit} counts providers rather than property rows.
     *
     * @param term case-insensitive literal substring matched against first or last name
     * @param limit maximum number of rows
     * @return rows of {@code [Provider, String faxNumber]}, ordered by last name, first name,
     *         then provider number
     */
    public List<Object[]> searchFaxRecipients(String term, int limit);

    public List<Provider> getProvidersByTypeWithNonEmptyOhipNo(String type);

    public List<Provider> getProvidersByType(String type);

    public List<Provider> getProvidersByTypePattern(String typePattern);

    public void updateProvider(Provider provider);

    public void saveProvider(Provider provider);

    /**
     * Every provider record with this licence number, active or not and of any college: a clinic may keep the
     * record of a departed provider, and different colleges give out the same digits.
     *
     * @param practitionerNo the licence number without a college prefix
     * @return the records ordered by provider number; empty when the number is blank or unknown
     */
    public List<Provider> getProvidersByPractitionerNo(String practitionerNo);

    /**
     * @return the only provider with this licence number, or the only active one of several; {@code null} when
     *         there is none or the number does not tell which provider is meant
     */
    public Provider getProviderByPractitionerNo(String practitionerNo);

    /** As {@link #getProviderByPractitionerNo(String)}, among the records with the given licence type. */
    public Provider getProviderByPractitionerNo(String practitionerNoType, String practitionerNo);

    /** As {@link #getProviderByPractitionerNo(String)}, among the records with one of the given licence types. */
    public Provider getProviderByPractitionerNo(String[] practitionerNoTypes, String practitionerNo);

    public List<String> getUniqueTeams();

    public List<Provider> getBillableProvidersOnTeam(Provider p);

    public List<Provider> getBillableProvidersByOHIPNo(String ohipNo);

    /** Bounded exact source-author candidates, including inactive historical providers; maximum two IDs. */
    List<String> findCdsProviderNosByOhip(String ohipNo);
    List<String> findCdsProviderNosByCpso(String cpsoNo);
    List<String> findCdsProviderNosByExactName(String firstName, String lastName);

    public List<Provider> getProvidersWithNonEmptyOhip(LoggedInInfo loggedInInfo);

    public List<Provider> getProvidersWithNonEmptyOhip();

    public List<Provider> getCurrentTeamProviders(String providerNo);

    public List<String> getActiveTeams();

    public List<String> getActiveTeamsViaSites(String providerNo);

    public List<Provider> getProviderByPatientId(Integer patientId);

    public List<Provider> getDoctorsWithNonEmptyCredentials();

    public List<Provider> getProvidersWithNonEmptyCredentials();

    public List<String> getProvidersInTeam(String teamName);

    public List<Object[]> getDistinctProviders();

    public List<String> getRecordsAddedAndUpdatedSinceTime(Date date);

    public List<Provider> searchProviderByNamesString(String searchString, int startIndex, int itemsToReturn);

    public List<Provider> search(String term, boolean active, int startIndex, int itemsToReturn);

    public List<String> getProviderNosWithAppointmentsOnDate(Date appointmentDate);

    public List<Provider> getProvidersByIds(List<String> providerNumbers);

    public Map<String, String> getProviderNamesByIdsAsMap(List<String> providerNumbers);

    // --- DTO projection methods ---

    /**
     * Returns all active providers as lightweight summary DTOs using JPQL constructor
     * expression projection. Fetches only name, specialty, status, and team fields,
     * ordered by last name.
     *
     * @return List of ProviderSummaryDTO for all active providers
     */
    public List<ProviderSummaryDTO> getActiveProviderSummaries();

    /**
     * Returns a single provider as a lightweight summary DTO, or null if the
     * provider number does not exist.
     *
     * @param providerNo String the provider number to look up
     * @return ProviderSummaryDTO the provider summary, or null if not found
     */
    public ProviderSummaryDTO getProviderSummary(String providerNo);

    /**
     * Returns provider summaries for the given provider numbers as a map keyed
     * by provider number. Useful for batch lookups to avoid N+1 queries.
     *
     * @param providerNumbers Collection of String provider numbers to look up (List or Set both accepted)
     * @return Map of providerNo to ProviderSummaryDTO
     */
    public Map<String, ProviderSummaryDTO> getProviderSummariesByIds(Collection<String> providerNumbers);
}
