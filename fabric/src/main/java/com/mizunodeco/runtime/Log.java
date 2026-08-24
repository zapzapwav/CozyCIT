package com.mizunodeco.runtime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Shared logger for the runtime CIT converter. */
public final class Log {
    private static final Logger LOG = LoggerFactory.getLogger("mizunodeco/cit");

    private Log() {}

    public static void info(String msg) { LOG.info("[CIT] {}", msg); }
    public static void warn(String msg) { LOG.warn("[CIT] {}", msg); }
}
