/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


/*
 * LabUploadController.java
 *
 * Created on June 12, 2007, 2:31 PM
 *
 * To change this template, choose Tools | Template Manager
 * and open the template in the editor.
 */

package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import org.apache.commons.codec.binary.Base64;
import org.apache.commons.io.FileUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadReceiver;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadedFile;
import io.github.carlos_emr.carlos.commn.OtherIdManager;
import io.github.carlos_emr.carlos.commn.dao.OscarKeyDao;
import io.github.carlos_emr.carlos.commn.dao.PublicKeyDao;
import io.github.carlos_emr.carlos.commn.model.OscarKey;
import io.github.carlos_emr.carlos.commn.model.OtherId;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.lab.FileUploadCheck;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.HHSEmrDownloadHandler;
import io.github.carlos_emr.carlos.lab.ca.all.upload.HandlerClassFactory;
import io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.MessageHandler;
import io.github.carlos_emr.carlos.lab.ca.all.util.Utilities;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import javax.crypto.Cipher;
import javax.crypto.CipherInputStream;
import javax.crypto.spec.SecretKeySpec;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.List;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

@PageController
public class LabUploadController extends PageSupport implements UploadReceiver {
    private static final String REQUEST_ATTRIBUTE_AUDIT = "audit";
    private static final String REQUEST_ATTRIBUTE_OUTCOME = "outcome";
    private static final String OUTCOME_EXCEPTION = "exception";

    private final SecurityInfoManager securityInfoManager;

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    protected static Logger logger = MiscUtils.getLogger();
    private final PublicKeyDao publicKeyDao;
    private final OscarKeyDao oscarKeyDao;

    @RequestMapping(path = "/lab/newLabUpload", method = {RequestMethod.GET, RequestMethod.POST})
    // Not the page for a finished upload: a refused file was not processed.
    @Outcome(name = "input", view = "/WEB-INF/jsp/common/uploadRejected.jsp")
    @Outcome(view = "/WEB-INF/jsp/lab/CA/ALL/uploadComplete.jsp")
    public String execute() {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_lab", "w", null)) {
            throw new SecurityException("missing required sec object (_lab)");
        }
        if (uploadValidationError != null) {
            addActionError(uploadValidationError);
            request.setAttribute(REQUEST_ATTRIBUTE_OUTCOME, OUTCOME_EXCEPTION);
            request.setAttribute(REQUEST_ATTRIBUTE_AUDIT, "");
            return SUCCESS;
        }

        String signature = request.getParameter("signature");
        String key = request.getParameter("key");
        String service = request.getParameter("service");
        String outcome = "";
        String audit = "";
        String rejectionReason = null;
        Integer httpCode = 200;

        ArrayList<Object> clientInfo = getClientInfo(service);
        PublicKey clientKey = (PublicKey) clientInfo.get(0);
        String type = (String) clientInfo.get(1);

