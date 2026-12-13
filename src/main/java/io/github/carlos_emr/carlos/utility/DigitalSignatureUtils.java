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

package io.github.carlos_emr.carlos.utility;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.HexFormat;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.RemovalCause;
import com.github.benmanes.caffeine.cache.Scheduler;
import io.github.carlos_emr.carlos.commn.model.DigitalSignature;
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import io.github.carlos_emr.carlos.managers.DigitalSignatureManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpSessionBindingEvent;
import jakarta.servlet.http.HttpSessionBindingListener;

/** Session-owned signature captures. No submitted value is ever a filesystem path. */
public final class DigitalSignatureUtils {
    public static final String SIGNATURE_REQUEST_ID_KEY = "signatureRequestId";
    public static final int MAX_UPLOAD_BYTES = 5 * 1024 * 1024;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String SESSION_CAPTURES = DigitalSignatureUtils.class.getName();
    private static final Cache<String, Capture> LIVE = Caffeine.newBuilder()
            .maximumSize(10000)
            .expireAfterWrite(Duration.ofMinutes(15))
            .scheduler(Scheduler.systemScheduler())
            .removalListener((String key, Capture capture, RemovalCause reason) -> capture.destroy())
            .build();

    private DigitalSignatureUtils() { }

    /** Issue a 128-bit identifier for one authenticated provider, patient and purpose. */
    public static String issue(HttpSession session, String provider, ModuleType module, int patient) {
        if (session == null || provider == null || provider.isBlank() || module == null || patient <= 0) {
            throw new IllegalArgumentException("Missing signature context");
        }
        byte[] random = new byte[16];
        RANDOM.nextBytes(random);
        String token = HexFormat.of().formatHex(random);
        synchronized (session) {
            SessionCaptures owner = (SessionCaptures) session.getAttribute(SESSION_CAPTURES);
            if (owner == null) {
                owner = new SessionCaptures();
                session.setAttribute(SESSION_CAPTURES, owner);
            }
            var capture = new Capture(owner, token, provider, module, patient);
            owner.add(capture);
        }
        return token;
    }

    /** Only the issuing session retains the actual server-side object. */
    public static Capture find(HttpSession session, String provider, String token) {
        if (session == null || token == null || !token.matches("[0-9a-f]{32}")) {
            return null;
        }
        Capture capture = LIVE.getIfPresent(token);
        return capture != null && capture.provider.equals(provider)
                && session.getAttribute(SESSION_CAPTURES) == capture.owner ? capture : null;
    }

    /** The historical eForm entry point uses the same authorization and encrypted storage as uploads. */
    public static DigitalSignature storeDigitalSignatureFromTempFileToDB(LoggedInInfo actor, String token, int patient) {
        return SpringUtils.getBean(DigitalSignatureManager.class)
                .processAndSaveDigitalSignature(actor, token, patient, ModuleType.E_FORM);
    }

    /** A private, expiring draft. Session invalidation and explicit completion both retire it. */
    private static final class SessionCaptures implements HttpSessionBindingListener {
        private final java.util.Set<Capture> active = java.util.concurrent.ConcurrentHashMap.newKeySet();
        private boolean invalidated;

        synchronized void add(Capture capture) {
            if (invalidated) throw new IllegalStateException("Signature session closed");
            active.add(capture);
            LIVE.put(capture.token, capture);
        }

        @Override
        public synchronized void valueUnbound(HttpSessionBindingEvent event) {
            invalidated = true;
            active.forEach(Capture::discard);
        }
    }

    /** Temporary ink is inaccessible after consumption, eviction, cancellation or logout. */
    public static final class Capture {
        private final SessionCaptures owner;
        private final String token;
        private final String provider;
        private final ModuleType module;
        private final int patient;
        private Path directory;
        private Path file;
        private boolean closed;

        private Capture(SessionCaptures owner, String token, String provider, ModuleType module, int patient) {
            this.owner = owner;
            this.token = token;
            this.provider = provider;
            this.module = module;
            this.patient = patient;
        }

        public ModuleType module() {
            return module;
        }

        public int patient() {
            return patient;
        }

        /** Check current permissions on every upload, preview and save. */
        public boolean writable(LoggedInInfo actor, SecurityInfoManager permissions) {
            String object = switch (module) {
                case CONSULTATION -> "_con";
                case E_FORM -> "_eform";
                case PRESCRIPTION -> "_rx";
            };
            return actor != null && provider.equals(actor.getLoggedInProviderNo())
                    && permissions.hasPrivilege(actor, object, "w", (String) null)
                    && permissions.hasPrivilege(actor, object, "w", Integer.toString(patient))
                    && permissions.isAllowedAccessToPatientRecord(actor, patient);
        }

        /** Save only a complete, bounded upload in an owner-only directory. */
        public synchronized void write(byte[] bytes) throws IOException {
            if (closed || LIVE.getIfPresent(token) != this || bytes.length == 0 || bytes.length > MAX_UPLOAD_BYTES) {
                throw new IOException("Signature capture unavailable");
            }
            if (directory == null) {
                directory = Files.createTempDirectory("carlos-sign-",
                        PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
            }
            if (file == null) {
                file = Files.createTempFile(directory, "capture-", ".jpg",
                        PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
            }
            Files.write(file, bytes);
        }

        /** Return the current draft only while this session's capture is live. */
        public synchronized byte[] read() throws IOException {
            if (closed || file == null || LIVE.getIfPresent(token) != this) {
                return null;
            }
            try (var stream = Files.newInputStream(file)) {
                byte[] bytes = stream.readNBytes(MAX_UPLOAD_BYTES + 1);
                return bytes.length == 0 || bytes.length > MAX_UPLOAD_BYTES ? null : bytes;
            }
        }

        /** Atomically claim the capture for one persistence attempt. */
        public synchronized byte[] take() throws IOException {
            try {
                return read();
            } finally {
                destroy();
            }
        }

        /** End a completed, cancelled or failed operation. */
        public void discard() {
            destroy();
            LIVE.invalidate(token);
        }

        private synchronized void destroy() {
            if (closed) return;
            closed = true;
            owner.active.remove(this);
            try {
                if (file != null) Files.deleteIfExists(file);
                if (directory != null) Files.deleteIfExists(directory);
            } catch (IOException e) {
                MiscUtils.getLogger().warn("Unable to clean up a signature capture ({})", e.getClass().getSimpleName());
            }
        }
    }
}
