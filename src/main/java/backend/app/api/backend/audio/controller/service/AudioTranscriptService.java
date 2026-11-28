package backend.app.api.backend.audio.controller.service;

import backend.app.api.backend.audio.controller.dto.AudioTranscriptResponse;
import backend.app.api.backend.audio.controller.dto.AudioTranscriptUpdateRequest.SegmentEdit;
import backend.app.api.backend.audio.controller.entity.AudioUpload;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

@Service
@RequiredArgsConstructor
public class AudioTranscriptService {

    private final AudioLibraryService library;
    private final JsonMapper json;

    @Transactional(readOnly = true)
    public AudioTranscriptResponse get(String ownerId, UUID id) {
        return response(segments(result(library.requireAudio(ownerId, id))));
    }

    @Transactional
    public AudioTranscriptResponse edit(String ownerId, UUID id, List<SegmentEdit> edits) {
        AudioUpload audio = library.requireActiveAudioForUpdate(ownerId, id);
        JsonNode result = result(audio);
        ArrayNode segments = segments(result);
        Set<Integer> seen = new HashSet<>();
        for (SegmentEdit edit : edits) {
            if (edit.index() >= segments.size() || !seen.add(edit.index())
                    || !(segments.get(edit.index()) instanceof ObjectNode segment)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid or duplicate segment index");
            }
            if (edit.text().indexOf(0) >= 0 || (edit.speaker() != null && edit.speaker().indexOf(0) >= 0)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid transcript text or speaker");
            }
            String speaker = edit.speaker() == null ? "" : edit.speaker().strip();
            segment.put("speaker", speaker.isEmpty() ? null : speaker);
            segment.put("text", edit.text());
        }
        audio.replaceResultData(json.writerWithDefaultPrettyPrinter().writeValueAsBytes(result));
        return response(segments);
    }

    @Transactional(readOnly = true)
    public ExportFile export(String ownerId, UUID id, TranscriptExportFormat format) {
        AudioUpload audio = library.requireAudio(ownerId, id);
        String filename = audio.getOriginalFilename();
        int extension = filename.lastIndexOf('.');
        String base = extension > 0 ? filename.substring(0, extension) : filename;
        return new ExportFile(base + "-transcript." + format.extension(),
                format.render(response(segments(result(audio)))));
    }

    private JsonNode result(AudioUpload audio) {
        if (audio.getResultData() == null) {
            throw transcriptUnavailable();
        }
        return json.readTree(audio.getResultData());
    }

    private static ArrayNode segments(JsonNode result) {
        if (result.path("transcript").path("segments") instanceof ArrayNode segments) {
            return segments;
        }
        throw transcriptUnavailable();
    }

    private static AudioTranscriptResponse response(ArrayNode segments) {
        return new AudioTranscriptResponse(IntStream.range(0, segments.size())
                .mapToObj(index -> {
                    var segment = segments.get(index);
                    var id = segment.path("id");
                    return new AudioTranscriptResponse.Segment(index, id.canConvertToInt() ? id.intValue() : null,
                            segment.path("speaker").stringValue(null), seconds(segment.path("start")),
                            seconds(segment.path("end")), segment.path("text").asString(""));
                })
                .toList());
    }

    private static Double seconds(JsonNode value) {
        double seconds = value.doubleValue(Double.NaN);
        return Double.isFinite(seconds) && seconds >= 0 ? seconds : null;
    }

    private static ResponseStatusException transcriptUnavailable() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "Audio transcript is unavailable");
    }

    public record ExportFile(String filename, byte[] data) {
    }
}
