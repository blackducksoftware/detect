package com.blackduck.integration.detectable.detectables.pixi.parser;

import java.util.Locale;
import java.util.regex.Pattern;

import com.blackduck.integration.bdio.model.dependency.Dependency;
import com.blackduck.integration.detectable.detectables.conda.model.CondaListElement;
import com.blackduck.integration.detectable.detectables.conda.parser.CondaDependencyCreator;
import com.blackduck.integration.detectable.detectables.pixi.model.PixiListElement;

/**
 * Adapts pixi's package model to the existing {@link CondaDependencyCreator}, so conda packages get the same
 * {@code name/version-build-subdir} Anaconda external id as the Conda detectors.
 */
public class PixiDependencyCreator {
    private static final String PYPI_CHANNEL = "pypi";
    private static final Pattern PYPI_SEPARATORS = Pattern.compile("[-_.]+");

    private final CondaDependencyCreator condaDependencyCreator;

    public PixiDependencyCreator(CondaDependencyCreator condaDependencyCreator) {
        this.condaDependencyCreator = condaDependencyCreator;
    }

    public Dependency create(PixiListElement element) {
        CondaListElement condaElement = new CondaListElement();
        condaElement.version = element.version;
        condaElement.buildString = element.build;
        if (element.isPypi()) {
            condaElement.name = normalizePypiName(element.name);
            condaElement.channel = PYPI_CHANNEL;
        } else {
            condaElement.name = element.name;
        }
        // The per-package subdir (noarch or the concrete platform) is used, not pixi's OS-only 'platform' field.
        return condaDependencyCreator.createFromCondaListElement(condaElement, element.subdir);
    }

    // PEP 503 normalization; pixi reports PyPI names un-normalized (e.g. charset_normalizer).
    static String normalizePypiName(String name) {
        return PYPI_SEPARATORS.matcher(name.toLowerCase(Locale.ROOT)).replaceAll("-");
    }
}
