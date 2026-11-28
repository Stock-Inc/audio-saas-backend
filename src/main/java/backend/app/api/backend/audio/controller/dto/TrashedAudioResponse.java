package backend.app.api.backend.audio.controller.dto;

import java.time.Instant;

public record TrashedAudioResponse(
        AudioFileResponse audio,
        Instant deletedAt,
        Instant expiresAt
) {
}
