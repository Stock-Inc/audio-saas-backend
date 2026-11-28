package backend.app.api.backend.audio.controller.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AudioTitleRequest(
        @NotBlank @Size(max = 255)
        @Schema(example = "Встреча по запуску")
        String title
) {
}
