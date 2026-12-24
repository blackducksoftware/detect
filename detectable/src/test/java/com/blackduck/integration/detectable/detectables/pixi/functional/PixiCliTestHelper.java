package com.blackduck.integration.detectable.detectables.pixi.functional;

import java.io.IOException;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Assertions;

import com.blackduck.integration.bdio.model.Forge;
import com.blackduck.integration.bdio.model.externalid.ExternalId;
import com.blackduck.integration.bdio.model.externalid.ExternalIdFactory;
import com.blackduck.integration.detectable.ExecutableTarget;
import com.blackduck.integration.detectable.detectable.executable.resolver.PixiResolver;
import com.blackduck.integration.detectable.extraction.Extraction;
import com.blackduck.integration.detectable.functional.DetectableFunctionalTest;
import com.blackduck.integration.detectable.util.graph.GraphAssert;

/**
 * Shared workspace: environments default and test, platforms win-64, linux-64 and osx-arm64. Ids are from pixi 0.86.0.
 * Unregistered pixi calls fail the extraction.
 */
public class PixiCliTestHelper {
    public static final String DEFAULT = "default";
    public static final String TEST = "test";
    public static final String WIN_64 = "win-64";
    public static final String LINUX_64 = "linux-64";
    public static final String OSX_ARM64 = "osx-arm64";
    public static final List<String> ALL_ENVIRONMENTS = Arrays.asList(DEFAULT, TEST);
    public static final List<String> ALL_PLATFORMS = Arrays.asList(WIN_64, LINUX_64, OSX_ARM64);

    public static final PixiResolver PIXI_RESOLVER = () -> ExecutableTarget.forCommand("pixi");

    private static final ExternalIdFactory EXTERNAL_ID_FACTORY = new ExternalIdFactory();
    private static final Map<String, String> NUMPY_BUILDS = new HashMap<>();

    static {
        NUMPY_BUILDS.put(WIN_64, "py312ha3f287d_1");
        NUMPY_BUILDS.put(LINUX_64, "py312he827f4e_1");
        NUMPY_BUILDS.put(OSX_ARM64, "py312h5b140a5_1");
    }

    public static final ExternalId REQUESTS = EXTERNAL_ID_FACTORY.createNameVersionExternalId(Forge.PYPI, "requests", "2.34.2");
    public static final ExternalId RICH = EXTERNAL_ID_FACTORY.createNameVersionExternalId(Forge.PYPI, "rich", "15.0.0");
    public static final ExternalId PYTEST = EXTERNAL_ID_FACTORY.createNameVersionExternalId(Forge.ANACONDA, "pytest", "9.2.0-pyhc364b38_1-noarch");

    private PixiCliTestHelper() {
    }

    public static ExternalId numpy(String platform) {
        return EXTERNAL_ID_FACTORY.createNameVersionExternalId(Forge.ANACONDA, "numpy", "2.5.5-" + NUMPY_BUILDS.get(platform) + "-" + platform);
    }

    // Code location id when there are several environments.
    public static ExternalId codeLocationId(String environment) {
        return EXTERNAL_ID_FACTORY.createNameVersionExternalId(Forge.ANACONDA, "multi", environment);
    }

    // One environment: one code location, no code location id.
    public static GraphAssert assertSingleCodeLocation(Extraction extraction) {
        Assertions.assertTrue(extraction.isSuccess(), extraction.getDescription());
        Assertions.assertEquals(1, extraction.getCodeLocations().size());
        Assertions.assertFalse(extraction.getCodeLocations().get(0).getExternalId().isPresent());
        return new GraphAssert(Forge.ANACONDA, extraction.getCodeLocations().get(0).getDependencyGraph());
    }

    // Two code locations, default then test.
    public static void assertCodeLocationIds(Extraction extraction) {
        Assertions.assertTrue(extraction.isSuccess(), extraction.getDescription());
        Assertions.assertEquals(2, extraction.getCodeLocations().size());
        Assertions.assertEquals(codeLocationId(DEFAULT), extraction.getCodeLocations().get(0).getExternalId().orElse(null));
        Assertions.assertEquals(codeLocationId(TEST), extraction.getCodeLocations().get(1).getExternalId().orElse(null));
    }

    // Both environments on all three platforms.
    public static void assertAllEnvironmentsAllPlatforms(Extraction extraction) {
        assertCodeLocationIds(extraction);

        GraphAssert defaultGraph = new GraphAssert(Forge.ANACONDA, extraction.getCodeLocations().get(0).getDependencyGraph());
        defaultGraph.hasRootSize(4);
        defaultGraph.hasRootDependency(numpy(WIN_64));
        defaultGraph.hasRootDependency(numpy(LINUX_64));
        defaultGraph.hasRootDependency(numpy(OSX_ARM64));
        defaultGraph.hasRootDependency(REQUESTS);
        defaultGraph.hasNoDependency(PYTEST);
        defaultGraph.hasNoDependency(RICH);

        GraphAssert testGraph = new GraphAssert(Forge.ANACONDA, extraction.getCodeLocations().get(1).getDependencyGraph());
        testGraph.hasRootSize(6);
        testGraph.hasRootDependency(PYTEST);
        testGraph.hasRootDependency(RICH);
    }

