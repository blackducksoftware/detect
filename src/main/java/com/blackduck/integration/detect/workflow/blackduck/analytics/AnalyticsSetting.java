package com.blackduck.integration.detect.workflow.blackduck.analytics;

import com.blackduck.integration.blackduck.api.core.BlackDuckResponse;

public class AnalyticsSetting extends BlackDuckResponse {
    private String name;
    private boolean value;

    public AnalyticsSetting(String name, boolean value) {
        this.name = name;
        this.value = value;
    }

    public String getName() {
        return name;
    }

    public boolean isEnabled() {
        return value;
    }

}
