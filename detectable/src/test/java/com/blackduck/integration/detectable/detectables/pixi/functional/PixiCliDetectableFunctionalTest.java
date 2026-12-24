package com.blackduck.integration.detectable.detectables.pixi.functional;

import java.io.IOException;
import java.nio.file.Paths;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;

import com.blackduck.integration.bdio.model.Forge;
import com.blackduck.integration.bdio.model.externalid.ExternalId;
import com.blackduck.integration.bdio.model.externalid.ExternalIdFactory;
import com.blackduck.integration.detectable.Detectable;
import com.blackduck.integration.detectable.DetectableEnvironment;
import com.blackduck.integration.detectable.ExecutableTarget;
import com.blackduck.integration.detectable.detectables.pixi.cli.PixiCliOptions;
import com.blackduck.integration.detectable.extraction.Extraction;
import com.blackduck.integration.detectable.functional.DetectableFunctionalTest;
import com.blackduck.integration.detectable.util.graph.GraphAssert;
import com.blackduck.integration.executable.ExecutableOutput;

// Trimmed pixi 0.86.0 output; PyPI urls shortened.
public class PixiCliDetectableFunctionalTest extends DetectableFunctionalTest {
    private final ExternalIdFactory externalIdFactory = new ExternalIdFactory();

    public PixiCliDetectableFunctionalTest() throws IOException {
        super("pixi");
    }

    @Override
    protected void setup() throws IOException {
        addFile(
            Paths.get("pyproject.toml"),
            "[project]",
            "name = \"pp\"",
            "dependencies = [\"rich\"]",
            "",
            "[tool.pixi.workspace]",
            "channels = [\"conda-forge\"]",
            "platforms = [\"win-64\"]",
            "",
            "[tool.pixi.dependencies]",
            "python = \"3.12.*\"",
            "pytest = \"*\""
        );
        addFile("pixi.lock");

        String manifestPath = getSourceDirectory().toFile().getAbsolutePath();

        addExecutableOutput(createStandardOutput("pixi 0.86.0"), "pixi", "--version");

        ExecutableOutput info = createStandardOutput(
            "{",
            "  \"platform\": \"win-64\",",
            "  \"version\": \"0.86.0\",",
            "  \"project_info\": { \"name\": \"pp\", \"version\": \"0.1.0\" },",
            "  \"environments_info\": [",
            "    { \"name\": \"default\", \"features\": [\"default\"], \"platforms\": [{ \"name\": \"win-64\", \"subdir\": \"win-64\" }] }",
            "  ]",
            "}"
        );
        addExecutableOutput(info, "pixi", "info", "--json", "--manifest-path", manifestPath);

        ExecutableOutput list = createStandardOutput(
            "[",
            "  { \"name\": \"markdown_it_py\", \"version\": \"4.3.0\", \"build\": null, \"kind\": \"pypi\", \"subdir\": null,"
                + " \"url\": \"https://files.pythonhosted.org/packages/c9/31/markdown_it_py-4.3.0-py3-none-any.whl\", \"is_explicit\": false },",
            "  { \"name\": \"mdurl\", \"version\": \"0.1.2\", \"build\": null, \"kind\": \"pypi\", \"subdir\": null,"
                + " \"url\": \"https://files.pythonhosted.org/packages/b3/38/mdurl-0.1.2-py3-none-any.whl\", \"is_explicit\": false },",
            "  { \"name\": \"pluggy\", \"version\": \"1.7.0\", \"build\": \"pyh5ded981_0\", \"kind\": \"conda\", \"subdir\": \"noarch\", \"is_explicit\": false },",
            "  { \"name\": \"pygments\", \"version\": \"2.21.0\", \"build\": \"pyhcf101f3_0\", \"kind\": \"conda\", \"subdir\": \"noarch\", \"is_explicit\": false },",
            "  { \"name\": \"pytest\", \"version\": \"9.2.0\", \"build\": \"pyhc364b38_1\", \"kind\": \"conda\", \"subdir\": \"noarch\", \"is_explicit\": true },",
            "  { \"name\": \"python\", \"version\": \"3.12.16\", \"build\": \"hb12b558_0_cpython\", \"kind\": \"conda\", \"subdir\": \"win-64\", \"is_explicit\": true },",
            "  { \"name\": \"rich\", \"version\": \"15.0.0\", \"build\": null, \"kind\": \"pypi\", \"subdir\": null,"
                + " \"url\": \"https://files.pythonhosted.org/packages/82/3b/rich-15.0.0-py3-none-any.whl\", \"is_explicit\": true }",
            "]"
        );
        addExecutableOutput(list, "pixi", "list", "--json", "--locked", "--no-install", "-e", "default", "--platform", "win-64", "--manifest-path", manifestPath);

        // Repeated packages are childless deduplicated nodes.
        ExecutableOutput tree = createStandardOutput(
            "[",
            "  { \"name\": \"pytest\", \"version\": \"9.2.0\", \"kind\": \"conda\", \"is_explicit\": true, \"is_deduplicated\": false, \"dependencies\": [",
            "    { \"name\": \"pluggy\", \"version\": \"1.7.0\", \"kind\": \"conda\", \"is_explicit\": false, \"is_deduplicated\": false, \"dependencies\": [",
            "      { \"name\": \"python\", \"version\": \"3.12.16\", \"kind\": \"conda\", \"is_explicit\": true, \"is_deduplicated\": true, \"dependencies\": [] }",
            "    ] },",
            "    { \"name\": \"pygments\", \"version\": \"2.21.0\", \"kind\": \"conda\", \"is_explicit\": false, \"is_deduplicated\": false, \"dependencies\": [",
            "      { \"name\": \"python\", \"version\": \"3.12.16\", \"kind\": \"conda\", \"is_explicit\": true, \"is_deduplicated\": true, \"dependencies\": [] }",
            "    ] },",
            "    { \"name\": \"python\", \"version\": \"3.12.16\", \"kind\": \"conda\", \"is_explicit\": true, \"is_deduplicated\": true, \"dependencies\": [] }",
            "  ] },",
            "  { \"name\": \"python\", \"version\": \"3.12.16\", \"kind\": \"conda\", \"is_explicit\": true, \"is_deduplicated\": false, \"dependencies\": [] },",
            "  { \"name\": \"rich\", \"version\": \"15.0.0\", \"kind\": \"pypi\", \"is_explicit\": true, \"is_deduplicated\": false, \"dependencies\": [",
            "    { \"name\": \"markdown_it_py\", \"version\": \"4.3.0\", \"kind\": \"pypi\", \"is_explicit\": false, \"is_deduplicated\": false, \"dependencies\": [",
            "      { \"name\": \"mdurl\", \"version\": \"0.1.2\", \"kind\": \"pypi\", \"is_explicit\": false, \"is_deduplicated\": false, \"dependencies\": [] }",
            "    ] },",
            "    { \"name\": \"pygments\", \"version\": \"2.21.0\", \"kind\": \"conda\", \"is_explicit\": false, \"is_deduplicated\": true, \"dependencies\": [] }",
            "  ] }",
            "]"
        );
        addExecutableOutput(tree, "pixi", "tree", "--json", "--locked", "--no-install", "-e", "default", "-p", "win-64", "--manifest-path", manifestPath);
    }

