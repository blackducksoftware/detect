package com.blackduck.integration.detect.workflow.bdio.aggregation;

import static com.blackduck.integration.detect.tool.detector.CodeLocationConverter.DETECT_FORGE;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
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
import com.blackduck.integration.bdio.graph.ProjectDependencyGraph;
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
        List<Map<ExternalId, String>> signaturesPerCodeLocation = new ArrayList<>();
        for (DetectCodeLocation detectCodeLocation : codeLocations) {
            signaturesPerCodeLocation.add(computeSubtreeSignatures(detectCodeLocation.getDependencyGraph()));
        }
        Map<ExternalId, String> plainSignatures = findConflictingComponents(signaturesPerCodeLocation);

        int index = 0;
        Set<ExternalId> variantsCreated = new HashSet<>();
        for (DetectCodeLocation detectCodeLocation : codeLocations) {
            Dependency codeLocationDependency = createAggregateNode(sourcePath, detectCodeLocation);
            aggregateDependencyGraph.addDirectDependency(codeLocationDependency);
            copyDirectDependenciesToParent(
                aggregateDependencyGraph,
                codeLocationDependency,
                detectCodeLocation.getDependencyGraph(),
                signaturesPerCodeLocation.get(index++),
                plainSignatures,
                variantsCreated
            );
        }

        if (!plainSignatures.isEmpty()) {
            logger.info(
                "{} component(s) resolved to different dependencies in different code locations; kept {} separate variant node(s) so each code location keeps its own dependency paths.",
                plainSignatures.size(),
                variantsCreated.size()
            );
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
            computeSubtreeSignature(graph, direct, signatures, new HashSet<>());
        }
        return signatures;
    }

    private String computeSubtreeSignature(DependencyGraph graph, Dependency dependency, Map<ExternalId, String> signatures, Set<ExternalId> inProgress) {
        ExternalId externalId = dependency.getExternalId();
        String known = signatures.get(externalId);
        if (known != null) {
            return known;
        }
        if (!inProgress.add(externalId)) {
            return "cycle"; // a dependency cycle: stop descending
        }

        List<String> childSignatures = new ArrayList<>();
        for (Dependency child : graph.getChildrenForParent(dependency)) {
            childSignatures.add(computeSubtreeSignature(graph, child, signatures, inProgress));
        }
        Collections.sort(childSignatures);
        inProgress.remove(externalId);

        String signature = hash(externalId.createBdioId() + "|" + String.join(",", childSignatures));
        if (!(dependency instanceof ProjectDependency)) {
            signatures.put(externalId, signature);
        }
        return signature;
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

    private void copyDependencyTree(
        DependencyGraph destinationGraph,
        Dependency sourceParent,
        Dependency destinationParent,
        DependencyGraph sourceGraph,
        Set<Dependency> encountered,
        Map<ExternalId, String> signatures,
        Map<ExternalId, String> plainSignatures,
        Set<ExternalId> variantsCreated
    ) {
        for (Dependency child : sourceGraph.getChildrenForParent(sourceParent)) {
            Dependency mappedChild = toVariantIfNeeded(child, signatures, plainSignatures, variantsCreated);
            if (encountered.add(child)) {
                copyDependencyTree(destinationGraph, child, mappedChild, sourceGraph, encountered, signatures, plainSignatures, variantsCreated);
            }
            destinationGraph.addChildWithParent(mappedChild, destinationParent);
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
