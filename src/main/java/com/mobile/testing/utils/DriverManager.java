package com.mobile.testing.utils;

import com.mobile.testing.exceptions.DriverException;
import io.appium.java_client.AppiumDriver;
import io.appium.java_client.android.AndroidDriver;
import io.appium.java_client.android.options.UiAutomator2Options;
import io.appium.java_client.ios.IOSDriver;
import io.appium.java_client.ios.options.XCUITestOptions;
import io.appium.java_client.remote.options.BaseOptions;
import java.net.MalformedURLException;
import java.net.URL;
import java.time.Duration;
import java.util.HashSet;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Manages the Appium driver instance. This class is responsible for initializing and quitting the
 * driver.
 */
public class DriverManager {
  private static final Logger logger = LoggerFactory.getLogger(DriverManager.class);
  private static final ThreadLocal<AppiumDriver> driver = new ThreadLocal<>();
  private static final String ANDROID = "android";
  private static final String IOS = "ios";

  /**
   * Initializes the Appium driver for the specified platform.
   *
   * @param platform The platform to initialize the driver for ("android" or "ios").
   * @throws MalformedURLException If the Appium URL is invalid.
   */
  public static void initializeDriver(String platform) throws MalformedURLException {
    if (driver.get() != null) {
      logger.warn("Driver already initialized. Quitting existing driver.");
      quitDriver();
    }

    ConfigReader config = ConfigReader.getInstance();
    String url = AppiumServerManager.getServerUrl();
    if (url == null) {
      url = config.getAppiumUrl();
    }
    URL appiumUrl = new URL(url);

    logger.info("Initializing driver for platform: {}", platform);

    if (ANDROID.equalsIgnoreCase(platform)) {
      UiAutomator2Options options = new UiAutomator2Options();
      setCommonCapabilities(platform, options);
      setIfPresent(options, "appium:appPackage", config.getPlatformCapability(ANDROID, "appPackage"));
      setIfPresent(options, "appium:appActivity", config.getPlatformCapability(ANDROID, "appActivity"));
      options.setAutoGrantPermissions(
          config.getPlatformBooleanCapability(ANDROID, "autoGrantPermissions", true));

      // Add custom grid/cloud capabilities (e.g. bstack:options, sauce:options)
      java.util.Map<String, Object> extraCaps = config.getPlatformCapabilities(ANDROID);
      extraCaps.forEach(
          (k, v) -> {
            if (!isManagedCapability(k)) {
              options.setCapability(k, v);
            }
          });

      logger.info("Creating AndroidDriver with URL: {}", appiumUrl);
      driver.set(new AndroidDriver(appiumUrl, options));

    } else if (IOS.equalsIgnoreCase(platform)) {
      XCUITestOptions options = new XCUITestOptions();
      setCommonCapabilities(platform, options);
      setIfPresent(options, "appium:bundleId", config.getPlatformCapability(IOS, "bundleId"));
      options.setAutoAcceptAlerts(
          config.getPlatformBooleanCapability(IOS, "autoAcceptAlerts", true));

      // Add custom grid/cloud capabilities
      java.util.Map<String, Object> extraCaps = config.getPlatformCapabilities(IOS);
      extraCaps.forEach(
          (k, v) -> {
            if (!isManagedCapability(k)) {
              options.setCapability(k, v);
            }
          });

      logger.info("Creating IOSDriver with URL: {}", appiumUrl);
      driver.set(new IOSDriver(appiumUrl, options));

    } else {
      throw new IllegalArgumentException(
          "Invalid platform: " + platform + ". Must be 'android' or 'ios'.");
    }

    setupImplicitWait();
  }

  /**
   * Sets common capabilities for both Android and iOS.
   *
   * @param platform The target platform.
   * @param options The options object to configure.
   */
  private static void setCommonCapabilities(String platform, BaseOptions<?> options) {
    ConfigReader config = ConfigReader.getInstance();

    options.setPlatformName(config.getPlatformCapability(platform, "platformName"));
    options.setPlatformVersion(config.getPlatformCapability(platform, "platformVersion"));
    options.setAutomationName(config.getPlatformCapability(platform, "automationName"));

    setIfPresent(options, "appium:deviceName", config.getPlatformCapability(platform, "deviceName"));
    // app must be omitted entirely when not configured - sending app=null or the
    // unresolved /path/to placeholder makes the Appium server fail the session.
    String appPath = config.getPlatformCapability(platform, "app");
    if (appPath != null && !appPath.trim().isEmpty() && !looksLikePlaceholder(appPath)) {
      options.setCapability("appium:app", appPath.trim());
      logger.info("Using app artifact: {}", appPath);
    } else {
      logger.warn(
          "No valid app path configured for {}; session will rely on appPackage/bundleId "
              + "or an already-installed app.",
          platform);
    }
    options.setCapability("appium:noReset", config.isNoReset());
    options.setCapability("appium:fullReset", config.isFullReset());

    int timeout = config.getPlatformIntCapability(platform, "newCommandTimeout", 300);
    options.setCapability("appium:newCommandTimeout", timeout);
  }

