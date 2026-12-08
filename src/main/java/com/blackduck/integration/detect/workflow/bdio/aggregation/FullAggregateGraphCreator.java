package com.blackduck.integration.detect.workflow.bdio.aggregation;

import static com.blackduck.integration.detect.tool.detector.CodeLocationConverter.DETECT_FORGE;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

import org.apache.commons.lang3.ArrayUtils;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.blackduck.integration.bdio.graph.DependencyGraph;
import com.blackduck.integration.bdio.graph.DependencyGraphUtil;
import com.blackduck.integration.bdio.graph.ProjectDependencyGraph;
import com.blackduck.integration.bdio.model.Forge;
import com.blackduck.integration.bdio.model.dependency.Dependency;
import com.blackduck.integration.bdio.model.dependency.ProjectDependency;
import com.blackduck.integration.bdio.model.externalid.ExternalId;
import com.blackduck.integration.bdio.model.externalid.ExternalIdFactory;
import com.blackduck.integration.detect.workflow.codelocation.DetectCodeLocation;
import com.blackduck.integration.detect.workflow.codelocation.FileNameUtils;
import com.blackduck.integration.util.NameVersion;

public class FullAggregateGraphCreator {
    private final Logger logger = LoggerFactory.getLogger(this.getClass());

    public ProjectDependencyGraph aggregateCodeLocations(File sourcePath, NameVersion projectNameVersion, List<DetectCodeLocation> codeLocations) {
        ExternalId projectExternalId = ExternalId.FACTORY.createNameVersionExternalId(DETECT_FORGE, projectNameVersion.getName(), projectNameVersion.getVersion());
        ProjectDependency projectDependency = new ProjectDependency(projectExternalId);
        ProjectDependencyGraph aggregateDependencyGraph = new ProjectDependencyGraph(projectDependency);

        // The aggregate graph identifies a node only by its ExternalId, so a component that appears in several code locations is one shared node and
        // the children from every code location get merged onto it. When those children differ, that produces dependency paths that do not exist.
        // Find those components first so they can be kept apart per code location.
        // Only code locations made up entirely of npm components take part (npm, yarn, pnpm and bun all use Forge.NPMJS). Every other code location, including
        // one that mixes forges such as CocoaPods, is aggregated exactly as before. A null entry in this list marks such a code location.
        List<Map<ExternalId, String>> signaturesPerCodeLocation = new ArrayList<>();
        for (DetectCodeLocation detectCodeLocation : codeLocations) {
            DependencyGraph graph = detectCodeLocation.getDependencyGraph();
            signaturesPerCodeLocation.add(isNpmOnly(graph) ? computeSubtreeSignatures(graph) : null);
        }
        Map<ExternalId, String> plainSignatures = findConflictingComponents(signaturesPerCodeLocation);

        int index = 0;
        Set<ExternalId> variantsCreated = new HashSet<>();
        for (DetectCodeLocation detectCodeLocation : codeLocations) {
            Dependency codeLocationDependency = createAggregateNode(sourcePath, detectCodeLocation);
            aggregateDependencyGraph.addDirectDependency(codeLocationDependency);
            Map<ExternalId, String> signatures = signaturesPerCodeLocation.get(index++);
            if (signatures != null && !Collections.disjoint(signatures.keySet(), plainSignatures.keySet())) {
                copyDirectDependenciesToParent(
                    aggregateDependencyGraph,
                    codeLocationDependency,
                    detectCodeLocation.getDependencyGraph(),
                    signatures,
                    plainSignatures,
                    variantsCreated
                );
            } else {
                DependencyGraphUtil.copyDirectDependenciesToParent(aggregateDependencyGraph, codeLocationDependency, detectCodeLocation.getDependencyGraph());
            }
        }

        return aggregateDependencyGraph;
    }

    /**
     * @return for every component whose subtree is not identical in all the code locations it appears in, the signature of the subtree that keeps the plain
     * ExternalId. Every other subtree of that component becomes a variant. Empty when there are no such components.
     */
    private Map<ExternalId, String> findConflictingComponents(List<Map<ExternalId, String>> signaturesPerCodeLocation) {
        Map<ExternalId, Set<String>> signaturesByComponent = new HashMap<>();
        for (Map<ExternalId, String> signatures : signaturesPerCodeLocation) {
            if (signatures == null) {
                continue;
            }
            for (Map.Entry<ExternalId, String> entry : signatures.entrySet()) {
                signaturesByComponent.computeIfAbsent(entry.getKey(), key -> new TreeSet<>()).add(entry.getValue());
            }
        }

        Map<ExternalId, String> plainSignatures = new HashMap<>();
        for (Map.Entry<ExternalId, Set<String>> entry : signaturesByComponent.entrySet()) {
            if (entry.getValue().size() > 1) {
                // TreeSet: deterministic choice, independent of code location order
                plainSignatures.put(entry.getKey(), entry.getValue().iterator().next());
            }
        }
        return plainSignatures;
    }

