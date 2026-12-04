package backend.app.api.backend.audio.controller.controller;

import backend.app.api.backend.audio.controller.dto.AudioAnalysisResponse;
import backend.app.api.backend.audio.controller.dto.AudioSort;
import backend.app.api.backend.audio.controller.dto.FolderResponse;
import backend.app.api.backend.audio.controller.dto.TagResponse;
import backend.app.api.backend.audio.controller.service.AudioLibraryService;
import backend.app.api.backend.audio.controller.service.AudioTranscriptService;
import backend.app.api.backend.config.OpenApiConfig;
import backend.app.api.backend.config.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springdoc.core.configuration.SpringDocConfiguration;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springdoc.core.properties.SwaggerUiConfigProperties;
import org.springdoc.core.properties.SwaggerUiOAuthProperties;
import org.springdoc.webmvc.core.configuration.SpringDocWebMvcConfiguration;
import org.springdoc.webmvc.ui.SwaggerConfig;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({
        AudioLibraryController.class,
        AudioTranscriptController.class,
        FolderController.class,
        TagController.class
})
@Import({SecurityConfig.class, OpenApiConfig.class})
@ImportAutoConfiguration({
        SpringDocConfiguration.class,
        SpringDocConfigProperties.class,
        SpringDocWebMvcConfiguration.class,
        SwaggerConfig.class,
        SwaggerUiConfigProperties.class,
        SwaggerUiOAuthProperties.class
})
@TestPropertySource(properties = "KEYCLOAK_CLIENT_SECRET=test-client-secret")
class AudioLibraryControllerTests {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AudioLibraryService libraryService;

    @MockitoBean
    private AudioTranscriptService transcripts;

