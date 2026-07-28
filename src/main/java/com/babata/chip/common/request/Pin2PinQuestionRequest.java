package com.babata.chip.common.request;

import java.util.List;

public record Pin2PinQuestionRequest(
        String requestId,
        String question,
        List<Pin2PinSourceRef> sources,
        String language,
        String modelName
) {
}
