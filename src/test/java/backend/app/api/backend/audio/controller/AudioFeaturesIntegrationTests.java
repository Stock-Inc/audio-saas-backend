package backend.app.api.backend.audio.controller;

import backend.app.api.backend.audio.controller.client.AudioProcessorClient;
import backend.app.api.backend.audio.controller.dto.AudioProcessorJobResponse;
import backend.app.api.backend.audio.controller.entity.AudioUpload;
import backend.app.api.backend.audio.controller.repository.AudioUploadRepository;
import backend.app.api.backend.audio.controller.service.AudioLibraryService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.OidcLoginRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.docker.compose.enabled=false")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "RUN_EXTERNAL_INTEGRATION_TESTS", matches = "true")
class AudioFeaturesIntegrationTests {

    private static final String AUDIO = "/api/v1/audio";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private AudioUploadRepository repository;

    @Autowired
    private AudioLibraryService library;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private JsonMapper json;

    @MockitoBean
    private AudioProcessorClient processor;

    private final String owner = "feature-test-" + UUID.randomUUID();
    private final String otherOwner = "other-" + owner;
    private final List<UUID> created = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        repository.deleteAllById(created);
    }

    @Test
    void uploadForwardsAudioWithoutStoringAnOriginal() throws Exception {
        when(processor.forward(any(), any(), any(), any(), any(), any()))
                .thenAnswer(call -> new AudioProcessorJobResponse(UUID.randomUUID(), call.getArgument(5), "QUEUED"));
        var file = new MockMultipartFile("file", "voice.wav", "audio/wav", new byte[]{1, 2, 3});
        var options = new MockMultipartFile("options", "", "application/json", "{}".getBytes(StandardCharsets.UTF_8));
        var accepted = mvc.perform(multipart(AUDIO).file(file).file(options).with(ownerLogin()))
                .andExpect(status().isAccepted())
                .andReturn();
        UUID id = UUID.fromString(json.readTree(accepted.getResponse().getContentAsByteArray()).path("id").asString());
        created.add(id);
        mvc.perform(get(AUDIO + "/{id}", id).with(ownerLogin()))
                .andExpect(jsonPath("$.status").value("FORWARDED"))
                .andExpect(jsonPath("$.originalAvailable").value(false));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audio_original_chunks WHERE audio_id = ?", Long.class, id))
                .isZero();
    }

    @Test
    void batchTrashAndRestoreAreAtomicAndKeepTheFirstDeletionDate() throws Exception {
        UUID first = save(owner, "first.wav", null);
        UUID second = save(owner, "second.wav", null);
        UUID foreign = save(otherOwner, "foreign.wav", null);
        mvc.perform(batch("/trash", first, foreign)).andExpect(status().isNotFound());
        assertThat(repository.findById(first).orElseThrow().getDeletedAt()).isNull();

        mvc.perform(batch("/trash", first, first, second)).andExpect(status().isNoContent());
        Instant deletedAt = repository.findById(first).orElseThrow().getDeletedAt();
        assertThat(repository.findById(second).orElseThrow().getDeletedAt()).isEqualTo(deletedAt);
        mvc.perform(batch("/trash", first)).andExpect(status().isNoContent());
        assertThat(repository.findById(first).orElseThrow().getDeletedAt()).isEqualTo(deletedAt);
        mvc.perform(batch("/trash")).andExpect(status().isBadRequest());

        library.restoreAudio(owner, second);
        mvc.perform(batch("/trash/restore", first, second)).andExpect(status().isNotFound());
        assertThat(repository.findById(first).orElseThrow().getDeletedAt()).isEqualTo(deletedAt);
        mvc.perform(batch("/trash", second)).andExpect(status().isNoContent());
        mvc.perform(batch("/trash/restore", first, second))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", containsInAnyOrder(first.toString(), second.toString())));
    }

    @Test
    void emptyTrashPermanentlyDeletesOnlyTrashedAudioOwnedByTheCaller() throws Exception {
        UUID trashed = save(owner, "trashed.wav", "{\"analysis\":{\"summary\":\"A result\"}}");
        UUID expired = save(owner, "expired.wav", null);
        UUID active = save(owner, "active.wav", null);
        UUID foreign = save(otherOwner, "foreign.wav", null);
        library.trashAudio(owner, trashed);
        library.trashAudio(otherOwner, foreign);
        AudioUpload expiredAudio = repository.findById(expired).orElseThrow();
        expiredAudio.moveToTrash(Instant.now().minus(Duration.ofDays(31)));
        repository.saveAndFlush(expiredAudio);
        jdbc.update("INSERT INTO audio_original_chunks (audio_id, chunk_index, data) VALUES (?, ?, ?)",
                trashed, 0, new byte[]{1, 2, 3});

        String path = AUDIO + "/trash";
        mvc.perform(delete(path).with(ownerLogin())).andExpect(status().isNoContent());
        assertThat(repository.findAllById(created)).extracting(AudioUpload::getId)
                .containsExactlyInAnyOrder(active, foreign);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audio_original_chunks WHERE audio_id = ?",
                Long.class, trashed)).isZero();
        mvc.perform(get(path).with(ownerLogin())).andExpect(content().json("[]"));
        mvc.perform(get(path).with(oidcLogin().idToken(token -> token.subject(otherOwner))))
                .andExpect(jsonPath("$[0].audio.id").value(foreign.toString()));
        mvc.perform(post(AUDIO + "/{id}/restore", trashed).with(ownerLogin()))
                .andExpect(status().isNotFound());
        mvc.perform(delete(path).with(ownerLogin())).andExpect(status().isNoContent());
    }

    @Test
    void renameAndTranscriptEditsPreserveMetadataAndUpdateSearchAndExport() throws Exception {
        UUID id = save(owner, "original.wav", """
                {"transcript":{"segments":[{"start":1.125,"end":3.5,"id":null,"speaker":"Speaker 1","text":"old"},
                 {"start":3.5,"end":4,"speaker":"Speaker 2","text":"unchanged"}]},
                 "analysis":{"summary":"Keep this"}}
                """);
        String path = AUDIO + "/" + id;
        mvc.perform(get(path).with(ownerLogin())).andExpect(jsonPath("$.title").value("original.wav"));
        mvc.perform(patch(path).with(ownerLogin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"  Название встречи  \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Название встречи"))
                .andExpect(jsonPath("$.originalFilename").value("original.wav"))
                .andExpect(jsonPath("$.originalAvailable").value(false));
        for (String query : List.of("Название встречи", "original.wav")) {
            mvc.perform(get(AUDIO + "/search").param("q", query).with(ownerLogin()))
                    .andExpect(jsonPath("$[0].id").value(id.toString()));
        }

        String transcript = path + "/transcript";
        mvc.perform(get(transcript).with(ownerLogin()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.segments[0].index").value(0));
        mvc.perform(patch(transcript).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"segments\":[{\"index\":0,\"text\":\"another\"}]}")
                        .with(oidcLogin().idToken(token -> token.subject(otherOwner))))
                .andExpect(status().isNotFound());
        mvc.perform(patch(transcript).with(ownerLogin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"segments\":[{\"index\":0,\"text\":\"partial\"},{\"index\":0,\"text\":\"duplicate\"}]}"))
                .andExpect(status().isBadRequest());
        mvc.perform(get(transcript).with(ownerLogin())).andExpect(jsonPath("$.segments[0].text").value("old"));
        mvc.perform(patch(transcript).with(ownerLogin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"segments\":[{\"index\":0,\"speaker\":\"Анна\",\"text\":\"Релиз <сегодня>\"},"
                                + "{\"index\":1,\"speaker\":null,\"text\":\"unchanged\"}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.segments[0].speaker").value("Анна"))
                .andExpect(jsonPath("$.segments[0].start").value(1.125))
                .andExpect(jsonPath("$.segments[1].speaker").doesNotExist());
        mvc.perform(get(path + "/result").with(ownerLogin()))
                .andExpect(jsonPath("$.analysis.summary").value("Keep this"))
                .andExpect(jsonPath("$.transcript.segments[0].text").value("Релиз <сегодня>"));
        mvc.perform(get(path + "/analysis").with(ownerLogin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary").value("Keep this"))
                .andExpect(jsonPath("$.topics").isEmpty());
        mvc.perform(get(AUDIO + "/search").param("q", "релиз").with(ownerLogin()))
                .andExpect(jsonPath("$[0].id").value(id.toString()));
        for (String format : List.of("txt", "srt", "vtt")) {
            String excerpt = switch (format) {
                case "srt" -> "00:00:01,125 --> 00:00:03,500";
                case "vtt" -> "WEBVTT\n\n00:00:01.125 --> 00:00:03.500";
                default -> "Анна: Релиз <сегодня>";
            };
            mvc.perform(get(transcript + "/export").param("format", format).with(ownerLogin()))
                    .andExpect(status().isOk())
                    .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("-transcript." + format)))
                    .andExpect(content().string(containsString(excerpt)));
        }
        mvc.perform(get(transcript + "/export").param("format", "pdf").with(ownerLogin()))
                .andExpect(status().isBadRequest());
        UUID pending = save(owner, "pending.wav", null);
        mvc.perform(get(AUDIO).param("sort", "NAME_ASC").with(ownerLogin()))
                .andExpect(jsonPath("$[0].id").value(pending.toString()))
                .andExpect(jsonPath("$[1].id").value(id.toString()));
        mvc.perform(get(AUDIO + "/{id}/transcript", pending).with(ownerLogin()))
                .andExpect(status().isConflict());
    }

    private MockHttpServletRequestBuilder batch(String path, UUID... ids) {
        return post(AUDIO + path).with(ownerLogin()).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("audioIds", ids)));
    }

    private OidcLoginRequestPostProcessor ownerLogin() {
        return oidcLogin().idToken(token -> token.subject(owner));
    }

    private UUID save(String subject, String filename, String result) {
        AudioUpload audio = AudioUpload.builder()
                .id(UUID.randomUUID()).requestId(UUID.randomUUID()).recordId(UUID.randomUUID()).ownerId(subject)
                .originalFilename(filename).contentType("audio/wav").sizeBytes(10).build();
        if (result != null) {
            audio.complete(UUID.randomUUID(), "result.json", "application/json", result.getBytes(StandardCharsets.UTF_8));
        }
        created.add(audio.getId());
        return repository.saveAndFlush(audio).getId();
    }
}