    // A signature identifies a component together with everything below it. Two nodes with the same ExternalId and the same signature are interchangeable.
    // Sub-projects are left out: they are not components and BDIO needs them to be unique by ExternalId.
    private Map<ExternalId, String> computeSubtreeSignatures(DependencyGraph graph) {
        Map<ExternalId, String> signatures = new HashMap<>();
        for (Dependency direct : graph.getDirectDependencies()) {
            computeSubtreeSignature(graph, direct, signatures);
        }
        return signatures;
    }

    // True when the graph has components and all of them are npm components. Sub-projects are not components and are not checked.
    private boolean isNpmOnly(DependencyGraph graph) {
        boolean foundComponent = false;
        Set<ExternalId> seen = new HashSet<>();
        Deque<Dependency> toVisit = new ArrayDeque<>(graph.getDirectDependencies());
        while (!toVisit.isEmpty()) {
            Dependency dependency = toVisit.pop();
            if (!seen.add(dependency.getExternalId())) {
                continue;
            }
            if (!(dependency instanceof ProjectDependency)) {
                if (!Forge.NPMJS.equals(dependency.getExternalId().getForge())) {
                    return false;
                }
                foundComponent = true;
            }
            toVisit.addAll(graph.getChildrenForParent(dependency));
        }
        return foundComponent;
    }

    // Post-order walk with an explicit stack: a deep dependency chain must not be able to overflow the call stack.
    private void computeSubtreeSignature(DependencyGraph graph, Dependency root, Map<ExternalId, String> signatures) {
        if (signatures.containsKey(root.getExternalId())) {
            return;
        }

        Deque<SignatureFrame> stack = new ArrayDeque<>();
        Set<ExternalId> inProgress = new HashSet<>();
        stack.push(new SignatureFrame(root, graph.getChildrenForParent(root).iterator()));
        inProgress.add(root.getExternalId());

        while (!stack.isEmpty()) {
            SignatureFrame frame = stack.peek();
            if (frame.children.hasNext()) {
                Dependency child = frame.children.next();
                ExternalId childId = child.getExternalId();
                String childSignature = signatures.get(childId);
                if (childSignature == null) {
                    if (inProgress.contains(childId)) {
                        childSignature = "cycle"; // a dependency cycle: stop descending
                    } else {
                        inProgress.add(childId);
                        stack.push(new SignatureFrame(child, graph.getChildrenForParent(child).iterator()));
                        continue;
                    }
                }
                frame.childSignatures.add(childSignature);
            } else {
                stack.pop();
                ExternalId externalId = frame.dependency.getExternalId();
                inProgress.remove(externalId);
                Collections.sort(frame.childSignatures);
                String signature = hash(externalId.createBdioId() + "|" + String.join(",", frame.childSignatures));
                if (!(frame.dependency instanceof ProjectDependency)) {
                    signatures.put(externalId, signature);
                }
                if (!stack.isEmpty()) {
                    stack.peek().childSignatures.add(signature);
                }
            }
        }
    }

    private static class SignatureFrame {
        private final Dependency dependency;
        private final Iterator<Dependency> children;
        private final List<String> childSignatures = new ArrayList<>();

        private SignatureFrame(Dependency dependency, Iterator<Dependency> children) {
            this.dependency = dependency;
            this.children = children;
        }
    }

