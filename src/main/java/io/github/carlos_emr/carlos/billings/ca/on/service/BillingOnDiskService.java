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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.util.HashSet;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.ArrayList;
import java.util.stream.Collectors;
import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.SxmlMisc;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingProviderDto;
import io.github.carlos_emr.carlos.billings.ca.on.support.BillingGroupNumber;
import io.github.carlos_emr.carlos.billings.ca.on.support.OhipProviderFields;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.billings.ca.on.validator.ClaimFileValidationException;
import io.github.carlos_emr.carlos.billings.ca.on.validator.InvalidBillingGroupException;
import io.github.carlos_emr.carlos.billings.ca.on.validator.InvalidOhipProviderFieldsException;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao.ClaimDiskLink;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.providers.data.ProviderBillCenter;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.DateRange;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.springframework.beans.factory.ObjectFactory;
/**
 * Shared mutation service for the two MOH disk-creation forward-shim JSPs:
 * {@code ongenreport.jsp} (new disk for current period) and
 * {@code onregenreport.jsp} (regenerate an existing disk by id). Both pages
 * iterated providers, used {@link BillingDiskCreationService} +
 * {@link OhipClaimFileService} to write OHIP/HTML disk files, and
 * {@code <jsp:forward>}'d to {@code ViewBillingONMRI}.
 *
 * <p>{@link OhipClaimFileService} is {@code @Scope("prototype")} — per-claim
 * mutable state; sharing one instance across two concurrent disk generations
 * would corrupt both. Injected as {@link ObjectFactory} so each
 * {@link #newFileWriter} call produces a fresh instance.</p>
 *
 * @since 2026-04-26
 */
@org.springframework.stereotype.Service
public class BillingOnDiskService {

    /** Request attribute carrying non-fatal generation warnings to the MRI page. */
    public static final String GENERATION_WARNINGS_ATTRIBUTE = "ohipGenerationWarnings";

    private static final String[] BILLING_STATUS_NEW = new String[]{"O", "W", "I"};
    private static final String[] BILLING_STATUS_REGEN = new String[]{"B"};
    private static final String CLAIM_FILE_WRITTEN = " The file was written. Claims named as left out were not sent and keep their status; the ministry is likely to reject the others.";
    private static final String EMPTY_CLAIM_FILE_WRITTEN = " The file was written. It contains no claim records. Claims named as left out were not sent and keep their status.";
    private static final String NO_CLAIM_RECORDS_WRITTEN = " No claim records were written during regeneration.";

    private final ProviderDao providerDao;
    private final BillingDiskCreationService prep;
    private final BillingOnDiskLoader diskQueryService;
    private final ObjectFactory<OhipClaimFileService> ohipClaimFileFactory;
    private final BillingOnDiskTransactionService transactionService;
    private final SecurityInfoManager securityInfoManager;
    private final BillingReviewLoader reviewLoader;
    private final ProviderDataDao providerDataDao;
    private final BillingOnFileAccessService fileAccess;

    BillingOnDiskService(ProviderDao providerDao,
                         BillingDiskCreationService prep,
                         BillingOnDiskLoader diskQueryService,
                         ObjectFactory<OhipClaimFileService> ohipClaimFileFactory,
                         BillingOnDiskTransactionService transactionService,
                         SecurityInfoManager securityInfoManager, BillingReviewLoader reviewLoader,
                         ProviderDataDao providerDataDao, BillingOnFileAccessService fileAccess) {
        this.providerDao = providerDao;
        this.prep = prep;
        this.diskQueryService = diskQueryService;
        this.ohipClaimFileFactory = ohipClaimFileFactory;
        this.transactionService = transactionService;
        this.securityInfoManager = securityInfoManager;
        this.reviewLoader = reviewLoader;
        this.providerDataDao = providerDataDao;
        this.fileAccess = fileAccess;
    }

    /**
     * Run the {@code ongenreport.jsp} flow: create new solo/group disks for
     * the requested provider(s) over the requested date range, then write
     * the OHIP claim files and HTML previews.
     */
    @SuppressWarnings("unchecked")
    public void generateNewDisk(HttpServletRequest request) {
        BillingOutputLock.run(() -> generateNewDiskLocked(request));
    }

    private void generateNewDiskLocked(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) throw new SecurityException("missing session");
        String provider = request.getParameter("providers");
        String mohOffice = request.getParameter("billcenter");
        String useProviderMOH = request.getParameter("useProviderMOH");
        String currentUser = (String) request.getSession().getAttribute("user");

        DateRange dateRange = parseDateRange(
                request.getParameter("xml_vdate"),
                request.getParameter("xml_appointment_date"),
                request.getParameter("curDate"));

        var scope = BillingOnProviderScope.forLogin(securityInfoManager, loggedInInfo);
        Optional<Set<String>> eligible = scope.selectableProviderNumbers(reviewLoader,
                loggedInInfo.getLoggedInProviderNo());
        if (eligible.isPresent() && (eligible.get().isEmpty()
                || (!"all".equals(provider) && !eligible.get().contains(provider)))) {
            throw new BillingValidationException("Select an available provider to generate an OHIP file.");
        }
        boolean groupReport = isGroupProvider(provider);

