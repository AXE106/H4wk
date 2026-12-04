package com.example.remoteops.file.dto;

import java.util.List;

/** SFTP 文件管理 DTO。 */
public final class FileDtos {

    private FileDtos() {}

    public record FileEntry(
            String name,
            String path,
            String type,
            long size,
            String permissions,
            String owner,
            String group,
            String modifiedAt
    ) {}

    public record DirectoryListing(String path, List<FileEntry> entries, int total) {}

    public record FileContent(String path, String content, long size, boolean truncated) {}

    public record FileOpResult(boolean success, String message) {}
}
