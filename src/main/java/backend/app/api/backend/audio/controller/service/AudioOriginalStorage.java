package backend.app.api.backend.audio.controller.service;

import backend.app.api.backend.audio.controller.repository.AudioUploadRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AudioOriginalStorage {

    private static final int CHUNK_SIZE = 1024 * 1024;
    private static final int BATCH_SIZE = 8;

    private final JdbcTemplate jdbc;
    private final AudioUploadRepository repository;

    public void store(UUID id, MultipartFile file) {
        List<Object[]> batch = new ArrayList<>(BATCH_SIZE);
        int chunkIndex = 0;
        long size = 0;
        try (var input = file.getInputStream()) {
            byte[] chunk;
            while ((chunk = input.readNBytes(CHUNK_SIZE)).length > 0) {
                size += chunk.length;
                batch.add(new Object[]{id, chunkIndex++, chunk});
                if (batch.size() == BATCH_SIZE) {
                    insert(batch);
                    batch.clear();
                }
            }
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Could not store original audio", ex);
        }
        if (size != file.getSize()) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected original audio size");
        }
        if (!batch.isEmpty()) {
            insert(batch);
        }
    }

    private void insert(List<Object[]> batch) {
        jdbc.batchUpdate(
                "INSERT INTO audio_original_chunks (audio_id, chunk_index, data) VALUES (?, ?, ?)",
                batch
        );
    }

    public AudioUploadRepository.OriginalAudio metadata(String ownerId, UUID id) {
        return repository.findOriginal(id, ownerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Original audio not found"));
    }

    @Transactional(readOnly = true)
    public void writeRange(UUID id, long start, long length, OutputStream output) throws IOException {
        try {
            jdbc.query(connection -> {
                var statement = connection.prepareStatement("""
                        SELECT data FROM audio_original_chunks
                        WHERE audio_id = ? AND chunk_index BETWEEN ? AND ?
                        ORDER BY chunk_index
                        """);
                statement.setObject(1, id);
                statement.setInt(2, Math.toIntExact(start / CHUNK_SIZE));
                statement.setInt(3, Math.toIntExact((start + length - 1) / CHUNK_SIZE));
                statement.setFetchSize(BATCH_SIZE);
                return statement;
            }, rows -> {
                long remaining = length;
                int offset = (int) (start % CHUNK_SIZE);
                try {
                    while (remaining > 0 && rows.next()) {
                        byte[] chunk = rows.getBytes(1);
                        int count = (int) Math.min(remaining, chunk.length - offset);
                        output.write(chunk, offset, count);
                        remaining -= count;
                        offset = 0;
                    }
                    if (remaining != 0) {
                        throw new IOException("Original audio ended before the requested range");
                    }
                } catch (IOException ex) {
                    throw new UncheckedIOException(ex);
                }
                return null;
            });
        } catch (UncheckedIOException ex) {
            throw ex.getCause();
        }
    }
}