        // The decrypted copy this request wrote to DOCUMENT_DIR. Until it is handed to the store
        // step (which then owns its cleanup), a failure or rejection here removes it: nothing
        // references it, and each sender retry writes a new copy.
        File saved = null;
        boolean savedHandedOff = false;
        File staged = null;
        try {
            // Validate the uploaded file to prevent path traversal attacks
            if (importFile == null) {
                logger.error("No file provided for upload");
                outcome = OUTCOME_EXCEPTION;
                httpCode = HttpServletResponse.SC_BAD_REQUEST;
                request.setAttribute(REQUEST_ATTRIBUTE_OUTCOME, outcome);
                request.setAttribute(REQUEST_ATTRIBUTE_AUDIT, audit);
                return SUCCESS;
            }

            // Validate file is from an allowed temp directory
            try {
                importFile = PathValidationUtils.validateUpload(importFile);
            } catch (SecurityException e) {
                logger.error("Invalid upload source - potential path traversal");
                outcome = OUTCOME_EXCEPTION;
                httpCode = HttpServletResponse.SC_FORBIDDEN;
                request.setAttribute(REQUEST_ATTRIBUTE_OUTCOME, outcome);
                request.setAttribute(REQUEST_ATTRIBUTE_AUDIT, audit);
                return SUCCESS;
            }

            String fileName = importFile.getName();
            // Authenticate a request-owned temporary copy before writing into DOCUMENT_DIR.
            // createSecureTempFile is owner-only on POSIX; its non-POSIX fallback uses the
            // filesystem defaults. Writing in place below retains the POSIX permissions.
            staged = PathValidationUtils.createSecureTempFile("LabUploadVerify", ".tmp");
            if (staged.getCanonicalFile().toPath().startsWith(
                    PathValidationUtils.getRequiredDocumentDirectory().getCanonicalFile().toPath())) {
                throw new IOException("Lab verification temporary file must be outside DOCUMENT_DIR");
            }
            try (InputStream encrypted = PathValidationUtils.openValidatedUploadInputStream(importFile)) {
                InputStream decrypted = decryptMessage(encrypted, key, clientKey);
                if (decrypted == null) throw new IOException("Lab decryption failed");
                stageDecrypted(decrypted, staged);
            }

            boolean signatureValid = validateSignature(clientKey, signature, staged);
            if (signatureValid) {
                String savedPath;
                try (InputStream verified = new BufferedInputStream(Files.newInputStream(staged.toPath()))) {
                    savedPath = type.equals("PDFDOC")
                            ? Utilities.savePdfFile(verified, fileName) : Utilities.saveFile(verified, fileName);
                }
                if (savedPath == null) {
                    throw new IOException("Lab file save returned no path");
                }
                saved = PathValidationUtils.validateExistingDocumentPath(savedPath);
                // Keep verification of the actual saved bytes and its existing failure mapping.
                // Changing a saved-copy/signature-read fault from 406 to 500 is separate work.
                signatureValid = validateSignature(clientKey, signature, saved);
            }

            if (signatureValid) {
                File file = saved;
                String filePath = file.getPath();
                logger.debug("Validated Successfully");
                MessageHandler msgHandler = HandlerClassFactory.getHandler(type);

                if (type.equals("HHSEMR") && CarlosProperties.getInstance().getProperty("lab.hhsemr.filter_ordering_provider", "false").equals("true")) {
                    logger.info("Applying filter to HHS EMR lab");
                    String hl7Data = FileUtils.readFileToString(file, "UTF-8");
                    HHSEmrDownloadHandler filterHandler = new HHSEmrDownloadHandler();
                    filterHandler.init(hl7Data);
                    OtherId providerOtherId = OtherIdManager.searchTable(OtherIdManager.PROVIDER, "STAR", filterHandler.getClientRef());
                    if (providerOtherId == null) {
                        logger.info("Filtering out HHS EMR lab: client reference has no matching provider");
                        outcome = "uploaded";
                        request.setAttribute("outcome", outcome);
                        // Kept deliberately, as before: the filtered lab is acknowledged, not failed.
                        savedHandedOff = true;
                        return SUCCESS;
                    }
                }


                java.util.concurrent.atomic.AtomicReference<String> parsedAudit = new java.util.concurrent.atomic.AtomicReference<>();
                // A failed duplicate lookup throws LookupFailedException, answered 500 below: a
                // database fault must never be answered "uploaded previously", which senders treat
                // as delivered.
                File documentDir = PathValidationUtils.getRequiredDocumentDirectory();
                // From here storeSavedFileIfNew owns the file: it removes it unless a stored lab may use it.
                savedHandedOff = true;
                FileUploadCheck.StoreOutcome stored = FileUploadCheck.storeSavedFileIfNew(file,
                        documentDir, file.getName(), "0", checksumId -> {
                            if (msgHandler == null) {
                                return false;
                            }
                            parsedAudit.set(msgHandler.parse(loggedInInfo, service, file.getPath(),
                                    checksumId, request.getRemoteAddr()));
                            return parsedAudit.get() != null;
                        });
                if (stored == FileUploadCheck.StoreOutcome.STORED) {
                    audit = parsedAudit.get();
                    outcome = "uploaded";
                    httpCode = HttpServletResponse.SC_OK;
                } else if (stored == FileUploadCheck.StoreOutcome.ALREADY_RECORDED) {
                    outcome = "uploaded previously";
                    httpCode = HttpServletResponse.SC_CONFLICT;
                } else if (msgHandler != null && msgHandler.isNotApplied()) {
                    // The outcome tells the sender that nothing was stored and that the same file is
                    // still accepted. The status stays 200, as for a filtered lab above: a hospital's
                    // feed also names patients the clinic never had, and a failure would hold it up.
                    outcome = "not applied";
                    audit = msgHandler.getRejectionReason();
                    httpCode = HttpServletResponse.SC_OK;
                } else {
                    // A handler may name the rejected part of a batch (fixed text, no PHI). Without
                    // one, the release contract is an empty audit, never null.
                    rejectionReason = msgHandler == null ? null : msgHandler.getRejectionReason();
                    if (rejectionReason != null) audit = rejectionReason;
                    outcome = "upload failed";
                    httpCode = HttpServletResponse.SC_INTERNAL_SERVER_ERROR;
                }
            } else {
                logger.info("failed to validate");
                outcome = "validation failed";
                httpCode = HttpServletResponse.SC_NOT_ACCEPTABLE;
            }
        } catch (Exception e) {
            logger.error("Error: {}", LogSafe.exceptionTrace(e));
            outcome = OUTCOME_EXCEPTION;
            httpCode = HttpServletResponse.SC_INTERNAL_SERVER_ERROR;
        } finally {
            // This never owns the saved document. The current store/rollback logic does.
            deleteStaged(staged);
        }
        if (saved != null && !savedHandedOff) {
            discardSaved(saved);
        }
        request.setAttribute(REQUEST_ATTRIBUTE_OUTCOME, outcome);
        request.setAttribute(REQUEST_ATTRIBUTE_AUDIT, audit);

