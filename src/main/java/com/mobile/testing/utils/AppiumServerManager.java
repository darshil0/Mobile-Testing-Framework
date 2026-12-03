package com.mobile.testing.utils;

import io.appium.java_client.service.local.AppiumDriverLocalService;
import io.appium.java_client.service.local.AppiumServiceBuilder;
import io.appium.java_client.service.local.flags.GeneralServerFlag;
import java.io.File;
import java.net.HttpURLConnection;
import java.net.URL;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Utility to programmatically start and stop the Appium server. */
public class AppiumServerManager {
  private static final Logger logger = LoggerFactory.getLogger(AppiumServerManager.class);
  private static final long STARTUP_TIMEOUT_MS = 60_000;

  private static AppiumDriverLocalService service;
  private static boolean externalServer = false;

  /**
   * Starts the Appium server unless an external server (non-localhost host in config, or the
   * {@code APPIUM_REMOTE_URL} environment variable) is configured. Safe to call from parallel
   * suites: the second caller waits until the first finished starting.
   */
  public static synchronized void startServer() {
    ConfigReader config = ConfigReader.getInstance();
    String remoteUrl = System.getenv("APPIUM_REMOTE_URL");
    if (remoteUrl != null && !remoteUrl.trim().isEmpty()) {
      externalServer = true;
      logger.info("Using external Appium server from APPIUM_REMOTE_URL: {}", remoteUrl);
      return;
    }

    String configuredHost = config.getAppiumHost();
    if (!isLocalHost(configuredHost)) {
      externalServer = true;
      logger.info("Using external Appium server configured at: {}", configuredHost);
      return;
    }

    if (service != null) {
      if (service.isRunning()) {
        return;
      }
      logger.warn("Previous Appium service exists but is not running. Cleaning it up.");
      try {
        service.stop();
      } catch (Exception e) {
        logger.debug("Ignoring error while stopping stale service: {}", e.getMessage());
      }
      service = null;
    }

    AppiumServiceBuilder builder = new AppiumServiceBuilder();

    // CI hardening: allow explicit paths to node and the appium main script.
    String nodePath = System.getenv("NODE_PATH");
    String appiumJSPath = System.getenv("APPIUM_JS_PATH");
    if (nodePath != null && !nodePath.trim().isEmpty()) {
      builder.usingDriverExecutable(new File(nodePath));
    }
    if (appiumJSPath != null && !appiumJSPath.trim().isEmpty()) {
      builder.withAppiumJS(new File(appiumJSPath));
    }

    builder.withIPAddress("127.0.0.1");
    builder.usingAnyFreePort();
    builder.withArgument(GeneralServerFlag.SESSION_OVERRIDE);
    builder.withArgument(GeneralServerFlag.LOG_LEVEL, "info");
    builder.withStartUpTimeOut(java.time.Duration.ofMillis(STARTUP_TIMEOUT_MS));

    AppiumDriverLocalService newService = AppiumDriverLocalService.buildService(builder);
    logger.info("Starting Appium server on 127.0.0.1...");
    try {
      newService.start();
    } catch (Exception e) {
      // Wrap so callers see a clear message instead of a bare node/IO exception.
      throw new IllegalStateException(
          "Failed to start local Appium server. Verify node and Appium are installed "
              + "(or set APPIUM_REMOTE_URL to skip local startup). Cause: "
              + e.getMessage(),
          e);
    }
    service = newService;
    logger.info("Appium server started successfully on: {}", service.getUrl());
  }

  /** Stops the Appium server if it was started by this class. */
  public static synchronized void stopServer() {
    if (externalServer) {
      logger.info("External Appium server in use; nothing to stop.");
      return;
    }
    if (service != null && service.isRunning()) {
      logger.info("Stopping Appium server...");
      try {
        service.stop();
        logger.info("Appium server stopped.");
      } catch (Exception e) {
        logger.error("Error while stopping Appium server: {}", e.getMessage(), e);
      }
    }
    service = null;
  }

  /**
   * Gets the URL of the running Appium server, preferring an external server when configured.
   *
   * @return The server URL, or {@code null} if no server is running.
   */
  public static String getServerUrl() {
    String remoteUrl = System.getenv("APPIUM_REMOTE_URL");
    if (remoteUrl != null && !remoteUrl.trim().isEmpty()) {
      return remoteUrl.trim();
    }
    return (service != null && service.isRunning()) ? service.getUrl().toString() : null;
  }

  /**
   * Checks whether the Appium server is reachable.
   *
   * @return true if a local or external server is running.
   */
  public static boolean isServerRunning() {
    String url = getServerUrl();
    if (url == null) {
      return false;
    }
    try {
      HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
      connection.setConnectTimeout(2000);
      connection.setReadTimeout(2000);
      connection.connect();
      int status = connection.getResponseCode();
      connection.disconnect();
      // Appium answers 404 on the root path; any response means the server is up.
      return status > 0;
    } catch (Exception e) {
      return false;
    }
  }

  private static boolean isLocalHost(String host) {
    return host == null
        || host.trim().isEmpty()
        || host.trim().equals("127.0.0.1")
        || host.trim().equals("localhost")
        || host.trim().equals("0.0.0.0");
  }
}
