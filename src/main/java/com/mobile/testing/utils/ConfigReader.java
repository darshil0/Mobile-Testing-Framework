package com.mobile.testing.utils;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Handles reading and parsing the configuration file (config.json). This class follows the
 * Singleton pattern to ensure only one instance is created.
 */
public class ConfigReader {
  private static final Logger logger = LoggerFactory.getLogger(ConfigReader.class);
  private static volatile ConfigReader instance;
  private JsonObject config;

  // Configuration file keys
  private static final String CONFIG_FILE_NAME = "config.json";
  private static final String ANDROID = "android";
  private static final String IOS = "ios";
  private static final String APPIUM = "appiumServer";
  private static final String TEST_SETTINGS = "testSettings";
  private static final String HOST = "host";
  private static final String PORT = "port";
  private static final String PATH = "path";
  private static final String IMPLICIT_WAIT = "implicitWait";
  private static final String EXPLICIT_WAIT = "explicitWait";
  private static final String SCREENSHOT_ON_FAILURE = "screenshotOnFailure";
  private static final String NO_RESET = "noReset";
  private static final String FULL_RESET = "fullReset";

  /**
   * Private constructor to prevent instantiation from outside. Loads the config.json file and
   * parses it into a JsonObject.
   */
  private ConfigReader() {
    try (InputStream is = getClass().getClassLoader().getResourceAsStream(CONFIG_FILE_NAME)) {
      if (is == null) {
        throw new RuntimeException("Resource not found: " + CONFIG_FILE_NAME);
      }
      try (InputStreamReader reader = new InputStreamReader(is)) {
        config = JsonParser.parseReader(reader).getAsJsonObject();
        logger.info("Configuration loaded successfully from classpath: {}", CONFIG_FILE_NAME);
      }
    } catch (Exception e) {
      logger.error("Failed to load configuration file: {}", CONFIG_FILE_NAME, e);
      throw new RuntimeException("Failed to load " + CONFIG_FILE_NAME, e);
    }
  }

  /**
   * Returns the singleton instance of the ConfigReader.
   *
   * @return The singleton instance.
   */
  public static ConfigReader getInstance() {
    if (instance == null) {
      synchronized (ConfigReader.class) {
        if (instance == null) {
          instance = new ConfigReader();
        }
      }
    }
    return instance;
  }

  /**
   * Gets a capability value for a given platform.
   *
   * @param platform The platform ("android" or "ios").
   * @param key The capability key.
   * @return The capability value as a String, or null if not found.
   */
  public String getPlatformCapability(String platform, String key) {
    return getCapability(platform, key, JsonElement::getAsString).orElse(null);
  }

  /**
   * Gets a boolean capability value for a given platform.
   *
   * @param platform The platform ("android" or "ios").
   * @param key The capability key.
   * @param defaultValue The default value to return if the key is not found.
   * @return The capability value as a boolean.
   */
  public boolean getPlatformBooleanCapability(String platform, String key, boolean defaultValue) {
    return getCapability(platform, key, JsonElement::getAsBoolean).orElse(defaultValue);
  }

  /**
   * Gets an integer capability value for a given platform.
   *
   * @param platform The platform ("android" or "ios").
   * @param key The capability key.
   * @param defaultValue The default value to return if the key is not found.
   * @return The capability value as an integer.
   */
  public int getPlatformIntCapability(String platform, String key, int defaultValue) {
    return getCapability(platform, key, JsonElement::getAsInt).orElse(defaultValue);
  }