    public static void addWorkspace(DetectableFunctionalTest test) throws IOException {
        test.addFile(
            Paths.get("pixi.toml"),
            "[workspace]",
            "name = \"multi\"",
            "channels = [\"conda-forge\"]",
            "platforms = [\"win-64\", \"linux-64\", \"osx-arm64\"]",
            "",
            "[dependencies]",
            "numpy = \"*\"",
            "",
            "[pypi-dependencies]",
            "requests = \"*\"",
            "",
            "[feature.test.dependencies]",
            "pytest = \"*\"",
            "",
            "[feature.test.pypi-dependencies]",
            "rich = \"*\"",
            "",
            "[environments]",
            "default = { solve-group = \"default\" }",
            "test = { features = [\"test\"], solve-group = \"default\" }"
        );
        test.addFile("pixi.lock");

        String platforms = "[{ \"name\": \"win-64\", \"subdir\": \"win-64\" }, { \"name\": \"linux-64\", \"subdir\": \"linux-64\" }, "
            + "{ \"name\": \"osx-arm64\", \"subdir\": \"osx-arm64\" }]";
        test.addExecutableOutput(test.createStandardOutput("pixi 0.86.0"), "pixi", "--version");
        test.addExecutableOutput(
            test.createStandardOutput(
                "{",
                "  \"version\": \"0.86.0\",",
                "  \"project_info\": { \"name\": \"multi\" },",
                "  \"environments_info\": [",
                "    { \"name\": \"default\", \"features\": [\"default\"], \"platforms\": " + platforms + " },",
                "    { \"name\": \"test\", \"features\": [\"test\", \"default\"], \"platforms\": " + platforms + " }",
                "  ]",
                "}"
            ),
            "pixi", "info", "--json", "--manifest-path", manifestPath(test)
        );
    }

    // list and tree output for every environment and platform pair.
    public static void addEnvironmentPlatforms(DetectableFunctionalTest test, List<String> environments, List<String> platforms) {
        for (String environment : environments) {
            for (String platform : platforms) {
                addEnvironmentPlatform(test, environment, platform);
            }
        }
    }

    // list and tree output for one pair.
    public static void addEnvironmentPlatform(DetectableFunctionalTest test, String environment, String platform) {
        List<String> list = new ArrayList<>();
        List<String> tree = new ArrayList<>();
        list.add(String.format(
            "{ \"name\": \"numpy\", \"version\": \"2.5.5\", \"build\": \"%s\", \"kind\": \"conda\", \"subdir\": \"%s\" }",
            NUMPY_BUILDS.get(platform),
            platform
        ));
        list.add(pypiRow("requests", "2.34.2"));
        tree.add(treeRoot("numpy", "2.5.5", "conda"));
        tree.add(treeRoot("requests", "2.34.2", "pypi"));
        if (TEST.equals(environment)) {
            list.add("{ \"name\": \"pytest\", \"version\": \"9.2.0\", \"build\": \"pyhc364b38_1\", \"kind\": \"conda\", \"subdir\": \"noarch\" }");
            list.add(pypiRow("rich", "15.0.0"));
            tree.add(treeRoot("pytest", "9.2.0", "conda"));
            tree.add(treeRoot("rich", "15.0.0", "pypi"));
        }

        String manifestPath = manifestPath(test);
        test.addExecutableOutput(
            test.createStandardOutput("[" + String.join(",", list) + "]"),
            "pixi", "list", "--json", "--locked", "--no-install", "-e", environment, "--platform", platform, "--manifest-path", manifestPath
        );
        test.addExecutableOutput(
            test.createStandardOutput("[" + String.join(",", tree) + "]"),
            "pixi", "tree", "--json", "--locked", "--no-install", "-e", environment, "-p", platform, "--manifest-path", manifestPath
        );
    }

    private static String pypiRow(String name, String version) {
        return String.format(
            "{ \"name\": \"%s\", \"version\": \"%s\", \"build\": null, \"kind\": \"pypi\", \"subdir\": null, \"url\": \"https://files.pythonhosted.org/packages/%s-%s-py3-none-any.whl\" }",
            name, version, name, version
        );
    }

    private static String treeRoot(String name, String version, String kind) {
        return String.format("{ \"name\": \"%s\", \"version\": \"%s\", \"kind\": \"%s\", \"dependencies\": [] }", name, version, kind);
    }

    private static String manifestPath(DetectableFunctionalTest test) {
        return test.getSourceDirectory().toFile().getAbsolutePath();
    }
}