        if ("all".equals(provider) || groupReport) {
            // The lookup already normalized each member's group number (a short
            // all-digit value is zero-padded). What is left to check, before even
            // the first solo disk is allocated, is a value that cannot be made
            // into an OHIP group number at all; that is reported per provider
            // instead of letting "All Providers" commit other disks first.
            // Reuse this snapshot for generation so validation and writing see the same configuration.
            List<BillingProviderDto> groupProviders = visibleProviders(prep.getCurGrpProvider(), eligible);
            if (groupReport && groupProviders.stream().noneMatch(member -> provider.equals(member.getProviderNo()))) {
                throw new BillingValidationException("Selected provider is not available for group billing.");
            }
            List<String> invalidProviders = groupProviders.stream()
                    .filter(member -> !groupReport || provider.equals(member.getProviderNo()))
                    .filter(member -> !BillingGroupNumber.isWellFormed(member.getBillingGroupNo()))
                    .map(BillingProviderDto::getProviderNo)
                    .distinct()
                    .toList();
            if (!invalidProviders.isEmpty()) {
                throw new InvalidBillingGroupException(invalidProviders);
            }
            List<BillingProviderDto> soloProviders = groupReport ? List.of() : visibleProviders(prep.getCurSoloProvider(), eligible);
            List<BillingProviderDto> runProviders = new ArrayList<>(soloProviders);
            groupProviders.stream()
                    .filter(member -> !groupReport || provider.equals(member.getProviderNo()))
                    .forEach(runProviders::add);
            requireProviderFields(runProviders);
            if (!groupReport) {
                writeSoloDisks(prep, soloProviders, loggedInInfo, request,
                        dateRange, mohOffice, useProviderMOH, currentUser);
            }
            writeGroupDisks(prep, groupProviders, loggedInInfo, request,
                    dateRange, mohOffice, useProviderMOH, currentUser, groupReport, provider);
        } else {
            BillingProviderDto soloProvider = prep.getProviderObj(provider);
            if (soloProvider == null) {
                // Used to be a silent no-op that still logged a successful generation.
                throw new BillingValidationException("Selected provider is not billable (inactive or without an OHIP number).");
            }
            if (isSoloGroupNo(soloProvider.getBillingGroupNo())) {
                requireProviderFields(List.of(soloProvider));
                writeSingleSoloDisk(prep, soloProvider, loggedInInfo, request,
                        dateRange, mohOffice, useProviderMOH, currentUser);
            }
        }
    }

    /**
     * The claim file writer copies the stored OHIP billing number and specialty
     * code into numeric, fixed-width batch-header fields. A value of another
     * length broke the header after that provider's disk had been allocated, and
     * stopped an All Providers run part way, while the simulation only showed an
     * error line (and substituted 00 for the specialty). A value of the right
     * length with a non-digit was written as it was, and MOH rejected the batch.
     * Every provider of the run is checked before the first disk instead.
     */
    private static void requireProviderFields(List<BillingProviderDto> providers) {
        List<String> problems = new ArrayList<>();
        for (BillingProviderDto member : providers) {
            if (!OhipProviderFields.isWellFormedBillingNumber(member.getOhipNo())) {
                problems.add("Provider " + member.getProviderNo() + ": the OHIP billing number must be exactly "
                        + OhipProviderFields.BILLING_NUMBER_LENGTH + " digits.");
            }
            if (!OhipProviderFields.isWellFormedSpecialtyCode(member.getSpecialtyCode())) {
                problems.add("Provider " + member.getProviderNo() + ": the specialty code must be exactly "
                        + OhipProviderFields.SPECIALTY_CODE_LENGTH + " digits.");
            }
        }
        if (!problems.isEmpty()) {
            throw new InvalidOhipProviderFieldsException(problems);
        }
    }

    /**
     * Run the {@code onregenreport.jsp} flow: regenerate the existing disk
     * keyed by {@code diskId}, rewriting the OHIP claim file and HTML preview.
     */
    @SuppressWarnings("unchecked")
    public void regenerateDisk(HttpServletRequest request) {
        BillingOutputLock.run(() -> regenerateDiskLocked(request));
    }

    private void regenerateDiskLocked(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        var session = request.getSession(false);
        if (loggedInInfo == null || session == null) {
            throw new SecurityException("missing session");
        }
        String diskId = request.getParameter("diskId");
        String mohOffice = request.getParameter("billcenter");
        boolean useProviderMOH = "true".equals(request.getParameter("useProviderMOH"));
        String defaultMOH = mohOffice;
        String currentUser = (String) session.getAttribute("user");
        var scope = BillingOnProviderScope.forLogin(securityInfoManager, loggedInInfo)
                .historyProviderNumbers(providerDataDao, loggedInInfo.getLoggedInProviderNo());
        List<String> recordedMembers = prep.getDiskProviderNos(diskId);
        if (scope.isPresent()) {
            requireRegenerationAccess(diskId, recordedMembers, scope.get());
        }

        String dateEnd = diskQueryService.getDiskCreateDate(diskId);
        DateRange dateRange = new DateRange(null, ConversionUtils.fromDateString(dateEnd));

        List<BillingProviderDto> lProvider = prep.getProvider(diskId);
        reportOmittedMembers(diskId, recordedMembers, lProvider, request);

        if (lProvider != null && lProvider.size() == 1
                && isSoloGroupNo(lProvider.get(0).getBillingGroupNo())) {
            BillingProviderDto dataProvider = lProvider.get(0);
            String resolvedMoh = resolveMohForRegen(useProviderMOH, dataProvider.getProviderNo(),
                    defaultMOH);
            var prepared = prep.prepareBatchHeader(dataProvider, diskId, resolvedMoh, "1", currentUser);
            String headerId = prepared.replacement().getId();
            OhipClaimFileService objFile = newFileWriter(request, dateRange,
                    dataProvider.getProviderNo(),
                    prep.getOhipfilename(Integer.parseInt(diskId)),
                    prep.getHtmlfilename(Integer.parseInt(diskId), dataProvider.getProviderNo()));
            objFile.stageRegeneratedBatchHeader(prepared.replacement(), () -> prep.finalizeBatchHeader(prepared));
            regenerateSoloDiskFilesAndFinalize(objFile, loggedInInfo, headerId,
                    resolvedMoh, Integer.parseInt(diskId), dataProvider.getProviderNo(), request);
        } else if (lProvider != null && !lProvider.isEmpty()) {
            regenerateGroupDisk(prep, lProvider, loggedInInfo, request, dateRange, mohOffice,
                    diskId, currentUser);
        }
    }

    private static List<BillingProviderDto> visibleProviders(List<BillingProviderDto> providers, Optional<Set<String>> eligible) {
        return eligible.map(allowed -> providers.stream().filter(p -> allowed.contains(p.getProviderNo())).toList())
                .orElse(providers);
    }

    private void requireRegenerationAccess(String diskId, List<String> recordedMembers, Set<String> permittedProviders) {
        if (recordedMembers.isEmpty() || recordedMembers.stream()
                .anyMatch(member -> member == null || member.isBlank() || !permittedProviders.contains(member))) {
            throw new SecurityException("OHIP disk is outside the permitted provider scope");
        }
        int id = Integer.parseInt(diskId);
        Set<String> outputs = new HashSet<>();
        outputs.add(prep.getOhipfilename(id));
        for (String provider : recordedMembers) outputs.add(prep.getHtmlfilename(id, provider));
        var permissions = fileAccess.filePermissions(outputs, permittedProviders);
        if (outputs.stream().anyMatch(name -> name == null || name.isBlank() || !Boolean.TRUE.equals(permissions.get(name)))) {
            throw new SecurityException("OHIP disk output ownership is unresolved or outside the permitted provider scope");
        }
    }

    private boolean isGroupProvider(String provider) {
        if (provider == null || "all".equals(provider)) return false;
        Provider p = providerDao.getProvider(provider);
        if (p == null) return false;
        // Same normalization as BillingOnLookupService, so "0", "000" and a
        // blank all mean solo while "123" is the group 0123.
        return !BillingGroupNumber.isSolo(SxmlMisc.getXmlContent(p.getComments(),
                "<xml_p_billinggroup_no>", "</xml_p_billinggroup_no>"));
    }

    static DateRange parseDateRange(String dateBegin, String dateEnd, String curDate) {
        if (dateEnd == null || dateEnd.isEmpty()) dateEnd = curDate;
        java.util.Date end = strictDate(dateEnd, "end");
        if (dateBegin == null || dateBegin.isEmpty()) {
            return new DateRange(null, end);
        }
        java.util.Date begin = strictDate(dateBegin, "start");
        if (begin.after(end)) {
            throw new BillingValidationException("The start date is after the end date.");
        }
        return new DateRange(begin, end);
    }

    /**
     * Strict {@code yyyy-MM-dd} (or {@code yyyy-MM-dd HH:mm:ss}): a lenient parse
     * turned 2026-02-31 into 3 March and an unparseable end date into no upper
     * bound at all, which billed every outstanding claim.
     */
    private static java.util.Date strictDate(String value, String field) {
        String text = value == null ? "" : value.trim();
        String pattern = text.matches("\\d{4}-\\d{2}-\\d{2}") ? "yyyy-MM-dd"
                : text.matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}") ? "yyyy-MM-dd HH:mm:ss" : null;
        if (pattern == null) {
            throw new BillingValidationException("The " + field + " date must be a valid yyyy-MM-dd date.");
        }
        java.text.SimpleDateFormat format = new java.text.SimpleDateFormat(pattern);
        format.setLenient(false);
        try {
            return format.parse(text);
        } catch (java.text.ParseException invalid) {
            throw new BillingValidationException("The " + field + " date must be a valid yyyy-MM-dd date.");
        }
    }

    private void writeSoloDisks(BillingDiskCreationService prep, List<BillingProviderDto> soloProviders,
                                 LoggedInInfo loggedInInfo, HttpServletRequest request,
                                 DateRange dateRange, String mohOffice, String useProviderMOH,
                                 String currentUser) {
        ProviderBillCenter oriBillCenter = new ProviderBillCenter();
        for (BillingProviderDto dataProvider : soloProviders) {
            MiscUtils.getLogger().info("creating solo disk for =" + dataProvider);
            int diskId = prep.createNewSoloDiskName(dataProvider.getProviderNo(), currentUser);
            int headerId = createSoloHeader(prep, dataProvider, diskId, oriBillCenter, mohOffice,
                    currentUser);
            OhipClaimFileService objFile = newFileWriter(request, dateRange,
                    dataProvider.getProviderNo(),
                    prep.getOhipfilename(diskId),
                    prep.getHtmlfilename(diskId, dataProvider.getProviderNo()));
            renderNewDiskClaimFile(objFile, dataProvider.getProviderNo(), request, diskId,
                    loggedInInfo, headerId, mohOffice, "on".equals(useProviderMOH));
            writeNewDiskFilesAndFinalize(objFile, diskId);
        }
    }

    private void writeGroupDisks(BillingDiskCreationService prep, List<BillingProviderDto> grpProviders,
                                  LoggedInInfo loggedInInfo, HttpServletRequest request,
                                  DateRange dateRange, String mohOffice, String useProviderMOH,
                                  String currentUser, boolean groupReport, String provider) {
        ProviderBillCenter oriBillCenter = new ProviderBillCenter();
        Set<String> groupNos = new HashSet<>();
        List<String> providerNos = new ArrayList<>();
        for (BillingProviderDto dataProvider : grpProviders) {
            if (groupReport && !provider.equals(dataProvider.getProviderNo())) continue;
            groupNos.add(dataProvider.getBillingGroupNo());
            providerNos.add(dataProvider.getProviderNo());
        }
        if (groupNos.isEmpty()) return;

        for (Iterator<String> it = groupNos.iterator(); it.hasNext(); ) {
            String groupNo = it.next();
            // BillingDiskCreationService#createNewGrpDiskName casts these to ArrayList
            // — pass ArrayList to preserve legacy behavior.
            ArrayList<String> providerNoCopy = new ArrayList<>();
            ArrayList<String> ohipNoCopy = new ArrayList<>();
            List<BillingProviderDto> selectedMembers = new ArrayList<>();
            for (int copyi = 0; copyi < providerNos.size(); copyi++) {
                BillingProviderDto bpd = findByProviderNo(grpProviders, providerNos.get(copyi));
                if (groupNo.equals(bpd.getBillingGroupNo())) {
                    providerNoCopy.add(providerNos.get(copyi));
                    ohipNoCopy.add(bpd.getOhipNo());
                    selectedMembers.add(bpd);
                }
            }
            MiscUtils.getLogger().info("creating group disk for =" + groupNo);
            int diskId = prep.createNewGrpDiskName(providerNoCopy, ohipNoCopy, groupNo,
                    currentUser);
            GroupDiskGeneration generation = writeGroupMembers(prep, selectedMembers, groupNo, diskId,
                    loggedInInfo, request, dateRange, mohOffice, useProviderMOH, currentUser,
                    oriBillCenter);
            OhipClaimFileService finalize = ohipClaimFileFactory.getObject();
            finalize.setContextPath(request.getContextPath());
            finalize.setOhipFilename(prep.getOhipfilename(diskId));
            if (generation != null) {
                writeNewGroupDiskFileAndFinalize(generation, finalize, diskId);
            } else {
                // OSCAR 19 contract: the disk row and its headers already exist, so the
                // listed download must exist too; an empty claim file is what it wrote.
                // Nothing is billed on it, so a write failure does not abort the remaining
                // groups of an All Providers run: it is logged and reported on the MRI page,
                // and regenerating the disk there recreates the missing file.
                try {
                    createNewOutputs(diskId, new BillingOnDiskTransactionService.Outcome(), files -> finalize.writeNewFile("", files));
                } catch (BillingFileWriteException failure) {
                    if (failure.reason() == BillingFileWriteException.Reason.RESTORE_FAILED) throw failure;
                    MiscUtils.getLogger().warn("Could not write the empty OHIP file for claimless group disk {} ({})",
                            diskId, failure.getClass().getSimpleName());
                    String guidance = failure.reason() == BillingFileWriteException.Reason.GENERAL
                            ? "Regenerate the disk from this page." : failure.reason().publicMessage();
                    addGenerationWarning(request, "Group " + groupNo + " has no claims; its empty OHIP file (disk "
                            + diskId + ") could not be written. " + guidance);
                }
            }
        }
    }

    /**
     * Builds the claim batches for every provider of one billing group on a new
     * group disk before publishing any member's HTML preview.
     *
     * <p>A member is included when its generated batch contains at least one
     * claim item, regardless of the batch total, so {@code $0}-value claims are
     * submitted rather than silently dropped. A member with no claim items is
     * skipped: its batch text (header and trailer) is not appended to the OHIP
     * file and its writer is not finalized. The member's
     * {@code billing_on_header} row is still created up front because the
     * writer resolves the batch header by id, and disk regeneration later
     * resolves one header per provider filename row on the disk.</p>
     *
     * @return the concatenated claim body and included writers, or {@code null}
     *         when no member of the group has any claim item
     */
    private GroupDiskGeneration writeGroupMembers(BillingDiskCreationService prep,
                                                   List<BillingProviderDto> grpProviders,
                                                   String groupNo, int diskId,
                                                   LoggedInInfo loggedInInfo,
                                                   HttpServletRequest request,
                                                   DateRange dateRange,
                                                   String mohOffice, String useProviderMOH,
                                                   String currentUser,
                                                   ProviderBillCenter oriBillCenter) {
        StringBuilder value = new StringBuilder();
        List<OhipClaimFileService> writers = new ArrayList<>();
        boolean wroteAny = false;
        for (int i = 0; i < grpProviders.size(); i++) {
            BillingProviderDto dataProvider = grpProviders.get(i);
            if (!groupNo.equals(dataProvider.getBillingGroupNo())) continue;
            OhipClaimFileService objFile = newFileWriter(request, dateRange,
                    dataProvider.getProviderNo(),
                    prep.getOhipfilename(diskId),
                    prep.getHtmlfilename(diskId, dataProvider.getProviderNo()));
            int headerId = createSoloHeader(prep, dataProvider, diskId, oriBillCenter, mohOffice,
                    currentUser, "" + (i + 1));
            renderNewDiskClaimFile(objFile, dataProvider.getProviderNo(), request, diskId,
                    loggedInInfo, headerId, mohOffice, "on".equals(useProviderMOH));
            // Membership in the group disk is decided by claim items, not by the
            // dollar total: $0 tracking codes and items that net to $0 are still
            // claims OHIP must receive, and skipping them left those claims
            // unsubmitted and unbilled. Members with no items contribute no batch
            // (header + trailer) to the OHIP file and are not finalized.
            if (!hasClaimRecords(objFile)) continue;
            value.append(objFile.getValue());
            writers.add(objFile);
            wroteAny = true;
        }
        return wroteAny ? new GroupDiskGeneration(value.toString(), writers) : null;
    }

    private void writeSingleSoloDisk(BillingDiskCreationService prep, BillingProviderDto dataProvider,
                                      LoggedInInfo loggedInInfo, HttpServletRequest request,
                                      DateRange dateRange, String mohOffice,
                                      String useProviderMOH, String currentUser) {
        int diskId = prep.createNewSoloDiskName(dataProvider.getProviderNo(), currentUser);
        int headerId = prep.createBatchHeader(dataProvider, "" + diskId, mohOffice, "1",
                currentUser);
        OhipClaimFileService objFile = newFileWriter(request, dateRange,
                dataProvider.getProviderNo(),
                prep.getOhipfilename(diskId),
                prep.getHtmlfilename(diskId, dataProvider.getProviderNo()));
        renderNewDiskClaimFile(objFile, dataProvider.getProviderNo(), request, diskId,
                    loggedInInfo, headerId, mohOffice, "on".equals(useProviderMOH));
        writeNewDiskFilesAndFinalize(objFile, diskId);
    }

    private void regenerateGroupDisk(BillingDiskCreationService prep,
                                      List<BillingProviderDto> lProvider,
                                      LoggedInInfo loggedInInfo, HttpServletRequest request,
                                      DateRange dateRange, String mohOffice, String diskId,
                                      String currentUser) {
        StringBuilder value = new StringBuilder();
        List<OhipClaimFileService> writers = new ArrayList<>();
        List<OhipClaimFileService> writersWithClaims = new ArrayList<>();
        Set<Integer> refiledClaims = Set.of();
        List<Integer> unverifiedClaims = List.of();
        Set<Integer> omittedClaims = new HashSet<>();
        int id = Integer.parseInt(diskId);
        for (int i = 0; i < lProvider.size(); i++) {
            BillingProviderDto dataProvider = lProvider.get(i);
            OhipClaimFileService objFile = newFileWriter(request, dateRange,
                    dataProvider.getProviderNo(),
                    prep.getOhipfilename(id),
                    prep.getHtmlfilename(id, dataProvider.getProviderNo()));
            var prepared = prep.prepareBatchHeader(dataProvider, diskId, mohOffice, "" + (i + 1), currentUser);
            objFile.stageRegeneratedBatchHeader(prepared.replacement(), () -> prep.finalizeBatchHeader(prepared));
            objFile.readInBillingNo();
            if (writers.isEmpty()) {
                List<ClaimDiskLink> links = objFile.findGroupClaimLinksOutsideDisk(id);
                refiledClaims = links.stream().filter(ClaimDiskLink::destinationExists)
                        .map(ClaimDiskLink::claimId).collect(Collectors.toUnmodifiableSet());
                unverifiedClaims = links.stream().filter(link -> !link.destinationExists())
                        .map(ClaimDiskLink::claimId).toList();
            }
            objFile.setGroupClaimsRefiledOutsideDisk(refiledClaims);
            objFile.createBillingFileStr(loggedInInfo, prepared.replacement().getId(), BILLING_STATUS_REGEN, false,
                    mohOffice, false, false);
            requireNoFatalClaimError(objFile, dataProvider.getProviderNo());
            omittedClaims.addAll(objFile.getGroupClaimsOmittedByValidation());
            if (hasClaimRecords(objFile)) {
                value.append(objFile.getValue());
                writersWithClaims.add(objFile);
            }
            writers.add(objFile);
        }
        // Clear an old download only when every original claim was explicitly omitted or refiled.
        // A replacement after an omission refreshes all the billable members' previews.
        omittedClaims.addAll(refiledClaims);
        boolean replacingAfterOmission = !omittedClaims.isEmpty() && (!writersWithClaims.isEmpty()
                || (unverifiedClaims.isEmpty() && writers.getFirst().originalFileHasOnlyOmittedClaims(omittedClaims)));
        List<OhipClaimFileService> published = replacingAfterOmission ? writers : writersWithClaims;
        boolean regenerated = !published.isEmpty();
        boolean originalFileKept = !regenerated && writers.getFirst().outputFileExists();
        if (regenerated) {
            writeRegeneratedGroupDiskFileAndFinalize(published, published.getLast(), value.toString(), id);
        } else if (!originalFileKept) {
            // A missing claimless disk still needs an empty file for its listed download.
            writers.getFirst().writeFile("");
        }

        String noClaimsResult = NO_CLAIM_RECORDS_WRITTEN + (originalFileKept ? " The original file was kept." : "");
        String result = noClaimsResult;
        if (regenerated) {
            result = writersWithClaims.isEmpty() ? EMPTY_CLAIM_FILE_WRITTEN : CLAIM_FILE_WRITTEN;
        }
        for (int i = 0; i < writers.size(); i++) {
            addClaimFileWarning(writers.get(i), lProvider.get(i).getProviderNo(), request, regenerated, result);
        }
        if (!refiledClaims.isEmpty()) {
            String refiledResult = regenerated ? " and were left out of this regenerated file."
                    : "." + NO_CLAIM_RECORDS_WRITTEN;
            if (originalFileKept) refiledResult = ". These claims remain in the original file.";
            addGenerationWarning(request, "Disk " + diskId + ": claims " + claimNumbers(refiledClaims)
                    + " were sent again on another disk" + refiledResult);
        }
        if (!unverifiedClaims.isEmpty()) {
            addGenerationWarning(request, "Disk " + diskId + ": claims " + claimNumbers(unverifiedClaims)
                    + " link to a different batch whose disk record is missing. Their batch links were kept."
                    + (regenerated ? " The replacement excluded these claims." : noClaimsResult));
        }
    }

    private static String claimNumbers(Collection<Integer> ids) {
        return ids.stream().sorted().map(String::valueOf).collect(Collectors.joining(", "));
    }

    /**
     * The writer only records layout problems in two message strings that the
     * simulation page used to be the sole reader of; generation published the
     * file anyway and marked the claims billed. A batch-breaking problem now
     * stops this provider before anything is written; claim-level problems the
     * ministry would reject individually are reported as warnings and written.
     */
    static void requireValidClaimFile(OhipClaimFileService writer, String providerNo, HttpServletRequest request) {
        requireNoFatalClaimError(writer, providerNo);
        addClaimFileWarning(writer, providerNo, request, true, CLAIM_FILE_WRITTEN);
    }

    private static void requireNoFatalClaimError(OhipClaimFileService writer, String providerNo) {
        String fatal = plainText(writer.getErrorFatalMsg());
        if (!fatal.isEmpty()) {
            throw new ClaimFileValidationException(providerNo, fatal);
        }
    }

    private static void addClaimFileWarning(OhipClaimFileService writer, String providerNo,
                                            HttpServletRequest request, boolean regenerated, String result) {
        String claimLevel = plainText(writer.getErrorMsg());
        if (!claimLevel.isEmpty()) {
            String context = regenerated ? "" : "Proposed replacement. ";
            addGenerationWarning(request, "Provider " + providerNo + ": " + context + claimLevel + result);
        }
    }

    /**
     * {@link #requireValidClaimFile} for a disk this run has just allocated. The disk
     * row, its filename rows and its headers exist before validation, so a rejected
     * claim file would otherwise leave an empty disk that holds a batch number the
     * ministry never receives. The unpublished disk is retired before the validation
     * error propagates; a failed retirement is attached to it, never allowed to
     * replace it. Regeneration must keep {@link #requireValidClaimFile}: a regenerated
     * disk is already published.
     */
    private void renderNewDiskClaimFile(OhipClaimFileService writer, String providerNo,
                                              HttpServletRequest request, int diskId, LoggedInInfo loggedInInfo,
                                        int headerId, String mohOffice, boolean useProviderMoh) {
        try {
            writer.createBillingFileStr(loggedInInfo, String.valueOf(headerId), BILLING_STATUS_NEW, false,
                    mohOffice, false, useProviderMoh);
            requireValidClaimFile(writer, providerNo, request);
        } catch (RuntimeException invalid) {
            try {
                transactionService.retireUnpublishedDisk(diskId);
            } catch (RuntimeException retirement) {
                invalid.addSuppressed(retirement);
                MiscUtils.getLogger().warn("Could not retire unpublished disk {} after claim file validation failed ({})",
                        diskId, retirement.getClass().getSimpleName());
            }
            throw invalid;
        }
    }

    /** The writer's messages are HTML fragments separated by {@code <br>}. */
    static String plainText(String html) {
        if (html == null) return "";
        return html.replaceAll("(?i)<br\\s*/?>", " ").replaceAll("<[^>]+>", "").replaceAll("\\s+", " ").trim();
    }

    /**
     * A member who is no longer billable (inactive or without an OHIP number) is
     * left out of a regenerated group file while their claims stay marked billed
     * on this disk; say so instead of regenerating silently, and refuse when no
     * member is left.
     */
    private void reportOmittedMembers(String diskId, List<String> all, List<BillingProviderDto> billable, HttpServletRequest request) {
        if (all.isEmpty()) return;
        Set<String> kept = new HashSet<>();
        if (billable != null) for (BillingProviderDto p : billable) kept.add(p.getProviderNo());
        List<String> omitted = all.stream().filter(no -> !kept.contains(no)).distinct().toList();
        if (kept.isEmpty()) {
            throw new BillingValidationException("No billable provider remains on disk " + diskId
                    + " (provider(s) " + String.join(", ", omitted) + " inactive or without an OHIP number); nothing was regenerated.");
        }
        if (!omitted.isEmpty()) {
            addGenerationWarning(request, "Disk " + diskId + ": provider(s) " + String.join(", ", omitted)
                    + " are no longer billable and were left out of the regenerated file; their claims remain marked billed on this disk.");
        }
    }

    /** Collects non-fatal generation problems for the MRI page (request attribute {@code ohipGenerationWarnings}). */
    @SuppressWarnings("unchecked")
    private static void addGenerationWarning(HttpServletRequest request, String message) {
        List<String> warnings = (List<String>) request.getAttribute(GENERATION_WARNINGS_ATTRIBUTE);
        if (warnings == null) {
            warnings = new ArrayList<>();
            request.setAttribute(GENERATION_WARNINGS_ATTRIBUTE, warnings);
        }
        warnings.add(message);
    }

    private void writeNewDiskFilesAndFinalize(OhipClaimFileService writer, int diskId) {
        var outcome = new BillingOnDiskTransactionService.Outcome();
        createNewOutputs(diskId, outcome, files -> {
            writer.writeNewFile(writer.getValue(), files);
            writer.writeNewHtml(writer.getHtmlCode(), files);
            transactionService.finalizeGeneratedDisk(writer, diskId, outcome);
        });
    }

    private void regenerateSoloDiskFilesAndFinalize(OhipClaimFileService writer,
                                                     LoggedInInfo loggedInInfo,
                                                     String headerId,
                                                     String mohOffice,
                                                     int diskId,
                                                     String providerNo,
                                                     HttpServletRequest request) {
        writer.readInBillingNo();
        // Rendering is read-only; preserve the existing files until a complete replacement exists.
        writer.createBillingFileStr(loggedInInfo, headerId, BILLING_STATUS_REGEN, false,
                mohOffice, false, false);
        requireValidClaimFile(writer, providerNo, request);
        var outcome = new BillingOnDiskTransactionService.Outcome();
        boolean renamed = false;
        try {
            writer.backupHtmlForRollback();
            writer.backupFileForRollback();
            renamed = true;
            writer.writeFile(writer.getValue());
            writer.writeHtml(writer.getHtmlCode());
            transactionService.finalizeGeneratedDisk(writer, diskId, outcome);
            writer.discardHtmlBackup();
            writer.retainFileBackup();
        } catch (RuntimeException failure) {
            if (outcome.mayHaveCommitted()) throw uncertainCommit(failure);
            if (renamed) restoreRegeneratedFiles(List.of(writer), writer, failure);
            else writer.discardHtmlBackup();
            throw failure;
        }
    }

    private void writeNewGroupDiskFileAndFinalize(GroupDiskGeneration generation,
                                                   OhipClaimFileService ohipWriter,
                                                   int diskId) {
        var outcome = new BillingOnDiskTransactionService.Outcome();
        createNewOutputs(diskId, outcome, files -> {
            for (OhipClaimFileService writer : generation.writers()) writer.writeNewHtml(writer.getHtmlCode(), files);
            ohipWriter.writeNewFile(generation.claimBody(), files);
            transactionService.finalizeGeneratedDisks(generation.writers(), diskId, outcome);
        });
    }

    private void writeRegeneratedGroupDiskFileAndFinalize(List<OhipClaimFileService> writers,
                                                           OhipClaimFileService ohipWriter,
                                                           String claimBody,
                                                           int diskId) {
        var outcome = new BillingOnDiskTransactionService.Outcome();
        boolean renamed = false;
        try {
            for (OhipClaimFileService writer : writers) writer.backupHtmlForRollback();
            ohipWriter.backupFileForRollback();
            renamed = true;
            for (OhipClaimFileService writer : writers) writer.writeHtml(writer.getHtmlCode());
            ohipWriter.writeFile(claimBody);
            transactionService.finalizeGeneratedDisks(writers, diskId, outcome);
            for (OhipClaimFileService writer : writers) writer.discardHtmlBackup();
            ohipWriter.retainFileBackup();
        } catch (RuntimeException failure) {
            if (outcome.mayHaveCommitted()) throw uncertainCommit(failure);
            if (renamed) restoreRegeneratedFiles(writers, ohipWriter, failure);
            else for (OhipClaimFileService writer : writers) writer.discardHtmlBackup();
            throw failure;
        }
    }

    private static BillingFileWriteException uncertainCommit(RuntimeException cause) {
        return BillingFileWriteException.forReason(BillingFileWriteException.Reason.UNCERTAIN_COMMIT, cause);
    }

    private void createNewOutputs(int diskId, BillingOnDiskTransactionService.Outcome outcome,
                                  java.util.function.Consumer<BillingOutputFiles.NewFiles> operation) {
        try (var files = new BillingOutputFiles.NewFiles()) {
            try {
                operation.accept(files);
            } catch (RuntimeException failure) {
                if (outcome.mayHaveCommitted()) throw uncertainCommit(failure);
                var rollback = files.rollback(failure);
                boolean retirementFailed = false;
                boolean occupied = failure instanceof BillingFileWriteException writeFailure
                        && writeFailure.reason() == BillingFileWriteException.Reason.NEW_OUTPUT_OCCUPIED;
                if (occupied || rollback.independentReplacement()) {
                    // The preallocated disk and child rows must never grant history access to independently supplied bytes.
                    try { transactionService.retireUnpublishedDisk(diskId); }
                    catch (RuntimeException retirement) {
                        failure.addSuppressed(retirement);
                        retirementFailed = true;
                    }
                }
                if (retirementFailed || !rollback.complete()) {
                    throw BillingFileWriteException.forReason(BillingFileWriteException.Reason.RESTORE_FAILED, failure);
                }
                if (!occupied && rollback.independentReplacement()) {
                    throw BillingFileWriteException.forReason(BillingFileWriteException.Reason.NEW_OUTPUT_OCCUPIED, failure);
                }
                throw failure;
            }
        }
    }

    private static void restoreRegeneratedFiles(List<OhipClaimFileService> htmlWriters,
                                                OhipClaimFileService ohipWriter,
                                                RuntimeException originalFailure) {
        boolean incomplete = false;
        try { ohipWriter.restoreRenamedFile(); }
        catch (RuntimeException restoreFailure) {
            incomplete = true;
            originalFailure.addSuppressed(restoreFailure);
        }
        for (OhipClaimFileService writer : htmlWriters) {
            try { writer.restoreHtmlForRollback(); }
            catch (RuntimeException restoreFailure) {
                incomplete = true;
                originalFailure.addSuppressed(restoreFailure);
            }
        }
        if (incomplete) throw BillingFileWriteException.forReason(
                BillingFileWriteException.Reason.RESTORE_FAILED, originalFailure);
    }

    private record GroupDiskGeneration(String claimBody, List<OhipClaimFileService> writers) {
    }

    private static int createSoloHeader(BillingDiskCreationService prep, BillingProviderDto dataProvider,
                                         int diskId, ProviderBillCenter oriBillCenter,
                                         String mohOffice, String currentUser) {
        return createSoloHeader(prep, dataProvider, diskId, oriBillCenter, mohOffice, currentUser,
                "1");
    }

    private static int createSoloHeader(BillingDiskCreationService prep, BillingProviderDto dataProvider,
                                         int diskId, ProviderBillCenter oriBillCenter,
                                         String mohOffice, String currentUser, String seqNum) {
        boolean existBillCenter = oriBillCenter.hasBillCenter(dataProvider.getProviderNo());
        String resolvedMoh = (existBillCenter
                && !oriBillCenter.getBillCenter(dataProvider.getProviderNo()).equals(mohOffice))
                ? oriBillCenter.getBillCenter(dataProvider.getProviderNo())
                : mohOffice;
        return prep.createBatchHeader(dataProvider, "" + diskId, resolvedMoh, seqNum, currentUser);
    }

    private static String resolveMohForRegen(boolean useProviderMOH, String providerNo,
                                              String defaultMOH) {
        if (!useProviderMOH) return defaultMOH;
        ProviderBillCenter pbc = new ProviderBillCenter();
        String billCenter = pbc.getBillCenter(providerNo);
        return (billCenter != null && billCenter.length() == 1) ? billCenter : defaultMOH;
    }

    private OhipClaimFileService newFileWriter(HttpServletRequest request,
                                               DateRange dateRange,
                                               String providerNo,
                                               String ohipFilename,
                                               String htmlFilename) {
        OhipClaimFileService objFile = ohipClaimFileFactory.getObject();
        objFile.setContextPath(request.getContextPath());
        objFile.setDateRange(dateRange);
        objFile.setProviderNo(providerNo);
        objFile.setOhipFilename(ohipFilename);
        objFile.setHtmlFilename(htmlFilename);
        return objFile;
    }

    private static BillingProviderDto findByProviderNo(List<BillingProviderDto> providers,
                                                         String providerNo) {
        for (BillingProviderDto bpd : providers) {
            if (bpd.getProviderNo().equals(providerNo)) return bpd;
        }
        throw new BillingValidationException(
                "Billing disk generation could not resolve provider ["
                        + LogSafe.sanitizeForDisplay(providerNo) + "]");
    }

    /**
     * Whether a generated claim batch contains at least one claim item.
     * Originally reported and fixed for {@code ongenreport.jsp} by Sebastian
     * Ibanez in openo-beta/Open-O PR #2510.
     */
    static boolean hasClaimRecords(OhipClaimFileService objFile) {
        return objFile.getRecordCount() > 0;
    }

    private static boolean isSoloGroupNo(String groupNo) {
        return BillingGroupNumber.isSolo(groupNo);
    }
}
