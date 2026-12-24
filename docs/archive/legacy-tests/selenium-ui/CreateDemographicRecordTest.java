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
import org.openqa.selenium.By;
import org.openqa.selenium.NoSuchElementException;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.Select;
import org.openqa.selenium.support.ui.WebDriverWait;
import java.util.Set;

public class CreateDemographicRecordTest extends BaseTest {

    // Test the create demographic record successful scenario
    @Test
    public void createDemographicRecordSuccessful() throws InterruptedException {
        WebDriver driver = createHeadlessDriver();
        WebDriverWait wait = createWait(driver);

        try {
            // Login
            login(driver, wait);
            Assert.assertTrue(isLoginSuccessful(driver));
            System.out.println("Login successful, the current URL is: " + driver.getCurrentUrl());

            // Click on the 'Search' tab on the menu bar
            WebElement searchTab = wait.until(ExpectedConditions.visibilityOfElementLocated(By.xpath("//a[contains(@onclick, \"popupPage2('../demographic/search.jsp');\")]")));
            searchTab.click();
            System.out.println("Search demographic page open successful.");

            // Store the current window handle
            String mainWindowHandle = driver.getWindowHandle();

            // Switch to the search demographic window
            wait.until(ExpectedConditions.numberOfWindowsToBe(2));
            Set<String> allWindowHandles = driver.getWindowHandles();
            for (String windowHandle : allWindowHandles) {
                if (!windowHandle.equals(mainWindowHandle)) {
                    driver.switchTo().window(windowHandle);
                    break;
                }
            }

            // Ensure the URL of the search demographic window is correct
            wait.until(ExpectedConditions.urlContains("demographic/search.jsp"));

            // Click the "All" button to get the patients listed
            WebElement allButton = wait.until(ExpectedConditions.visibilityOfElementLocated(By.xpath("//input[@type='button' and @value='All']")));
            allButton.click();

            // Click the "Create Demographic" button to open the create new demographic record window
            WebElement createDemographicButton = wait.until(ExpectedConditions.visibilityOfElementLocated(By.cssSelector(".createNew a[title]")));
            createDemographicButton.click();
            Assert.assertTrue(driver.getCurrentUrl().contains("demographic/demographicaddarecordhtm.jsp"));
            System.out.println("Create demographic window opened successfully, the current URL is: " + driver.getCurrentUrl());

            // Fill out the form fields to create a new demographic record
            WebElement firstNameField = wait.until(ExpectedConditions.visibilityOfElementLocated(By.name("first_name")));
            WebElement lastNameField = driver.findElement(By.name("last_name"));
            WebElement dobYearField = driver.findElement(By.name("year_of_birth"));

            // Select dropdown options
            Select titleSelect = new Select(driver.findElement(By.name("title")));
            titleSelect.selectByVisibleText("Ms");
            Select genderSelect = new Select(driver.findElement(By.name("sex")));
            genderSelect.selectByVisibleText("Female");

            firstNameField.sendKeys("Sophia");
            lastNameField.sendKeys("White");
            dobYearField.sendKeys("1999");

            // Submit the form to create the demographic record
            WebElement saveButton = driver.findElement(By.cssSelector("input[type='submit'][value='Add Record']"));
            saveButton.click();

            // Check for encountering 500 error
            boolean is500Error = false;
            try {
                WebElement errorElement = driver.findElement(By.xpath("//*[contains(text(), 'Looks like something went wrong...')]"));
                if (errorElement.isDisplayed()) {
                    is500Error = true;
                    System.out.println("500 error encountered while saving master record.");
                    Assert.fail("500 error encountered while saving master record.");
                }
            } catch (NoSuchElementException e) {
                System.out.println("No 500 error encountered.");
            }

            if (!is500Error) {
                Assert.assertTrue(driver.getCurrentUrl().contains("demographic/demographicaddarecord.jsp"));
                System.out.println("Demographic record created successfully.");
            }

            // Display the confirmation page for 2 sec
            Thread.sleep(2000);

            // Locate and click the "Go to Record" button
            WebElement goToRecordButton = wait.until(ExpectedConditions.visibilityOfElementLocated(By.xpath("//a[contains(@href, 'demographiccontrol.jsp?demographic_no=')]")));
            goToRecordButton.click();

            // Check for encountering 500 error
            is500Error = false;
            try {
                WebElement errorElement = driver.findElement(By.xpath("//*[contains(text(), 'Looks like something went wrong...')]"));
                if (errorElement.isDisplayed()) {
                    is500Error = true;
                    System.out.println("500 error encountered while returning to master record.");
                    Assert.fail("500 error encountered while returning to master record.");
                }
            } catch (NoSuchElementException e) {
                System.out.println("No 500 error encountered.");
            }

            if (!is500Error) {
                Assert.assertTrue(driver.getCurrentUrl().contains("demographic/demographiccontrol.jsp"));
                System.out.println("Navigated to the demographic record successfully.");
            }

            // Display the master record for 2 sec
            Thread.sleep(2000);
        } finally {
            driver.quit();
        }
    }
}
