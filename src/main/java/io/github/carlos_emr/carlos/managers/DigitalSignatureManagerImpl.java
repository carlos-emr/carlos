/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.utility.LogSafe;

import io.github.carlos_emr.carlos.commn.dao.DigitalSignatureDao;
import io.github.carlos_emr.carlos.commn.model.DigitalSignature;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.utility.DigitalSignatureUtils;
import io.github.carlos_emr.carlos.utility.EncryptionUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Files;
import java.util.Date;
import java.util.Objects;

@Service
@Transactional
public class DigitalSignatureManagerImpl implements DigitalSignatureManager {

    private final DigitalSignatureDao digitalSignatureDao;

    @Autowired
    public DigitalSignatureManagerImpl(DigitalSignatureDao digitalSignatureDao) {
        this.digitalSignatureDao = digitalSignatureDao;
    }


    @Override
    public DigitalSignature getDigitalSignature(int id) {
        DigitalSignature digitalSignature = this.digitalSignatureDao.findDetached(id);

        if (Objects.isNull(digitalSignature) || Objects.isNull(digitalSignature.getSignatureImage())) {
            return digitalSignature;
        }

        // Decryption failure never mutates the record (the old code destructively re-encrypted and
        // persisted the bytes, permanently double-encrypting a merely-undecryptable record).
        StoredImage read = readStoredImage(digitalSignature.getSignatureImage());
        switch (read.form()) {
            case DECRYPTED -> digitalSignature.setSignatureImage(read.image());
            case LEGACY_PLAINTEXT ->
                    logger.warn("Could not decrypt signature ID {}; stored bytes look like a legacy plaintext image, returning as-is", id);
            case UNREADABLE -> {
                logger.error("Could not decrypt signature ID {} and the stored bytes are not a recognizable image "
                        + "(likely encrypted with a currently-unavailable key); returning no image", id, read.failure());
                digitalSignature.setSignatureImage(null);
            }
            // Every form is handled above; an unknown one is never shown as an image.
            default -> digitalSignature.setSignatureImage(null);
        }

        return digitalSignature;
    }

    /** How a stored signature image was read by {@link #readStoredImage}. */
    public enum StoredImageForm {
        /** The stored bytes were decrypted with the signature key: the normal case. */
        DECRYPTED,
        /** They could not be decrypted but are themselves a raster image: a legacy plaintext row. */
        LEGACY_PLAINTEXT,
        /** They could not be decrypted and are not an image (for example, the key is unavailable). */
        UNREADABLE
    }

    /**
     * A stored signature image as read: its form, the printable image (null when
     * {@link StoredImageForm#UNREADABLE}) and the decryption failure, if any.
     */
    public record StoredImage(StoredImageForm form, byte[] image, Exception failure) {
        public StoredImage {
            Objects.requireNonNull(form);
        }

        /** Compares the image by content, not by array identity. */
        @Override
        public boolean equals(Object other) {
            return other instanceof StoredImage that
                    && form == that.form
                    && java.util.Arrays.equals(image, that.image)
                    && Objects.equals(failure, that.failure);
        }

        @Override
        public int hashCode() {
            return 31 * Objects.hash(form, failure) + java.util.Arrays.hashCode(image);
        }

        @Override
        public String toString() {
            return "StoredImage[" + form + "]";
        }
    }

    /**
     * Reads a stored {@code DigitalSignature.signatureImage} value as every printed record shows it:
     * the one decryption path for stored signatures, used by {@link #getDigitalSignature} (the
     * chart's Print, eForm and prescription rendering) and by the CDS export, which prints the
     * signature from the patient's captured row rather than from today's database.
     *
     * <p>The stored value is decrypted with the signature key. When that fails, the stored bytes
     * are only safe to show when they really are a plaintext image (the legacy case). For a
     * genuinely encrypted record whose key is currently unavailable (rotation, outage) the
     * ciphertext is undecodable: returning it would stream garbage as an image, and a signed form
     * would fax or archive with a blank signature block while every check sees success. So the
     * bytes are sniffed: kept only if they look like a real image, otherwise no image is returned
     * and the caller reports the signature as unavailable. Nothing is logged or written here.
     *
     * @param stored the stored value, never null
     * @return how it was read; {@link StoredImage#image()} is null only when unreadable
     */
    public static StoredImage readStoredImage(byte[] stored) {
        Objects.requireNonNull(stored);
        try {
            return new StoredImage(StoredImageForm.DECRYPTED, EncryptionUtils.decrypt(stored), null);
        } catch (Exception e) {
            if (looksLikeImage(stored)) return new StoredImage(StoredImageForm.LEGACY_PLAINTEXT, stored, e);
            return new StoredImage(StoredImageForm.UNREADABLE, null, e);
        }
    }