    private String hash(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-1").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < 6; i++) {
                hex.append(String.format("%02x", digest[i]));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-1 is not available", e);
        }
    }

    // Same traversal as DependencyGraphUtil.copyDirectDependenciesToParent, except that components listed in plainSignatures are replaced with a variant
    // node when this code location's subtree for them is not the plain one.
    private void copyDirectDependenciesToParent(
        DependencyGraph destinationGraph,
        Dependency parent,
        DependencyGraph sourceGraph,
        Map<ExternalId, String> signatures,
        Map<ExternalId, String> plainSignatures,
        Set<ExternalId> variantsCreated
    ) {
        Set<Dependency> encountered = new HashSet<>();
        for (Dependency dependency : sourceGraph.getDirectDependencies()) {
            Dependency mapped = toVariantIfNeeded(dependency, signatures, plainSignatures, variantsCreated);
            destinationGraph.addChildWithParent(mapped, parent);
            copyDependencyTree(destinationGraph, dependency, mapped, sourceGraph, encountered, signatures, plainSignatures, variantsCreated);
        }
    }

    // Iterative form of the recursive copy: each child's own subtree is copied before the edge from its parent is added, as in the recursive version.
    private void copyDependencyTree(
        DependencyGraph destinationGraph,
        Dependency sourceRoot,
        Dependency destinationRoot,
        DependencyGraph sourceGraph,
        Set<Dependency> encountered,
        Map<ExternalId, String> signatures,
        Map<ExternalId, String> plainSignatures,
        Set<ExternalId> variantsCreated
    ) {
        Deque<CopyFrame> stack = new ArrayDeque<>();
        stack.push(new CopyFrame(destinationRoot, sourceGraph.getChildrenForParent(sourceRoot).iterator(), null, null));

        while (!stack.isEmpty()) {
            CopyFrame frame = stack.peek();
            if (frame.children.hasNext()) {
                Dependency child = frame.children.next();
                Dependency mappedChild = toVariantIfNeeded(child, signatures, plainSignatures, variantsCreated);
                if (encountered.add(child)) {
                    stack.push(new CopyFrame(mappedChild, sourceGraph.getChildrenForParent(child).iterator(), mappedChild, frame.destinationParent));
                } else {
                    destinationGraph.addChildWithParent(mappedChild, frame.destinationParent);
                }
            } else {
                stack.pop();
                if (frame.pendingChild != null) {
                    destinationGraph.addChildWithParent(frame.pendingChild, frame.pendingParent);
                }
            }
        }
    }

    private static class CopyFrame {
        private final Dependency destinationParent;
        private final Iterator<Dependency> children;
        private final Dependency pendingChild; // edge to add once this frame's subtree has been copied
        private final Dependency pendingParent;

        private CopyFrame(Dependency destinationParent, Iterator<Dependency> children, Dependency pendingChild, Dependency pendingParent) {
            this.destinationParent = destinationParent;
            this.children = children;
            this.pendingChild = pendingChild;
            this.pendingParent = pendingParent;
        }
    }

    private Dependency toVariantIfNeeded(Dependency dependency, Map<ExternalId, String> signatures, Map<ExternalId, String> plainSignatures, Set<ExternalId> variantsCreated) {
        String plainSignature = plainSignatures.get(dependency.getExternalId());
        String signature = signatures.get(dependency.getExternalId());
        if (plainSignature == null || signature == null || plainSignature.equals(signature)) {
            return dependency;
        }
        VariantExternalId variantExternalId = new VariantExternalId(dependency.getExternalId(), signature);
        variantsCreated.add(variantExternalId);
        return new Dependency(dependency.getName(), dependency.getVersion(), variantExternalId, dependency.getScope());
    }

    private Dependency createAggregateNode(File sourcePath, DetectCodeLocation codeLocation) {
        ExternalId original = codeLocation.getExternalId();
        List<String> externalIdPieces = new ArrayList<>(Arrays.asList(original.getExternalIdPieces()));

        NameVersion projectNameVersion = createProjectNameVersion(codeLocation);
        createRelativePath(sourcePath, projectNameVersion, codeLocation)
            .ifPresent(externalIdPieces::add);

        String bomToolType = createBomToolType(codeLocation);
        externalIdPieces.add(bomToolType);

        String[] pieces = externalIdPieces.toArray(ArrayUtils.EMPTY_STRING_ARRAY);
        return new ProjectDependency(
            projectNameVersion.getName(),
            projectNameVersion.getVersion(),
            new ExternalIdFactory().createModuleNamesExternalId(original.getForge(), pieces)
        );
    }

    private NameVersion createProjectNameVersion(DetectCodeLocation codeLocation) {
        String name = null;
        String version = null;
        try {
            name = codeLocation.getExternalId().getName();
            version = codeLocation.getExternalId().getVersion();
        } catch (Exception e) {
            logger.warn("Failed to get name or version to use in the wrapper for a code location.", e);
        }

        return new NameVersion(name, version);
    }

    private Optional<String> createRelativePath(File sourcePath, NameVersion projectNameVersion, DetectCodeLocation codeLocation) {
        String codeLocationSourcePath = codeLocation.getSourcePath().toString(); //TODO: what happens when docker is present or no source path or no external id!
        File codeLocationSourceDir = new File(codeLocationSourcePath);
        String relativePath = FileNameUtils.relativize(sourcePath.getAbsolutePath(), codeLocationSourceDir.getAbsolutePath());

        if (StringUtils.isNotBlank(relativePath) && !relativePath.equals(projectNameVersion.getName())) {
            // Adds the relative path only if the project name was not derived from it to avoid duplicate information
            return Optional.of(relativePath);
        }
        return Optional.empty();
    }

    private String createBomToolType(DetectCodeLocation codeLocation) {
        String bomToolTypeWithPrefix = "-";
        if (codeLocation.getDockerImageName().isPresent()) {
            bomToolTypeWithPrefix += "docker"; // TODO: Should docker image name be considered here?
        } else {
            bomToolTypeWithPrefix += codeLocation.getCreatorName()
                .orElse("unknown").toLowerCase();
        }
        return bomToolTypeWithPrefix;
    }
}
