/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.casemgmt.service;

/**
 * The editor that submitted a save no longer holds the note's edit lock: the note was moved to
 * another window of the same provider, or its idle lock was handed to another editor. Nothing of
 * the save is stored. The message names no patient, note or provider.
 *
 * @since 2026-12-08
 */
public class NoteLockLostException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public NoteLockLostException() {
        super("The note is being edited in another window. This save was not stored.");
    }
}
