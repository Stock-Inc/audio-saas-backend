package backend.app.api.backend.audio.controller.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

public record AudioTranscriptResponse(List<Segment> segments) {

    public record Segment(
            @Schema(description = "Позиция сегмента от 0. Используется при редактировании")
            int index,
            @Schema(description = "Идентификатор от ML-сервиса", nullable = true)
            Integer id,
            @Schema(nullable = true)
            String speaker,
            @Schema(description = "Начало в секундах", nullable = true)
            Double start,
            @Schema(description = "Конец в секундах", nullable = true)
            Double end,
            String text
    ) {
    }
}