    /**
     * True when the bytes begin with a known raster-image magic number (JPEG, PNG, GIF, or BMP).
     * Used to distinguish a legacy plaintext signature image from undecryptable ciphertext on the
     * decrypt-failure path so a broken signature is never streamed as a valid image.
     */
    private static boolean looksLikeImage(byte[] bytes) {
        if (bytes == null || bytes.length < 4) {
            return false;
        }
        int b0 = bytes[0] & 0xFF;
        int b1 = bytes[1] & 0xFF;
        int b2 = bytes[2] & 0xFF;
        int b3 = bytes[3] & 0xFF;
        boolean jpeg = b0 == 0xFF && b1 == 0xD8 && b2 == 0xFF;
        boolean png = b0 == 0x89 && b1 == 0x50 && b2 == 0x4E && b3 == 0x47;
        boolean gif = b0 == 0x47 && b1 == 0x49 && b2 == 0x46 && b3 == 0x38;
        boolean bmp = b0 == 0x42 && b1 == 0x4D;
        return jpeg || png || gif || bmp;
    }

    @Override
    public DigitalSignature getDigitalSignatureMetadata(int id) {
        // This is used for authorization before loading signature bytes.
        // Imported -1 rows require the frozen source owner even for legacy callers.
        return this.digitalSignatureDao.findReadableMetadataById(id);
    }

    @Override
    public DigitalSignature saveDigitalSignature(Integer facilityId, String providerNo, Integer demographicNo, byte[] imageData, ModuleType moduleType) {
        // The import preserves historical OSCAR rows with demographicId=-1,
        // but that sentinel is not a valid patient for a NEW signature.
        // Before the compatibility FK migration the database rejected it;
        // keep that write boundary for every caller of this manager.
        if (demographicNo == null || demographicNo <= 0) {
            throw new IllegalArgumentException("A positive patient number is required for a new digital signature");
        }
        DigitalSignature digitalSignature = new DigitalSignature();
        digitalSignature.setDateSigned(new Date());
        digitalSignature.setDemographicId(demographicNo);
        digitalSignature.setFacilityId(facilityId);
        digitalSignature.setProviderNo(providerNo);
        digitalSignature.setModuleType(moduleType);

        try {
            digitalSignature.setSignatureImage(EncryptionUtils.encrypt(imageData));
        } catch (Exception e) {
            throw new RuntimeException("Error while encrypting and saving digital signature.", e);
        }

        this.digitalSignatureDao.persist(digitalSignature);
        logger.debug("Signature saved to database with ID: {}", digitalSignature.getId());

        return digitalSignature;
    }

