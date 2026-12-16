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

/**
 * Told after saved summaries were hard-deleted, in the deleting transaction's after-commit phase, so the background
 * planner (S3) can drop anything it queued for them. A listener must not throw; one that does is logged and the
 * others still run.
 *
 * @since 2026-12-03
 */
public interface SavedSummaryWithdrawalListener {
    /**
     * Why rows were withdrawn. A change to the document's bytes is not one: per Ben, a summary of older bytes is kept as
     * a stale row (never shown as current, never approvable), since its key no longer matches; nor is an edit to the
     * document's description or other metadata, which leaves the bytes, and so the key, unchanged.
     */
    enum Reason { DOCUMENT_DELETED, DOCUMENT_MOVED, PATIENT_OPTED_OUT }

    /**
     * @param documentNoOrNull the document, or {@code null} when every summary of the patient went
     * @param demographicNo the patient
     * @param reason why
     */
    void onWithdrawn(Integer documentNoOrNull, int demographicNo, Reason reason);
}
