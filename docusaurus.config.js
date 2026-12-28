/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2025. Magenta Health. All Rights Reserved.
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
 * This software was written for
 * Magenta Health
 * Toronto, Ontario, Canada
 *
 * Modifications by CARLOS Contributors, 2026.
 */
// @ts-check
// Note: type annotations allow type checking and IDEs autocompletion

const {themes} = require('prism-react-renderer');
const lightTheme = themes.github;
const darkTheme = themes.dracula;

/** @type {import('@docusaurus/types').Config} */
const config = {
  title: 'OpenO EMR Documentation',
  tagline: 'Healthcare Electronic Medical Records System',
  favicon: 'img/favicon.ico',

  // Set the production url of your site here
  url: 'https://your-site.com',
  // Set the /<baseUrl>/ pathname under which your site is served
  baseUrl: '/',

  organizationName: 'openosp', // Usually your GitHub org/user name
  projectName: 'openo-emr', // Usually your repo name

  onBrokenLinks: 'warn',
  onBrokenMarkdownLinks: 'warn',

  i18n: {
    defaultLocale: 'en',
    locales: ['en'],
  },

  markdown: {
    // Parse .md as CommonMark and reserve MDX for .mdx files.
    //
    // Docusaurus 3 defaults to compiling every .md file as MDX, which is far
    // stricter than CommonMark: raw XML/XSD samples, `<?xml ... ?>` prologues,
    // `<https://...>` autolinks, HTML comments, and unclosed `<br>` all become
    // hard build errors. Most of docs/ is verbatim imported material -- OHIP and
    // MOH technical specifications under docs/billing/external/ plus archived
    // API notes under docs/archive/ -- where those constructs are the content,
    // not markup we control. Under MDX, 25 of 135 files failed to compile and
    // the docs build could not run at all.
    //
    // 'detect' keeps that content byte-for-byte intact while leaving full MDX
    // available to anything that opts in by using the .mdx extension. No file
    // in docs/ currently uses MDX features (no imports, exports, or JSX
    // components), so nothing loses capability.
    format: 'detect',
  },

  presets: [
    [
      'classic',
      /** @type {import('@docusaurus/preset-classic').Options} */
      ({
        docs: {
          sidebarPath: require.resolve('./sidebars.js'),
          // Remove default docs route to use root
          routeBasePath: '/',
          // Edit URL for your repo
          editUrl: 'https://github.com/openosp/openo-emr/tree/main/',
        },
        blog: false, // Disable blog for API documentation site
        theme: {
          customCss: require.resolve('./src/css/custom.css'),
        },
      }),
    ],
  ],

  themeConfig:
    /** @type {import('@docusaurus/preset-classic').ThemeConfig} */
    ({
      // Replace with your project's social card
      image: 'img/openosp-social-card.jpg',
      navbar: {
        title: 'OpenO EMR',
        logo: {
          alt: 'OpenO EMR Logo',
          src: 'img/logo.svg',
        },
        items: [
          {
            type: 'docSidebar',
            sidebarId: 'tutorialSidebar',
            position: 'left',
            label: 'Documentation',
          },
          {
            href: '/api',
            label: 'API Reference',
            position: 'left',
          },
          {
            href: '/javadoc/index.html',
            label: 'Javadoc',
            position: 'left',
            target: '_blank',
          },
          {
            href: 'https://github.com/openosp/openo-emr',
            label: 'GitHub',
            position: 'right',
          },
        ],
      },
      footer: {
        style: 'dark',
        links: [
          {
            title: 'Docs',
            items: [
              {
                label: 'Getting Started',
                to: '/',
              },
              {
                label: 'API Documentation',
                to: '/api',
              },
              {
                label: 'Javadoc Reference',
                href: '/javadoc/index.html',
              },
            ],
          },
          {
            title: 'Community',
            items: [
              {
                label: 'GitHub',
                href: 'https://github.com/openosp/openo-emr',
              },
              {
                label: 'OpenOSP',
                href: 'https://openosp.ca',
              },
            ],
          },
          {
            title: 'More',
            items: [
              {
                label: 'Password System',
                to: '/Password_System',
              },
              {
                label: 'Struts Actions',
                to: '/struts-actions-detailed',
              },
            ],
          },
        ],
        copyright: `Copyright © ${new Date().getFullYear()} OpenOSP. Built with Docusaurus.`,
      },
      prism: {
        theme: lightTheme,
        darkTheme: darkTheme,
        additionalLanguages: ['java', 'markup', 'sql', 'bash'],
      },
    }),
};

module.exports = config;