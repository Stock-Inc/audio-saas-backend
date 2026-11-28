package backend.app.api.backend.audio.controller.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.util.List;

public record AudioTranscriptUpdateRequest(
        @NotEmpty @Size(max = 500)
        List<@NotNull @Valid SegmentEdit> segments
) {
    public record SegmentEdit(
            @NotNull @PositiveOrZero
            Integer index,
            @NotNull @Size(max = 10000)
            String text,
            @Size(max = 255)
            @Schema(description = "Имя спикера. Null или пустая строка убирает имя", nullable = true)
            String speaker
    ) {
    }
}
