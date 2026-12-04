package backend.app.api.backend.audio.controller.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(
        description = """
                Порядок сортировки аудиотеки:
                NEWEST — сначала новые записи (по умолчанию), OLDEST — сначала старые;
                NAME_ASC и NAME_DESC — по отображаемому названию без учёта регистра;
                SIZE_ASC и SIZE_DESC — по размеру файла в байтах.
                При равных значениях порядок определяется UUID файла.
                """,
        example = "NAME_ASC"
)
public enum AudioSort {
    NEWEST,
    OLDEST,
    NAME_ASC,
    NAME_DESC,
    SIZE_ASC,
    SIZE_DESC
}
