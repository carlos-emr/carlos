<%--


    Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 2
    of the License, or (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program; if not, write to the Free Software
    Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

    This software was written for
    Centre for Research on Inner City Health, St. Michael's Hospital,
    Toronto, Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>


<script type="text/javascript">
// In ChartSpace's notes frame (#4349) the encounter window is the ChartSpace page holding the frame,
// so it is the one whose opener is refreshed and which closes; otherwise it is this window, as
// before. Any other page around the chart (a portal, another origin) is never closed.
var encounterWindow = window;
try {
    if (window.top && window.top !== window && window.top.ChartSpace) {
        encounterWindow = window.top;
    }
} catch (otherOrigin) {
    // A page of another origin around the chart is not ChartSpace.
}
// Check if the parent window (window.opener) is available
if (encounterWindow.opener) {
    // Reload the parent window to ensure it reflects the latest changes
    encounterWindow.opener.location.reload(true);
}
encounterWindow.close();
</script>
