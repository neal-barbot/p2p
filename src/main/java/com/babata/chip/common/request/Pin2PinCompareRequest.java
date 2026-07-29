package com.babata.chip.common.request;

import java.util.List;

public record Pin2PinCompareRequest(
        String requestId,
        String prompt,
        List<Pin2PinSourceRef> sources,
        String language,
        String modelName
) {
}
