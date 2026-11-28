package backend.app.api.backend.audio.controller.controller;

import backend.app.api.backend.audio.controller.dto.AudioTranscriptResponse;
import backend.app.api.backend.audio.controller.dto.AudioTranscriptUpdateRequest;
import backend.app.api.backend.audio.controller.service.AudioTranscriptService;
import backend.app.api.backend.audio.controller.service.TranscriptExportFormat;
import backend.app.api.backend.config.OpenApiConfig;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/audio/{audioId}/transcript")
@Tag(name = OpenApiConfig.TRANSCRIPTS_TAG, description = "Транскрипты и результаты обработки аудио")
@SecurityRequirement(name = OpenApiConfig.SESSION_AUTH)
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
public class AudioTranscriptController {

    private final AudioTranscriptService transcripts;

    @GetMapping
    @Operation(summary = "Получить транскрипт с таймкодами",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Сегменты транскрипта"),
                    @ApiResponse(responseCode = "400", description = "Некорректный UUID", content = @Content),
                    @ApiResponse(responseCode = "401", description = "Требуется авторизация", content = @Content),
                    @ApiResponse(responseCode = "404", description = "Файл недоступен", content = @Content),
                    @ApiResponse(responseCode = "409", description = "Транскрипт недоступен", content = @Content)
            })
    public AudioTranscriptResponse get(@PathVariable UUID audioId, Authentication authentication) {
        return transcripts.get(authentication.getName(), audioId);
    }

    @PatchMapping
    @Operation(summary = "Исправить текст и имена спикеров в сегментах транскрипта",
            description = "Передайте до 500 разных индексов сегментов и новые значения text и speaker. "
                    + "В каждом сегменте null или пустой speaker убирает имя. Таймкоды и анализ сохраняются.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Обновлённый транскрипт"),
                    @ApiResponse(responseCode = "400", description = "Некорректный UUID, тело или индекс", content = @Content),
                    @ApiResponse(responseCode = "401", description = "Требуется авторизация", content = @Content),
                    @ApiResponse(responseCode = "404", description = "Файл недоступен", content = @Content),
                    @ApiResponse(responseCode = "409", description = "Транскрипт недоступен", content = @Content)
            })
    public AudioTranscriptResponse edit(@PathVariable UUID audioId,
                                      @Valid @RequestBody AudioTranscriptUpdateRequest request,
                                      Authentication authentication) {
        return transcripts.edit(authentication.getName(), audioId, request.segments());
    }

    @GetMapping("/export")
    @Operation(summary = "Скачать актуальный транскрипт в TXT, SRT или VTT",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Вложение в UTF-8",
                            headers = @Header(name = HttpHeaders.CONTENT_DISPOSITION, schema = @Schema(type = "string")),
                            content = {
                                    @Content(mediaType = "text/plain", schema = @Schema(type = "string", format = "binary")),
                                    @Content(mediaType = "application/x-subrip", schema = @Schema(type = "string", format = "binary")),
                                    @Content(mediaType = "text/vtt", schema = @Schema(type = "string", format = "binary"))
                            }),
                    @ApiResponse(responseCode = "400", description = "Некорректный UUID или формат", content = @Content),
                    @ApiResponse(responseCode = "401", description = "Требуется авторизация", content = @Content),
                    @ApiResponse(responseCode = "404", description = "Файл недоступен", content = @Content),
                    @ApiResponse(responseCode = "409", description = "Транскрипт недоступен", content = @Content)
            })
    public ResponseEntity<byte[]> export(
            @PathVariable UUID audioId,
            @Parameter(schema = @Schema(allowableValues = {"txt", "srt", "vtt"}))
            @RequestParam String format,
            Authentication authentication
    ) {
        TranscriptExportFormat exportFormat = TranscriptExportFormat.parse(format);
        var file = transcripts.export(authentication.getName(), audioId, exportFormat);
        var disposition = ContentDisposition.attachment().filename(file.filename(), StandardCharsets.UTF_8).build();
        return ResponseEntity.ok().contentType(exportFormat.contentType())
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(file.data());
    }
}
