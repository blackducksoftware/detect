package com.blackduck.integration.detectable.detectables.pixi.cli;

import java.util.Optional;

import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.Nullable;

/**
 * Narrows what the Pixi CLI detector scans. With nothing set, every environment and every platform of the workspace is scanned.
 */
public class PixiCliOptions {
    private final String environment;
    private final String platform;

    public PixiCliOptions(@Nullable String environment, @Nullable String platform) {
        this.environment = StringUtils.trimToNull(environment);
        this.platform = StringUtils.trimToNull(platform);
    }

    public static PixiCliOptions scanEverything() {
        return new PixiCliOptions(null, null);
    }

    public Optional<String> getEnvironment() {
        return Optional.ofNullable(environment);
    }

    public Optional<String> getPlatform() {
        return Optional.ofNullable(platform);
    }
}
