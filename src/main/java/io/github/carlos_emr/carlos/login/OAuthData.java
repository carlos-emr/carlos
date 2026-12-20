/**
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (c) 2025. Magenta Health. All Rights Reserved.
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
// src/main/java/oscar/login/OAuthData.java
package io.github.carlos_emr.carlos.login;

import java.util.Collections;
import java.util.List;

public class OAuthData {
  private String applicationName;
  private String applicationURI;
  private String replyTo;
  private String authenticityToken;
  private String oauthToken;
  private List<String> permissions = Collections.emptyList();
  /** Whether the listed permissions limit the app; true only when an operator turned scope enforcement on (#4419). */
  private boolean scopesEnforced = true;
  /** With enforcement off: true when the app is held to the legacy integration endpoints, false when it gets full access. */
  private boolean legacyRestricted = true;

  // getters & setters
  public String getApplicationName()    { return applicationName; }
  public void setApplicationName(String s) { applicationName = s; }
  public String getApplicationURI()     { return applicationURI; }
  public void setApplicationURI(String s) { applicationURI = s; }
  public String getReplyTo()            { return replyTo; }
  public void setReplyTo(String s) { replyTo = s; }
  public String getAuthenticityToken()  { return authenticityToken; }
  public void setAuthenticityToken(String s) { authenticityToken = s; }
  public String getOauthToken()         { return oauthToken; }
  public void setOauthToken(String s) { oauthToken = s; }
  public List<String> getPermissions()  { return permissions; }
  public void setPermissions(List<String> l) { permissions = l; }
  public boolean isScopesEnforced()     { return scopesEnforced; }
  public void setScopesEnforced(boolean b) { scopesEnforced = b; }
  public boolean isLegacyRestricted()   { return legacyRestricted; }
  public void setLegacyRestricted(boolean b) { legacyRestricted = b; }
}
