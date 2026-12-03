package com.mobile.testing.tests;

import com.mobile.testing.utils.AppiumServerManager;
import com.mobile.testing.utils.ConfigReader;
import com.mobile.testing.utils.DriverManager;
import io.appium.java_client.AppiumDriver;
import java.net.MalformedURLException;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.AfterSuite;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.BeforeSuite;
import org.testng.annotations.Optional;
import org.testng.annotations.Parameters;

/** Common Appium lifecycle for platform-specific tests. Safe under parallel execution. */
public class BaseTest {
  private static final Logger logger = LoggerFactory.getLogger(BaseTest.class);

  // Suite setup/teardown are guarded so parallel <test> blocks cannot race on the
  // shared Appium service; the flag records whether this suite actually started it.
  private static final Object SERVER_LOCK = new Object();
  private static final AtomicBoolean SERVER_STARTED = new AtomicBoolean(false);

  protected AppiumDriver driver;

  @BeforeSuite(alwaysRun = true)
  public void beforeSuite() {
    synchronized (SERVER_LOCK) {
      AppiumServerManager.startServer();
      SERVER_STARTED.set(true);
    }
  }

  @AfterSuite(alwaysRun = true)
  public void afterSuite() {
    synchronized (SERVER_LOCK) {
      if (SERVER_STARTED.compareAndSet(true, false)) {
        DriverManager.quitDriver();
        AppiumServerManager.stopServer();
      }
    }
  }

  @BeforeMethod(alwaysRun = true)
  @Parameters("platform")
  public void setUp(@Optional("android") String platform) throws MalformedURLException {
    String selectedPlatform = platform == null || platform.trim().isEmpty() ? "android" : platform;
    DriverManager.initializeDriver(selectedPlatform.trim());
    driver = DriverManager.requireDriver();
  }

  @AfterMethod(alwaysRun = true)
  public void tearDown() {
    DriverManager.quitDriver();
    driver = null;
  }

  /**
   * Skips the current test when no real app is configured (default placeholder paths still in
   * place), so sample tests do not fail spuriously without a device/app.
   */
  protected boolean isAppConfigured() {
    ConfigReader config = ConfigReader.getInstance();
    String androidApp = config.getPlatformCapability("android", "app");
    String iosApp = config.getPlatformCapability("ios", "app");
    return isRealAppPath(androidApp) || isRealAppPath(iosApp);
  }

  private static boolean isRealAppPath(String path) {
    if (path == null || path.trim().isEmpty()) {
      return false;
    }
    String lower = path.toLowerCase();
    return !lower.contains("/path/to/") && !path.contains("${") && !lower.contains("your_app");
  }

  public AppiumDriver getDriver() {
    return driver;
  }
}