  /** Sets a capability only when the resolved value is present and not a config placeholder. */
  private static void setIfPresent(BaseOptions<?> options, String key, String value) {
    if (value != null && !value.trim().isEmpty() && !looksLikePlaceholder(value)) {
      options.setCapability(key, value.trim());
    } else {
      logger.debug("Skipping capability {} (not configured or unresolved placeholder)", key);
    }
  }

  /** Detects leftover config placeholders like /path/to/your/app.apk or ${VAR}. */
  private static boolean looksLikePlaceholder(String value) {
    String lower = value.toLowerCase();
    return value.contains("${")
        || lower.contains("/path/to/")
        || lower.contains("your_app")
        || lower.contains("your app");
  }

  /**
   * Capability keys already applied through typed setters above; re-adding them raw would either
   * duplicate them or overwrite the typed value. Vendor-prefixed keys (containing ':') are always
   * passed through so cloud providers keep working.
   */
  private static boolean isManagedCapability(String key) {
    if (key != null && key.contains(":")) {
      return false;
    }
    return PLATFORM_MANAGED_CAPS.contains(key);
  }

  private static final Set<String> PLATFORM_MANAGED_CAPS =
      new HashSet<>(
          java.util.List.of(
              "platformName",
              "platformVersion",
              "deviceName",
              "automationName",
              "app",
              "noReset",
              "fullReset",
              "newCommandTimeout",
              "appPackage",
              "appActivity",
              "autoGrantPermissions",
              "bundleId",
              "autoAcceptAlerts"));

  /** Sets the implicit wait for the current driver instance. */
  private static void setupImplicitWait() {
    AppiumDriver currentDriver = getDriver();
    if (currentDriver != null) {
      int implicitWait = ConfigReader.getInstance().getImplicitWait();
      currentDriver.manage().timeouts().implicitlyWait(Duration.ofSeconds(implicitWait));
      logger.info(
          "Driver initialized successfully with implicit wait of {} seconds.", implicitWait);
    }
  }

  /**
   * Gets the current Appium driver instance.
   *
   * <p>Returns {@code null} if the driver has not been initialized or has already been quit.
   * Callers that require a live driver should use {@link #requireDriver()} instead.
   *
   * @return The Appium driver, or {@code null} if not initialized.
   */
  public static AppiumDriver getDriver() {
    return driver.get();
  }

  /**
   * Gets the current Appium driver instance, throwing if it has not been initialized.
   *
   * @return The Appium driver.
   * @throws DriverException If the driver has not been initialized.
   */
  public static AppiumDriver requireDriver() {
    AppiumDriver currentDriver = driver.get();
    if (currentDriver == null) {
      throw new DriverException("Driver not initialized. Call initializeDriver() first.");
    }
    return currentDriver;
  }

  /** Quits the Appium driver and removes it from the ThreadLocal storage. */
  public static void quitDriver() {
    if (driver.get() != null) {
      try {
        logger.info("Quitting driver.");
        driver.get().quit();
        logger.info("Driver quit successfully.");
      } catch (Exception e) {
        logger.error("Error while quitting driver", e);
      } finally {
        driver.remove();
      }
    }
  }

  /**
   * Switches the driver context to WebView if available. If multiple WebViews are found, it
   * switches to the first non-NATIVE_APP context.
   */
  public static void switchToWebView() {
    AppiumDriver currentDriver = requireDriver();
    Set<String> contexts =
        ((io.appium.java_client.remote.SupportsContextSwitching) currentDriver).getContextHandles();
    for (String context : contexts) {
      if (context.contains("WEBVIEW")) {
        logger.info("Switching to context: {}", context);
        ((io.appium.java_client.remote.SupportsContextSwitching) currentDriver).context(context);
        return;
      }
    }
    logger.warn("No WEBVIEW context found. Current contexts: {}", contexts);
  }

  /** Switches the driver context back to the native application. */
  public static void switchToNativeContext() {
    logger.info("Switching to NATIVE_APP context");
    ((io.appium.java_client.remote.SupportsContextSwitching) requireDriver()).context("NATIVE_APP");
  }

  /**
   * Gets the names of all available contexts (e.g., NATIVE_APP, WEBVIEW_...).
   *
   * @return A set of context names.
   */
  public static Set<String> getAvailableContexts() {
    return ((io.appium.java_client.remote.SupportsContextSwitching) requireDriver())
        .getContextHandles();
  }
}
