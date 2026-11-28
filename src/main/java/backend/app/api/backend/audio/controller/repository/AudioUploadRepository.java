package backend.app.api.backend.audio.controller.repository;

import backend.app.api.backend.audio.controller.entity.AudioUpload;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface AudioUploadRepository
        extends JpaRepository<AudioUpload, UUID> {

    Optional<AudioUpload> findByIdAndOwnerIdAndDeletedAtIsNull(UUID id, String ownerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select audio from AudioUpload audio where audio.id = :id and audio.ownerId = :ownerId")
    Optional<AudioUpload> lockByIdAndOwnerId(@Param("id") UUID id, @Param("ownerId") String ownerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<AudioUpload> findAllByIdInAndOwnerIdOrderByIdAsc(Set<UUID> ids, String ownerId);

    @Query("""
            select audio.originalFilename as filename, audio.contentType as contentType, audio.sizeBytes as sizeBytes
            from AudioUpload audio
            where audio.id = :id and audio.ownerId = :ownerId
              and audio.deletedAt is null and audio.originalAvailable = true
            """)
    Optional<OriginalAudio> findOriginal(@Param("id") UUID id, @Param("ownerId") String ownerId);

    interface OriginalAudio {
        String getFilename();
        String getContentType();
        long getSizeBytes();
    }

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select audio from AudioUpload audio where audio.id = :id")
    Optional<AudioUpload> lockById(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<AudioUpload> findByRecordId(UUID recordId);

    List<AudioUpload> findAllByOwnerIdAndDeletedAtIsNullOrderByCreatedAtDesc(String ownerId);

    List<AudioUpload> findAllByOwnerIdAndDeletedAtAfterOrderByDeletedAtDescIdAsc(String ownerId, Instant cutoff);

    @Modifying(flushAutomatically = true)
    @Query(value = "DELETE FROM audio_uploads WHERE deleted_at <= :cutoff", nativeQuery = true)
    void purgeTrash(@Param("cutoff") Instant cutoff);

    @Query(value = """
            SELECT audio.*
            FROM audio_uploads audio
            CROSS JOIN plainto_tsquery('pg_catalog.russian', :query) AS search(term)
            CROSS JOIN LATERAL (
                SELECT CASE
                    WHEN lower(:query) IN (lower(audio.title), lower(audio.original_filename)) THEN 2
                    WHEN strpos(lower(audio.title), lower(:query)) > 0
                        OR strpos(lower(audio.original_filename), lower(:query)) > 0 THEN 1
                    ELSE 0
                END AS rank
            ) AS filename
            WHERE audio.owner_id = :ownerId
              AND audio.deleted_at IS NULL
              AND (filename.rank > 0 OR audio.result_search_vector @@ search.term)
            ORDER BY filename.rank DESC,
                     COALESCE(ts_rank(audio.result_search_vector, search.term), 0) DESC,
                     audio.created_at DESC, audio.id
            LIMIT 50 OFFSET :offset
            """, nativeQuery = true)
    List<AudioUpload> searchResults(
            @Param("ownerId") String ownerId,
            @Param("query") String query,
            @Param("offset") int offset
    );

    List<AudioUpload> findAllByOwnerIdAndFolderIdAndDeletedAtIsNullOrderByCreatedAtDesc(
            String ownerId,
            UUID folderId
    );

    List<AudioUpload> findDistinctByOwnerIdAndTagsIdAndDeletedAtIsNullOrderByCreatedAtDesc(
            String ownerId,
            UUID tagId
    );

    List<AudioUpload> findDistinctByOwnerIdAndFolderIdAndTagsIdAndDeletedAtIsNullOrderByCreatedAtDesc(
            String ownerId,
            UUID folderId,
            UUID tagId
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<AudioUpload> findAllByIdInAndOwnerIdAndDeletedAtIsNullOrderByIdAsc(
            Set<UUID> ids,
            String ownerId
    );
}
