/**
 * Copyright (c) 2012- Centre de Medecine Integree
 * <p>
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
 * Centre de Medecine Integree, Saint-Laurent, Quebec, Canada to be provided
 * as part of the OSCAR McMaster EMR System
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.documentManager;

import java.io.File;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Hashtable;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.IntStream;

import org.springframework.stereotype.Service;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.commn.dao.CtlDocClassDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentsViewModel.Queue;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentsViewModel.QueuedFile;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentsViewModel.RecentPatient;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentsViewModel.RecentProvider;

/** Reads a folder of a queue and opens one of its documents. The caller has checked the right to use the queue. */
@Service
public class IncomingDocumentsViewModelAssembler {

    /**
     * What the user wants to see.
     *
     * @param number the place of the document in the folder; the nearest one is opened if there is no such place
     * @param patients the patients to whom the user has filed last, the latest at the end
     */
    public record Selection(String queueId, String folder, int number, int page, String viewAs, String entryMode,
            List<Integer> patients) {
    }

    private static final int RECENT_PROVIDERS = 10;
    private static final String CONSULTANT_REPORT = "Consultant Report";

    private final QueueDao queues;
    private final CtlDocClassDao classes;
    private final ProviderLabRoutingDao routes;
    private final DemographicDao patients;
    private final UserPropertyDAO properties;

    public IncomingDocumentsViewModelAssembler(QueueDao queues, CtlDocClassDao classes, ProviderLabRoutingDao routes,
            DemographicDao patients, UserPropertyDAO properties) {
        this.queues = queues;
        this.classes = classes;
        this.routes = routes;
        this.patients = patients;
        this.properties = properties;
    }

    /**
     * @throws io.github.carlos_emr.carlos.documentManager.annotation.BoundedPdfTask.BusyException if all places to
     *         read a PDF are taken
     * @throws IOException if the open document cannot be read
     */
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "IncomingDocUtil builds both paths from checked parts of a path, inside the directory of the queues")
    public IncomingDocumentsViewModel assemble(String providerNo, Selection wanted, String error) throws IOException {
        String directory = IncomingDocUtil.getIncomingDocumentFilePath(wanted.queueId(), wanted.folder());
        List<QueuedFile> files = filesOf(directory);
        int number = Math.clamp(wanted.number(), Math.min(1, files.size()), files.size());
        String name = number == 0 ? "" : files.get(number - 1).name();
        int pages = 0;
        String revision = "";
        if (number > 0) {
            File file = new File(IncomingDocUtil.getIncomingDocumentFilePathName(wanted.queueId(), wanted.folder(), name));
            try (IncomingDocumentMutationLock.Lease lease =
                    IncomingDocumentMutationLock.acquire(file, new File(directory))) {
                pages = IncomingDocUtil.getNumOfPages(wanted.queueId(), wanted.folder(), name);
                revision = StoredDocumentRevision.sha256(lease.source().toPath());
            }
        }
        int page = Math.clamp(wanted.page(), Math.min(1, pages), pages);
        boolean fast = "Fast".equals(wanted.entryMode());
        List<String> reportClasses = classes.findUniqueReportClasses();
        return new IncomingDocumentsViewModel(providerNo, wanted.queueId(), queues(), wanted.folder(), files, number,
                name, page, pages, revision, wanted.viewAs(), wanted.entryMode(), error,
                EDocUtil.getIncomingDocTypes(), offered(reportClasses), subClasses(reportClasses),
                fast ? recentPatients(wanted.patients()) : List.of(), fast ? recentProviders(providerNo) : List.of(),
                templateType(providerNo), LocalDate.now().toString());
    }

    private static List<QueuedFile> filesOf(String directory) {
        IncomingDocUtil listing = new IncomingDocUtil();
        List<String> names = listing.getDocList(directory);
        List<String> modified = listing.getPdfListModifiedDate();
        return IntStream.range(0, names.size()).mapToObj(i -> new QueuedFile(names.get(i), modified.get(i))).toList();
    }

    private List<Queue> queues() {
        List<Queue> offered = new ArrayList<>();
        for (Hashtable<?, ?> queue : queues.getQueues()) {
            offered.add(new Queue((Integer) queue.get("id"), (String) queue.get("queue")));
        }
        return offered;
    }

    private static List<String> offered(List<String> reportClasses) {
        Set<String> offered = new LinkedHashSet<>();
        for (String reportClass : reportClasses) {
            offered.add(reportClass.startsWith(CONSULTANT_REPORT) ? CONSULTANT_REPORT : reportClass);
        }
        return List.copyOf(offered);
    }

    /** A consultant report has a subclass of two parts, and each part comes from a list of its own. */
    private List<String> subClasses(List<String> reportClasses) {
        List<String> all = new ArrayList<>();
        List<String> firstParts = new ArrayList<>();
        List<String> secondParts = new ArrayList<>();
        for (String reportClass : reportClasses) {
            List<String> target = switch (reportClass) {
                case CONSULTANT_REPORT + "A" -> firstParts;
                case CONSULTANT_REPORT + "B" -> secondParts;
                default -> all;
            };
            target.addAll(classes.findSubClassesByReportClass(reportClass));
        }
        for (String first : firstParts) {
            for (String second : secondParts) {
                all.add(first + " " + second);
            }
        }
        return all;
    }

    private List<RecentPatient> recentPatients(List<Integer> latestLast) {
        List<RecentPatient> recent = new ArrayList<>();
        for (Integer number : latestLast.reversed()) {
            Demographic patient = patients.getDemographic(number.toString());
            if (patient != null) {
                Provider provider = patient.getProvider();
                recent.add(new RecentPatient(number, patient.getLastName() + ", " + patient.getFirstName() + " ("
                        + patient.getYearOfBirth() + "-" + patient.getMonthOfBirth() + "-" + patient.getDateOfBirth() + ")",
                        patient.getProviderNo(), provider == null ? "" : provider.getFormattedName()));
            }
        }
        return recent;
    }

    private List<RecentProvider> recentProviders(String providerNo) {
        List<Integer> latestFirst = new ArrayList<>(routes.findLastRoutingIdGroupedByProviderAndCreatedByDocCreator(providerNo));
        latestFirst.sort(Comparator.reverseOrder());
        Map<String, RecentProvider> byName = new TreeMap<>();
        for (Integer route : latestFirst.subList(0, Math.min(RECENT_PROVIDERS, latestFirst.size()))) {
            for (Object[] found : routes.findProviderAndLabRoutingById(route)) {
                if (found[0] instanceof Provider provider) {
                    byName.put(provider.getLastName() + " " + provider.getFirstName() + " " + provider.getProviderNo(),
                            new RecentProvider(provider.getProviderNo(), provider.getFirstName(), provider.getLastName(),
                                    initials(provider)));
                }
            }
        }
        return List.copyOf(byName.values());
    }

    private static String initials(Provider provider) {
        StringBuilder initials = new StringBuilder();
        // Names are typed, and two spaces between them are nothing special.
        for (String part : (provider.getLastName() + " " + provider.getFirstName()).trim().split("\\s+")) {
            if (!part.isEmpty()) {
                initials.appendCodePoint(part.codePointAt(0));
            }
        }
        return initials.toString();
    }

    private String templateType(String providerNo) {
        UserProperty stored = properties.getProp(providerNo, UserProperty.DOCUMENT_DESCRIPTION_TEMPLATE);
        return stored != null && UserProperty.USER.equals(stored.getValue()) ? UserProperty.USER : UserProperty.CLINIC;
    }
}
