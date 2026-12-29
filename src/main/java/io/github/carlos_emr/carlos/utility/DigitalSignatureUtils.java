/**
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.utility;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.StandardOpenOption;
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
    private static final Object OWNER_CREATION = new Object();
    /** Ceiling for a session the container never times out ({@code getMaxInactiveInterval() <= 0}). */
    static final Duration LONGEST_IDLE_CAPTURE = Duration.ofHours(12);
    // A capture is issued when the form is drawn and used only when the provider signs and saves,
    // which on a long consultation or eForm can be well after a fixed few minutes. It therefore
    // lasts as long as its session would idle, counted from its own last use; logout,
    // invalidation and passivation still retire it at once (SessionCaptures).
    private static final Cache<String, Capture> LIVE = Caffeine.newBuilder()
            .maximumSize(10000)
            .expireAfter(new com.github.benmanes.caffeine.cache.Expiry<String, Capture>() {
                @Override
                public long expireAfterCreate(String token, Capture capture, long now) {
                    return capture.idle.toNanos();
                }

                @Override
                public long expireAfterUpdate(String token, Capture capture, long now, long remaining) {
                    return capture.idle.toNanos();
                }

                @Override
                public long expireAfterRead(String token, Capture capture, long now, long remaining) {
                    return capture.idle.toNanos();
                }
            })
            .scheduler(Scheduler.systemScheduler())
            .removalListener((String key, Capture capture, RemovalCause reason) -> capture.destroy())
            .build();

    // A lost HTTP response can be retried without persisting the same image twice.
    private static final Cache<String, Capture> SAVED = Caffeine.newBuilder()
            .maximumSize(10000).expireAfterWrite(Duration.ofMinutes(15)).build();

    private DigitalSignatureUtils() { }

    /** Issue a 128-bit identifier for one authenticated provider, patient and purpose. */
    public static String issue(HttpSession session, String provider, ModuleType module, int patient) {
        if (session == null || provider == null || provider.isBlank() || module == null || patient <= 0) {
            throw new IllegalArgumentException("Missing signature context");
        }
        byte[] random = new byte[16];
        RANDOM.nextBytes(random);
        String token = HexFormat.of().formatHex(random);
        SessionCaptures owner = (SessionCaptures) session.getAttribute(SESSION_CAPTURES);
        if (owner == null) {
            // A servlet container can present different facades for the same session.
            synchronized (OWNER_CREATION) {
                owner = (SessionCaptures) session.getAttribute(SESSION_CAPTURES);
                if (owner == null) {
                    owner = new SessionCaptures();
                    session.setAttribute(SESSION_CAPTURES, owner);
                }
            }
        }
        owner.add(new Capture(owner, token, provider, module, patient, idleWindow(session)));
        return token;
    }

    /** The session's own idle timeout, or the ceiling when it has none. */
    static Duration idleWindow(HttpSession session) {
        int seconds = session.getMaxInactiveInterval();
        if (seconds <= 0) return LONGEST_IDLE_CAPTURE;
        Duration idle = Duration.ofSeconds(seconds);
        return idle.compareTo(LONGEST_IDLE_CAPTURE) > 0 ? LONGEST_IDLE_CAPTURE : idle;
    }

    /** Completed captures are available only for retries of the exact same upload. */
    public static Capture forUpload(HttpSession session, String provider, String token) {
        Capture pending = find(session, provider, token);
        if (pending != null || session == null || token == null) return pending;
        Capture saved = SAVED.getIfPresent(token);
        return saved != null && saved.provider.equals(provider)
                && session.getAttribute(SESSION_CAPTURES) == saved.owner ? saved : null;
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
    private static final class SessionCaptures implements HttpSessionBindingListener,
            jakarta.servlet.http.HttpSessionActivationListener, java.io.Serializable {
        @java.io.Serial
        private static final long serialVersionUID = 1L;
        private final transient java.util.Set<Capture> active = java.util.concurrent.ConcurrentHashMap.newKeySet();
        private transient boolean invalidated;

        // Drafts and open channels belong to one live session in this process.
        @java.io.Serial
        private Object readResolve() {
            return new SessionCaptures();
        }

        synchronized void add(Capture capture) {
            if (invalidated) throw new IllegalStateException("Signature session closed");
            active.add(capture);
            LIVE.put(capture.token, capture);
        }

        @Override
        public void valueUnbound(HttpSessionBindingEvent event) {
            retire();
        }

        @Override
        public void sessionWillPassivate(jakarta.servlet.http.HttpSessionEvent event) {
            retire();
        }

        private synchronized void retire() {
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
        private final Duration idle;
        private Path directory;
        private Path file;
        private SeekableByteChannel channel;
        private boolean closed;
        private final java.util.concurrent.atomic.AtomicBoolean uploading = new java.util.concurrent.atomic.AtomicBoolean();
        private byte[] savedDigest;
        private Integer savedId;

        private Capture(SessionCaptures owner, String token, String provider, ModuleType module, int patient,
                        Duration idle) {
            this.owner = owner;
            this.token = token;
            this.provider = provider;
            this.module = module;
            this.patient = patient;
            this.idle = idle;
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

        /** Claim the whole upload through persistence. Concurrent requests must retry. */
        public boolean beginUpload() {
            return uploading.compareAndSet(false, true);
        }

        public void endUpload() {
            uploading.set(false);
        }

        public synchronized Integer savedId(byte[] bytes) {
            if (savedId == null) return null;
            if (!java.security.MessageDigest.isEqual(savedDigest, digest(bytes))) {
                throw new IllegalArgumentException("Capture already saved with different content");
            }
            return savedId;
        }

        public synchronized void remember(byte[] bytes, int id) {
            savedDigest = digest(bytes);
            savedId = id;
            SAVED.put(token, this);
        }

        private static byte[] digest(byte[] bytes) {
            try {
                return java.security.MessageDigest.getInstance("SHA-256").digest(bytes);
            } catch (java.security.NoSuchAlgorithmException unavailable) {
                throw new IllegalStateException(unavailable);
            }
        }

        public synchronized void write(byte[] bytes) throws IOException {
            if (closed || LIVE.getIfPresent(token) != this || bytes.length == 0 || bytes.length > MAX_UPLOAD_BYTES) {
                throw new IOException("Signature capture unavailable");
            }
            if (channel == null) {
                directory = Files.createTempDirectory("carlos-sign-",
                        PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
                file = Files.createTempFile(directory, "capture-", ".jpg",
                        PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
                // Unlink before writing any ink. On POSIX the last close, including process exit,
                // releases the underlying file even when no session or cache callback runs.
                channel = Files.newByteChannel(file, StandardOpenOption.READ, StandardOpenOption.WRITE);
                Files.delete(file);
                Files.delete(directory);
                file = null;
                directory = null;
            }
            channel.truncate(0).position(0);
            ByteBuffer source = ByteBuffer.wrap(bytes);
            while (source.hasRemaining()) channel.write(source);
        }

        public synchronized byte[] read() throws IOException {
            if (closed || channel == null || LIVE.getIfPresent(token) != this) return null;
            long size = channel.size();
            if (size <= 0 || size > MAX_UPLOAD_BYTES) return null;
            ByteBuffer result = ByteBuffer.allocate((int) size);
            channel.position(0);
            while (result.hasRemaining()) {
                if (channel.read(result) < 0) throw new IOException("Incomplete signature capture");
            }
            return result.array();
        }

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
                if (channel != null) channel.close();
                if (file != null) Files.deleteIfExists(file);
                if (directory != null) Files.deleteIfExists(directory);
            } catch (IOException e) {
                MiscUtils.getLogger().warn("Unable to clean up a signature capture ({})", e.getClass().getSimpleName());
            }
        }
    }
}
