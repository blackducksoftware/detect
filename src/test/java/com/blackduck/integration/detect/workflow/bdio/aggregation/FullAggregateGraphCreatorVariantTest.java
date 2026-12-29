package com.blackduck.integration.detect.workflow.bdio.aggregation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import com.blackduck.integration.bdio.graph.BasicDependencyGraph;
import com.blackduck.integration.bdio.graph.DependencyGraph;
import com.blackduck.integration.bdio.graph.ProjectDependencyGraph;
import com.blackduck.integration.bdio.model.dependency.Dependency;
import com.blackduck.integration.bdio.model.externalid.ExternalId;
import com.blackduck.integration.bdio.model.externalid.ExternalIdFactory;
import com.blackduck.integration.detect.workflow.codelocation.DetectCodeLocation;
import com.blackduck.integration.util.NameVersion;

class FullAggregateGraphCreatorVariantTest {
    private final ExternalIdFactory externalIdFactory = new ExternalIdFactory();
    private final File sourceDir = new File("build/tmp/aggregation-variant-test");

    @Test
    void sameComponentWithDifferentChildrenStaysSeparatePerCodeLocation() {
        DetectCodeLocation a = codeLocation("a", "express", "5.2.1", "body-parser", "2.2.1");
        DetectCodeLocation b = codeLocation("b", "express", "5.2.1", "body-parser", "2.2.2");

        ProjectDependencyGraph aggregate = new FullAggregateGraphCreator().aggregateCodeLocations(sourceDir, new NameVersion("p", "1"), Arrays.asList(a, b));

        assertEquals(setOf("body-parser/2.2.1"), bodyParserVersionsBelow(aggregate, "a"));
        assertEquals(setOf("body-parser/2.2.2"), bodyParserVersionsBelow(aggregate, "b"));

        // Still the same component for the Hub: both express nodes carry the same component identifier, only the BDIO node id differs.
        List<Dependency> expressNodes = nodesNamed(aggregate, "express");
        assertEquals(2, expressNodes.size());
        assertEquals(expressNodes.get(0).getExternalId().createExternalId(), expressNodes.get(1).getExternalId().createExternalId());
        assertNotEquals(expressNodes.get(0).getExternalId().createBdioId(), expressNodes.get(1).getExternalId().createBdioId());
        // The first variant keeps the plain id
        assertTrue(expressNodes.stream().anyMatch(node -> node.getExternalId().createBdioId().toString().equals("http:npmjs/express/5.2.1")));
    }

    @Test
    void sameComponentWithSameChildrenIsStillOneSharedNode() {
        DetectCodeLocation a = codeLocation("a", "express", "5.2.1", "body-parser", "2.2.1");
        DetectCodeLocation b = codeLocation("b", "express", "5.2.1", "body-parser", "2.2.1");

        ProjectDependencyGraph aggregate = new FullAggregateGraphCreator().aggregateCodeLocations(sourceDir, new NameVersion("p", "1"), Arrays.asList(a, b));

        assertEquals(1, nodesNamed(aggregate, "express").size());
        assertEquals(setOf("body-parser/2.2.1"), bodyParserVersionsBelow(aggregate, "a"));
        assertEquals(setOf("body-parser/2.2.1"), bodyParserVersionsBelow(aggregate, "b"));
    }

    @Test
    void differenceDeepInTheTreeSplitsTheAncestorsToo() {
        // a: root -> express -> http -> body-parser 2.2.1 ; b: same but body-parser 2.2.2
        DetectCodeLocation a = deepCodeLocation("a", "2.2.1");
        DetectCodeLocation b = deepCodeLocation("b", "2.2.2");

        ProjectDependencyGraph aggregate = new FullAggregateGraphCreator().aggregateCodeLocations(sourceDir, new NameVersion("p", "1"), Arrays.asList(a, b));

        assertEquals(setOf("body-parser/2.2.1"), bodyParserVersionsBelow(aggregate, "a"));
        assertEquals(setOf("body-parser/2.2.2"), bodyParserVersionsBelow(aggregate, "b"));
        assertEquals(2, nodesNamed(aggregate, "express").size());
        assertEquals(2, nodesNamed(aggregate, "http").size());
    }

