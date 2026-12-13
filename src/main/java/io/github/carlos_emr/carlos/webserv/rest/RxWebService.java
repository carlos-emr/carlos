/**
 * Copyright (c) 2013-2015. Department of Computer Science, University of Victoria. All Rights Reserved.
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
 * Department of Computer Science
 * LeadLab
 * University of Victoria
 * Victoria, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.webserv.rest;

import static io.github.carlos_emr.carlos.managers.PrescriptionWriteException.RENEWAL_END_DATE_PROMPT;

import com.google.common.base.Ascii;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportedDispenseUnitResolver;
import io.github.carlos_emr.carlos.webserv.rest.to.*;
import org.apache.commons.io.IOUtils;
import org.apache.logging.log4j.Logger;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionJavaScript;
import io.github.carlos_emr.carlos.commn.exception.AccessDeniedException;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.Favorite;
import io.github.carlos_emr.carlos.commn.model.Prescription;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.PrescriptionManager;
import io.github.carlos_emr.carlos.managers.RxManager;
import io.github.carlos_emr.carlos.managers.RxManagerImpl;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter;
import io.github.carlos_emr.carlos.prescription.util.RxUtil;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.webserv.rest.conversion.ConversionException;
import io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverter;
import io.github.carlos_emr.carlos.webserv.rest.conversion.FavoriteConverter;
import io.github.carlos_emr.carlos.webserv.rest.conversion.PrescriptionConverter;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DrugTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.MedicationDetails;
import io.github.carlos_emr.carlos.webserv.rest.to.model.FavoriteTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.PrescriptionTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.PrintPointTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.PrintRxTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.RxStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.log.LogAction;

import javax.imageio.ImageIO;
import javax.naming.OperationNotSupportedException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.Status;
import jakarta.ws.rs.core.StreamingOutput;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@Path("/rx")
@Component("rxWebService")
@Produces("application/xml")
@Consumes(MediaType.APPLICATION_JSON)
public class RxWebService extends AbstractServiceImpl {

    private static Logger logger = MiscUtils.getLogger();

    @Autowired
    protected SecurityInfoManager securityInfoManager;

    protected io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService legacyProjection;

    /** Keeps the framework's public no-argument endpoint lifecycle and requires its projection guard. */
    @Autowired
    public void setCdsLegacyProjectionService(io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService service) {
        this.legacyProjection = java.util.Objects.requireNonNull(service);
    }

    @Autowired
    protected RxManager rxManager;

    @Autowired
    protected DrugConverter drugConverter;

    @Autowired
    protected PrescriptionConverter prescriptionConverter;

    @Autowired
    protected FavoriteConverter favoriteConverter;

    @Autowired
    protected DemographicManager demographicManager;

    @Autowired
    protected PrescriptionManager prescriptionManager;

    /** Query opt-in keeps legacy XML and JSON response shapes unchanged. Clients echo the
     * returned rowVersion on edits; omitting it retains the legacy write contract. */
    private boolean includeRowVersion() {
        // Resolve each request from CXF's current message. A singleton service's injected
        // servlet-request field is not a reliable source of per-request query parameters.
        var message = org.apache.cxf.phase.PhaseInterceptorChain.getCurrentMessage();
        if (message == null) return false;
        String value = new org.apache.cxf.jaxrs.impl.UriInfoImpl(message).getQueryParameters().getFirst("includeRowVersion");
        return validateVersionPreference(value);
    }

    private static boolean validateVersionPreference(String value) {
        includeMedicationDetails();
        return validateBooleanPreference("includeRowVersion", value);
    }

    static boolean includeMedicationDetails() {
        var message = org.apache.cxf.phase.PhaseInterceptorChain.getCurrentMessage();
        if (message == null) return false;
        String value = new org.apache.cxf.jaxrs.impl.UriInfoImpl(message)
                .getQueryParameters().getFirst("includeMedicationDetails");
        return validateBooleanPreference("includeMedicationDetails", value);
    }

    private static boolean validateBooleanPreference(String parameter, String value) {
        if (value != null && !value.matches("(?i:true|false)")) {
            throw new jakarta.ws.rs.BadRequestException(parameter + " must be true or false");
        }
        return Boolean.parseBoolean(value);
    }

    private static MedicationDetails medicationDetails(Drug drug, CdsImportedDispenseUnitResolver.State state) {
        var details = MedicationDetails.read(drug.getQuantity(), state.effectiveUnit(drug), drug.getDosage(), drug.getMedicationComponents());
        if (drug.getCdsCurrentness() != null) {
            details.recordImportContext(drug.getCdsCurrentness(), drug.getCdsDoseText(),
                    state == CdsImportedDispenseUnitResolver.State.UNCONFIRMED || !"CURRENT".equals(drug.getCdsCurrentness())
                            || io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsMedicationDose.parse(drug.getCdsDoseText()).isEmpty()
                            || !Boolean.FALSE.equals(drug.getCdsProjectionIncomplete())
                            || drug.getNoSubs() == null || !Boolean.FALSE.equals(drug.getNonAuthoritative()));
        } else if (state != CdsImportedDispenseUnitResolver.State.CONFIRMED) {
            details.recordImportContext(null, null, true);
        }
        return details;
    }

    private CdsImportedDispenseUnitResolver resolveDispenseUnits(LoggedInInfo info, List<Drug> orders) {
        return CdsImportedDispenseUnitResolver.resolveWithHistory(orders, patient -> rxManager.getDrugs(info, patient, RxStatus.ALL));
    }

    private DrugTo1 transferDrug(LoggedInInfo info, Drug drug) {
        boolean details = includeMedicationDetails();
        var state = details ? resolveDispenseUnits(info, List.of(drug)).state(drug)
                : CdsImportedDispenseUnitResolver.State.CONFIRMED;
        return transferDrug(info, drug, state, details);
    }

    private DrugTo1 transferDrug(LoggedInInfo info, Drug drug, CdsImportedDispenseUnitResolver.State state, boolean details) {
        DrugTo1 result = details && drug.getCdsCurrentness() != null
                ? drugConverter.getImportedMedication(drug) : drugConverter.getAsTransferObject(info, drug);
        if (includeRowVersion()) result.setRowVersion(drug.getRowVersion());
        if (details) includeMedicationDetails(result, drug, state);
        return result;
    }

    private static void includeMedicationDetails(DrugTo1 transfer, Drug drug, CdsImportedDispenseUnitResolver.State state) {
        transfer.setMedicationDetails(medicationDetails(drug, state));
        // Native rows, including OSCAR 19 transfers, can store either NULL or a recorded zero.
        // CDS projections already obtained their bounds from the recorded CDS dose.
        if (drug.getCdsCurrentness() == null) {
            transfer.setTakeMin(drug.recordedTakeMin());
            transfer.setTakeMax(drug.recordedTakeMax());
        }
    }

    private List<DrugTo1> transferDrugs(LoggedInInfo info, List<Drug> drugs, boolean includesEntireChart) {
        boolean details = includeMedicationDetails();
        var dispensing = details ? CdsImportedDispenseUnitResolver.resolveWithHistory(drugs,
                patient -> includesEntireChart ? drugs : rxManager.getDrugs(info, patient, RxStatus.ALL)) : null;
        if (details && drugs.stream().anyMatch(drug -> drug.getCdsCurrentness() != null)) {
            return drugs.stream().map(drug -> transferDrug(info, drug, dispensing.state(drug), true)).toList();
        }
        List<DrugTo1> result = drugConverter.getAllAsTransferObjects(info, drugs);
        boolean versions = includeRowVersion();
        if (versions || details) {
            for (int index = 0; index < drugs.size(); index++) {
                Drug drug = drugs.get(index);
                DrugTo1 transfer = result.get(index);
                if (versions) transfer.setRowVersion(drug.getRowVersion());
                if (details) includeMedicationDetails(transfer, drug, dispensing.state(drug));
            }
        }
        return result;
    }

    @GET
    @Path("/drugs")
    @Produces("application/json")
    public DrugSearchResponse routeDrugs(@QueryParam("demographicNo") int demographicNo, @QueryParam("includeRowVersion") String versionPreference)
            throws OperationNotSupportedException  {
        validateVersionPreference(versionPreference);
        return drugs(demographicNo);
    }

    public DrugSearchResponse drugs(@QueryParam("demographicNo") int demographicNo)
            throws OperationNotSupportedException {
        return drugs(demographicNo, null);

    }

    /**
     * Gets drugs for the demographic and filter based on their status.
     *
     * @param demographicNo the demographic identifier to look up drugs for.
     * @param status        the status to use to filter the results on {"", current, archived, }
     * @return a response containing a list of drugs that meet the status criteria.
     * @throws AccessDeniedException          if the current user does not have permission to access this data.
     * @throws OperationNotSupportedException if the requested status is unknown.
     */
    @GET
    @Path("/drugs{status}")
    @Produces("application/json")
    public DrugSearchResponse routeDrugs(@QueryParam("demographicNo") int demographicNo, @PathParam("status") String status, @QueryParam("includeRowVersion") String versionPreference)
            throws OperationNotSupportedException  {
        validateVersionPreference(versionPreference);
        return drugs(demographicNo, status);
    }

    public DrugSearchResponse drugs(@QueryParam("demographicNo") int demographicNo, @PathParam("status") String status)
            throws OperationNotSupportedException {

        String source = medicationListSource(demographicNo);

        DrugSearchResponse response = new DrugSearchResponse();

        List<Drug> drugList;

        if (status == null) {

            drugList = rxManager.getDrugs(getLoggedInInfo(), demographicNo, RxManager.ALL);

        } else if (status.equals(RxManager.CURRENT) || status.equals(RxManager.ARCHIVED)) {

            drugList = rxManager.getDrugs(getLoggedInInfo(), demographicNo, status);

        } else {

            // Throw an exception because we do not know what status they are requesting.
            throw new OperationNotSupportedException();

        }

        response.setCdsSourceFields(source);
        response.setContent(transferDrugs(getLoggedInInfo(), drugList, status == null));

        return response;
    }

    @GET
    @Path("rxStatus")
    @Produces(MediaType.APPLICATION_JSON)
    public Response getDocumentCategories() {
        return Response.status(Status.OK).entity(RxStatus.values()).build();
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @GET
    @Path("/drugs/{status}/{demographicNo}")
    @Produces(MediaType.APPLICATION_JSON)
    public DrugSearchResponse routeDrugs(@PathParam("status") String status, @PathParam("demographicNo") int demographicNo, @QueryParam("includeRowVersion") String versionPreference) {
        validateVersionPreference(versionPreference);
        return drugs(status, demographicNo);
    }

    public DrugSearchResponse drugs(@PathParam("status") String status, @PathParam("demographicNo") int demographicNo) {
        DrugSearchResponse drugResponse;

        switch (RxStatus.valueOf(status.trim().toUpperCase())) {
            case ALL:
                drugResponse = getAllDrugs(demographicNo);
                break;
            case ARCHIVED:
                drugResponse = getArchivedDrugs(demographicNo);
                break;
            case CURRENT:
                drugResponse = getCurrentDrugs(demographicNo);
                break;
            case LONGTERM:
                drugResponse = getLongtermDrugs(demographicNo);
                break;
            default:
                drugResponse = null;
                break;
        }

        return drugResponse;
    }

    @GET
    @Path("/drugs/all/{demographicNo}")
    @Produces(MediaType.APPLICATION_JSON)
    public DrugSearchResponse routeGetAllDrugs(@PathParam("demographicNo") int demographicNo, @QueryParam("includeRowVersion") String versionPreference) {
        validateVersionPreference(versionPreference);
        return getAllDrugs(demographicNo);
    }

    public DrugSearchResponse getAllDrugs(@PathParam("demographicNo") int demographicNo) {
        String source = medicationListSource(demographicNo);
        List<Drug> drugList = rxManager.getDrugs(getLoggedInInfo(), demographicNo, RxStatus.ALL);
        var response = new DrugSearchResponse(transferDrugs(getLoggedInInfo(), drugList, true));
        response.setCdsSourceFields(source);
        return response;
    }

    @GET
    @Path("/drugs/current/{demographicNo}")
    @Produces(MediaType.APPLICATION_JSON)
    public DrugSearchResponse routeGetCurrentDrugs(@PathParam("demographicNo") int demographicNo, @QueryParam("includeRowVersion") String versionPreference) {
        validateVersionPreference(versionPreference);
        return getCurrentDrugs(demographicNo);
    }

    public DrugSearchResponse getCurrentDrugs(@PathParam("demographicNo") int demographicNo) {
        String source = medicationListSource(demographicNo);
        List<Drug> drugList = rxManager.getDrugs(getLoggedInInfo(), demographicNo, RxStatus.CURRENT);
        var response = new DrugSearchResponse(transferDrugs(getLoggedInInfo(), drugList, false));
        response.setCdsSourceFields(source);
        return response;
    }

    @GET
    @Path("/drugs/longterm/{demographicNo}")
    @Produces(MediaType.APPLICATION_JSON)
    public DrugSearchResponse routeGetLongtermDrugs(@PathParam("demographicNo") int demographicNo, @QueryParam("includeRowVersion") String versionPreference) {
        validateVersionPreference(versionPreference);
        return getLongtermDrugs(demographicNo);
    }

    public DrugSearchResponse getLongtermDrugs(@PathParam("demographicNo") int demographicNo) {
        String source = medicationListSource(demographicNo);
        List<Drug> drugList = rxManager.getLongTermDrugs(getLoggedInInfo(), demographicNo);
        var response = new DrugSearchResponse(transferDrugs(getLoggedInInfo(), drugList, false));
        response.setCdsSourceFields(source);
        return response;
    }

    @GET
    @Path("/drugs/archived/{demographicNo}")
    @Produces(MediaType.APPLICATION_JSON)
    public DrugSearchResponse routeGetArchivedDrugs(@PathParam("demographicNo") int demographicNo, @QueryParam("includeRowVersion") String versionPreference) {
        validateVersionPreference(versionPreference);
        return getArchivedDrugs(demographicNo);
    }

    public DrugSearchResponse getArchivedDrugs(@PathParam("demographicNo") int demographicNo) {
        String source = medicationListSource(demographicNo);
        List<Drug> drugList = rxManager.getDrugs(getLoggedInInfo(), demographicNo, RxStatus.ARCHIVED);
        var response = new DrugSearchResponse(transferDrugs(getLoggedInInfo(), drugList, false));
        response.setCdsSourceFields(source);
        return response;
    }

    private String medicationListSource(int demographicNo) {
        requireMedicationReadAccess(demographicNo);
        if (includeMedicationDetails()) {
            return legacyProjection.hasMedicationSourceFields(demographicNo)
                    ? "/demographic/cdsSourceFields?demographicNo=" + demographicNo + "&category=MedicationsAndTreatments" : null;
        }
        legacyProjection.requireRestSupported(demographicNo, java.util.Set.of("MedicationsAndTreatments"));
        return null;
    }

    private void assertReadPrivilege(int demographicNo) {
        requireMedicationReadAccess(demographicNo);
        legacyProjection.requireRestSupported(demographicNo, java.util.Set.of("MedicationsAndTreatments"));
    }

    private void requireMedicationReadAccess(int demographicNo) {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), "_rx", "r", demographicNo)
                || !securityInfoManager.isAllowedAccessToPatientRecord(getLoggedInInfo(), demographicNo)) {
            throw new AccessDeniedException("_rx", "r", demographicNo);
        }
    }

    /**
     * Adds a new drug to the drugs table.
     *
     * @param transferObject the drug information
     * @param demographicNo  the identifier for the demographic this drug is for.
     * @return a drug transfer object that reflects the new drug in the database.
     */
    @POST
    @Path("/new")
    @Produces({MediaType.APPLICATION_JSON, MediaType.APPLICATION_XML})
    @Consumes({MediaType.APPLICATION_JSON, MediaType.APPLICATION_XML})
    public DrugResponse routeAddDrug(DrugTo1 transferObject, @QueryParam("demographicNo") int demographicNo, @QueryParam("includeRowVersion") String versionPreference) {
        validateVersionPreference(versionPreference);
        return addDrug(transferObject, demographicNo);
    }

    public DrugResponse addDrug(DrugTo1 transferObject, @QueryParam("demographicNo") int demographicNo) {

        LoggedInInfo info = getLoggedInInfo();

        // determine if the user has privileges to view this data.
        if (!securityInfoManager.hasPrivilege(info, "_rx", "w", demographicNo)
                || !securityInfoManager.isAllowedAccessToPatientRecord(info, demographicNo)) {
            throw new AccessDeniedException("_rx", "w", demographicNo);
        }

        DrugResponse resp = new DrugResponse();

        Drug d;
        Drug outgoingDrug;

        try {

            requireRequestPatient(transferObject, demographicNo);
            if (missingRenewalEndDate(transferObject)) return incompleteRenewalResponse();
            d = this.drugConverter.getAsDomainObject(info, transferObject);
            outgoingDrug = this.rxManager.addDrug(info, d);

            if (outgoingDrug != null) {

                resp.setSuccess(true);
                resp.setDrug(transferDrug(info, outgoingDrug));

            } else {

                resp.setMessage("Could not add the drug, request rejected.");
                resp.setSuccess(false);

            }

        } catch (ConversionException ce) {

            logger.error(ce);
            resp.setMessage("Could not convert provided JSON to Drug domain object, addDrug request rejected.");
            resp.setSuccess(false);

        } catch (RuntimeException failed) {
            requireNoWriteConflict(failed);
            if (failed instanceof jakarta.persistence.PersistenceException
                    || failed instanceof org.springframework.dao.DataAccessException
                    || failed instanceof org.springframework.transaction.TransactionException) {
                logger.error("Medication creation could not be confirmed ({})",
                        io.github.carlos_emr.carlos.utility.LogSafe.exceptionTrace(failed));
                resp.setSuccess(false);
                resp.setMessage("Could not confirm the medication save. Review the chart before retrying.");
                throw new jakarta.ws.rs.InternalServerErrorException(jakarta.ws.rs.core.Response.serverError().entity(resp).build());
            }
            throw failed;
        }

        return resp;

    }

    /**
     * Updates a drug in the database identified by the drugId to reflect
     * the data provided in the incoming transferObject. In the database this
     * has the effect of:
     * a) setting the drug with transferObject.drugId to archived;
     * b) making a new entry that contains data from the transferObject.
     * The replacement must supply both the archived and prn flags.
     *
     * @param transferObject the data to make the update based on.
     * @param demographicNo  the demographic this drug is for.
     * @return a response object containing a drug transfer object
     * that reflects updated version in the database.
     * @throws AccessDeniedException if the current user is not allowed to write
     *                               prescription information to this demographic.
     */
    @Path("/update")
    @POST
    @Produces({MediaType.APPLICATION_JSON, MediaType.APPLICATION_XML})
    @Consumes({MediaType.APPLICATION_JSON, MediaType.APPLICATION_XML})
    public DrugResponse routeUpdateDrug(DrugTo1 transferObject, @QueryParam("demographicNo") int demographicNo, @QueryParam("includeRowVersion") String versionPreference) {
        validateVersionPreference(versionPreference);
        return updateDrug(transferObject, demographicNo);
    }

    public DrugResponse updateDrug(DrugTo1 transferObject, @QueryParam("demographicNo") int demographicNo) {

        LoggedInInfo info = getLoggedInInfo();

        DrugResponse resp = new DrugResponse();

        // determine if the user has privileges to view this data.
        if (!securityInfoManager.hasPrivilege(info, "_rx", "w", demographicNo)
                || !securityInfoManager.isAllowedAccessToPatientRecord(info, demographicNo)) {
            throw new AccessDeniedException("_rx", "w", demographicNo);
        }

        List<String> missingFields = new ArrayList<>(2);
        if (transferObject == null || transferObject.isArchived() == null) {
            missingFields.add("archived");
        }
        if (transferObject == null || transferObject.isPrn() == null) {
            missingFields.add("prn");
        }
        if (!missingFields.isEmpty()) {
            resp.setMessage("Missing required boolean fields: " + String.join(", ", missingFields));
            throw new BadRequestException(Response.status(Status.BAD_REQUEST).entity(resp).build());
        }

        Drug incomingDrug;
        Drug outgoingDrug;

        try {

            requireRequestPatient(transferObject, demographicNo);
            if (missingRenewalEndDate(transferObject)) return incompleteRenewalResponse();
            incomingDrug = this.drugConverter.getAsDomainObject(info, transferObject);
            outgoingDrug = this.rxManager.updateDrug(info, incomingDrug);

            if (outgoingDrug != null) {

                resp.setSuccess(true);
                resp.setDrug(transferDrug(info, outgoingDrug));

            } else {

                resp.setSuccess(false);
                resp.setDrug(null);
                resp.setMessage("Unable to update drug, request to updateDrug() failed.");

            }

        } catch (io.github.carlos_emr.carlos.managers.PrescriptionWriteException failed) {
            requireNoWriteConflict(failed);
            resp.setSuccess(false);
            resp.setMessage(failed.getMessage());
        } catch (ConversionException ce) {
            logger.info("Failed to convert from transfer object to domain object: " + ce.getMessage());
            logger.error(ce);
            resp.setMessage("Could not convert provided JSON to Drug domain object, updateDrug request rejected.");
            resp.setDrug(null);
            resp.setSuccess(false);

        } catch (RuntimeException failed) {
            requireNoWriteConflict(failed);
            throw failed;
        }

        return resp;

    }

    /**
     * Marks a drug in the database as discontinued. Requires a reason for
     * discontinuing be provided.
     *
     * @param drugId        the id of the drug to discontinue
     * @param reason        the reason for discontinuing the drug, one of:
     *                      {"adverseReaction","allergy","discontinuedByAnotherPhysician",
     *                      "increasedRiskBenefitRatio", "newScientificEvidence", "noLongerNecessary"
     *                      "ineffectiveTreatment", "other", "cost", "drugInteraction",
     *                      "patientRequest", "unknown", "deleted", "simplifyingTreatment"}
     * @param demographicNo the demographic the drug is associated with.
     * @return a generic response indicating success or failure.
     */
    @Path("/discontinue")
    @POST
    @Produces({MediaType.APPLICATION_JSON, MediaType.APPLICATION_XML})
    public RestResponse<String> discontinueDrug(@QueryParam("drugId") int drugId,
                                               @QueryParam("reason") String reason,
                                               @QueryParam("demographicNo") int demographicNo
    ) {

        LoggedInInfo info = getLoggedInInfo();

        // Determine if the user has privileges to view this data.
        if (!securityInfoManager.hasPrivilege(info, "_rx", "w", demographicNo)
                || !securityInfoManager.isAllowedAccessToPatientRecord(info, demographicNo)) {
            throw new AccessDeniedException("_rx", "w", demographicNo);
        }

        try {
            if (rxManager.discontinue(info, drugId, demographicNo, reason)) {
                return RestResponse.successResponse("Successfully discontinued drug.");
            }
            return RestResponse.errorResponse("Failed to discontinue drug.");
        } catch (RuntimeException failed) {
            requireNoWriteConflict(failed);
            throw failed;
        }

    }

    private static void requireNoWriteConflict(RuntimeException failure) {
        if (io.github.carlos_emr.carlos.utility.DatabaseWriteConflict.isConflict(failure))
            throw new io.github.carlos_emr.carlos.managers.RxSourceVersionValidator.Conflict();
    }

    private static boolean missingRenewalEndDate(DrugTo1 transfer) {
        var details = transfer.getMedicationDetails();
        return transfer.getEndDate() == null && details != null && Boolean.TRUE.equals(details.getEndDateRequired());
    }

    private static DrugResponse incompleteRenewalResponse() {
        var response = new DrugResponse();
        response.setSuccess(false);
        response.setMessage(RENEWAL_END_DATE_PROMPT);
        return response;
    }

    private static void requireRequestPatient(DrugTo1 transfer, int patient) {
        if (transfer == null || patient <= 0 || transfer.getDemographicNo() != null && transfer.getDemographicNo() != patient) {
            throw new BadRequestException("Prescription patient does not match the request");
        }
        if (transfer.getDemographicNo() == null) transfer.setDemographicNo(patient);
    }

    @Path("/drug/{drugId}")
    @POST
    @Produces({MediaType.APPLICATION_JSON, MediaType.APPLICATION_XML})
    @Consumes({MediaType.APPLICATION_JSON, MediaType.APPLICATION_XML})
    public DrugResponse routeReprescribe(@PathParam("drugId") Integer drugId, @QueryParam("includeRowVersion") String versionPreference) {
        validateVersionPreference(versionPreference);
        return represcribe(drugId);
    }

    public DrugResponse represcribe(@PathParam("drugId") Integer drugId) {
        LoggedInInfo info = getLoggedInInfo();
        if (drugId == null || drugId <= 0) throw new BadRequestException();
        Drug drug;
        try {
            drug = rxManager.getDrug(info, drugId);
        } catch (RxManager.DrugNotFound missing) {
            throw new NotFoundException();
        }
        if (drug == null || drug.getDemographicId() == null) throw new NotFoundException();
        if (!securityInfoManager.hasPrivilege(info, "_rx", "w", drug.getDemographicId())
                || !securityInfoManager.isAllowedAccessToPatientRecord(info, drug.getDemographicId())) {
            throw new AccessDeniedException("_rx", "w", drug.getDemographicId());
        }
        if (drug.isArchived()) throw new io.github.carlos_emr.carlos.managers.RxSourceVersionValidator.Conflict();
        boolean includeDetails = includeMedicationDetails();
        if (drug.getCdsCurrentness() != null && !includeDetails) {
            throw new io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsMedicationCompatibilityException();
        }
        DrugResponse resp = new DrugResponse();
        Drug.requireOrderableDose(drug.getTakeMin(), drug.getTakeMax());
        var dispensing = resolveDispenseUnits(info, List.of(drug));
        var state = dispensing.state(drug);
        state.requireSafeRenewal();
        if (!includeDetails && state != CdsImportedDispenseUnitResolver.State.CONFIRMED) {
            throw new io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsMedicationCompatibilityException();
        }
        var prescriptionData = new RxPrescriptionData();
        RxPrescriptionData.Prescription sourceCard = null;
        DrugTo1 renewal;
        if (drug.getCdsCurrentness() != null) {
            sourceCard = prescriptionData.toPrescription(drug, drug.getDemographicId(), dispensing);
            sourceCard.requireSafeImportedRenewal();
            renewal = transferDrug(info, drug, state, true);
            renewal.setInstructions(io.github.carlos_emr.carlos.prescript.util.RxUtil.trimSpecial(sourceCard));
        } else {
            String effectiveUnit = state.effectiveUnit(drug);
            PrescriptionDispensingFooter.requireConsistentDispensing(drug.getSpecial(), drug.getQuantity(), effectiveUnit, drug.getRepeat());
            renewal = transferDrug(info, drug, state, includeDetails);
            renewal.setInstructions(io.github.carlos_emr.carlos.prescript.util.RxUtil.renewalDirections(drug, effectiveUnit));
        }
        if (includeDetails) {
            if (sourceCard == null) sourceCard = prescriptionData.toPrescription(drug, drug.getDemographicId(), dispensing);
            var draft = prescriptionData.newPrescription(info.getLoggedInProviderNo(), drug.getDemographicId(), sourceCard);
            renewal.setRxDate(draft.getRxDate());
            renewal.setWrittenDate(draft.getWrittenDate());
            if (drug.getCdsCurrentness() == null) {
                draft.calcEndDate();
                renewal.setEndDate(draft.getEndDate());
            } else {
                renewal.setEndDate(importedCourseEndDate(drug, draft.getRxDate()));
                if (renewal.getEndDate() == null) {
                    renewal.getMedicationDetails().requireEndDateSelection();
                    resp.setMessage(RENEWAL_END_DATE_PROMPT);
                }
            }
        }
        renewal.setProviderNo(info.getLoggedInProviderNo());
        renewal.setExternalProvider(null);
        resp.setSuccess(true);
        resp.setDrug(renewal);

        return resp;
    }

    /** Use only the recorded treatment course. An imported dispense quantity does not establish its duration. */
    private static Date importedCourseEndDate(Drug source, Date start) {
        if (source.getDuration() == null || source.getDurUnit() == null) return null;
        try {
            BigDecimal duration = new BigDecimal(source.getDuration().strip());
            if (duration.signum() <= 0) return null;
            int repeats = Math.max(0, Objects.requireNonNullElse(source.getRepeat(), 0));
            int refillDays = Objects.requireNonNullElse(source.getRefillDuration(), 0);
            // Without a separate refill length, each authorized repeat supplies the same course.
            if (refillDays <= 0) duration = duration.multiply(BigDecimal.valueOf(1L + repeats));
            var issued = start.toInstant().atZone(ZoneId.systemDefault());
            var end = switch (Ascii.toUpperCase(source.getDurUnit().strip())) {
                case "D" -> issued.plusDays(duration.intValueExact());
                case "W" -> issued.plusDays(duration.multiply(BigDecimal.valueOf(7)).intValueExact());
                case "M" -> issued.plusMonths(duration.intValueExact());
                case "Y" -> issued.plusMonths(duration.multiply(BigDecimal.valueOf(12)).intValueExact());
                default -> null;
            };
            if (end == null) return null;
            if (refillDays > 0) end = end.plusDays(Math.multiplyExact(refillDays, repeats));
            return end.getYear() <= 9999 ? Date.from(end.toInstant()) : null;
        } catch (NumberFormatException | ArithmeticException unrepresentableCourse) {
            return null;
        }
    }

    /**
     * Creates a prescription for the drugs that are provided.
     *
     * @param drugTransferObjects a non-empty list of drugs to include on the prescription.
     * @param demographicNo       the demographic this prescription is for.
     * @return the completed prescription or an indication of failure.
     */
    @Path("/prescribe")
    @POST
    @Produces({MediaType.APPLICATION_JSON, MediaType.APPLICATION_XML})
    @Consumes({MediaType.APPLICATION_JSON, MediaType.APPLICATION_XML})
    public PrescriptionResponse routePrescribe(List<DrugTo1> drugTransferObjects,
            @QueryParam("demographicNo") int demographicNo, @QueryParam("includeRowVersion") String versionPreference) {
        validateVersionPreference(versionPreference);
        return prescribe(drugTransferObjects, demographicNo);
    }

    public PrescriptionResponse prescribe(
            List<DrugTo1> drugTransferObjects,
            @QueryParam("demographicNo") int demographicNo
    ) {


        LoggedInInfo info = getLoggedInInfo();

        // Determine if the user has privileges to view this data.
        if (!securityInfoManager.hasPrivilege(info, "_rx", "w", demographicNo)
                || demographicNo > 0 && !securityInfoManager.isAllowedAccessToPatientRecord(info, demographicNo)) {
            throw new AccessDeniedException("_rx", "w", demographicNo);
        }

        PrescriptionResponse resp = new PrescriptionResponse();

        // sanity check for input parameters
        if (drugTransferObjects == null || demographicNo <= 0 || drugTransferObjects.size() < 1) {
            resp.setSuccess(false);
            resp.setMessage("Invalid parameters passed to prescribe");
            return resp;
        }

        for (DrugTo1 transfer : drugTransferObjects) {
            requireRequestPatient(transfer, demographicNo);
            if (missingRenewalEndDate(transfer)) {
                resp.setSuccess(false);
                resp.setMessage(RENEWAL_END_DATE_PROMPT);
                return resp;
            }
        }
        List<Drug> drugs = new ArrayList<>();

        RxManagerImpl.PrescriptionDrugs pd;

        try {

            //attempt to convert to domain object so that we can
            // work with the objects.

            for (DrugTo1 to : drugTransferObjects) {
                drugs.add(this.drugConverter.getAsDomainObject(info, to));
            }

        } catch (ConversionException ce) {

            logger.info("Failed to convert from transfer object to domain object: " + ce.getMessage());
            logger.error("ERROR", ce);
            resp.setMessage("Could not convert provided drugs to domain object, prescribe failed.");
            resp.setSuccess(false);

            return resp;
        }

        // attempt to prescribe the drugs.
        try {
            pd = rxManager.prescribe(info, drugs, demographicNo);
        } catch (io.github.carlos_emr.carlos.managers.PrescriptionWriteException failed) {
            requireNoWriteConflict(failed);
            resp.setSuccess(false);
            resp.setMessage(failed.getMessage());
            return resp;
        } catch (org.springframework.transaction.UnexpectedRollbackException failed) {
            requireNoWriteConflict(failed);
            // The manager's transaction has rolled back; retain the existing failure response.
            pd = null;
        } catch (RuntimeException failed) {
            requireNoWriteConflict(failed);
            throw failed;
        }

        if (pd != null) {

            // prescribe was success. We can now prepare the response.
            resp.setDrugs(transferDrugs(info, pd.drugs, false));
            resp.setPrescription(this.prescriptionConverter.getAsTransferObject(info, pd.prescription));
            resp.setSuccess(true);

            return resp;

        } else {

            logger.error("Failed to prescribe drugs");
            resp.setMessage("Failed to prescribe drugs");
            resp.setSuccess(false);
            return resp;

        }

    }

    /**
     * Looks up the history of a particular drug.
     *
     * @param id            the drug identifier to get history for.
     * @param demographicNo the id of the demographic associated with the drug.
     * @return a response containing the drugs in the history.
     */
    @Path("/history")
    @GET
    @Produces({MediaType.APPLICATION_JSON, MediaType.APPLICATION_XML})
    public DrugSearchResponse routeHistory(@QueryParam("id") int id,
            @QueryParam("demographicNo") int demographicNo, @QueryParam("includeRowVersion") String versionPreference) {
        validateVersionPreference(versionPreference);
        return history(id, demographicNo);
    }

    public DrugSearchResponse history(
            @QueryParam("id") int id,
            @QueryParam("demographicNo") int demographicNo
    ) {

        LoggedInInfo info = getLoggedInInfo();

        requireMedicationReadAccess(demographicNo);
        String source = medicationListSource(demographicNo);
        DrugSearchResponse resp = new DrugSearchResponse();
        resp.setCdsSourceFields(source);

        List<Drug> drugs = rxManager.getHistory(id, info, demographicNo);
        resp.setContent(transferDrugs(info, drugs, false));

        return resp;
    }


    @Path("/prescriptions")
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    public List<PrescriptionTo1> getPrescriptions(@QueryParam("demographicNo") int demographicNo) {

        LoggedInInfo info = getLoggedInInfo();

        // Determine if the user has privileges to view this data.
        if (!securityInfoManager.hasPrivilege(info, "_rx", "r", demographicNo)
                || !securityInfoManager.isAllowedAccessToPatientRecord(info, demographicNo)) {
            throw new AccessDeniedException("_rx", "r", demographicNo);
        }

        List<Prescription> prescriptions = prescriptionManager.getPrescriptions(info, demographicNo);
        List<PrescriptionTo1> retPrescriptions = prescriptionConverter.getAllAsTransferObjects(info, prescriptions);

        return retPrescriptions;
    }

    @Path("/recordPrescriptionPrint/{scriptNo}")
    @POST
    @Produces(MediaType.APPLICATION_JSON)
    @Consumes(MediaType.WILDCARD)
    public PrescriptionTo1 recordPrescriptionPrint(@PathParam("scriptNo") int scriptNo) {

        LoggedInInfo info = getLoggedInInfo();

        Prescription prescription = requirePrescription(info, scriptNo, null);
        Integer patient = prescription.getDemographicId();
        io.github.carlos_emr.carlos.webserv.rest.util.PatientApiAccess.require(
                info, securityInfoManager, "_rx", "w", patient);
        prescriptionManager.print(info, scriptNo);
        return prescriptionConverter.getAsTransferObject(info, requirePrescription(info, scriptNo, patient));
    }

    @Path("/favorites")
    @GET
    @Produces({MediaType.APPLICATION_JSON, MediaType.APPLICATION_XML})
    public FavoriteResponse favourites() {
        LoggedInInfo info = getLoggedInInfo();
        if (!securityInfoManager.hasPrivilege(info, "_rx", "r", null)) {
            throw new AccessDeniedException("_rx", "r");
        }

        boolean includeDetails = includeMedicationDetails();

        FavoriteResponse resp = new FavoriteResponse();

        List<Favorite> favs = this.rxManager.getFavorites(info.getLoggedInProviderNo());

        var transfers = this.favoriteConverter.getAllAsTransferObjects(info, favs);
        for (int index = 0; index < favs.size(); index++) {
            if (includeDetails) {
                Favorite favorite = favs.get(index);
                transfers.get(index).setDurationText(favorite.getDuration());
                transfers.get(index).setMedicationDetails(MedicationDetails.read(favorite.getQuantity(),
                        favorite.getUnitName(), favorite.getDosage(), favorite.getMedicationComponents()));
            } else {
                transfers.get(index).setProviderIdentifier(null);
            }
        }
        resp.setDrugs(transfers);

        return resp;

    }

    /**
     * Adds a new prescription favorite for the logged-in provider.
     *
     * <p>Favorites are provider-specific quick-select prescriptions that appear in
     * the prescription UI for rapid re-use. Converts the transfer object to a
     * domain {@code Favorite} entity before persisting.</p>
     *
     * @param newFavorite FavoriteTo1 the favorite prescription data to save
     * @return RestResponse with success confirmation, or error if conversion or persistence fails
     */
    @Path("/favorites")
    @POST
    @Produces({MediaType.APPLICATION_JSON, MediaType.APPLICATION_XML})
    @Consumes({MediaType.APPLICATION_JSON, MediaType.APPLICATION_XML})
    public RestResponse<String> addFavorite(FavoriteTo1 newFavorite) {
        LoggedInInfo info = getLoggedInInfo();
        if (!securityInfoManager.hasPrivilege(info, "_rx", "w", null)) {
            throw new AccessDeniedException("_rx", "w");
        }

        try {

            Favorite f = this.favoriteConverter.getAsDomainObject(info, newFavorite);

            if (this.rxManager.addFavorite(f)) {
                return RestResponse.successResponse("added favorite");
            } else {
                return RestResponse.errorResponse("failed to add new favorite");
            }

        } catch (ConversionException e) {
            logger.error("Failed to add favorite", e);
            return RestResponse.errorResponse("Failed to add favorite.");
        } catch (RuntimeException failed) {
            requireNoWriteConflict(failed);
            throw failed;
        }

    }


    @GET
    @Path("/{demographicNo}/watermark/{rxNo}")
    @Produces("image/png")
    public StreamingOutput watermark(@PathParam("demographicNo") Integer demographicNo, @PathParam("rxNo") Integer rxNo, @Context HttpServletRequest request, @Context HttpServletResponse response) {
        LoggedInInfo loggedInInfo = getLoggedInInfo();
        requirePrescription(loggedInInfo, rxNo, demographicNo);
        List<Drug> list = prescriptionDrugs(loggedInInfo, rxNo, demographicNo);
        response.setContentType("image/png");
        StringBuilder sb = new StringBuilder();
        for (Drug drug : list) {
            sb.append(drug.getSpecial());
            sb.append("\n\n");
        }

        final String text = sb.toString();
        return new StreamingOutput() {
            @Override
            public void write(java.io.OutputStream os)
                    throws IOException, WebApplicationException {
                try {

                    BufferedImage img = RxUtil.getWaterMarkImage(text);
                    ImageIO.write(img, "PNG", os);

                } catch (Exception e) {
                    logger.error("error writing image", e);
                }
            }

        };

    }

    @POST
    @Path("/{demographicNo}/print/{rxNo}")
    @Produces("application/pdf")
    @Consumes(MediaType.APPLICATION_JSON)
    public StreamingOutput print(@PathParam("demographicNo") Integer demographicNo, @PathParam("rxNo") Integer rxNo, @Context HttpServletRequest request, PrintRxTo1 transferObject) {

        LoggedInInfo loggedInInfo = getLoggedInInfo();
        requirePrescription(loggedInInfo, rxNo, demographicNo);
        List<Drug> drugs = prescriptionDrugs(loggedInInfo, rxNo, demographicNo);
        if (transferObject == null || transferObject.getPrintPoints() == null
                || (transferObject.getDrugId() != null && drugs.stream()
                .noneMatch(drug -> Objects.equals(drug.getId(), transferObject.getDrugId())))) {
            throw new BadRequestException();
        }
        Demographic demographic = demographicManager.getDemographic(getLoggedInInfo(), demographicNo);

        LogAction.addLog(loggedInInfo, "PRINT", "drug", "" + transferObject.getDrugId(), "" + demographicNo, null);

        for (PrintPointTo1 point : transferObject.getPrintPoints()) {

            if (point.getText().startsWith("@@")) {
                switch (point.getText()) {
                    case "@@HIN":
                        point.setText(demographic.getHin());
                        break;
                    case "@@DEMO.FIRSTNAME":
                        point.setText(demographic.getFirstName());
                        break;
                    case "@@DEMO.LASTNAME":
                        point.setText(demographic.getLastName());
                        break;
                    case "@@ADDRESS.STREET":
                        point.setText(demographic.getAddress());
                        break;
                    case "@@ADDRESS.CITY":
                        point.setText(demographic.getCity());
                        break;
                    case "@@ADDRESS.PROV":
                        point.setText(demographic.getProvince());
                        break;

                    case "@@DEMO.DOB.DAY":
                        point.setText(demographic.getDateOfBirth());
                        break;
                    case "@@DEMO.DOB.MONTH":
                        point.setText(demographic.getMonthOfBirth());
                        break;
                    case "@@DEMO.DOB.YEAR":
                        point.setText(demographic.getYearOfBirth());
                        break;
                    default:
                        break;
                }


            }


        }

        final PrintRxTo1 rxToPrint = transferObject;

        return new StreamingOutput() {
            @Override
            public void write(java.io.OutputStream os)
                    throws IOException, WebApplicationException {
                try (PDDocument document = new PDDocument()) {

                    //Embedding javascript to print dialog
                    if (rxToPrint.isAutoPrint()) {
                        PDActionJavaScript PDAjavascript = new PDActionJavaScript("this.print();");
                        document.getDocumentCatalog().setOpenAction(PDAjavascript);
                    }

                    PDRectangle rect = new PDRectangle(rxToPrint.getWidth(), rxToPrint.getHeight());
                    PDPage page = new PDPage(rect); // PDPage.PAGE_SIZE_A5);
                    document.addPage(page);

                    PDFont font;
                    try (var data = RxWebService.class.getResourceAsStream(
                            "/net/sf/jasperreports/fonts/dejavu/DejaVuSans-Bold.ttf")) {
                        if (data == null) throw new IOException("Prescription PDF font is unavailable");
                        font = PDType0Font.load(document, data);
                    }

                    // Start a new content stream which will "hold" the to be created content
                    try (PDPageContentStream contentStream = new PDPageContentStream(document, page)) {
                        for (PrintPointTo1 point : rxToPrint.getPrintPoints()) {
                            contentStream.beginText();
                            contentStream.setFont(font, point.getFontSize());
                            contentStream.newLineAtOffset(point.getX(), point.getY());
                            contentStream.showText(point.getText());
                            contentStream.endText();

                        }

                        float[] x = rxToPrint.getxPolygonCoords();
                        float[] y = rxToPrint.getyPolygonCoords();
                        if (x != null && y != null && x.length > 1 && y.length > 1) {
                            contentStream.moveTo(x[0], y[0]);
                            for (int i = 1; i < x.length; i++) {
                                contentStream.lineTo(x[i], y[i]);
                            }
                            contentStream.closePath();
                            contentStream.stroke();
                        }

                    }
                    document.save(os);
                } catch (Exception e) {
                    throw new IOException("Prescription PDF could not be generated", e);
                } finally {
                    IOUtils.closeQuietly(os);
                }

            }
        };
    }


    /** Checks the stored owner before any print side effect or disclosure, including a forged path patient. */
    private Prescription requirePrescription(LoggedInInfo info, Integer scriptNo, Integer demographicNo) {
        if (scriptNo == null || scriptNo <= 0) throw new BadRequestException();
        if (demographicNo != null) assertReadPrivilege(demographicNo);
        Prescription prescription = prescriptionManager.getPrescription(info, scriptNo);
        if (prescription == null || prescription.getDemographicId() == null
                || (demographicNo != null && !demographicNo.equals(prescription.getDemographicId()))) {
            throw new NotFoundException();
        }
        assertReadPrivilege(prescription.getDemographicId());
        return prescription;
    }

    /** Legacy/imported rows must not mix another patient's drug text into an otherwise valid script. */
    private List<Drug> prescriptionDrugs(LoggedInInfo info, Integer scriptNo, Integer demographicNo) {
        List<Drug> drugs = prescriptionManager.getDrugsByScriptNo(info, scriptNo, null);
        if (drugs == null || drugs.stream().anyMatch(drug -> drug == null
                || !Objects.equals(demographicNo, drug.getDemographicId()))) {
            throw new NotFoundException();
        }
        return drugs;
    }
}
