/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * 
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.webserv.rest;

import java.util.ArrayList;
import java.util.List;
import java.util.Date;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;

import jakarta.ws.rs.core.Response;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.commn.model.ConsentType;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.OscarLogManager;
import io.github.carlos_emr.carlos.managers.PatientConsentManager;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.webserv.rest.to.AbstractSearchResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.RestResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.model.ConsentTypeTo1;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * REST service for consent-related operations using OAuth 1.0a authentication.
 * 
 * This service provides endpoints for managing consent types and patient consents.
 * It uses ScribeJava OAuth1 for authentication.
 *
 * <p><b>Authorization (#2798).</b> The {@code /ws/rs} and {@code /ws/services} interceptors only
 * establish who the caller is; every endpoint here also checks a security object before touching
 * the consent catalogue, and answers 403 when the check fails:</p>
 * <ul>
 *   <li>Reading consent types requires {@code _demographic} read. The catalogue is the vocabulary a
 *       user picks from when recording a patient's consent on the demographic record, so it follows
 *       the same right as the demographic add/edit screens that already list it.</li>
 *   <li>Creating a consent type requires {@code _admin} write, because it changes clinic-wide
 *       configuration. {@code PatientConsentManager.addConsentType} enforces the same right as a
 *       second line of defence for non-REST callers.</li>
 * </ul>
 */
@Component("ConsentService")
@Path("/consentService/")
@Produces("application/xml")
@Consumes(MediaType.APPLICATION_JSON)
public class ConsentService extends AbstractServiceImpl {

    private static final Logger logger = MiscUtils.getLogger();

    @Autowired
    ProviderDao providerDao;

    @Autowired
    ProviderManager2 providerManager;

    @Autowired
    OscarLogManager oscarLogManager;

    @Autowired
    DemographicManager demographicManager;

    @Autowired
    PatientConsentManager patientConsentManager;

    @Autowired
    SecurityInfoManager securityInfoManager;

    /** Security object for reading the consent-type catalogue; see the class Javadoc. */
    static final String CONSENT_TYPE_READ_OBJECT = "_demographic";

    /** Security object for adding to the consent-type catalogue (clinic configuration). */
    static final String CONSENT_TYPE_WRITE_OBJECT = "_admin";

    public ConsentService() {
    }

    /**
     * Fails closed with HTTP 403 unless the caller holds {@code privilege} on {@code objectName}.
     * Runs before any lookup or logging so a denied caller learns nothing about the catalogue.
     *
     * @throws ForbiddenException when the privilege is missing
     */
    private void requirePrivilege(String objectName, String privilege) {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), objectName, privilege, null)) {
            throw new ForbiddenException("missing required sec object (" + objectName + ")");
        }
    }

    /**
     * Retrieves all active consent types.
     * 
     * @return AbstractSearchResponse containing list of active consent types
     */
    @GET
    @Path("/consentTypes")
    @Produces("application/json")
    public AbstractSearchResponse<ConsentTypeTo1> getActiveConsentTypes() {
        requirePrivilege(CONSENT_TYPE_READ_OBJECT, SecurityInfoManager.READ);
        try {
            logger.debug("Retrieving active consent types");

            List<ConsentType> consents = patientConsentManager.getActiveConsentTypes();
            List<ConsentTypeTo1> consentTypes = new ArrayList<ConsentTypeTo1>();

            for (ConsentType consent : consents) {
                ConsentTypeTo1 consentTypeTo1 = new ConsentTypeTo1();
                consentTypeTo1.setActive(consent.isActive() && !consent.isRetiredProviderFilter());
                consentTypeTo1.setDescription(consent.getDescription());
                consentTypeTo1.setId(consent.getId());
                consentTypeTo1.setName(consent.getName());
                consentTypeTo1.setProviderNo(consent.getProviderNo());
                consentTypeTo1.setRemoteEnabled(consent.isRemoteEnabled());
                consentTypeTo1.setType(consent.getType());
                consentTypes.add(consentTypeTo1);
            }

            AbstractSearchResponse<ConsentTypeTo1> response = new AbstractSearchResponse<ConsentTypeTo1>();
            response.setContent(consentTypes);
            response.setTimestamp(new Date());
            response.setTotal(consentTypes.size());

            logger.info("Successfully retrieved {} consent types", consentTypes.size());
            return response;
            
        } catch (jakarta.ws.rs.WebApplicationException e) {
            throw e;
        } catch (Exception e) {
            logger.error("Error retrieving consent types: {}", e.getMessage(), e);
            throw new jakarta.ws.rs.WebApplicationException(jakarta.ws.rs.core.Response.Status.INTERNAL_SERVER_ERROR);
        }
    }

    /**
     * Retrieves a specific consent type by ID.
     * 
     * @param id The consent type ID
     * @return ConsentTypeTo1 object
     */
    @GET
    @Path("/consentType/{id}")
    @Produces("application/json")
    public ConsentTypeTo1 getConsentType(@PathParam("id") Integer id) {
        requirePrivilege(CONSENT_TYPE_READ_OBJECT, SecurityInfoManager.READ);
        try {
            logger.debug("Retrieving consent type {}", id);

            ConsentType consent = patientConsentManager.getConsentTypeByConsentTypeId(id);
            if (consent == null) {
                logger.warn("Consent type not found: {}", id);
                throw new jakarta.ws.rs.WebApplicationException(jakarta.ws.rs.core.Response.Status.NOT_FOUND);
            }

            ConsentTypeTo1 consentTypeTo1 = new ConsentTypeTo1();
            consentTypeTo1.setActive(consent.isActive() && !consent.isRetiredProviderFilter());
            consentTypeTo1.setDescription(consent.getDescription());
            consentTypeTo1.setId(consent.getId());
            consentTypeTo1.setName(consent.getName());
            consentTypeTo1.setProviderNo(consent.getProviderNo());
            consentTypeTo1.setRemoteEnabled(consent.isRemoteEnabled());
            consentTypeTo1.setType(consent.getType());

            logger.info("Successfully retrieved consent type: {}", id);
            return consentTypeTo1;
            
        } catch (jakarta.ws.rs.WebApplicationException e) {
            throw e;
        } catch (Exception e) {
            logger.error("Error retrieving consent type {}: {}", id, e.getMessage(), e);
            throw new jakarta.ws.rs.WebApplicationException(jakarta.ws.rs.core.Response.Status.INTERNAL_SERVER_ERROR);
        }
    }


    /**
     * Adds a new consent type.
     * 
     * @param consentType The consent type to add
     * @return RestResponse indicating success or failure
     */
    @POST
    @Path("/consentType")
    @Produces("application/json")
    @Consumes("application/json")
    public RestResponse<String> addConsentType(ConsentTypeTo1 consentType) {
        requirePrivilege(CONSENT_TYPE_WRITE_OBJECT, SecurityInfoManager.WRITE);
        try {
            logger.debug("Adding consent type");

            if (consentType == null) {
                logger.warn("Consent type data is null");
                throw new jakarta.ws.rs.WebApplicationException(
                    Response.Status.BAD_REQUEST);
            }

            ConsentType ct = new ConsentType();
            ct.setActive(true);
            ct.setDescription(consentType.getDescription());
            ct.setName(consentType.getName());
            ct.setProviderNo(consentType.getProviderNo());
            ct.setRemoteEnabled(consentType.isRemoteEnabled());
            ct.setType(consentType.getType());

            if (ct.isRetiredProviderFilter()) {
                throw new jakarta.ws.rs.BadRequestException("Provider-specific consent filters are retired");
            }
            patientConsentManager.addConsentType(getLoggedInInfo(), ct);

            logger.info("Successfully added consent type: {}", consentType.getName());
            return RestResponse.successResponse("Consent type added successfully.");

        } catch (jakarta.ws.rs.WebApplicationException e) {
            // propagate JAX-RS errors (e.g. 400 Bad Request)
            throw e;
        } catch (SecurityException e) {
            // A permission denial is not a server error: answer 403 and keep it out of the error log.
            logger.warn("Consent type add denied: {}", e.getMessage());
            throw new jakarta.ws.rs.WebApplicationException(Response.status(Response.Status.FORBIDDEN).build());
        } catch (Exception e) {
            // log full stack trace internally
            logger.error("Error adding consent type {}", consentType, e);
            // return a generic message to the client
            return RestResponse.errorResponse(
                "An error occurred while processing your request.");
        }
    }


}
