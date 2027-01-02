/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
/**
 * Web tier for the Ontario billing module.
 *
 * <p>Holds the controllers of the ON billing pages. A handler:</p>
 *
 * <ol>
 *   <li>Declares its address, its HTTP methods and the right it needs; a page
 *       that writes takes POST only. A right that depends on the patient or on
 *       the request is checked in the handler
 *       ({@link io.github.carlos_emr.carlos.managers.SecurityInfoManager#hasPrivilege}).</li>
 *   <li>Delegates to <em>exactly one</em> of:
 *       <ul>
 *         <li>{@code billings.ca.on.assembler.*ViewModelAssembler} — for read pages
 *             that build a view model.</li>
 *         <li>{@code billings.ca.on.service.*Service} — for mutation pages
 *             that perform side effects.</li>
 *       </ul>
 *   </li>
 *   <li>Hands the assembled view model to the page as {@code xModel}
 *       (e.g. {@code formModel}, {@code statusModel}).</li>
 *   <li>Returns the name of the page, or a {@code forward:} or
 *       {@code redirect:} address.</li>
 * </ol>
 *
 * <h2>What does <em>not</em> belong here</h2>
 *
 * <ul>
 *   <li>DAO calls — go through an assembler or service.</li>
 *   <li>Business-logic computation — same.</li>
 *   <li>HTML rendering — that's the JSP's job.</li>
 * </ul>
 *
 * @since 2026-04-26
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;
