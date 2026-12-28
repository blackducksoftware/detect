package com.blackduck.integration.detectable.detectables.pixi.parser;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.blackduck.integration.bdio.graph.DependencyGraph;
import com.blackduck.integration.bdio.model.dependency.Dependency;
import com.blackduck.integration.detectable.detectables.pixi.model.PixiInfo;
import com.blackduck.integration.detectable.detectables.pixi.model.PixiListElement;
import com.blackduck.integration.detectable.detectables.pixi.model.PixiTreeNode;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

public class PixiParser {
    private final Logger logger = LoggerFactory.getLogger(this.getClass());
    private final Gson gson;
    private final PixiDependencyCreator dependencyCreator;

    public PixiParser(Gson gson, PixiDependencyCreator dependencyCreator) {
        this.gson = gson;
        this.dependencyCreator = dependencyCreator;
    }

    public PixiInfo parseInfo(String infoJson) {
        PixiInfo info = gson.fromJson(infoJson, PixiInfo.class);
        return info != null ? info : new PixiInfo();
    }

    /**
     * Indexes {@code pixi list --json} by (kind, name, version). The kind is part of the key because a conda and a PyPI
     * package can share a name.
     */
    public Map<String, PixiListElement> parseList(String listJson) {
        Type listType = new TypeToken<ArrayList<PixiListElement>>() {}.getType();
        List<PixiListElement> elements = gson.fromJson(listJson, listType);
        Map<String, PixiListElement> lookup = new HashMap<>();
        if (elements != null) {
            for (PixiListElement element : elements) {
                lookup.put(key(element.kind, element.name, element.version), element);
            }
        }
        return lookup;
    }

    public List<PixiTreeNode> parseTree(String treeJson) {
        Type treeType = new TypeToken<ArrayList<PixiTreeNode>>() {}.getType();
        List<PixiTreeNode> roots = gson.fromJson(treeJson, treeType);
        return roots != null ? roots : new ArrayList<>();
    }

    /**
     * Adds one environment/platform's tree to {@code graph}. Explicit packages (the tree roots) become direct
     * dependencies. Packages that cannot be mapped to a trustworthy external id (local or git PyPI packages, or packages
     * missing from the list) are left out and their children are attached to the nearest kept ancestor.
     */
    public void addToGraph(DependencyGraph graph, List<PixiTreeNode> roots, Map<String, PixiListElement> lookup) {
        Set<String> skipped = new HashSet<>();
        for (PixiTreeNode root : roots) {
            addNode(graph, root, null, lookup, new HashSet<>(), skipped);
        }
        if (!skipped.isEmpty()) {
            logger.info("Skipped {} pixi package(s) that are not from a registry or are missing from 'pixi list': {}", skipped.size(), skipped);
        }
    }

    private void addNode(
        DependencyGraph graph,
        PixiTreeNode node,
        Dependency keptParent,
        Map<String, PixiListElement> lookup,
        Set<String> path,
        Set<String> skipped
    ) {
        String key = key(node.kind, node.name, node.version);
        PixiListElement element = lookup.get(key);

        Dependency parentForChildren = keptParent;
        if (element == null || !isRegistryPackage(element)) {
            skipped.add(key);
        } else {
            Dependency dependency = dependencyCreator.create(element);
            if (keptParent == null) {
                graph.addChildToRoot(dependency);
            } else {
                graph.addChildWithParent(dependency, keptParent);
            }
            parentForChildren = dependency;
        }

        // Pixi marks repeated subtrees as deduplicated (with no children), so cycles are not expected; the path guard is insurance.
        if (!path.add(key)) {
            return;
        }
        for (PixiTreeNode child : node.dependencies) {
            addNode(graph, child, parentForChildren, lookup, path, skipped);
        }
        path.remove(key);
    }

    private boolean isRegistryPackage(PixiListElement element) {
        if (element.name == null || element.version == null) {
            return false; // e.g. the local editable project: version is null
        }
        if (element.isPypi()) {
            // PyPI rows from git or path sources have a non-http url and would produce false matches as Forge.PYPI.
            return element.url != null && element.url.startsWith("http");
        }
        // A conda row needs both for its name/version-build-subdir Anaconda id.
        return StringUtils.isNotBlank(element.build) && StringUtils.isNotBlank(element.subdir);
    }

    private String key(String kind, String name, String version) {
        return kind + "|" + name + "|" + version;
    }
}
