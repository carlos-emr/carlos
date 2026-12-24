/**
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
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
 * Magenta Health
 * Toronto, Ontario, Canada
 */
package io.github.carlos_emr.carlos.integration.ebs.client.ng;

import java.io.IOException;
import java.io.InputStream;
import java.util.Collection;
import java.util.List;

import org.apache.cxf.attachment.AttachmentDataSource;
import org.apache.cxf.attachment.LazyAttachmentCollection;
import org.apache.cxf.interceptor.Fault;
import org.apache.cxf.message.Message;
import org.apache.cxf.phase.AbstractPhaseInterceptor;
import org.apache.cxf.phase.Phase;
import org.apache.cxf.phase.PhaseInterceptor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Releases response attachment caches and replay, then clears the attachment ThreadLocal.
 * 
 * <h3>Purpose</h3>
 * 
 * This interceptor operates in the {@link Phase#POST_INVOKE} phase and is responsible for 
 * clearing attachments cached in the thread-local storage by the {@link AttachmentCachingInterceptor}. 
 * By doing so, it prevents potential memory leaks and ensures that the cached attachments 
 * are removed after message processing.
 *
 * <h3>Usage</h3>
 * 
 * This interceptor should be added to the interceptor chain following the {@link AttachmentCachingInterceptor} 
 * to ensure that attachments are cleaned up after they are no longer needed.
 */
public class AttachmentCleanupInterceptor extends
		AbstractPhaseInterceptor<Message> {

    private static final Logger logger = LoggerFactory.getLogger(AttachmentCleanupInterceptor.class);

	/**
	 * Constructs an instance of the AttachmentCleanupInterceptor, 
	 * initializing it to the {@link Phase#POST_INVOKE} phase.
	 */
	public AttachmentCleanupInterceptor() {
		super(Phase.POST_INVOKE);
	}

    /** Arms cleanup before processing, including when the inbound-fault chain itself fails. */
    @Override
    public Collection<PhaseInterceptor<? extends Message>> getAdditionalInterceptors() {
        return List.of(new FaultCleanupGuard());
    }

    private static final class FaultCleanupGuard extends AbstractPhaseInterceptor<Message> {
        private FaultCleanupGuard() {
            super(Phase.RECEIVE);
        }

        @Override
        public void handleMessage(Message message) {
            // Keep the replay open until normal completion or a later processing failure.
        }

        @Override
        public void handleFault(Message message) {
            cleanup(message);
        }
    }

	/**
	 * Handles the incoming message by clearing cached attachments.
	 * 
	 * <p/>
	 * 
	 * This method is invoked during the message processing phase and 
	 * calls the {@link AttachmentCachingInterceptor#clear()} method 
	 * to remove cached attachments from the thread-local storage.
	 *
	 * @param message the message for which cached attachments should be cleared
	 * @throws Fault if there is a problem handling the message
	 */
	@Override
	public void handleMessage(Message message) throws Fault {
		cleanup(message);
	}

    static void cleanup(Message message) {
        try {
            DynamicWSS4JInInterceptor.closeAttachmentStreams(message);
            closeLoadedCaches(message);
            DynamicWSS4JInInterceptor.closeReplay(message);
        } finally {
            AttachmentCachingInterceptor.clear();
        }
    }

    /** Closes cached parts that were loaded without handing a reader to WSS4J. */
    private static void closeLoadedCaches(Message message) {
        if (message.getAttachments() instanceof LazyAttachmentCollection attachments) {
            // Inspect only deserialized parts. Iterating the lazy collection itself would read the MIME body.
            for (var attachment : attachments.getLoadedAttachments()) {
                try {
                    var handler = attachment.getDataHandler();
                    if (handler != null && handler.getDataSource() instanceof AttachmentDataSource cache
                            && cache.isCached()) {
                        // CXF releases the spill file when its last reader closes.
                        InputStream reader = cache.getInputStream();
                        if (reader != null) {
                            reader.close();
                        }
                    }
                } catch (IOException | RuntimeException e) {
                    logger.debug("Ignoring failure to close an MCEDT attachment reader: {}", e.getClass().getName());
                }
            }
        }
    }
	
}
