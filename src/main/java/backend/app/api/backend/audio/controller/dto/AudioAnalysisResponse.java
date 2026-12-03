package backend.app.api.backend.audio.controller.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "Результат анализа аудио от ML-сервиса")
public record AudioAnalysisResponse(
        @Schema(description = "Краткое содержание", nullable = true)
        String summary,
        List<String> topics,
        List<String> keyPoints,
        List<String> decisions,
        List<Task> tasks
) {
    public AudioAnalysisResponse {
        topics = topics == null ? List.of() : topics;
        keyPoints = keyPoints == null ? List.of() : keyPoints;
        decisions = decisions == null ? List.of() : decisions;
        tasks = tasks == null ? List.of() : tasks;
    }

    public record Task(
            String text,
            @Schema(nullable = true)
            String assignee
    ) {
    }
}
