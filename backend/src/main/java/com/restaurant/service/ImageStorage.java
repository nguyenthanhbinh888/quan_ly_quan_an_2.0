package com.restaurant.service;

import org.springframework.core.io.Resource;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Optional;

public interface ImageStorage {
    void save(String filename, MultipartFile image) throws IOException;
    Optional<Resource> find(String filename) throws IOException;
}