        if (request.getParameter("use_http_response_code") != null) {
            // A named rejection is answered with the same XML result view (outcome and audit),
            // under its failure status, so a sender reading the status can also read which
            // message of the batch was refused. sendError would drop the reason (errorpage.jsp
            // never renders it outside DISPLAY_ERROR).
            if (httpCode < HttpServletResponse.SC_BAD_REQUEST || rejectionReason != null) {
                // A delivered lab must reach the sender as 200. sendError(200) dispatched to
                // errorpage.jsp, which normalizes every status below 400 to 500, so each delivery
                // was answered as a failure and the sender's retry then drew 409 (#4086). Answer
                // with the normal result view, which carries the outcome and audit.
                response.setStatus(httpCode);
                return SUCCESS;
            }
            try {
                response.sendError(httpCode, outcome);
            } catch (IOException e) {
                logger.error("Error: {}", LogSafe.exceptionTrace(e));
            }
            return (null);
        } else return SUCCESS;
    }

    public LabUploadController(SecurityInfoManager securityInfoManager, PublicKeyDao publicKeyDao,
            OscarKeyDao oscarKeyDao) {
        this.securityInfoManager = securityInfoManager;
        this.publicKeyDao = publicKeyDao;
        this.oscarKeyDao = oscarKeyDao;
    }

    /** Writes into the already-created temporary file without recreating its permissions. */
    static void stageDecrypted(InputStream decrypted, File staged) throws IOException {
        try (InputStream in = decrypted;
                OutputStream out = Files.newOutputStream(staged.toPath(),
                        StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
            in.transferTo(out);
        }
    }

    // A cleanup failure must not replace the existing response or delete a stored document.
    private static void deleteStaged(File staged) {
        if (staged == null) return;
        try {
            Files.deleteIfExists(staged.toPath());
        } catch (IOException | RuntimeException e) {
            logger.error("Could not remove staged lab upload; temporary copy requires cleanup: {}", LogSafe.exceptionTrace(e));
        }
    }

    // Best effort: the outcome is already decided and a failed delete is logged by the helper.
    private static void discardSaved(File saved) {
        try {
            FileUploadCheck.discardUnreferenced(saved, PathValidationUtils.getRequiredDocumentDirectory());
        } catch (IOException | RuntimeException e) {
            logger.warn("Could not resolve DOCUMENT_DIR to remove an unstored lab upload: {}",
                    LogSafe.exceptionTrace(e));
        }
    }

    /*
     * Decrypt the encrypted message and return the original version of the message as an InputStream
     */
    // ECB_MODE / CIPHER_INTEGRITY: the payload cipher below is the one the external lab
    // senders encrypt with, and this receiver only decrypts. Substituting an authenticated
    // mode here unilaterally would reject every message those senders produce, so the
    // migration to a versioned AES-GCM format is coordinated in issue #3413 (which names a
    // local replacement as an explicit non-goal). The finding is accepted and tracked there,
    // not dismissed: remove this suppression together with the legacy format.
    @SuppressFBWarnings(value = {"ECB_MODE", "CIPHER_INTEGRITY"}, justification = "legacy lab upload transport format dictated by external senders; decrypt-only receiver, authenticated-encryption migration tracked in issue #3413")
    public InputStream decryptMessage(InputStream is, String skey, PublicKey pkey) {

        // Decrypt the secret key and the message
        try {

            // retrieve the servers private key
            PrivateKey key = getServerPrivate();

            // Decrypt the secret key using the servers private key
            // NOTE: PKCS1Padding (PKCS#1 v1.5) is theoretically vulnerable to Bleichenbacher
            // padding oracle attacks. OAEP padding (RSA/ECB/OAEPWithSHA-256AndMGF1Padding)
            // would be more secure, but this protocol is dictated by the external lab system
            // sender which encrypts with PKCS#1 v1.5. Changing the padding here would break
            // decryption of incoming lab uploads. This is decrypt-only (not encrypt), which
            // limits the attack surface. If the external protocol is ever updated, migrate to OAEP.
            Cipher cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding"); // NOPMD HardCodedCryptoKey — JCA name, not key material // nosemgrep: java.lang.security.audit.crypto.ecb-cipher.ecb-cipher -- "ECB" is JCA convention for RSA single-block, not AES-ECB mode; PKCS#1v1.5 constraint documented above
            cipher.init(Cipher.DECRYPT_MODE, key);
            byte[] newSecretKey = cipher.doFinal(Base64.decodeBase64(skey));

            // Decrypt the message using the secret key
            SecretKeySpec skeySpec = new SecretKeySpec(newSecretKey, "AES");
            Cipher msgCipher = Cipher.getInstance("AES");
            msgCipher.init(Cipher.DECRYPT_MODE, skeySpec);

            is = new CipherInputStream(is, msgCipher);

            // Return the decrypted message
            return (new BufferedInputStream(is));

        } catch (Exception e) {
            logger.error("Could not decrypt the message: {}", LogSafe.exceptionTrace(e));
            return (null);
        }
    }

    /*
     * Check that the signature 'sigString' matches the message InputStream 'msgIS' thus verifying that the message has not been altered.
     */
    public static boolean validateSignature(PublicKey key, String sigString, File input) {
        byte[] buf = new byte[1024];

        try {

            try (InputStream msgIs = new FileInputStream(input)) {
                // MD5WithRSA is required by the external lab upload protocol for signature
                // verification. Do not change without coordinating with all lab data senders.
                Signature sig = Signature.getInstance("MD5WithRSA"); // nosemgrep: java.lang.security.audit.crypto.weak-hash -- external lab protocol requirement
                sig.initVerify(key);

                // Read in the message bytes and update the signature
                int numRead = 0;
                while ((numRead = msgIs.read(buf)) >= 0) {
                    sig.update(buf, 0, numRead);
                }

                return (sig.verify(Base64.decodeBase64(sigString)));
            }

        } catch (Exception e) {
            logger.debug("Could not validate signature: {}", LogSafe.exceptionTrace(e));
            MiscUtils.getLogger().error("Error validating signature: {}", LogSafe.exceptionTrace(e));
            return (false);
        }
    }

    /*
     * Retrieve the clients public key from the database
     */
    public ArrayList<Object> getClientInfo(String service) {

        PublicKey Key = null;
        String keyString = "";
        String type = "";
        byte[] publicKey;
        ArrayList<Object> info = new ArrayList<Object>();

        try {
            io.github.carlos_emr.carlos.commn.model.PublicKey publicKeyObject = publicKeyDao.find(service);

            if (publicKeyObject != null) {
                keyString = publicKeyObject.getBase64EncodedPublicKey();
                type = publicKeyObject.getType();
            }

            publicKey = Base64.decodeBase64(keyString);
            X509EncodedKeySpec pubKeySpec = new X509EncodedKeySpec(publicKey);
            KeyFactory keyFactory = KeyFactory.getInstance("RSA");
            Key = keyFactory.generatePublic(pubKeySpec);

            info.add(Key);
            info.add(type);

        } catch (Exception e) {
            logger.error("Could not retrieve private key: {}", LogSafe.exceptionTrace(e));
        }
        return (info);
    }

    /*
     * Retrieve the servers private key from the database
     */
    private PrivateKey getServerPrivate() {

        PrivateKey Key = null;
        byte[] privateKey;

        try {
            OscarKey oscarKey = oscarKeyDao.find("oscar");
            privateKey = Base64.decodeBase64(oscarKey.getPrivateKey());
            PKCS8EncodedKeySpec privKeySpec = new PKCS8EncodedKeySpec(privateKey);
            KeyFactory keyFactory = KeyFactory.getInstance("RSA");
            Key = keyFactory.generatePrivate(privKeySpec);
        } catch (Exception e) {
            logger.error("Could not retrieve private key: {}", LogSafe.exceptionTrace(e));
        }
        return (Key);
    }

    private File importFile;
    private String uploadValidationError;

    @Override
    public void withUploadedFiles(List<UploadedFile> uploadedFiles) {
        if (uploadedFiles != null && !uploadedFiles.isEmpty()) {
            UploadedFile uploaded = uploadedFiles.get(0);
            this.importFile = PathValidationUtils.validateUploadContent(uploaded.getContent());
            try {
                PathValidationUtils.validateStrictFileName(uploaded.getOriginalName());
            } catch (FileValidationException e) {
                this.uploadValidationError = PathValidationUtils.INVALID_FILENAME_MESSAGE;
            }
        }
    }

    public File getImportFile() {
        return importFile;
    }

    public void setImportFile(File importFile) {
        this.importFile = importFile;
    }
}
