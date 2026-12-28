package com.blackduck.integration.detectable.detectables.pixi.cli;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;

/**
 * Narrows what the Pixi CLI detector scans. An empty list means no restriction, so with nothing set every environment
 * and every platform of the workspace is scanned.
 */
public class PixiCliOptions {
    private final List<String> environments;
    private final List<String> platforms;

    public PixiCliOptions(List<String> environments, List<String> platforms) {
        this.environments = clean(environments);
        this.platforms = clean(platforms);
    }

    public static PixiCliOptions scanEverything() {
        return new PixiCliOptions(Collections.emptyList(), Collections.emptyList());
    }

    public List<String> getEnvironments() {
        return environments;
    }

    public List<String> getPlatforms() {
        return platforms;
    }

    private static List<String> clean(List<String> values) {
        if (values == null) {
            return Collections.emptyList();
        }
        return values.stream()
            .map(StringUtils::trimToNull)
            .filter(Objects::nonNull)
            .distinct()
            .collect(Collectors.toUnmodifiableList());
    }
}
