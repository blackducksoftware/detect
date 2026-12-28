package com.blackduck.integration.detectable.detectable.result;

import org.jetbrains.annotations.Nullable;

public class PixiExecutableVersionMismatchResult extends FailedDetectableResult {
    private final String minimumVersion;
    private final String detectedVersion;

    /**
     * @param minimumVersion  the lowest supported pixi version
     * @param detectedVersion the version reported by the executable, or null if it could not be determined
     */
    public PixiExecutableVersionMismatchResult(String minimumVersion, @Nullable String detectedVersion) {
        this.minimumVersion = minimumVersion;
        this.detectedVersion = detectedVersion;
    }

    @Override
    public String toDescription() {
        if (detectedVersion == null) {
            return String.format("Unable to determine the pixi version. Pixi %s or later is required.", minimumVersion);
        }
        return String.format("Pixi version is %s. Pixi %s or later is required.", detectedVersion, minimumVersion);
    }
}
