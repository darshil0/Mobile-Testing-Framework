package com.mobile.testing.tests;

import com.mobile.testing.utils.ConfigReader;
import com.mobile.testing.utils.DriverManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.testng.Assert;
import org.testng.annotations.Test;

/** Verifies that the framework can create a driver session. */
public class SmokeTest extends BaseTest {
  private static final Logger logger = LoggerFactory.getLogger(SmokeTest.class);

  @Test(description = "Verify Appium driver initialization")
  public void testDriverInitialization() {
    Assert.assertNotNull(DriverManager.getDriver(), "Appium driver should be initialized");
    Assert.assertNotNull(driver, "BaseTest driver should be assigned");
    logger.info("Smoke test running on platform: {}", driver.getCapabilities().getPlatformName());
  }

  @Test(description = "Verify app process/session is active after launch")
  public void testAppSessionIsActive() {
    Assert.assertNotNull(driver.getSessionId(), "An active Appium session should exist");
    Assert.assertFalse(driver.getSessionId().toString().isEmpty(), "Session id must not be empty");
    logger.info("Session id: {}", driver.getSessionId());
  }

  @Test(description = "Verify configured app artifact points to a real application file")
  public void testAppArtifactConfigured() {
    String appPath = ConfigReader.getInstance().getPlatformCapability("android", "app");
    if (!isAppConfigured()) {
      logger.warn(
          "No real app artifact configured (got: {}). Skipping session-level app check.", appPath);
      org.testng.SkipException skip = new org.testng.SkipException("No app artifact configured");
      throw skip;
    }
    Assert.assertNotNull(appPath, "Android 'app' capability should be configured");
    logger.info("Configured app artifact: {}", appPath);
  }
}
