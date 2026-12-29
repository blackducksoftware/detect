package com.blackduck.integration.detect.workflow.bdio.aggregation;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import com.blackduck.integration.bdio.graph.BasicDependencyGraph;
import com.blackduck.integration.bdio.graph.DependencyGraph;
import com.blackduck.integration.bdio.model.Forge;
import com.blackduck.integration.bdio.model.dependency.Dependency;
import com.blackduck.integration.bdio.model.dependency.ProjectDependency;
import com.blackduck.integration.bdio.model.externalid.ExternalId;
import com.blackduck.integration.detect.workflow.codelocation.DetectCodeLocation;

/**
 * Keeps an npm component's dependencies separate per code location when they differ, instead of merging them into one node.
 * Only code locations made up entirely of npm components take part.
 */
final class NpmVariantSplitter {
    private NpmVariantSplitter() {
    }

    // One graph per code location, in the same order. Unchanged graphs are returned as they are.
    static List<DependencyGraph> graphsWithVariants(List<DetectCodeLocation> codeLocations) {
        List<DependencyGraph> graphs = new ArrayList<>();
        for (DetectCodeLocation codeLocation : codeLocations) {
            graphs.add(codeLocation.getDependencyGraph());
        }

        // A conflict needs two npm-only code locations.
        List<Map<ExternalId, String>> signaturesPerCodeLocation = new ArrayList<>();
        int npmOnlyCount = 0;
        for (DependencyGraph graph : graphs) {
            boolean npmOnly = isNpmOnly(graph);
            signaturesPerCodeLocation.add(npmOnly ? Collections.emptyMap() : null);
            if (npmOnly) {
                npmOnlyCount++;
            }
        }
        if (npmOnlyCount < 2) {
            return graphs;
        }

        // A null entry marks a code location that does not take part.
        for (int i = 0; i < graphs.size(); i++) {
            if (signaturesPerCodeLocation.get(i) != null) {
                signaturesPerCodeLocation.set(i, computeSubtreeSignatures(graphs.get(i)));
            }
        }
        Map<ExternalId, String> plainSignatures = findConflictingComponents(signaturesPerCodeLocation);

        for (int i = 0; i < graphs.size(); i++) {
            Map<ExternalId, String> signatures = signaturesPerCodeLocation.get(i);
            if (signatures != null && !Collections.disjoint(signatures.keySet(), plainSignatures.keySet())) {
                graphs.set(i, withVariants(graphs.get(i), signatures, plainSignatures));
            }
        }
        return graphs;
    }

    // Components whose subtree differs between code locations, mapped to the signature that keeps the plain id.
    private static Map<ExternalId, String> findConflictingComponents(List<Map<ExternalId, String>> signaturesPerCodeLocation) {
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

    // True when every component is npm (sub-projects are ignored).
    private static boolean isNpmOnly(DependencyGraph graph) {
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

    // A signature identifies a component together with everything below it.
    private static Map<ExternalId, String> computeSubtreeSignatures(DependencyGraph graph) {
        Map<ExternalId, String> signatures = new HashMap<>();
        for (Dependency direct : graph.getDirectDependencies()) {
            computeSubtreeSignature(graph, direct, signatures);
        }
        return signatures;
    }

    // Iterative, so a deep chain cannot overflow the stack.
    private static void computeSubtreeSignature(DependencyGraph graph, Dependency root, Map<ExternalId, String> signatures) {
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

    private static String hash(String value) {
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

    // Copy of the graph with the conflicting components replaced by variant nodes.
    private static DependencyGraph withVariants(DependencyGraph source, Map<ExternalId, String> signatures, Map<ExternalId, String> plainSignatures) {
        DependencyGraph mapped = new BasicDependencyGraph();
        Set<Dependency> seen = new HashSet<>();
        Deque<Dependency> toVisit = new ArrayDeque<>();
        for (Dependency direct : source.getDirectDependencies()) {
            mapped.addDirectDependency(toVariantIfNeeded(direct, signatures, plainSignatures));
            if (seen.add(direct)) {
                toVisit.push(direct);
            }
        }
        while (!toVisit.isEmpty()) {
            Dependency parent = toVisit.pop();
            Dependency mappedParent = toVariantIfNeeded(parent, signatures, plainSignatures);
            for (Dependency child : source.getChildrenForParent(parent)) {
                mapped.addChildWithParent(toVariantIfNeeded(child, signatures, plainSignatures), mappedParent);
                if (seen.add(child)) {
                    toVisit.push(child);
                }
            }
        }
        return mapped;
    }

    private static Dependency toVariantIfNeeded(Dependency dependency, Map<ExternalId, String> signatures, Map<ExternalId, String> plainSignatures) {
        String plainSignature = plainSignatures.get(dependency.getExternalId());
        String signature = signatures.get(dependency.getExternalId());
        if (plainSignature == null || signature == null || plainSignature.equals(signature)) {
            return dependency;
        }
        return new Dependency(dependency.getName(), dependency.getVersion(), new VariantExternalId(dependency.getExternalId(), signature), dependency.getScope());
    }
}
