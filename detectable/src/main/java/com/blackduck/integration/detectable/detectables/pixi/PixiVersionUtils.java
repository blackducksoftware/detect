package com.blackduck.integration.detectable.detectables.pixi;

import java.util.Arrays;
import java.util.Optional;

import org.apache.commons.lang3.StringUtils;

import com.blackduck.integration.detectable.detectable.util.SemVerComparator;

public final class PixiVersionUtils {
    private PixiVersionUtils() {
        // Hiding constructor
    }

    /**
     * Reads the version from `pixi --version` output such as "pixi 0.86.0". Empty when there is no numeric version.
     */
    public static Optional<String> parseVersion(String versionOutput) {
        if (versionOutput == null) {
            return Optional.empty();
        }
        String[] parts = versionOutput.trim().split("\\s+");
        if (parts.length < 2) {
            return Optional.empty();
        }
        String version = sanitizeVersion(parts[1]);
        // SemVerComparator does not reject text, so only all-numeric versions are returned.
        boolean numeric = Arrays.stream(version.split("\\.", -1)).allMatch(StringUtils::isNumeric);
        return numeric ? Optional.of(version) : Optional.empty();
    }

    /**
     * Drops build metadata and pre-release tags, so 0.90.1-rc.1 becomes 0.90.1.
     */
    public static String sanitizeVersion(String version) {
        return version == null ? null : version.split("\\+")[0].split("-")[0];
    }

    /**
     * Both versions must be numeric (as returned by {@link #parseVersion}).
     */
    public static boolean isAtLeast(String version, String minimumVersion) {
        return new SemVerComparator().compare(version, minimumVersion) >= 0;
    }
}
