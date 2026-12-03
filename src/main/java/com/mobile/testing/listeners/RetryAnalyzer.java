package com.mobile.testing.listeners;

import com.mobile.testing.utils.ConfigReader;
import org.testng.IRetryAnalyzer;
import org.testng.ITestResult;

/**
 * Retries a failed test up to the configured number of times.
 *
 * <p>TestNG calls {@link #retry(ITestResult)} once per failed attempt. The contract is: return
 * {@code true} to run the test again. Attempt counting is deterministic: with {@code retryCount =
 * N}, the test method runs at most {@code N + 1} times in total. A retry is never offered for a
 * test that succeeded or was skipped.
 */
public class RetryAnalyzer implements IRetryAnalyzer {
  private int attempts;

  @Override
  public boolean retry(ITestResult result) {
    // Guard against success/skip leaking into retry decisions (e.g. via listeners).
    if (result.isSuccess() || result.getStatus() == ITestResult.SKIP) {
      return false;
    }
    int maxRetries = ConfigReader.getInstance().getRetryCount();
    if (maxRetries <= 0 || attempts >= maxRetries) {
      return false;
    }
    attempts++;
    return true;
  }

  /** Number of retries already consumed for the current test. */
  public int getAttempts() {
    return attempts;
  }
}
