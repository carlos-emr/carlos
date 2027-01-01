/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.webserv.rest.conversion;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;

import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerDocsDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.Tickler.STATUS;
import io.github.carlos_emr.carlos.commn.model.TicklerComment;
import io.github.carlos_emr.carlos.commn.model.TicklerDocs;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.TicklerAttachmentService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.tickler.dto.TicklerLinkDTO;
import io.github.carlos_emr.carlos.webserv.rest.to.model.TicklerLinkTo1;
import io.github.carlos_emr.carlos.commn.model.TicklerUpdate;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.to.model.TicklerCommentTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.TicklerTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.TicklerUpdateTo1;
import org.springframework.beans.BeanUtils;

//this isn't working - not being injected
/**
 * CARLOS EMR component for {@code TicklerConverter}.
 *
 * <p>Keep this class focused on its Java-layer responsibility and avoid moving
 * request or rendering behavior back into JSP scriptlets.</p>
 */
public class TicklerConverter extends AbstractConverter<Tickler, TicklerTo1> {

    private static final String TICKLER_SECURITY_OBJECT = "_tickler";

    private final ProviderDao providerDao;
    private final DemographicDao demographicDao;
    private final TicklerDocsDao ticklerDocsDao;
    private final ProgramDao programDao;
    private final TicklerAttachmentService ticklerAttachmentService;
    private final SecurityInfoManager securityInfoManager;

    private boolean includeLinks;
    private boolean includeComments;
    private boolean includeUpdates;
    private boolean includeProgram;

    /** Creates a converter for callers that only invoke {@link #getAsDomainObject}. */
    public TicklerConverter() {
        this(null, null, null, null, null, null);
    }

    /**
     * Creates a per-request tickler converter with explicit collaborators.
     *
     * @param providerDao ProviderDao provider lookup DAO
     * @param demographicDao DemographicDao demographic lookup DAO
     * @param ticklerDocsDao TicklerDocsDao tickler attachment DAO
     * @param programDao ProgramDao program lookup DAO
     * @param ticklerAttachmentService TicklerAttachmentService attachment ownership verifier
     * @param securityInfoManager SecurityInfoManager privilege checker
     */
    public TicklerConverter(ProviderDao providerDao, DemographicDao demographicDao,
                            TicklerDocsDao ticklerDocsDao, ProgramDao programDao,
                            TicklerAttachmentService ticklerAttachmentService,
                            SecurityInfoManager securityInfoManager) {
        this.providerDao = providerDao;
        this.demographicDao = demographicDao;
        this.ticklerDocsDao = ticklerDocsDao;
        this.programDao = programDao;
        this.ticklerAttachmentService = ticklerAttachmentService;
        this.securityInfoManager = securityInfoManager;
    }


    @Override
    public Tickler getAsDomainObject(LoggedInInfo loggedInInfo, TicklerTo1 t) throws ConversionException {
        Tickler d = new Tickler();
        d.setCreator(t.getCreator());
        d.setDemographicNo(t.getDemographicNo());
        d.setId(t.getId());
        d.setMessage(t.getMessage());
        d.setPriority(t.getPriority());
        d.setProgramId(t.getProgramId());
        d.setServiceDate(t.getServiceDate());
        d.setStatus(t.getStatus());
        d.setTaskAssignedTo(t.getTaskAssignedTo());
        d.setUpdateDate(t.getUpdateDate());

        return d;
    }

