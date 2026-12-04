package backend.app.api.backend.audio.controller.dto;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.util.List;

@Schema(description = "Редактирование текста и спикеров без изменения таймкодов и анализа")
public record AudioTranscriptUpdateRequest(
        @NotEmpty @Size(min = 1, max = 500)
        @ArraySchema(
                arraySchema = @Schema(description = "От 1 до 500 сегментов с уникальными индексами"),
                minItems = 1,
                maxItems = 500
        )
        List<@NotNull @Valid SegmentEdit> segments
) {
    @Schema(description = "Новые значения текста и имени спикера для одного сегмента")
    public record SegmentEdit(
            @NotNull @PositiveOrZero
            @Schema(description = "Позиция сегмента в транскрипте, начиная с нуля", example = "0")
            Integer index,
            @NotNull @Size(max = 10000)
            @Schema(description = "Полный новый текст сегмента, до 10 000 символов", example = "Согласовали выпуск на пятницу.")
            String text,
            @Size(max = 255)
            @Schema(
                    description = "Имя спикера, до 255 символов. Null, пустая строка или отсутствие поля убирает имя",
                    example = "Анна",
                    nullable = true
            )
            String speaker
    ) {
    }
}