    @Test
    void generatedOpenApiContainsTitleTrashTranscriptAndAnalysis() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tags[*].name", contains(
                        "Аудиотека", "Транскрипты и результаты", "Папки", "Теги", "Корзина")))
                .andExpect(jsonPath("$.paths['/api/v1/audio'].get.tags", contains("Аудиотека")))
                .andExpect(jsonPath("$.paths['/api/v1/audio/{audioId}'].delete.tags", contains("Корзина")))
                .andExpect(jsonPath("$.paths['/api/v1/audio/{audioId}/original']").doesNotExist())
                .andExpect(jsonPath("$.paths['/api/v1/audio/{audioId}/transcript'].get.tags",
                        contains("Транскрипты и результаты")))
                .andExpect(jsonPath("$.paths['/api/v1/audio/{audioId}/result'].get.tags",
                        contains("Транскрипты и результаты")))
                .andExpect(jsonPath("$.paths['/api/v1/audio/{audioId}/folder'].put.tags", contains("Папки")))
                .andExpect(jsonPath("$.paths['/api/v1/audio/{audioId}/tags'].put.tags", contains("Теги")))
                .andExpect(jsonPath("$.paths['/api/v1/audio/{audioId}'].patch.requestBody").exists())
                .andExpect(jsonPath("$.paths['/api/v1/audio/trash'].post.responses['204']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/audio/trash'].delete.responses['204']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/audio/trash/restore'].post.responses['200']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/audio/{audioId}/transcript'].get.responses['200']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/audio/{audioId}/transcript'].patch.responses['409']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/audio/{audioId}/transcript/export'].get.responses['200']"
                        + ".content['text/vtt']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/audio/{audioId}/analysis'].get.tags",
                        contains("Транскрипты и результаты")))
                .andExpect(jsonPath("$.paths['/api/v1/audio/{audioId}/analysis'].get.responses['200']"
                        + ".content['application/json'].schema['$ref']")
                        .value("#/components/schemas/AudioAnalysisResponse"))
                .andExpect(jsonPath("$.components.schemas.AudioFileResponse.properties.title").exists())
                .andExpect(jsonPath("$.components.schemas.AudioFileResponse.properties.originalAvailable").exists())
                .andExpect(jsonPath("$.components.schemas.AudioTranscriptUpdateRequest.properties.segments.minItems")
                        .value(1))
                .andExpect(jsonPath("$.components.schemas.AudioTranscriptUpdateRequest.properties.segments.maxItems")
                        .value(500))
                .andExpect(jsonPath("$.components.schemas.SegmentEdit.properties.index.example").value(0))
                .andExpect(jsonPath("$.components.schemas.SegmentEdit.properties.speaker.example").value("Анна"));
    }

    @Test
    void playbackRoutesAreUnavailable() throws Exception {
        String path = "/api/v1/audio/{id}/original";
        UUID id = UUID.randomUUID();
        mockMvc.perform(get(path, id).with(oidcLogin())).andExpect(status().isNotFound());
        mockMvc.perform(head(path, id).with(oidcLogin())).andExpect(status().isNotFound());
    }

    @Test
    void analysisReturnsJsonForTheAuthenticatedOwnerAndNoContentWithoutAnalysis() throws Exception {
        String path = "/api/v1/audio/{id}/analysis";
        UUID id = UUID.randomUUID();
        when(libraryService.analysis("owner", id)).thenReturn(
                new AudioAnalysisResponse("Summary", List.of("Planning"), List.of(), List.of(),
                        List.of(new AudioAnalysisResponse.Task("Write notes", null))),
                (AudioAnalysisResponse) null);

        mockMvc.perform(get(path, id)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(path, id).with(oidcLogin().idToken(token -> token.subject("owner"))))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(header().doesNotExist(HttpHeaders.CONTENT_DISPOSITION))
                .andExpect(content().json("""
                        {"summary":"Summary","topics":["Planning"],"keyPoints":[],"decisions":[],
                         "tasks":[{"text":"Write notes","assignee":null}]}
                        """));
        mockMvc.perform(get(path, id).with(oidcLogin().idToken(token -> token.subject("owner"))))
                .andExpect(status().isNoContent());
    }

    @Test
    void trashRoutesUseAuthenticatedOwner() throws Exception {
        UUID audioId = UUID.randomUUID();

        mockMvc.perform(delete("/api/v1/audio/{id}", audioId).with(oidcLogin()))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/audio/trash").with(oidcLogin()))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));
        mockMvc.perform(delete("/api/v1/audio/trash").with(oidcLogin()))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
        mockMvc.perform(delete("/api/v1/audio/trash"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/audio/{id}/restore", audioId).with(oidcLogin()))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/v1/audio/{id}", audioId))
                .andExpect(status().isUnauthorized());

        verify(libraryService).trashAudio(eq("user"), eq(audioId));
        verify(libraryService).trash("user");
        verify(libraryService).emptyTrash("user");
        verify(libraryService).restoreAudio(eq("user"), eq(audioId));
    }

    @Test
    void searchPassesQueryAndOffsetForAuthenticatedUser() throws Exception {
        when(libraryService.searchAudio(anyString(), eq("план релиза"), eq(50)))
                .thenReturn(List.of());

        mockMvc.perform(get("/api/v1/audio/search")
                        .param("q", "план релиза")
                        .param("offset", "50")
                        .with(oidcLogin()))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));

        verify(libraryService).searchAudio(anyString(), eq("план релиза"), eq(50));
    }

    @Test
    void audioListDistinguishesRootFolderFromOmittedFolder() throws Exception {
        UUID tagId = UUID.randomUUID();

        mockMvc.perform(get("/api/v1/audio").with(oidcLogin()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/audio").param("folderId", "null").with(oidcLogin()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/audio").param("folderId", "null")
                        .param("tagId", tagId.toString()).with(oidcLogin()))
                .andExpect(status().isOk());

        verify(libraryService).audioFiles(anyString(), isNull(), isNull(), eq(false), eq(AudioSort.NEWEST));
        verify(libraryService).audioFiles(anyString(), isNull(), isNull(), eq(true), eq(AudioSort.NEWEST));
        verify(libraryService).audioFiles(anyString(), isNull(), eq(tagId), eq(true), eq(AudioSort.NEWEST));
    }

    @Test
    void audioListAcceptsUuidAndRejectsInvalidFolderFilter() throws Exception {
        UUID folderId = UUID.randomUUID();
        mockMvc.perform(get("/api/v1/audio").param("folderId", folderId.toString()).with(oidcLogin()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/audio").param("folderId", "invalid").with(oidcLogin()))
                .andExpect(status().isBadRequest());

        verify(libraryService).audioFiles(anyString(), eq(folderId), isNull(), eq(true), eq(AudioSort.NEWEST));
    }

    @Test
    void audioListAcceptsExplicitSortAndRejectsUnknownSort() throws Exception {
        mockMvc.perform(get("/api/v1/audio").param("sort", "NAME_ASC").with(oidcLogin()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/audio").param("sort", "unknown").with(oidcLogin()))
                .andExpect(status().isBadRequest());

        verify(libraryService).audioFiles(anyString(), isNull(), isNull(), eq(false), eq(AudioSort.NAME_ASC));
    }

    @Test
    void folderAndTagCanBeRenamedAndDeleted() throws Exception {
        UUID id = UUID.randomUUID();
        when(libraryService.renameFolder(anyString(), eq(id), eq("New name")))
                .thenReturn(new FolderResponse(id, "New name", null, null, null));
        when(libraryService.renameTag(anyString(), eq(id), eq("New name")))
                .thenReturn(new TagResponse(id, "New name", null));

        for (String resource : List.of("folders", "tags")) {
            mockMvc.perform(patch("/api/v1/" + resource + "/{id}", id)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"name":"New name"}
                                    """)
                            .with(oidcLogin()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.name").value("New name"));
            mockMvc.perform(delete("/api/v1/" + resource + "/{id}", id).with(oidcLogin()))
                    .andExpect(status().isNoContent())
                    .andExpect(content().string(""));
            mockMvc.perform(delete("/api/v1/" + resource + "/{id}", id))
                    .andExpect(status().isUnauthorized());
        }

        verify(libraryService).deleteFolder(anyString(), eq(id));
        verify(libraryService).deleteTag(anyString(), eq(id));
    }

    @Test
    void childrenEndpointReturnsDirectChildFolders() throws Exception {
        UUID parentId = UUID.randomUUID();
        UUID childId = UUID.randomUUID();
        when(libraryService.childFolders(anyString(), eq(parentId)))
                .thenReturn(List.of(new FolderResponse(childId, "Interviews", parentId, null, null)));

        mockMvc.perform(get("/api/v1/folders/{id}/children", parentId).with(oidcLogin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(childId.toString()))
                .andExpect(jsonPath("$[0].parentId").value(parentId.toString()));
    }

    @Test
    void childrenEndpointAcceptsNullForRootFolders() throws Exception {
        UUID folderId = UUID.randomUUID();
        when(libraryService.childFolders(anyString(), eq((UUID) null)))
                .thenReturn(List.of(new FolderResponse(folderId, "Meetings", null, null, null)));

        mockMvc.perform(get("/api/v1/folders/null/children").with(oidcLogin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(folderId.toString()));
    }

    @Test
    void childrenEndpointRejectsInvalidFolderId() throws Exception {
        mockMvc.perform(get("/api/v1/folders/invalid/children").with(oidcLogin()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void openApiDocumentsFolderChildrenEndpoints() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/folders/{id}/children'].get.responses['200'].content['application/json'].schema.type")
                        .value("array"))
                .andExpect(jsonPath("$.paths['/api/v1/folders/null/children'].get.responses['200'].content['application/json'].schema.type")
                        .value("array"));
    }

    @Test
    void resultEndpointReturnsAttachment() throws Exception {
        UUID audioId = UUID.randomUUID();
        byte[] body = "{\"status\":\"COMPLETED\"}"
                .getBytes(StandardCharsets.UTF_8);
        when(libraryService.result(anyString(), eq(audioId)))
                .thenReturn(new AudioLibraryService.ResultFile(
                        "meeting-result.json",
                        MediaType.APPLICATION_JSON_VALUE,
                        body
                ));

        mockMvc.perform(get("/api/v1/audio/{audioId}/result", audioId)
                        .with(oidcLogin()))
                .andExpect(status().isOk())
                .andExpect(content().bytes(body))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(header().string(
                        HttpHeaders.CONTENT_DISPOSITION,
                        containsString("meeting-result.json")
                ));
    }

    @Test
    void createFolderUsesAuthenticatedOwner() throws Exception {
        UUID folderId = UUID.randomUUID();
        when(libraryService.createFolder(anyString(), eq("Meetings"), isNull()))
                .thenReturn(new FolderResponse(
                        folderId,
                        "Meetings",
                        null,
                        null,
                        null
                ));

        mockMvc.perform(post("/api/v1/folders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Meetings\"}")
                        .with(oidcLogin()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(folderId.toString()))
                .andExpect(jsonPath("$.name").value("Meetings"));

        verify(libraryService).createFolder(anyString(), eq("Meetings"), isNull());
    }

    @Test
    void createNestedFolderPassesParentId() throws Exception {
        UUID folderId = UUID.randomUUID();
        UUID parentId = UUID.randomUUID();
        when(libraryService.createFolder(
                anyString(),
                eq("Interviews"),
                eq(parentId)
        )).thenReturn(new FolderResponse(
                folderId,
                "Interviews",
                parentId,
                null,
                null
        ));

        mockMvc.perform(post("/api/v1/folders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Interviews",
                                  "parentId": "%s"
                                }
                                """.formatted(parentId))
                        .with(oidcLogin()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(folderId.toString()))
                .andExpect(jsonPath("$.parentId").value(parentId.toString()));

        verify(libraryService).createFolder(
                anyString(),
                eq("Interviews"),
                eq(parentId)
        );
    }

    @Test
    void libraryRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/audio"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void generatedOpenApiContainsLibraryFolderAndTagContracts()
            throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/audio'].get")
                        .exists())
                .andExpect(jsonPath("$.paths['/api/v1/audio/{audioId}'].get")
                        .exists())
                .andExpect(jsonPath(
                        "$.paths['/api/v1/audio/{audioId}/result'].get.responses['409']"
                ).exists())
                .andExpect(jsonPath("$.paths['/api/v1/audio/folder'].put")
                        .exists())
                .andExpect(jsonPath("$.paths['/api/v1/folders'].post.responses['409']")
                        .exists())
                .andExpect(jsonPath("$.paths['/api/v1/tags'].get")
                        .exists())
                .andExpect(jsonPath("$.paths['/api/v1/folders/{id}'].patch.requestBody"
                        + ".content['application/json'].examples['Переименование'].value.name")
                        .value("Интервью с клиентами"))
                .andExpect(jsonPath("$.paths['/api/v1/folders/{id}'].patch.responses['409']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/folders/{id}'].delete.responses['204'].content")
                        .doesNotExist())
                .andExpect(jsonPath("$.paths['/api/v1/folders/{id}'].delete.responses['409']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/tags/{id}'].patch.responses['200']"
                        + ".content['application/json'].examples['Обновлённый тег'].value.name")
                        .value("Срочное"))
                .andExpect(jsonPath("$.paths['/api/v1/tags/{id}'].delete.responses['204'].content")
                        .doesNotExist())
                .andExpect(jsonPath("$.paths['/api/v1/audio'].get.parameters[?(@.name == 'sort')].schema.default",
                        hasItem("NEWEST")))
                .andExpect(jsonPath("$.paths['/api/v1/audio'].get.parameters[?(@.name == 'sort')].schema.enum",
                        hasItem(containsInAnyOrder("NEWEST", "OLDEST", "NAME_ASC", "NAME_DESC", "SIZE_ASC", "SIZE_DESC"))))
                .andExpect(jsonPath("$.components.schemas.TagResponse.properties.id.example")
                        .value("0fc4a6d0-00c8-4fed-81bb-2c9f0639525e"))
                .andExpect(jsonPath("$.components.schemas.TagResponse.properties.name.example").value("Важное"))
                .andExpect(jsonPath("$.components.schemas.TagResponse.properties.createdAt.example").exists())
                .andExpect(jsonPath("$.components.schemas.AudioFileResponse")
                        .exists())
                .andExpect(jsonPath(
                        "$.paths['/api/v1/audio'].get.security[0].sessionAuth"
                ).isArray())
                .andExpect(jsonPath(
                        "$.paths['/api/v1/audio'].get.security[1].bearerAuth"
                ).isArray());
    }
}
