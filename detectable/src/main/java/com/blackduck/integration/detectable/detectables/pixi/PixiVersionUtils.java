package com.blackduck.integration.detectable.detectables.pixi;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class PixiVersionUtils {
    // `pixi --version` prints e.g. "pixi 0.86.0". Anything after major.minor.patch (pre-release tags etc.) is ignored.
    private static final Pattern VERSION_PATTERN = Pattern.compile("\\d+\\.\\d+\\.\\d+");

    private PixiVersionUtils() {
        // Hiding constructor
    }

    /**
     * Extracts the first major.minor.patch version found in the output of `pixi --version`.
     */
    public static Optional<String> parseVersion(String versionOutput) {
        if (versionOutput == null) {
            return Optional.empty();
        }
        Matcher matcher = VERSION_PATTERN.matcher(versionOutput);
        return matcher.find() ? Optional.of(matcher.group()) : Optional.empty();
    }
}
