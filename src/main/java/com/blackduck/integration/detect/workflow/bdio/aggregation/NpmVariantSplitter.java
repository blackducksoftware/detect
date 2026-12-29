package com.blackduck.integration.detect.workflow.bdio.aggregation;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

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

        // A conflict needs two npm-only code locations. The direct dependencies are a cheap first check, so most scans never walk a whole graph.
        List<Integer> npmLocations = new ArrayList<>();
        for (int i = 0; i < graphs.size(); i++) {
            if (directDependenciesAreNpm(graphs.get(i))) {
                npmLocations.add(i);
            }
        }
        if (npmLocations.size() < 2) {
            return graphs;
        }
        npmLocations.removeIf(i -> !isNpmOnly(graphs.get(i)));
        if (npmLocations.size() < 2) {
            return graphs;
        }

        Map<Integer, Map<ExternalId, String>> signaturesByLocation = new HashMap<>();
        for (int i : npmLocations) {
            signaturesByLocation.put(i, computeSubtreeSignatures(graphs.get(i)));
        }
        Map<ExternalId, String> plainSignatures = findConflictingComponents(signaturesByLocation.values());

        for (int i : npmLocations) {
            Map<ExternalId, String> signatures = signaturesByLocation.get(i);
            if (!Collections.disjoint(signatures.keySet(), plainSignatures.keySet())) {
                graphs.set(i, withVariants(graphs.get(i), signatures, plainSignatures));
            }
        }
        return graphs;
    }

    // Components whose subtree differs between code locations, mapped to the signature that keeps the plain id.
    private static Map<ExternalId, String> findConflictingComponents(Collection<Map<ExternalId, String>> signaturesPerCodeLocation) {
        Map<ExternalId, String> smallest = new HashMap<>();
        Set<ExternalId> conflicting = new HashSet<>();
        for (Map<ExternalId, String> signatures : signaturesPerCodeLocation) {
            for (Map.Entry<ExternalId, String> entry : signatures.entrySet()) {
                String previous = smallest.get(entry.getKey());
                if (previous == null) {
                    smallest.put(entry.getKey(), entry.getValue());
                } else if (!previous.equals(entry.getValue())) {
                    conflicting.add(entry.getKey());
                    if (entry.getValue().compareTo(previous) < 0) {
                        smallest.put(entry.getKey(), entry.getValue());
                    }
                }
            }
        }

        // The smallest signature keeps the plain id, so the choice does not depend on code location order.
        smallest.keySet().retainAll(conflicting);
        return smallest;
    }

    private static boolean isNonNpmComponent(Dependency dependency) {
        return !(dependency instanceof ProjectDependency) && !Forge.NPMJS.equals(dependency.getExternalId().getForge());
    }

    // False as soon as a direct dependency is a component of another forge (sub-projects are ignored).
    private static boolean directDependenciesAreNpm(DependencyGraph graph) {
        return graph.getDirectDependencies().stream().noneMatch(NpmVariantSplitter::isNonNpmComponent);
    }

    // True when every component is npm (sub-projects are ignored).
    private static boolean isNpmOnly(DependencyGraph graph) {
        Set<ExternalId> seen = new HashSet<>();
        Deque<Dependency> toVisit = new ArrayDeque<>(graph.getDirectDependencies());
        while (!toVisit.isEmpty()) {
            Dependency dependency = toVisit.poll();
            if (!seen.add(dependency.getExternalId())) {
                continue;
            }
            if (isNonNpmComponent(dependency)) {
                return false;
            }
            toVisit.addAll(graph.getChildrenForParent(dependency));
        }
        return true;
    }

    // A signature identifies a component together with everything below it.
    private static Map<ExternalId, String> computeSubtreeSignatures(DependencyGraph graph) {
        Map<ExternalId, String> signatures = new HashMap<>();
        MessageDigest digest = newDigest();
        for (Dependency direct : graph.getDirectDependencies()) {
            computeSubtreeSignature(graph, direct, signatures, digest);
        }
        return signatures;
    }

    // Iterative, so a deep chain cannot overflow the stack.
    private static void computeSubtreeSignature(DependencyGraph graph, Dependency root, Map<ExternalId, String> signatures, MessageDigest digest) {
        if (signatures.containsKey(root.getExternalId())) {
            return;
        }

        Deque<SubtreeVisit> stack = new ArrayDeque<>();
        Set<ExternalId> inProgress = new HashSet<>();
        stack.push(new SubtreeVisit(graph, root));
        inProgress.add(root.getExternalId());

        while (!stack.isEmpty()) {
            SubtreeVisit visit = stack.peek();
            if (!visit.hasRemainingChildren()) {
                stack.pop();
                inProgress.remove(visit.getDependency().getExternalId());
                String signature = hash(digest, visit.getDependency().getExternalId().createBdioId() + "|" + visit.sortedChildSignatures());
                if (!(visit.getDependency() instanceof ProjectDependency)) {
                    signatures.put(visit.getDependency().getExternalId(), signature);
                }
                if (!stack.isEmpty()) {
                    stack.peek().addChildSignature(signature);
                }
                continue;
            }

            Dependency child = visit.nextChild();
            String childSignature = knownSignature(child.getExternalId(), signatures, inProgress);
            if (childSignature != null) {
                visit.addChildSignature(childSignature);
            } else {
                inProgress.add(child.getExternalId());
                stack.push(new SubtreeVisit(graph, child));
            }
        }
    }

    // The signature if it is already computed, "cycle" if the component is being computed higher up, null if it still has to be visited.
    private static String knownSignature(ExternalId id, Map<ExternalId, String> signatures, Set<ExternalId> inProgress) {
        String signature = signatures.get(id);
        if (signature == null && inProgress.contains(id)) {
            return "cycle";
        }
        return signature;
    }

    private static MessageDigest newDigest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    // First 6 bytes of the SHA-256 as 12 hex characters.
    private static String hash(MessageDigest digest, String value) {
        byte[] bytes = digest.digest(value.getBytes(StandardCharsets.UTF_8));
        StringBuilder hex = new StringBuilder(12);
        for (int i = 0; i < 6; i++) {
            hex.append(Character.forDigit((bytes[i] >> 4) & 0xf, 16)).append(Character.forDigit(bytes[i] & 0xf, 16));
        }
        return hex.toString();
    }

    // Copy of the graph with the conflicting components replaced by variant nodes.
    private static DependencyGraph withVariants(DependencyGraph source, Map<ExternalId, String> signatures, Map<ExternalId, String> plainSignatures) {
        DependencyGraph mapped = new BasicDependencyGraph();
        Set<ExternalId> seen = new HashSet<>();
        Deque<Dependency> toVisit = new ArrayDeque<>();
        for (Dependency direct : source.getDirectDependencies()) {
            mapped.addDirectDependency(toVariantIfNeeded(direct, signatures, plainSignatures));
            if (seen.add(direct.getExternalId())) {
                toVisit.push(direct);
            }
        }
        while (!toVisit.isEmpty()) {
            Dependency parent = toVisit.pop();
            Dependency mappedParent = toVariantIfNeeded(parent, signatures, plainSignatures);
            for (Dependency child : source.getChildrenForParent(parent)) {
                mapped.addChildWithParent(toVariantIfNeeded(child, signatures, plainSignatures), mappedParent);
                if (seen.add(child.getExternalId())) {
                    toVisit.push(child);
                }
            }
        }
        return mapped;
    }

    private static Dependency toVariantIfNeeded(Dependency dependency, Map<ExternalId, String> signatures, Map<ExternalId, String> plainSignatures) {
        String plainSignature = plainSignatures.get(dependency.getExternalId());
        if (plainSignature == null) {
            return dependency;
        }
        String signature = signatures.get(dependency.getExternalId());
        if (signature == null || plainSignature.equals(signature)) {
            return dependency;
        }
        return new Dependency(dependency.getName(), dependency.getVersion(), new VariantExternalId(dependency.getExternalId(), signature), dependency.getScope());
    }
}