    @Test
    void nonNpmComponentsAreAggregatedAsBefore() {
        // Same shape as the npm conflict, but another ecosystem: the nodes stay merged exactly as the aggregator always did.
        DetectCodeLocation a = otherForgeCodeLocation("a", "2.2.1");
        DetectCodeLocation b = otherForgeCodeLocation("b", "2.2.2");

        ProjectDependencyGraph aggregate = new FullAggregateGraphCreator().aggregateCodeLocations(sourceDir, new NameVersion("p", "1"), Arrays.asList(a, b));

        List<Dependency> parents = nodesNamed(aggregate, "parent");
        assertEquals(1, parents.size());
        assertEquals("http:pypi/parent/1.0.0", parents.get(0).getExternalId().createBdioId().toString());
        assertEquals(2, aggregate.getChildrenForParent(parents.get(0)).size());
    }

    @Test
    void codeLocationMixingForgesIsAggregatedAsBefore() {
        // b has the same npm shape as the conflict, but also holds a component of another forge (like CocoaPods with node_modules pods), so it is left alone.
        DetectCodeLocation a = codeLocation("a", "express", "5.2.1", "body-parser", "2.2.1");
        BasicDependencyGraph mixed = new BasicDependencyGraph();
        Dependency express = npm("express", "5.2.1");
        mixed.addDirectDependency(express);
        mixed.addChildWithParent(npm("body-parser", "2.2.2"), express);
        mixed.addDirectDependency(new Dependency("other", "1.0.0", externalIdFactory.createNameVersionExternalId(com.blackduck.integration.bdio.model.Forge.PYPI, "other", "1.0.0"), null));
        DetectCodeLocation b = forDir("b", mixed);

        ProjectDependencyGraph aggregate = new FullAggregateGraphCreator().aggregateCodeLocations(sourceDir, new NameVersion("p", "1"), Arrays.asList(a, b));

        List<Dependency> expressNodes = nodesNamed(aggregate, "express");
        assertEquals(1, expressNodes.size());
        assertEquals("http:npmjs/express/5.2.1", expressNodes.get(0).getExternalId().createBdioId().toString());
        assertEquals(2, aggregate.getChildrenForParent(expressNodes.get(0)).size());
    }

    @Test
    void graphsAreReturnedUntouchedWhenFewerThanTwoLocationsLookLikeNpm() {
        DetectCodeLocation npmOnly = codeLocation("a", "express", "5.2.1", "body-parser", "2.2.1");
        DetectCodeLocation other = otherForgeCodeLocation("b", "2.2.2");

        List<DependencyGraph> single = NpmVariantSplitter.graphsWithVariants(Arrays.asList(npmOnly));
        List<DependencyGraph> oneNpmAmongOthers = NpmVariantSplitter.graphsWithVariants(Arrays.asList(npmOnly, other));

        assertSame(npmOnly.getDependencyGraph(), single.get(0));
        assertSame(npmOnly.getDependencyGraph(), oneNpmAmongOthers.get(0));
        assertSame(other.getDependencyGraph(), oneNpmAmongOthers.get(1));
    }

    @Test
    void deepDependencyChainIsNoWorseThanBeforeTheFix() {
        DetectCodeLocation a = chainCodeLocation("a", 1500, "1.0.0");
        DetectCodeLocation b = chainCodeLocation("b", 1500, "2.0.0");

        ProjectDependencyGraph aggregate = new FullAggregateGraphCreator().aggregateCodeLocations(sourceDir, new NameVersion("p", "1"), Arrays.asList(a, b));

        assertEquals(2, aggregate.getDirectDependencies().size());
    }