    @NotNull
    @Override
    public Detectable create(@NotNull DetectableEnvironment detectableEnvironment) {
        return detectableFactory.createPixiCliDetectable(detectableEnvironment, () -> ExecutableTarget.forCommand("pixi"), PixiCliOptions.scanEverything());
    }

    @Override
    public void assertExtraction(@NotNull Extraction extraction) {
        Assertions.assertTrue(extraction.isSuccess(), extraction.getDescription());
        Assertions.assertEquals(1, extraction.getCodeLocations().size());
        // One environment: no code location id.
        Assertions.assertFalse(extraction.getCodeLocations().get(0).getExternalId().isPresent());

        GraphAssert graphAssert = new GraphAssert(Forge.ANACONDA, extraction.getCodeLocations().get(0).getDependencyGraph());

        // Conda ids use each package's own subdir.
        ExternalId python = conda("python", "3.12.16-hb12b558_0_cpython-win-64");
        ExternalId pytest = conda("pytest", "9.2.0-pyhc364b38_1-noarch");
        ExternalId pluggy = conda("pluggy", "1.7.0-pyh5ded981_0-noarch");
        ExternalId pygments = conda("pygments", "2.21.0-pyhcf101f3_0-noarch");
        ExternalId rich = pypi("rich", "15.0.0");
        // PyPI names are normalized.
        ExternalId markdownItPy = pypi("markdown-it-py", "4.3.0");
        ExternalId mdurl = pypi("mdurl", "0.1.2");

        graphAssert.hasRootSize(3);
        graphAssert.hasRootDependency(pytest);
        graphAssert.hasRootDependency(python);
        graphAssert.hasRootDependency(rich);

        graphAssert.hasParentChildRelationship(pytest, pluggy);
        graphAssert.hasParentChildRelationship(pytest, pygments);
        graphAssert.hasParentChildRelationship(pytest, python);
        // Deduplicated nodes still add their edge.
        graphAssert.hasParentChildRelationship(pluggy, python);
        graphAssert.hasParentChildRelationship(pygments, python);

        graphAssert.hasParentChildRelationship(rich, markdownItPy);
        graphAssert.hasParentChildRelationship(markdownItPy, mdurl);
        // A PyPI package can depend on a conda package.
        graphAssert.hasParentChildRelationship(rich, pygments);
        graphAssert.hasNoDependency(pypi("markdown_it_py", "4.3.0"));
    }

    private ExternalId conda(String name, String version) {
        return externalIdFactory.createNameVersionExternalId(Forge.ANACONDA, name, version);
    }

    private ExternalId pypi(String name, String version) {
        return externalIdFactory.createNameVersionExternalId(Forge.PYPI, name, version);
    }
}