    private boolean isDigitalSignaturesEnabled() {
        io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao prefs =
                io.github.carlos_emr.carlos.utility.SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao.class);
        return prefs != null && prefs.isReadBooleanPreference(
                io.github.carlos_emr.carlos.commn.model.SystemPreferences.CLINIC_SETTINGS_KEYS.enable_digital_signatures);
    }

    @Override
    public DigitalSignature processAndSaveDigitalSignature(LoggedInInfo loggedInInfo, String signatureRequestId, Integer demographicNo, ModuleType moduleType) {
        if (!isDigitalSignaturesEnabled()) {
            return null;
        }
        // Only a capture made for a page of this session is saved.
        if (!DigitalSignatureUtils.isIssued(loggedInInfo.getSession(), signatureRequestId)) {
            logger.debug("Signature request id was not issued to this session; not saving a signature");
            return null;
        }

        String filename = DigitalSignatureUtils.getTempFilePath(signatureRequestId);
        if (filename == null || filename.isEmpty()) {
            return null;
        }

        try {
            java.io.File baseDirFile = new java.io.File(System.getProperty("java.io.tmpdir"));
            java.io.File validatedFile = PathValidationUtils.validatePath(filename, baseDirFile);
            Path filePath = validatedFile.toPath();

            if (!Files.exists(filePath) || !Files.isRegularFile(filePath)) {
                logger.debug("Signature file not found or not a regular file");
                return null;
            }

            byte[] image = Files.readAllBytes(filePath);
            if (image.length == 0) {
                logger.debug("Signature file is empty");
                return null;
            }

            return this.saveDigitalSignature(
                    io.github.carlos_emr.carlos.utility.ClinicFacilityFallback.getDefaultFacilityId(),
                    loggedInInfo.getLoggedInProviderNo(),
                    demographicNo,
                    image,
                    moduleType
            );
        } catch (FileNotFoundException e) {
            logger.debug("Signature file not found. User probably didn't collect a signature.: {}", LogSafe.exceptionTrace(e));
        } catch (SecurityException e) {
            logger.warn("Blocked unsafe file access attempt.: {}", LogSafe.exceptionTrace(e));
        } catch (Exception e) {
            logger.error("Unexpected error processing digital signature.: {}", LogSafe.exceptionTrace(e));
        }

        return null;
    }

    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    @Override
    public DigitalSignature saveStampSignature(LoggedInInfo loggedInInfo, String providerNo, Integer demographicNo, ModuleType moduleType) {
        if (!isDigitalSignaturesEnabled()) {
            logger.debug("Digital signatures disabled for clinic — stamp not saved");
            return null;
        }

        // Prevent provider impersonation: the stamp must belong to the logged-in user.
        // Objects.equals, not loggedInProvider.equals(...): getLoggedInProviderNo() is nullable, and
        // a null receiver threw an NPE out of this check rather than denying. On a security gate
        // that is the wrong failure — an unattributable session must be refused, not crash the
        // caller. Null never equals a real providerNo, so this now falls through to the deny below.
        String loggedInProvider = loggedInInfo.getLoggedInProviderNo();
        if (!Objects.equals(loggedInProvider, providerNo)) {
            logger.warn("Provider {} attempted to use stamp signature of provider {} — denied",
                    loggedInProvider, providerNo);
            return null;
        }

        String stampFilename = UserProperty.CONSULT_SIGNATURE_PREFIX + providerNo + ".png";
        File imageFolder = new File(CarlosProperties.getInstance().getEformImageDirectory());

        try {
            File stampFile = PathValidationUtils.validatePath(stampFilename, imageFolder);

            if (!stampFile.exists()) {
                logger.debug("Stamp signature file not found");
                return null;
            }

            byte[] imageData = Files.readAllBytes(stampFile.toPath());
            // Emptiness guard, matching saveDigitalSignatureFromTempFile above. Without it a
            // zero-byte stamp file is encrypted and stored as a valid-looking row, and the signature
            // servlet then streams it as a 200 with Content-Length: 0 — a blank signature block on a
            // rendered consult that no gate can see, because the decrypt-failure defence below only
            // inspects bytes that failed to decrypt. Refuse to store what can only render blank.
            if (imageData.length == 0) {
                logger.warn("Stamp signature file is empty; refusing to store it");
                return null;
            }
            return this.saveDigitalSignature(
                    io.github.carlos_emr.carlos.utility.ClinicFacilityFallback.getDefaultFacilityId(),
                    providerNo, demographicNo, imageData, moduleType
            );
        } catch (SecurityException e) {
            logger.warn("Blocked unsafe file access attempt for stamp signature.: {}", LogSafe.exceptionTrace(e));
        } catch (IOException e) {
            logger.error("Error reading stamp signature file: {}", LogSafe.exceptionTrace(e));
        } catch (RuntimeException e) {
            logger.error("Error persisting stamp signature for provider {}: {}", providerNo, LogSafe.exceptionTrace(e));
        }

        return null;
    }

}