    @Override
    public TicklerTo1 getAsTransferObject(LoggedInInfo loggedInInfo, Tickler t) throws ConversionException {
        TicklerTo1 d = new TicklerTo1();

        d.setCreator(t.getCreator());
        d.setDemographicNo(t.getDemographicNo());
        d.setId(t.getId());
        d.setMessage(t.getMessage());
        d.setPriority(t.getPriority());
        d.setProgramId(t.getProgramId());
        d.setServiceDate(t.getServiceDate());
        d.setStatus(t.getStatus());
        d.setTaskAssignedTo(t.getTaskAssignedTo());
        d.setUpdateDate(t.getUpdateDate());

        //want responses to include patient name - be nice to have this configurable by a parameter map.

        d.setDemographicName(demographicDao.getDemographicById(t.getDemographicNo()).getFormattedName());

        d.setTaskAssignedToName(providerDao.getProviderName(t.getTaskAssignedTo()));
        d.setCreatorName(providerDao.getProviderName(t.getCreator()));

        if (d.getStatus() == STATUS.A) {
            d.setStatusName("Active");
        }
        if (d.getStatus() == STATUS.C) {
            d.setStatusName("Completed");
        }
        if (d.getStatus() == STATUS.D) {
            d.setStatusName("Deleted");
        }

        Map<String, String> expandedProviderNames = getExpandedProviderNames(providerDao, t);

        if (includeLinks) {
            // The REST ticklerLinks shape stays as it was: tableName carries the legacy
            // tickler_link code (DOC, HRM, the lab source, plus EFORM/FORM for the new types)
            // while the rows themselves now come from ticklerdocs. The endpoint only proves
            // the global _tickler read, and a patient-specific denial takes precedence over
            // it, so the rows are gated on _tickler read for this patient and then on the
            // patient-scoped read right of their own type (the same gates as the picker and
            // the list JSON); a row the caller may not read is left out rather than redacted,
            // since the shape has no restricted flag.
            Map<DocumentType, Boolean> readable = new EnumMap<>(DocumentType.class);
            boolean ticklerReadable = isReadable(loggedInInfo, TICKLER_SECURITY_OBJECT, t.getDemographicNo());
            for (TicklerDocs attachment : ticklerReadable ? ticklerDocsDao.findByTicklerId(d.getId()) : List.<TicklerDocs>of()) {
                DocumentType documentType = DocumentType.fromType(attachment.getDocType());
                if (documentType != null && !readable.computeIfAbsent(documentType,
                        type -> isTypeReadable(loggedInInfo, type, t.getDemographicNo()))) {
                    continue;
                }
                // Looked up afresh: an item re-filed to another patient since it was attached
                // is left out rather than serialised under this patient's tickler.
                if (documentType != null && !ticklerAttachmentService.belongsToPatient(loggedInInfo, documentType,
                        attachment.getDocumentNo(), attachment.getLabType(), t.getDemographicNo())) {
                    continue;
                }
                TicklerLinkTo1 link = new TicklerLinkTo1();
                link.setId(attachment.getId());
                link.setTicklerNo(attachment.getTicklerId());
                link.setTableName(TicklerLinkDTO.legacyTableName(attachment));
                link.setTableId((long) attachment.getDocumentNo());
                d.getTicklerLinks().add(link);
            }
        }

        if (includeComments) {
            for (TicklerComment tc : t.getComments()) {
                TicklerCommentTo1 tct = new TicklerCommentTo1();
                tct.setMessage(tc.getMessage());
                tct.setProviderNo(tc.getProviderNo());
                tct.setUpdateDate(tc.getUpdateDate());
                tct.setProviderName(providerNameOrNotApplicable(expandedProviderNames, tc.getProviderNo()));
                d.getTicklerComments().add(tct);
            }
        }

        if (includeUpdates) {
            for (TicklerUpdate tu : t.getUpdates()) {
                TicklerUpdateTo1 tut = new TicklerUpdateTo1();
                BeanUtils.copyProperties(tu, tut, new String[]{"id", "provider"});
                tut.setProviderName(providerNameOrNotApplicable(expandedProviderNames, tu.getProviderNo()));

                d.getTicklerUpdates().add(tut);
            }
        }

        if (includeProgram && t.getProgramId() != null) {
            //TODO: this should go through the manager, but I have no LoggedInInfo. Going to have to change the interface and update all the implementors
            Program p = programDao.getProgram(t.getProgramId());
            if (p != null) {
                d.setProgram(new ProgramConverter().getAsTransferObject(loggedInInfo, p));
            }
        }

        return d;
    }

    /**
     * Batch-loads provider display names needed by optional comment/update expansion.
     *
     * <p>This supports REST callers that set {@code includeComments} or {@code includeUpdates}
     * without forcing conversion code to dereference lazy provider associations on each expanded
     * row.</p>
     */
    private boolean isTypeReadable(LoggedInInfo loggedInInfo, DocumentType documentType, Integer demographicNo) {
        return isReadable(loggedInInfo, TicklerAttachmentService.readSecurityObject(documentType), demographicNo);
    }

    private boolean isReadable(LoggedInInfo loggedInInfo, String securityObject, Integer demographicNo) {
        return securityInfoManager.hasPrivilege(loggedInInfo, securityObject,
                SecurityInfoManager.READ, demographicNo == null ? null : String.valueOf(demographicNo));
    }

    private Map<String, String> getExpandedProviderNames(ProviderDao providerDao, Tickler tickler) {
        Set<String> providerNos = new HashSet<>();
        if (includeComments) {
            tickler.getComments().forEach(comment -> addProviderNo(providerNos, comment.getProviderNo()));
        }
        if (includeUpdates) {
            tickler.getUpdates().forEach(update -> addProviderNo(providerNos, update.getProviderNo()));
        }
        if (providerNos.isEmpty()) {
            return Map.of();
        }
        Map<String, String> providerNames = new HashMap<>();
        List<Provider> providers = providerDao.getProvidersByIds(new ArrayList<>(providerNos));
        for (Provider provider : providers) {
            providerNames.put(provider.getProviderNo(), provider.getFormattedName());
        }
        return providerNames;
    }

    /**
     * Adds a provider number to the batch lookup set when present.
     */
    private void addProviderNo(Set<String> providerNos, String providerNo) {
        if (providerNo != null) {
            providerNos.add(providerNo);
        }
    }

    /**
     * Returns the batch-loaded provider display name, or {@code N/A} for null or missing entries.
     */
    private String providerNameOrNotApplicable(Map<String, String> providerNames, String providerNo) {
        String providerName = providerNo != null ? providerNames.get(providerNo) : null;
        return providerName != null ? providerName : "N/A";
    }

    public boolean isIncludeLinks() {
        return includeLinks;
    }

    public void setIncludeLinks(boolean includeLinks) {
        this.includeLinks = includeLinks;
    }

    public boolean isIncludeComments() {
        return includeComments;
    }

    public void setIncludeComments(boolean includeComments) {
        this.includeComments = includeComments;
    }

    public boolean isIncludeUpdates() {
        return includeUpdates;
    }

    public void setIncludeUpdates(boolean includeUpdates) {
        this.includeUpdates = includeUpdates;
    }

    public boolean isIncludeProgram() {
        return includeProgram;
    }

    public void setIncludeProgram(boolean includeProgram) {
        this.includeProgram = includeProgram;
    }


}
