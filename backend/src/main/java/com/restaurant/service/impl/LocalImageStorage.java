package com.restaurant.service.impl;

import com.restaurant.service.ImageStorage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Optional;

@Service
@ConditionalOnProperty(name = "app.upload.database", havingValue = "false", matchIfMissing = true)
public class LocalImageStorage implements ImageStorage {
    private final Path directory;

    public LocalImageStorage(@Value("${app.upload.dir:uploads}") String path) throws IOException {
        directory = Files.createDirectories(Path.of(path).toAbsolutePath().normalize());
    }

    @Override
    public void save(String filename, MultipartFile image) throws IOException {
        try (var input = image.getInputStream()) {
            Files.copy(input, directory.resolve(filename));
        }
    }

    @Override
    public Optional<Resource> find(String filename) throws IOException {
        Path path = directory.resolve(filename).normalize();
        if (!directory.equals(path.getParent()) || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
            return Optional.empty();
        }
        return Optional.of(new UrlResource(path.toUri()));
    }
}
