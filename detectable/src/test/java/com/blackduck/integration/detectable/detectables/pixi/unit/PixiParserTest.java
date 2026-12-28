package com.blackduck.integration.detectable.detectables.pixi.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import org.junit.jupiter.api.Test;

import com.blackduck.integration.bdio.graph.BasicDependencyGraph;
import com.blackduck.integration.bdio.graph.DependencyGraph;
import com.blackduck.integration.bdio.model.Forge;
import com.blackduck.integration.bdio.model.dependency.Dependency;
import com.blackduck.integration.bdio.model.externalid.ExternalId;
import com.blackduck.integration.bdio.model.externalid.ExternalIdFactory;
import com.blackduck.integration.detectable.detectables.conda.parser.CondaDependencyCreator;
import com.blackduck.integration.detectable.detectables.pixi.model.PixiInfo;
import com.blackduck.integration.detectable.detectables.pixi.model.PixiListElement;
import com.blackduck.integration.detectable.detectables.pixi.parser.PixiDependencyCreator;
import com.blackduck.integration.detectable.detectables.pixi.parser.PixiParser;
import com.google.gson.Gson;

class PixiParserTest {
    private final ExternalIdFactory factory = new ExternalIdFactory();
    private final PixiParser parser = new PixiParser(new Gson(), new PixiDependencyCreator(new CondaDependencyCreator(factory)));

    private static final String LIST = "["
        + "{\"name\":\"python\",\"version\":\"3.12.1\",\"build\":\"h1_0\",\"kind\":\"conda\",\"subdir\":\"win-64\",\"url\":\"https://conda.anaconda.org/x\"},"
        + "{\"name\":\"zlib\",\"version\":\"1.3\",\"build\":\"h2_0\",\"kind\":\"conda\",\"subdir\":\"noarch\",\"url\":\"https://conda.anaconda.org/y\"},"
        + "{\"name\":\"pygments\",\"version\":\"2.1\",\"build\":\"pyh_0\",\"kind\":\"conda\",\"subdir\":\"noarch\",\"url\":\"https://conda.anaconda.org/z\"},"
        + "{\"name\":\"pygments\",\"version\":\"2.2\",\"build\":null,\"kind\":\"pypi\",\"subdir\":null,\"url\":\"https://files.pythonhosted.org/p.whl\"},"
        + "{\"name\":\"charset_normalizer\",\"version\":\"3.4.0\",\"build\":null,\"kind\":\"pypi\",\"subdir\":null,\"url\":\"https://files.pythonhosted.org/c.whl\"},"
        + "{\"name\":\"tomli_w\",\"version\":\"1.2.0\",\"build\":null,\"kind\":\"pypi\",\"subdir\":null,\"url\":\"git+https://github.com/hukkin/tomli-w.git#abc\"},"
        + "{\"name\":\"pp\",\"version\":null,\"build\":null,\"kind\":\"pypi\",\"subdir\":null,\"url\":\"./\"},"
        + "{\"name\":\"mylib\",\"version\":\"0.1.0\",\"build\":null,\"kind\":\"conda\",\"subdir\":null,\"url\":\"file:///src/mylib\"}"
        + "]";

    private DependencyGraph graphFor(String treeJson) {
        Map<String, PixiListElement> lookup = parser.parseList(LIST);
        DependencyGraph graph = new BasicDependencyGraph();
        parser.addToGraph(graph, parser.parseTree(treeJson), lookup);
        return graph;
    }

    private ExternalId anaconda(String name, String version) {
        return factory.createNameVersionExternalId(Forge.ANACONDA, name, version);
    }

    private ExternalId pypi(String name, String version) {
        return factory.createNameVersionExternalId(Forge.PYPI, name, version);
    }

    @Test
    void condaPackagesUseBuildAndPerPackageSubdir() {
        DependencyGraph graph = graphFor(
            "[{\"name\":\"python\",\"version\":\"3.12.1\",\"kind\":\"conda\",\"dependencies\":["
                + "{\"name\":\"zlib\",\"version\":\"1.3\",\"kind\":\"conda\",\"dependencies\":[]}]}]"
        );
        ExternalId python = anaconda("python", "3.12.1-h1_0-win-64");
        assertTrue(graph.getRootDependencies().stream().map(Dependency::getExternalId).anyMatch(python::equals));
        ExternalId zlib = anaconda("zlib", "1.3-h2_0-noarch");
        assertEquals(1, graph.getChildrenExternalIdsForParent(python).size());
        assertTrue(graph.getChildrenExternalIdsForParent(python).contains(zlib));
    }