    private DetectCodeLocation otherForgeCodeLocation(String dir, String childVersion) {
        BasicDependencyGraph graph = new BasicDependencyGraph();
        Dependency parent = new Dependency("parent", "1.0.0", externalIdFactory.createNameVersionExternalId(com.blackduck.integration.bdio.model.Forge.PYPI, "parent", "1.0.0"), null);
        Dependency child = new Dependency("child", childVersion, externalIdFactory.createNameVersionExternalId(com.blackduck.integration.bdio.model.Forge.PYPI, "child", childVersion), null);
        graph.addDirectDependency(parent);
        graph.addChildWithParent(child, parent);
        return forDir(dir, graph);
    }

    // chain-0 -> chain-1 -> ... -> chain-(depth-1) -> leaf; the leaf version differs per code location so every link of the chain conflicts
    private DetectCodeLocation chainCodeLocation(String dir, int depth, String leafVersion) {
        BasicDependencyGraph graph = new BasicDependencyGraph();
        Dependency previous = npm("chain-0", "1.0.0");
        graph.addDirectDependency(previous);
        for (int i = 1; i < depth; i++) {
            Dependency next = npm("chain-" + i, "1.0.0");
            graph.addChildWithParent(next, previous);
            previous = next;
        }
        graph.addChildWithParent(npm("leaf", leafVersion), previous);
        return forDir(dir, graph);
    }

    private static Set<String> setOf(String... values) {
        return new HashSet<>(Arrays.asList(values));
    }

    private DetectCodeLocation codeLocation(String dir, String parentName, String parentVersion, String childName, String childVersion) {
        BasicDependencyGraph graph = new BasicDependencyGraph();
        Dependency parent = npm(parentName, parentVersion);
        graph.addDirectDependency(parent);
        graph.addChildWithParent(npm(childName, childVersion), parent);
        return forDir(dir, graph);
    }

    private DetectCodeLocation deepCodeLocation(String dir, String bodyParserVersion) {
        BasicDependencyGraph graph = new BasicDependencyGraph();
        Dependency express = npm("express", "5.2.1");
        Dependency http = npm("http", "1.0.0");
        graph.addDirectDependency(express);
        graph.addChildWithParent(http, express);
        graph.addChildWithParent(npm("body-parser", bodyParserVersion), http);
        return forDir(dir, graph);
    }

    private DetectCodeLocation forDir(String dir, DependencyGraph graph) {
        ExternalId projectId = externalIdFactory.createNameVersionExternalId(com.blackduck.integration.bdio.model.Forge.NPMJS, "project-" + dir, "1.0.0");
        return DetectCodeLocation.forCreator(graph, new File(sourceDir, dir), projectId, "npm");
    }

    private Dependency npm(String name, String version) {
        return new Dependency(name, version, externalIdFactory.createNameVersionExternalId(com.blackduck.integration.bdio.model.Forge.NPMJS, name, version), null);
    }

    private List<Dependency> nodesNamed(ProjectDependencyGraph aggregate, String name) {
        List<Dependency> found = new ArrayList<>();
        collect(aggregate, aggregate.getProjectDependency(), new HashSet<>(), found, name);
        return found;
    }

    private void collect(DependencyGraph graph, Dependency node, Set<Dependency> seen, List<Dependency> found, String name) {
        for (Dependency child : graph.getChildrenForParent(node)) {
            if (seen.add(child)) {
                if (name.equals(child.getName())) {
                    found.add(child);
                }
                collect(graph, child, seen, found, name);
            }
        }
    }

    // "name/version" of every body-parser reachable from the wrapper node of the given code location directory
    private Set<String> bodyParserVersionsBelow(ProjectDependencyGraph aggregate, String dir) {
        Dependency wrapper = aggregate.getDirectDependencies().stream()
            .filter(node -> node.getExternalId().createExternalId().contains("/" + dir + "/"))
            .findFirst()
            .orElseThrow(() -> new AssertionError("No wrapper node for " + dir));
        List<Dependency> found = new ArrayList<>();
        collect(aggregate, wrapper, new HashSet<>(), found, "body-parser");
        return found.stream().map(node -> node.getName() + "/" + node.getVersion()).collect(Collectors.toSet());
    }
}
