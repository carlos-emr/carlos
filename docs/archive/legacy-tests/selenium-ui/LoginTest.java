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
package tests;

import org.testng.annotations.Test;
import org.testng.Assert;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.support.ui.WebDriverWait;

public class LoginTest extends BaseTest {

    // Test the login successful scenario
    @Test
    public void testLoginSuccessful() {
        WebDriver driver = createHeadlessDriver();
        WebDriverWait wait = createWait(driver);

        try {
            login(driver, wait);

            Assert.assertTrue(isLoginSuccessful(driver));
            System.out.println("Login successful, the current URL is: " + driver.getCurrentUrl());
        } finally {
            driver.quit();
        }
    }

    // Test the login failed scenario - invalid username
    @Test
    public void testLoginFailedWithInvalidUsername() {
        WebDriver driver = createHeadlessDriver();
        WebDriverWait wait = createWait(driver);

        try {
            login(driver, wait, "invaliduser", PASSWORD, PIN);

            Assert.assertFalse(isLoginSuccessful(driver));
            System.out.println("Login failed with invalid username.");
        } finally {
            driver.quit();
        }
    }

    // Test the login failed scenario - invalid password
    @Test
    public void testLoginFailedWithInvalidPassword() {
        WebDriver driver = createHeadlessDriver();
        WebDriverWait wait = createWait(driver);

        try {
            login(driver, wait, USERNAME, "wrongpassword", PIN);

            Assert.assertFalse(isLoginSuccessful(driver));
            System.out.println("Login failed with invalid password.");
        } finally {
            driver.quit();
        }
    }

    // Test the login failed scenario - invalid username and password
    @Test
    public void testLoginFailedWithInvalidUsernameAndPassword() {
        WebDriver driver = createHeadlessDriver();
        WebDriverWait wait = createWait(driver);

        try {
            login(driver, wait, "invaliduser", "wrongpassword", "0000");

            Assert.assertFalse(isLoginSuccessful(driver));
            System.out.println("Login failed with invalid username and password.");
        } finally {
            driver.quit();
        }
    }
}
