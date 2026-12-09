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
package io.github.carlos_emr.carlos.clinical.summary;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * {@link SavedSummaryDocumentDao} from the {@code document}, {@code ctl_document} and {@code demographic} tables and the
 * stored file. {@link #lockAndRead} takes {@code SELECT ... FOR UPDATE} on the document's row, so a move or delete of
 * the document waits for a save in progress, and a save waits for one of those.
 *
 * <p>The hash streams the file, so a large original costs no heap. The filename is the stored one, validated as one
 * path component and contained in {@code DOCUMENT_DIR}, as the summary extractor does.</p>
 *
 * @since 2026-12-03
 */
@Repository
public class SavedSummaryDocumentDaoImpl implements SavedSummaryDocumentDao {
    /** A live patient document: the document is active and linked to a patient. */
    private static final String QUERY = """
            select c.module_id, d.docfilename, p.official_lang, p.spoken_lang
            from document d
            join ctl_document c on c.document_no = d.document_no and c.module = 'demographic'
            left join demographic p on p.demographic_no = c.module_id
            where d.document_no = ?1 and d.status = 'A' and c.module_id > 0""";
    /**
     * The same query, holding the rows it read until the transaction ends. MariaDB locks every joined row it reads (the
     * document, its link and the patient row); the saving transaction is short, so that is accepted.
     */
    private static final String QUERY_FOR_UPDATE = """
            select c.module_id, d.docfilename, p.official_lang, p.spoken_lang
            from document d
            join ctl_document c on c.document_no = d.document_no and c.module = 'demographic'
            left join demographic p on p.demographic_no = c.module_id
            where d.document_no = ?1 and d.status = 'A' and c.module_id > 0
            for update""";

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Override
    public Optional<Current> read(int documentNo) {
        return current(single(entityManager.createNativeQuery(QUERY).setParameter(1, documentNo).getResultList()));
    }

    @Override
    public Optional<Current> lockAndRead(int documentNo) {
        return current(single(entityManager.createNativeQuery(QUERY_FOR_UPDATE).setParameter(1, documentNo).getResultList()));
    }

    @Override
    public Optional<Integer> currentOwner(int documentNo) {
        return single(entityManager.createNativeQuery(QUERY).setParameter(1, documentNo).getResultList())
                .map(row -> ((Number) row[0]).intValue());
    }

    private static Optional<Current> current(Optional<Object[]> row) {
        if (row.isEmpty()) return Optional.empty();
        Object[] c = row.get();
        int owner = ((Number) c[0]).intValue();
        String language = DocumentSummaryReviewBinding.noticeLanguage((String) c[2], (String) c[3]);
        return sha256((String) c[1]).map(sha -> new Current(owner, sha, language));
    }

    /** One link only: a document linked to two patients is not one patient's document, so it reads as absent. */
    @SuppressWarnings("unchecked")
    private static Optional<Object[]> single(List<?> rows) {
        return rows.size() == 1 ? Optional.of(((List<Object[]>) rows).get(0)) : Optional.empty();
    }

    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "persisted eDoc filename validated as one path component; real-path containment within DOCUMENT_DIR")
    private static Optional<String> sha256(String filename) {
        try {
            File directory = PathValidationUtils.resolveConfiguredDirectory(
                    CarlosProperties.getInstance().getProperty("DOCUMENT_DIR"), "DOCUMENT_DIR");
            String safeName = PathValidationUtils.validatePathComponent(filename, "stored document filename");
            File file = PathValidationUtils.validateExistingPath(new File(directory, safeName), directory);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream input = new DigestInputStream(Files.newInputStream(file.toPath()), digest)) {
                // The digest is the point; the bytes themselves are discarded.
                input.transferTo(OutputStream.nullOutputStream());
            }
            return Optional.of(HexFormat.of().formatHex(digest.digest()));
        } catch (IOException | SecurityException | IllegalArgumentException | NoSuchAlgorithmException unreadable) {
            // A file that cannot be read cannot be shown to be the one the summary was made from.
            return Optional.empty();
        }
    }
}
