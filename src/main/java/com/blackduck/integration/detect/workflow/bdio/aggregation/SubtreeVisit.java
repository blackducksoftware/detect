package com.blackduck.integration.detect.workflow.bdio.aggregation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

import com.blackduck.integration.bdio.graph.DependencyGraph;
import com.blackduck.integration.bdio.model.dependency.Dependency;

/**
 * Progress of the signature calculation for one dependency: which children are still to visit and the signatures of those already done.
 */
class SubtreeVisit {
    private final Dependency dependency;
    private final Iterator<Dependency> remainingChildren;
    private final List<String> childSignatures = new ArrayList<>();

    SubtreeVisit(DependencyGraph graph, Dependency dependency) {
        this.dependency = dependency;
        this.remainingChildren = graph.getChildrenForParent(dependency).iterator();
    }

    Dependency getDependency() {
        return dependency;
    }

    boolean hasRemainingChildren() {
        return remainingChildren.hasNext();
    }

    Dependency nextChild() {
        return remainingChildren.next();
    }

    void addChildSignature(String childSignature) {
        childSignatures.add(childSignature);
    }

    // Sorted, so the order the children were visited in does not matter.
    String sortedChildSignatures() {
        Collections.sort(childSignatures);
        return String.join(",", childSignatures);
    }
}
