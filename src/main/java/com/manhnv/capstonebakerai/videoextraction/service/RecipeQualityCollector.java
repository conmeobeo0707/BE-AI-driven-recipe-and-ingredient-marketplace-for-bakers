package com.manhnv.capstonebakerai.videoextraction.service;

import com.manhnv.capstonebakerai.videoextraction.dto.RecipeQualityResponse;
import com.manhnv.capstonebakerai.videoextraction.enums.EvidenceChannel;
import com.manhnv.capstonebakerai.videoextraction.enums.QualitySourceField;
import com.manhnv.capstonebakerai.videoextraction.enums.QualitySourceType;
import com.manhnv.capstonebakerai.videoextraction.enums.QualityWarningType;

import java.util.ArrayList;
import java.util.List;

/** Collects the summary, warnings and sources of one recipe while it is being cleaned up. */
final class RecipeQualityCollector {

    private final List<RecipeQualityResponse.Warning> warnings = new ArrayList<>();
    private final List<RecipeQualityResponse.Source> sources = new ArrayList<>();
    private int fromVideo;
    private int estimated;
    private int missing;

    void missing() {
        missing++;
    }

    void source(QualitySourceField field, String ingredientKey, Integer step, boolean stated,
                List<RecipeQualityResponse.Evidence> evidence) {
        sources.add(new RecipeQualityResponse.Source(field, ingredientKey, null, step, count(stated),
                null, null, null, evidence));
    }

    void instruction(int step, List<EvidenceChannel> channels, String from, String to) {
        boolean stated = !channels.isEmpty() && from != null;
        sources.add(new RecipeQualityResponse.Source(QualitySourceField.STEP_INSTRUCTION, null, null, step,
                count(stated), stated ? channels : null, stated ? from : null, stated ? to : null, null));
    }

    void warn(QualityWarningType type, String ingredientKey, List<Integer> steps, String message) {
        warnings.add(new RecipeQualityResponse.Warning(type, ingredientKey, null,
                steps.isEmpty() ? null : List.copyOf(steps), message));
    }

    RecipeQualityResponse build() {
        return new RecipeQualityResponse(new RecipeQualityResponse.Summary(fromVideo, estimated, missing),
                List.copyOf(warnings), List.copyOf(sources));
    }

    private QualitySourceType count(boolean stated) {
        if (stated) {
            fromVideo++;
            return QualitySourceType.FROM_VIDEO;
        }
        estimated++;
        return QualitySourceType.ESTIMATED;
    }
}