  /**
   * Generic private method to retrieve and convert a capability.
   *
   * @param platform The platform section in the JSON.
   * @param key The key of the capability.
   * @param converter A function to convert the JsonElement to the target type.
   * @param <T> The target type.
   * @return An Optional containing the value, or empty if not found or on error.
   */
  private <T> Optional<T> getCapability(
      String platform, String key, Function<JsonElement, T> converter) {
    try {
      JsonObject platformConfig = config.getAsJsonObject(platform);
      if (platformConfig == null) {
        return Optional.empty();
      }
      JsonElement element = platformConfig.get(key);
      if (element == null || element.isJsonNull()) {
        return Optional.empty();
      }

      if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
        String resolvedValue = resolveEnvironmentVariable(element.getAsString());
        JsonElement newElement;
        try {
          // Try to parse as JSON for booleans, numbers, etc.
          newElement = JsonParser.parseString(resolvedValue);
        } catch (com.google.gson.JsonSyntaxException e) {
          // If parsing fails, treat it as a literal string
          newElement = new com.google.gson.JsonPrimitive(resolvedValue);
        }
        return Optional.of(converter.apply(newElement));
      }
      return Optional.of(converter.apply(element));
    } catch (Exception e) {
      logger.warn("Failed to get capability: {}.{}. Using default.", platform, key);
      return Optional.empty();
    }
  }

  /**
   * Resolves environment variables in the config value. Supports the format
   * ${ENV_VAR:-default_value} and can handle multiple placeholders in a single string.
   *
   * <p>Unresolvable placeholders keep their raw form so callers can detect them, and an unmatched
   * closing {@code '}${'} is preserved literally.
   *
   * @param value The value to resolve.
   * @return The resolved value.
   */
  private String resolveEnvironmentVariable(String value) {
    if (value == null) {
      return null;
    }

    // [^:}]+ must not swallow the ':-' separator; the inner [^}]* allows ':' and nested text.
    Pattern pattern = Pattern.compile("\\$\\{([^:}]+)(?::-([^}]*))?\\}");
    Matcher matcher = pattern.matcher(value);
    StringBuilder sb = new StringBuilder();

    while (matcher.find()) {
      String envVar = matcher.group(1);
      String defaultValue = matcher.group(2);

      String envValue = System.getenv(envVar);
      if (envValue == null || envValue.isEmpty()) {
        String propValue = System.getProperty(envVar);
        if (propValue != null) {
          envValue = propValue;
        }
      }

      if (envValue != null && !envValue.isEmpty()) {
        matcher.appendReplacement(sb, Matcher.quoteReplacement(envValue));
      } else if (defaultValue != null) {
        matcher.appendReplacement(sb, Matcher.quoteReplacement(defaultValue));
      } else {
        // Keep the raw placeholder visible so callers can detect unset required values.
        matcher.appendReplacement(sb, Matcher.quoteReplacement(matcher.group(0)));
      }
    }
    matcher.appendTail(sb);
    return sb.toString();
  }

  /**
   * Returns true when the resolved value still contains an unresolvable {@code ${...}}
   * placeholder (e.g. no default was configured and the env var is unset).
   */
  public static boolean containsUnresolvedPlaceholder(String value) {
    return value != null && Pattern.compile("\\$\\{[^}]*\\}").matcher(value).find();
  }

  /**
   * Gets the Appium server host from the config.
   *
   * @return The Appium host (e.g. {@code 127.0.0.1}).
   */
  public String getAppiumHost() {
    JsonObject appiumConfig = config.getAsJsonObject(APPIUM);
    if (appiumConfig == null) {
      throw new RuntimeException("Appium server configuration not found in config.json");
    }
    JsonElement hostElement = appiumConfig.get(HOST);
    if (hostElement == null || hostElement.isJsonNull()) {
      throw new RuntimeException("Appium host missing in config.json");
    }
    return resolveEnvironmentVariable(hostElement.getAsString());
  }

  /**
   * Gets the Appium server URL from the config.
   *
   * @return The Appium server URL.
   */
  public String getAppiumUrl() {
    JsonObject appiumConfig = config.getAsJsonObject(APPIUM);
    if (appiumConfig == null) {
      throw new RuntimeException("Appium server configuration not found in config.json");
    }

    JsonElement hostElement = appiumConfig.get(HOST);
    JsonElement portElement = appiumConfig.get(PORT);
    JsonElement pathElement = appiumConfig.get(PATH);

    if (hostElement == null || portElement == null) {
      throw new RuntimeException("Appium host or port missing in config.json");
    }

    String host = resolveEnvironmentVariable(hostElement.getAsString());
    String rawPort = resolveEnvironmentVariable(portElement.getAsString());
    if (rawPort == null || rawPort.trim().isEmpty()) {
      throw new RuntimeException("Appium port in config.json resolved to an empty value");
    }
    try {
      int port = Integer.parseInt(rawPort.trim());
      if (port < 1 || port > 65535) {
        throw new NumberFormatException();
      }
    } catch (NumberFormatException e) {
      throw new RuntimeException(
          "Appium port in config.json must be a valid port number, got: " + rawPort, e);
    }
    String path =
        (pathElement != null && !pathElement.isJsonNull())
            ? resolveEnvironmentVariable(pathElement.getAsString())
            : "";
    if (path == null) {
      path = "";
    }

    if (!path.isEmpty() && !path.startsWith("/")) {
      path = "/" + path;
    }

    return String.format("http://%s:%d%s", host, Integer.parseInt(rawPort.trim()), path);
  }

  /**
   * Gets the implicit wait timeout from test settings.
   *
   * @return The implicit wait timeout in seconds.
   */
  public int getImplicitWait() {
    return getCapability(TEST_SETTINGS, IMPLICIT_WAIT, JsonElement::getAsInt).orElse(10);
  }

  /**
   * Gets the explicit wait timeout from test settings.
   *
   * @return The explicit wait timeout in seconds.
   */
  public int getExplicitWait() {
    return getCapability(TEST_SETTINGS, EXPLICIT_WAIT, JsonElement::getAsInt).orElse(30);
  }

  /**
   * Checks if screenshots should be taken on failure.
   *
   * @return True if screenshots are enabled, false otherwise.
   */
  public boolean isScreenshotOnFailure() {
    return getCapability(TEST_SETTINGS, SCREENSHOT_ON_FAILURE, JsonElement::getAsBoolean)
        .orElse(true);
  }

  /**
   * Returns the {@code noReset} flag from the {@code testSettings} section of {@code config.json}.
   *
   * <p>When {@code true}, Appium will not reset the app state between sessions, which avoids a full
   * reinstall and speeds up test execution. Defaults to {@code false} if the key is absent.
   *
   * @return {@code true} if the app should not be reset between sessions.
   */
  public boolean isNoReset() {
    return getCapability(TEST_SETTINGS, NO_RESET, JsonElement::getAsBoolean).orElse(false);
  }

  /**
   * Returns the {@code fullReset} flag from the {@code testSettings} section of {@code
   * config.json}.
   *
   * <p>When {@code true}, Appium will perform a full reset (uninstall and reinstall) before every
   * session. Defaults to {@code false} if the key is absent.
   *
   * @return {@code true} if the app should be fully reset between sessions.
   */
  public boolean isFullReset() {
    return getCapability(TEST_SETTINGS, FULL_RESET, JsonElement::getAsBoolean).orElse(false);
  }

  /**
   * Gets the retry count for failed tests from test settings.
   *
   * @return The retry count, or 0 if not specified.
   */
  public int getRetryCount() {
    return getCapability(TEST_SETTINGS, "retryCount", JsonElement::getAsInt).orElse(0);
  }

  /**
   * Gets all capabilities defined under a platform section as a Map. Useful for reading nested
   * cloud provider options (e.g. bstack:options).
   *
   * @param platform The platform key (e.g., "android", "testSettings").
   * @return A map of capabilities.
   */
  public Map<String, Object> getPlatformCapabilities(String platform) {
    Map<String, Object> capabilities = new HashMap<>();
    JsonObject platformConfig = config.getAsJsonObject(platform);

    if (platformConfig != null) {
      for (Map.Entry<String, JsonElement> entry : platformConfig.entrySet()) {
        capabilities.put(entry.getKey(), parseJsonElement(entry.getValue()));
      }
    }
    return capabilities;
  }

  private Object parseJsonElement(JsonElement element) {
    if (element.isJsonNull()) {
      return null;
    }
    if (element.isJsonPrimitive()) {
      com.google.gson.JsonPrimitive primitive = element.getAsJsonPrimitive();
      if (primitive.isBoolean()) return primitive.getAsBoolean();
      if (primitive.isNumber()) {
        double d = primitive.getAsDouble();
        if (d == (long) d) return (long) d;
        return d;
      }
      String resolved = resolveEnvironmentVariable(primitive.getAsString());
      if (resolved == null || resolved.isEmpty()) {
        return null;
      }
      return resolved;
    } else if (element.isJsonObject()) {
      Map<String, Object> map = new HashMap<>();
      for (Map.Entry<String, JsonElement> entry : element.getAsJsonObject().entrySet()) {
        Object value = parseJsonElement(entry.getValue());
        if (value != null) {
          map.put(entry.getKey(), value);
        }
      }
      return map;
    }
    return null;
  }
}
