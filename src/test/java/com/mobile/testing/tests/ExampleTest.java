package com.mobile.testing.tests;

import com.mobile.testing.utils.ConfigReader;
import com.mobile.testing.utils.WaitHelper;
import io.appium.java_client.AppiumBy;
import io.appium.java_client.AppiumDriver;
import java.time.Duration;
import org.openqa.selenium.WebElement;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.testng.Assert;
import org.testng.SkipException;
import org.testng.annotations.Test;

/**
 * Example app-interaction tests driven entirely by config.json so they run against any app.
 *
 * <p>Config keys used (platform section): {@code launchElementId} - locator of an element proving
 * the app launched; {@code sampleButtonId} / {@code expectedResultText} - optional interaction
 * demo. Tests skip with a clear message when these are not configured.
 */
public class ExampleTest extends BaseTest {
  private static final Logger logger = LoggerFactory.getLogger(ExampleTest.class);
  private static final String ANDROID = "android";

  @Test(description = "Verify app launches and a configured element becomes visible")
  public void testAppLaunch() {
    ConfigReader config = ConfigReader.getInstance();
    String launchLocator = config.getPlatformCapability(ANDROID, "launchElementId");
    if (launchLocator == null || launchLocator.trim().isEmpty()) {
      throw new SkipException(
          "Set 'launchElementId' in the android section of config.json to enable this test.");
    }

    WebElement element =
        WaitHelper.waitForVisibility(driver, AppiumBy.id(launchLocator.trim()), 20);
    Assert.assertTrue(element.isDisplayed(), "App did not launch successfully");
    logger.info("App launch verified via element: {}", launchLocator);
  }

  @Test(description = "Tap a configured button and verify a result element appears")
  public void testBasicInteraction() throws InterruptedException {
    ConfigReader config = ConfigReader.getInstance();
    String buttonId = config.getPlatformCapability(ANDROID, "sampleButtonId");
    String expectedResult = config.getPlatformCapability(ANDROID, "expectedResultText");
    if (buttonId == null || buttonId.trim().isEmpty()) {
      throw new SkipException(
          "Set 'sampleButtonId' and 'expectedResultText' in the android section of config.json"
              + " to enable this test.");
    }

    AppiumDriver currentDriver = driver;
    WebElement button = WaitHelper.waitForClickability(currentDriver, AppiumBy.accessibilityId(buttonId.trim()), 15);
    button.click();

    if (expectedResult != null && !expectedResult.trim().isEmpty()) {
      WebElement resultText =
          WaitHelper.waitForVisibility(
              currentDriver,
              AppiumBy.xpath(String.format("//android.widget.TextView[@text='%s']", expectedResult.trim())),
              15);
      Assert.assertTrue(resultText.isDisplayed(), "Expected result not displayed");
    } else {
      // No result text configured; just allow the UI to settle after the tap.
      logger.info("No expectedResultText configured; skipping result verification.");
      Thread.sleep(Duration.ofSeconds(1).toMillis());
    }
  }
}
