package com.restaurant.service.impl;

import com.restaurant.service.ImageStorage;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Optional;

@Service
@ConditionalOnProperty(name = "app.upload.database", havingValue = "true")
public class DatabaseImageStorage implements ImageStorage {
    private final JdbcTemplate db;

    public DatabaseImageStorage(JdbcTemplate db) {
        this.db = db;
    }

    @Override
    public void save(String filename, MultipartFile image) throws IOException {
        db.update("INSERT INTO uploaded_images (filename, content) VALUES (?, ?)", filename, image.getBytes());
    }

    @Override
    public Optional<Resource> find(String filename) {
        return db.<Resource>query("SELECT content FROM uploaded_images WHERE filename = ?",
                (rs, row) -> new ByteArrayResource(rs.getBytes(1)), filename).stream().findFirst();
    }
}
