package backend.app.api.backend.audio.controller.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Set;
import java.util.UUID;

public record AudioIdsRequest(
        @NotEmpty @Size(max = 100)
        @Schema(description = "От 1 до 100 уникальных ID загрузок")
        Set<@NotNull UUID> audioIds
) {
}
