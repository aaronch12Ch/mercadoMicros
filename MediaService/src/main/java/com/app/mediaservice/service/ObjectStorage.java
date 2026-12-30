package com.app.mediaservice.service;

import java.io.InputStream;

public interface ObjectStorage {

    void put(String key, String contentType, InputStream content, long size);

    void delete(String key);

    byte[] get(String key);
}
