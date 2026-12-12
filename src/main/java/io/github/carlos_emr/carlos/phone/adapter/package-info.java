/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
/**
 * Adapters between {@link io.github.carlos_emr.carlos.phone.PhoneNumber} and the structures other
 * standards use for a telephone number: HL7 v2 {@code XTN}, FHIR {@code ContactPoint} and the Ontario
 * CDS phone elements.
 *
 * <p>The composers take a number and give the text or fill the structure a standard asks for; they
 * reuse {@code PhoneNumber}'s own readable form and never format a number themselves. The parsers
 * take the pieces a sender filled and give back the raw text to hand to
 * {@link io.github.carlos_emr.carlos.phone.PhoneNumberParser}; they never store or fix anything, so a
 * value read through them gets the same rules as one typed. The classes take plain strings where they
 * can, so they serve callers on any HAPI version structure. Phone values are PHI and are never logged here.
 */
package io.github.carlos_emr.carlos.phone.adapter;