    @Test
    void deduplicatedNodeOnlyAddsEdge() {
        // zlib is expanded under python; the second occurrence under pygments is a childless deduplicated node.
        DependencyGraph graph = graphFor(
            "[{\"name\":\"python\",\"version\":\"3.12.1\",\"kind\":\"conda\",\"dependencies\":["
                + "{\"name\":\"zlib\",\"version\":\"1.3\",\"kind\":\"conda\",\"is_deduplicated\":false,\"dependencies\":[]}]},"
                + "{\"name\":\"pygments\",\"version\":\"2.1\",\"kind\":\"conda\",\"dependencies\":["
                + "{\"name\":\"zlib\",\"version\":\"1.3\",\"kind\":\"conda\",\"is_deduplicated\":true,\"dependencies\":[]}]}]"
        );
        ExternalId zlib = anaconda("zlib", "1.3-h2_0-noarch");
        assertTrue(graph.getChildrenExternalIdsForParent(anaconda("python", "3.12.1-h1_0-win-64")).contains(zlib));
        assertTrue(graph.getChildrenExternalIdsForParent(anaconda("pygments", "2.1-pyh_0-noarch")).contains(zlib));
    }

    @Test
    void pypiNamesAreNormalizedAndKindDisambiguatesSharedNames() {
        DependencyGraph graph = graphFor(
            "[{\"name\":\"charset_normalizer\",\"version\":\"3.4.0\",\"kind\":\"pypi\",\"dependencies\":["
                + "{\"name\":\"pygments\",\"version\":\"2.1\",\"kind\":\"conda\",\"dependencies\":[]}]},"
                + "{\"name\":\"pygments\",\"version\":\"2.2\",\"kind\":\"pypi\",\"dependencies\":[]}]"
        );
        ExternalId normalizer = pypi("charset-normalizer", "3.4.0");
        assertTrue(graph.getRootDependencies().stream().map(Dependency::getExternalId).anyMatch(normalizer::equals));
        assertTrue(graph.getChildrenExternalIdsForParent(normalizer).contains(anaconda("pygments", "2.1-pyh_0-noarch")));
        assertTrue(graph.getRootDependencies().stream().map(Dependency::getExternalId).anyMatch(pypi("pygments", "2.2")::equals));
    }

    @Test
    void gitAndLocalPypiPackagesAreSkippedAndChildrenReattached() {
        DependencyGraph graph = graphFor(
            "[{\"name\":\"pp\",\"version\":null,\"kind\":\"pypi\",\"dependencies\":["
                + "{\"name\":\"tomli_w\",\"version\":\"1.2.0\",\"kind\":\"pypi\",\"dependencies\":["
                + "{\"name\":\"zlib\",\"version\":\"1.3\",\"kind\":\"conda\",\"dependencies\":[]}]}]}]"
        );
        // Neither pp nor tomli_w is emitted; their conda child is promoted to a direct dependency.
        assertEquals(1, graph.getRootDependencies().size());
        assertEquals(anaconda("zlib", "1.3-h2_0-noarch"), graph.getRootDependencies().iterator().next().getExternalId());
    }

    @Test
    void condaPackagesWithoutBuildOrSubdirAreSkippedAndChildrenReattached() {
        DependencyGraph graph = graphFor(
            "[{\"name\":\"mylib\",\"version\":\"0.1.0\",\"kind\":\"conda\",\"dependencies\":["
                + "{\"name\":\"zlib\",\"version\":\"1.3\",\"kind\":\"conda\",\"dependencies\":[]}]}]"
        );
        // No mylib/0.1.0-null-null id; zlib becomes a direct dependency.
        assertEquals(1, graph.getRootDependencies().size());
        assertEquals(anaconda("zlib", "1.3-h2_0-noarch"), graph.getRootDependencies().iterator().next().getExternalId());
    }

    @Test
    void parsesInfoEnvironmentsAndPlatformNames() {
        PixiInfo info = parser.parseInfo(
            "{\"project_info\":{\"name\":\"multi\"},\"environments_info\":[{\"name\":\"default\",\"platforms\":["
                + "{\"name\":\"linux-cuda\",\"subdir\":\"linux-64\"},{\"name\":\"win-64\",\"subdir\":\"win-64\"}]}]}"
        );
        assertEquals("multi", info.projectInfo.name);
        assertEquals(1, info.environments.size());
        assertEquals("linux-cuda", info.environments.get(0).platforms.get(0).name);
    }
}
