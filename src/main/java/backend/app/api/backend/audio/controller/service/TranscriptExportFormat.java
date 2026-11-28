package backend.app.api.backend.audio.controller.service;

import backend.app.api.backend.audio.controller.dto.AudioTranscriptResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.Locale;
import java.util.stream.Collectors;

public enum TranscriptExportFormat {
    TXT("text/plain"),
    SRT("application/x-subrip"),
    VTT("text/vtt");

    private final MediaType contentType;

    TranscriptExportFormat(String mediaType) {
        this.contentType = new MediaType(MediaType.parseMediaType(mediaType), StandardCharsets.UTF_8);
    }

    public static TranscriptExportFormat parse(String value) {
        try {
            return valueOf(value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported transcript format");
        }
    }

    public MediaType contentType() {
        return contentType;
    }

    public String extension() {
        return name().toLowerCase(Locale.ROOT);
    }

    public byte[] render(AudioTranscriptResponse transcript) {
        if (this == TXT) {
            return transcript.segments().stream()
                    .map(TranscriptExportFormat::caption)
                    .collect(Collectors.joining("\n"))
                    .getBytes(StandardCharsets.UTF_8);
        }

        StringBuilder output = new StringBuilder(this == VTT ? "WEBVTT\n\n" : "");
        int cueNumber = 1;
        var ordered = transcript.segments().stream()
                .sorted(Comparator.comparing(AudioTranscriptResponse.Segment::start,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        for (var segment : ordered) {
            Long start = milliseconds(segment.start());
            Long end = milliseconds(segment.end());
            String caption = caption(segment);
            if (start == null || end == null || end < start || caption.isBlank()) {
                continue;
            }
            if (this == SRT) {
                output.append(cueNumber++).append('\n');
            } else {
                caption = caption.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
            }
            output.append(timestamp(start)).append(" --> ").append(timestamp(Math.max(end, start + 1)))
                    .append('\n').append(caption).append("\n\n");
        }
        return output.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static String caption(AudioTranscriptResponse.Segment segment) {
        String text = oneLine(segment.text());
        String speaker = segment.speaker() == null ? "" : oneLine(segment.speaker());
        return speaker.isEmpty() || text.isEmpty() ? text : speaker + ": " + text;
    }

    private static String oneLine(String value) {
        return value.lines().map(String::strip).filter(line -> !line.isEmpty()).collect(Collectors.joining(" "));
    }

    private static Long milliseconds(Double seconds) {
        if (seconds == null || seconds < 0 || !Double.isFinite(seconds) || seconds * 1000 >= Long.MAX_VALUE) {
            return null;
        }
        return Math.round(seconds * 1000);
    }

    private String timestamp(long millis) {
        return String.format(Locale.ROOT, "%02d:%02d:%02d%c%03d",
                millis / 3_600_000, millis / 60_000 % 60, millis / 1000 % 60, this == SRT ? ',' : '.', millis % 1000);
    }
}
