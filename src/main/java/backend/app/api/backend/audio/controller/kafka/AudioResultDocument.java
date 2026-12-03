package backend.app.api.backend.audio.controller.kafka;

import backend.app.api.backend.audio.controller.dto.AudioAnalysisResponse;

import java.util.List;
import java.util.UUID;

record AudioResultDocument(
        UUID jobId,
        UUID recordId,
        String status,
        TranscriptDocument transcript,
        AudioAnalysisResponse analysis
) {
    record TranscriptDocument(List<SegmentDocument> segments) {
    }

    record SegmentDocument(
            Integer id,
            String speaker,
            double start,
            double end,
            String text
    ) {
    }
}
