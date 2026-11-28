package backend.app.api.backend.audio.controller.controller;

import backend.app.api.backend.audio.controller.repository.AudioUploadRepository.OriginalAudio;
import backend.app.api.backend.audio.controller.service.AudioOriginalStorage;
import backend.app.api.backend.config.OpenApiConfig;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRange;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/audio/{audioId}/original")
@Tag(name = OpenApiConfig.PLAYBACK_TAG, description = "Воспроизведение исходных аудиофайлов")
@SecurityRequirement(name = OpenApiConfig.SESSION_AUTH)
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
public class AudioOriginalController {

    private final AudioOriginalStorage storage;

    @GetMapping
    @Operation(summary = "Воспроизвести исходное аудио",
            description = "Поддерживает один диапазон байтов для перемотки. Несколько диапазонов дают полный ответ.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Исходный файл",
                            content = @Content(mediaType = "application/octet-stream",
                                    schema = @Schema(type = "string", format = "binary"))),
                    @ApiResponse(responseCode = "206", description = "Запрошенный диапазон",
                            headers = @Header(name = HttpHeaders.CONTENT_RANGE, schema = @Schema(type = "string")),
                            content = @Content(mediaType = "application/octet-stream",
                                    schema = @Schema(type = "string", format = "binary"))),
                    @ApiResponse(responseCode = "400", description = "Некорректный UUID", content = @Content),
                    @ApiResponse(responseCode = "401", description = "Требуется авторизация", content = @Content),
                    @ApiResponse(responseCode = "404", description = "Исходный файл недоступен", content = @Content),
                    @ApiResponse(responseCode = "416", description = "Диапазон байтов недоступен",
                            headers = @Header(name = HttpHeaders.CONTENT_RANGE, schema = @Schema(type = "string")),
                            content = @Content)
            })
    public ResponseEntity<StreamingResponseBody> get(
            @PathVariable UUID audioId,
            @Parameter(example = "bytes=0-4095")
            @RequestHeader(name = HttpHeaders.RANGE, required = false) String rangeHeader,
            Authentication authentication
    ) {
        OriginalAudio audio = storage.metadata(authentication.getName(), audioId);
        long size = audio.getSizeBytes();
        long start = 0;
        long end = size - 1;
        HttpStatus status = HttpStatus.OK;
        try {
            List<HttpRange> ranges = HttpRange.parseRanges(rangeHeader);
            if (ranges.size() == 1) {
                HttpRange range = ranges.getFirst();
                start = range.getRangeStart(size);
                end = range.getRangeEnd(size);
                if (start > end) {
                    return unsatisfiable(size);
                }
                status = HttpStatus.PARTIAL_CONTENT;
            }
        } catch (IllegalArgumentException ex) {
            return unsatisfiable(size);
        }

        var response = responseFor(audio, status);
        if (status == HttpStatus.PARTIAL_CONTENT) {
            response.header(HttpHeaders.CONTENT_RANGE, "bytes " + start + "-" + end + "/" + size);
        }
        long offset = start;
        long length = end - start + 1;
        return response.contentLength(length)
                .body(output -> storage.writeRange(audioId, offset, length, output));
    }

    @RequestMapping(method = RequestMethod.HEAD)
    @Operation(summary = "Получить заголовки исходного аудио",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Заголовки файла", content = @Content),
                    @ApiResponse(responseCode = "400", description = "Некорректный UUID", content = @Content),
                    @ApiResponse(responseCode = "401", description = "Требуется авторизация", content = @Content),
                    @ApiResponse(responseCode = "404", description = "Исходный файл недоступен", content = @Content)
            })
    public ResponseEntity<Void> head(@PathVariable UUID audioId, Authentication authentication) {
        OriginalAudio audio = storage.metadata(authentication.getName(), audioId);
        return responseFor(audio, HttpStatus.OK).contentLength(audio.getSizeBytes()).build();
    }

    private static ResponseEntity.BodyBuilder responseFor(OriginalAudio audio, HttpStatus status) {
        MediaType type = MediaType.parseMediaType(audio.getContentType());
        boolean media = type.isConcrete() && ("audio".equals(type.getType()) || "video".equals(type.getType()));
        var disposition = media ? ContentDisposition.inline() : ContentDisposition.attachment();
        return ResponseEntity.status(status)
                .contentType(media ? type : MediaType.APPLICATION_OCTET_STREAM)
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.ACCEPT_RANGES, "bytes")
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        disposition.filename(audio.getFilename(), StandardCharsets.UTF_8).build().toString());
    }

    private static ResponseEntity<StreamingResponseBody> unsatisfiable(long size) {
        return ResponseEntity.status(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE)
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.ACCEPT_RANGES, "bytes")
                .header(HttpHeaders.CONTENT_RANGE, "bytes */" + size)
                .build();
    }
}
