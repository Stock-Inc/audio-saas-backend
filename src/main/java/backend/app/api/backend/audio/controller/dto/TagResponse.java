package backend.app.api.backend.audio.controller.dto;

import backend.app.api.backend.audio.controller.entity.AudioTag;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.UUID;

@Schema(description = "Тег аудиотеки")
public record TagResponse(
        @Schema(description = "UUID тега", example = "0fc4a6d0-00c8-4fed-81bb-2c9f0639525e")
        UUID id,
        @Schema(description = "Имя тега пользователя", example = "Важное", maxLength = 100)
        String name,
        @Schema(description = "Дата и время создания тега в UTC", example = "2026-11-18T08:00:00Z")
        Instant createdAt
) {
    public static TagResponse from(AudioTag tag) {
        return new TagResponse(
                tag.getId(),
                tag.getName(),
                tag.getCreatedAt()
        );
    }
}
