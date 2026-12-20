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
package io.github.carlos_emr.carlos.prescript.sig;

/**
 * A region of a direction string: inclusive {@code start}, exclusive {@code end}.
 *
 * <p>Parsers hand each other spans, not regular-expression match objects, so a match never
 * leaves the class whose pattern produced it. A span carries offsets only; the reader takes the
 * text from the string the span was read in.
 *
 * @param start int inclusive start offset
 * @param end   int exclusive end offset
 * @since 2026-12-20
 */
public record TextSpan(int start, int end) {}
