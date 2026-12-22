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
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.Select;
import org.openqa.selenium.support.ui.WebDriverWait;
import java.util.Set;

public class AddAppointmentTest extends BaseTest {

    // Test the add appointment successful scenario
    @Test
    public void testAddAppointmentSuccessful() {
        WebDriver driver = createHeadlessDriver();
        WebDriverWait wait = createWait(driver);

        try {
            // Login
            login(driver, wait);
            Assert.assertTrue(isLoginSuccessful(driver));

            // Click the "08:00" button to open the add appointment window
            WebElement appointmentButton = wait.until(ExpectedConditions.elementToBeClickable(By.linkText("08:00")));
            appointmentButton.click();

            // Store the current window handle
            String mainWindowHandle = driver.getWindowHandle();

            // Switch to the add appointment window
            wait.until(ExpectedConditions.numberOfWindowsToBe(2));
            Set<String> allWindowHandles = driver.getWindowHandles();
            for (String windowHandle : allWindowHandles) {
                if (!windowHandle.equals(mainWindowHandle)) {
                    driver.switchTo().window(windowHandle);
                    break;
                }
            }

            // Ensure the URL of the add appointment window is correct
            wait.until(ExpectedConditions.urlContains("oscar/appointment/addappointment.jsp"));

            // Locate the search field, type patient's first name, and click the patient suggestion
            WebElement searchField = wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("keyword")));
            searchField.sendKeys("Alex");
            WebElement suggestion = wait.until(ExpectedConditions.visibilityOfElementLocated(
                By.xpath("//li[contains(text(), 'ALEX, JOHN')]")
            ));
            suggestion.click();

            // Select reason
            Select reasonSelect = new Select(driver.findElement(By.name("reasonCode")));
            reasonSelect.selectByVisibleText("Testing");

            // Scroll to the bottom of the page
            JavascriptExecutor js = (JavascriptExecutor) driver;
            js.executeScript("window.scrollTo(0, document.body.scrollHeight)");

            // Click the "Add Appointment" button
            WebElement addAppointmentButton = wait.until(ExpectedConditions.elementToBeClickable(By.id("addButton")));
            addAppointmentButton.click();

            // Wait for the appointment window to close and return to main window
            wait.until(ExpectedConditions.numberOfWindowsToBe(1));
            driver.switchTo().window(mainWindowHandle);

            // Verify appointment was created (check for patient name in schedule)
            WebElement createdAppointment = wait.until(ExpectedConditions.visibilityOfElementLocated(
                By.xpath("//a[contains(text(), 'ALEX, JOHN')]")
            ));
            Assert.assertNotNull(createdAppointment, "Appointment should appear in the schedule");
        } finally {
            driver.quit();
        }
    }
}
